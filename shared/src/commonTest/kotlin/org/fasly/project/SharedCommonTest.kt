package org.fasly.project

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.fasly.project.api.ApiClient
import org.fasly.project.api.ApiException
import org.fasly.project.api.TokenStore
import org.fasly.project.api.apiResources
import org.fasly.project.api.buildResourcePayload
import org.fasly.project.api.dashboardRoutes
import org.fasly.project.api.fieldsForResource
import org.fasly.project.api.secondaryRoutes
import org.fasly.project.auth.AppRole
import org.fasly.project.auth.canCreateResource
import org.fasly.project.auth.canDeletePersonImage
import org.fasly.project.auth.canDeleteResource
import org.fasly.project.auth.canRunMutation
import org.fasly.project.auth.canRunRoute
import org.fasly.project.auth.canUpdateResource
import org.fasly.project.auth.canViewResource
import org.fasly.project.auth.canWriteAttendance
import org.fasly.project.auth.canWriteChecks
import org.fasly.project.auth.canWriteDirectory
import org.fasly.project.auth.canonicalRoleKey
import org.fasly.project.auth.scopedClasses
import org.fasly.project.auth.toAccountProfile
import org.fasly.project.auth.toClassOptions
import org.fasly.project.auth.toSignupCheck
import org.fasly.project.data.boysOf
import org.fasly.project.data.buildDirectory
import org.fasly.project.data.servantsOf

class SharedCommonTest {

    @Test
    fun getAddsChurchHeaderAndQueryAndTrimsBaseUrl() = runTest {
        var observedPath = ""
        var observedChurchHeader: String? = null
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    observedPath = request.url.encodedPath + "?" + request.url.encodedQuery
                    observedChurchHeader = request.headers["X-Church-Id"]
                    respond(
                        content = """[{"id":7}]""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            }
        }
        val api = ApiClient("https://api.example.test/", { "4" }, client)

        val result = api.request("GET", "/persons", mapOf("class_id" to "9"))

        assertEquals("/persons?class_id=9&church_id=4", observedPath)
        assertEquals("4", observedChurchHeader)
        assertEquals("""[{"id":7}]""", result.data.toString())
        client.close()
    }

    @Test
    fun noContentResponseIsNull() = runTest {
        val client = HttpClient(MockEngine) {
            engine { addHandler { respond("", HttpStatusCode.NoContent) } }
        }
        val result = ApiClient("https://api.example.test", httpClient = client)
            .request("DELETE", "/persons/7")

        assertNull(result.data)
        client.close()
    }

    @Test
    fun failedResponseRemainsAnHttpErrorWithServerBody() = runTest {
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    respond("""{"detail":"forbidden"}""", HttpStatusCode.Forbidden)
                }
            }
        }

        val failure = assertFailsWith<ApiException> {
            ApiClient("https://api.example.test", httpClient = client)
                .request("GET", "/classes")
        }

        assertEquals(403, failure.statusCode)
        assertEquals("""{"detail":"forbidden"}""", failure.responseBody)
        client.close()
    }

    @Test
    fun signupStoresReturnedAccessTokenForTheFollowingMeRequest() = runTest {
        val tokenStore = MemoryTokenStore()
        var signupBody = ""
        var signupAuthorization: String? = null
        var meAuthorization: String? = null
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    when (request.url.encodedPath) {
                        "/auth/signup" -> {
                            signupBody = (request.body as TextContent).text
                            signupAuthorization = request.headers[HttpHeaders.Authorization]
                            respond(
                                """{"access_token":"new-token"}""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json")
                            )
                        }
                        "/auth/me" -> {
                            meAuthorization = request.headers[HttpHeaders.Authorization]
                            respond("""{"role":"user","boy_id":12}""", HttpStatusCode.OK)
                        }
                        else -> respond("", HttpStatusCode.NotFound)
                    }
                }
            }
        }
        val api = ApiClient("https://api.example.test", httpClient = client, tokenStore = tokenStore)

        api.signup("01012345678", "password", "password")
        val me = api.request("GET", "/auth/me")

        assertEquals(
            """{"phone":"01012345678","password":"password","password_confirm":"password"}""",
            signupBody
        )
        assertNull(signupAuthorization)
        assertEquals("new-token", tokenStore.value)
        assertEquals("Bearer new-token", meAuthorization)
        assertEquals("user", me.data?.toAccountProfile()?.roleKey)
        client.close()
    }

    @Test
    fun signupCheckRequiresAnExistingAccountThatNeedsSignup() {
        val allowed = Json.parseToJsonElement(
            """{"exists":true,"needs_signup":true,"display_name":"مينا"}"""
        ).toSignupCheck()
        val alreadyRegistered = Json.parseToJsonElement(
            """{"exists":true,"needs_signup":false,"display_name":"مينا"}"""
        ).toSignupCheck()
        val notRegistered = Json.parseToJsonElement(
            """{"exists":false,"needs_signup":false}"""
        ).toSignupCheck()

        assertTrue(allowed.canSignup)
        assertEquals("مينا", allowed.displayName)
        assertFalse(alreadyRegistered.canSignup)
        assertFalse(notRegistered.canSignup)
        assertFailsWith<IllegalStateException> {
            Json.parseToJsonElement("""{"exists":true}""").toSignupCheck()
        }
    }

    @Test
    fun accountParsesAssignmentsAndScopesClasses() {
        val profile = Json.parseToJsonElement(
            """
            {
              "id": 3,
              "phone": "01012345678",
              "role": "teacher",
              "person_id": 5,
              "display_name": "مينا",
              "managed_class_ids": [],
              "accessible_class_ids": [7],
              "available_roles": ["TEACHER"],
              "assignments": [
                {"id": 22, "person_id": 5, "role_id": 2, "role_name": "TEACHER",
                 "class_id": 7, "class_name": "الثانية", "is_active": true}
              ]
            }
            """.trimIndent()
        ).toAccountProfile()
        val classes = Json.parseToJsonElement(
            """[{"id":1,"name":"الأولى","church_id":8},{"id":7,"name":"الثانية","church_id":8}]"""
        ).toClassOptions()

        assertNotNull(profile)
        assertEquals(AppRole.TEACHER, profile.role)
        assertEquals("teacher", profile.roleKey)
        assertEquals("22", profile.teacherAssignmentId)
        assertEquals("7", profile.activeAssignment?.classId)
        assertEquals(listOf("7"), scopedClasses(profile, classes).map { it.id })
        assertTrue(profile.canWriteAttendance())
        assertTrue(profile.canWriteChecks())
        assertFalse(profile.canWriteDirectory())
    }

    @Test
    fun canonicalRoleNamesFoldLegacySpellings() {
        assertEquals("user", canonicalRoleKey("BOY"))
        assertEquals("assistant", canonicalRoleKey("ASSEST"))
        assertEquals("inventory_assistant", canonicalRoleKey("INVENTORY"))
        assertEquals("teacher", canonicalRoleKey("TEACHER"))
    }

    @Test
    fun directoryJoinsPersonsAssignmentsAndRoles() {
        val persons = Json.parseToJsonElement(
            """[
              {"id":1,"full_name":"مينا فؤاد","phone":"01011111111"},
              {"id":2,"full_name":"أحمد علي","phone":"01022222222"}
            ]"""
        )
        val assignments = Json.parseToJsonElement(
            """[
              {"id":11,"person_id":1,"role_id":1,"class_id":7,"is_active":true},
              {"id":12,"person_id":2,"role_id":2,"class_id":7,"is_active":true}
            ]"""
        )
        val roles = Json.parseToJsonElement(
            """[{"id":1,"name":"BOY"},{"id":2,"name":"TEACHER"}]"""
        )

        val rows = buildDirectory(persons, assignments, roles, listOf("7" to "الثانية"))

        assertEquals(listOf("مينا فؤاد"), rows.boysOf("7").map { it.fullName })
        assertEquals(listOf("أحمد علي"), rows.servantsOf("7").map { it.fullName })
        assertEquals("الثانية", rows.first().className)
    }

    @Test
    fun permissionPolicyMatchesTheReactCapabilities() {
        fun profile(role: String) = Json.parseToJsonElement(
            """{"role":"$role","managed_class_ids":[],"accessible_class_ids":[],"assignments":[]}"""
        ).toAccountProfile()!!

        val boys = apiResources.first { it.key == "persons" }
        val churches = apiResources.first { it.key == "churches" }
        val attendance = apiResources.first { it.key == "attendance" }

        assertFalse(canViewResource(profile("user"), boys))
        assertFalse(profile("user").canWriteAttendance())
        assertTrue(profile("teacher").canWriteAttendance())
        assertTrue(canViewResource(profile("teacher"), attendance))
        assertFalse(canViewResource(profile("admin"), churches))
        assertTrue(canViewResource(profile("super_admin"), churches))
        assertFalse(profile("assistant").canWriteChecks())
        assertTrue(canCreateResource(profile("teacher"), attendance))
        assertTrue(canUpdateResource(profile("teacher"), attendance))
        assertFalse(canDeleteResource(profile("teacher"), attendance))
        assertTrue(canRunMutation(profile("teacher"), org.fasly.project.api.ApiRoute("حضور", "/attendance/bulk", "POST")))
        assertFalse(canRunMutation(profile("teacher"), org.fasly.project.api.ApiRoute("كنائس", "/churches", "POST")))
        assertTrue(canRunRoute(profile("teacher"), org.fasly.project.api.ApiRoute("حضور", "/attendance", "GET")))
    }

    @Test
    fun routeCatalogUsesOnlyCurrentBackendPaths() {
        val resourcePaths = apiResources.map { it.collectionPath }
        val allRoutePaths = (dashboardRoutes + secondaryRoutes).map { it.path }

        val deadPaths = listOf(
            "/boys", "/teachers", "/teacher-follow-ups", "/servant-trips",
            "/servant-trip-subscriptions", "/boys/duplicate-names",
            "/teachers/me", "/boys/template", "/teachers/export"
        )
        assertFalse(resourcePaths.any { it in deadPaths })
        assertFalse(allRoutePaths.any { path -> deadPaths.any { path == it || path.startsWith("$it/") } })
        listOf("/persons/directory", "/groups/assign", "/seed").forEach {
            assertTrue(allRoutePaths.any { path -> path == it }, "missing $it")
        }
        listOf(
            "/persons", "/user-assignments", "/teams", "/team-members",
            "/trip-attendance", "/visits", "/visit-requests", "/inventory/items",
            "/lessons", "/reference-folders", "/service-years",
            "/saas/plans", "/attendance", "/follow-ups", "/teacher-checks"
        ).forEach { expected ->
            assertTrue(resourcePaths.any { it == expected }, "missing resource $expected")
        }
        listOf(
            "/face/class/{class_id}", "/face/persons/{person_id}",
            "/promotions/preview", "/saas/plans/public", "/plan",
            "/missions/mine", "/boy/me/overview", "/wallet/budgets"
        ).forEach { expected ->
            assertTrue(allRoutePaths.any { it == expected }, "missing route $expected")
        }
        assertTrue(allRoutePaths.any { it == "/dashboard/summary" })
        assertTrue(allRoutePaths.any { it == "/attendance/bulk" })
        assertTrue(allRoutePaths.any { it == "/teacher-checks/bulk" })
        assertTrue(apiResources.any { it.key == "attendance" && it.dateFilter && it.classFilter })
    }

    @Test
    fun resourceFormsUseActualIdsAndDoNotSendEmptyChurchIds() {
        val classes = Json.parseToJsonElement(
            """[{"id":14,"name":"الثانية","church_id":8}]"""
        ).toClassOptions()
        val assignmentFields = fieldsForResource("user-assignments")
        val payload = buildResourcePayload(
            fields = assignmentFields,
            values = mapOf("person_id" to "5", "role_id" to "1", "class_id" to "14"),
            extraJson = "{}",
            classes = classes,
            churchId = "",
            includeChurchId = true
        )
        val personFields = fieldsForResource("persons")
        val personPayload = buildResourcePayload(
            fields = personFields,
            values = mapOf("full_name" to "مينا فؤاد", "gender" to "m"),
            extraJson = """{"issue_flag":false}""",
            classes = classes,
            churchId = "8",
            includeChurchId = true
        )

        assertEquals("14", payload["class_id"].toString())
        assertEquals("5", payload["person_id"].toString())
        assertNull(payload["church_id"])
        assertEquals("مينا فؤاد", personPayload["full_name"].toString().trim('"'))
        assertEquals("8", personPayload["church_id"].toString())
        assertTrue(fieldsForResource("persons").any { it.name == "issue_flag" })
        assertTrue(fieldsForResource("teacher-checks").any { it.name == "teachers_meeting" })
        assertEquals(emptyList(), fieldsForResource("unknown-resource"))
    }

    @Test
    fun classAminCanDeleteAnyPersonPhotoAndOwnerCanDeleteHisOwn() {
        fun profile(role: String, id: Int) = Json.parseToJsonElement(
            """{"id":$id,"role":"$role","assignments":[]}"""
        ).toAccountProfile()!!

        assertTrue(profile("admin", 3).canDeletePersonImage("99"))
        assertTrue(profile("general_admin", 3).canDeletePersonImage("99"))
        assertTrue(profile("super_admin", 3).canDeletePersonImage("99"))
        assertTrue(profile("teacher", 3).canDeletePersonImage("3"))
        assertFalse(profile("teacher", 3).canDeletePersonImage("99"))
        assertFalse(profile("user", 3).canDeletePersonImage("99"))
        assertFalse(profile("assistant", 3).canDeletePersonImage("99"))
    }

    @Test
    fun personImagesParseAllUploadedPhotos() {
        val images = parsePersonImages(
            Json.parseToJsonElement(
                """[
                  {"id":"u1","image_url":"https://x/1.jpg","file_name":"1.jpg","content_type":"image/jpeg","user_id":5,"uploader_name":"مينا","note":"أول صورة"},
                  {"id":"u2","image_url":"https://x/2.jpg","file_name":"2.jpg","content_type":"image/png","user_id":6,"uploader_name":"أحمد","note":null}
                ]"""
            )
        )

        assertEquals(listOf("u1", "u2"), images.map { it.id })
        assertEquals("5", images[0].uploaderId)
        assertEquals("أول صورة", images[0].note)
        assertTrue(images[1].isImage)
        assertEquals("", images[1].note)
    }

    private class MemoryTokenStore : TokenStore {
        var value: String? = null

        override fun read(): String? = value
        override fun write(token: String) {
            value = token
        }
        override fun clear() {
            value = null
        }
    }
}
