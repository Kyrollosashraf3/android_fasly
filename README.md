This is a Kotlin Multiplatform project targeting Android, iOS.

* [/iosApp](./iosApp/iosApp) contains an iOS application. Even if you’re sharing your UI with Compose Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/shared](./shared/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
  - [commonMain](./shared/src/commonMain/kotlin) is for code that’s common for all targets.
  - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
    For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
    the [iosMain](./shared/src/iosMain/kotlin) folder would be the right place for such calls.
    Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./shared/src/jvmMain/kotlin)
    folder is the appropriate location.

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and options:

- Android app: `./gradlew :androidApp:assembleDebug`
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

The app's default API base URL is `https://faslyback-production.up.railway.app` (without a trailing slash). It is configurable at build time:

- Android: pass `-PFASLY_API_BASE_URL=https://your-server` to Gradle, or set the `FASLY_API_BASE_URL` environment variable.
- iOS: change `API_BASE_URL` in `iosApp/Configuration/Config.xcconfig`, or override that Xcode build setting.

The app also allows changing the URL at runtime. API paths remain relative to this base URL. Authentication tokens are stored using Android encrypted preferences and the iOS Keychain.

### Authentication, roles, and class scope

Signup checks `/auth/signup/check` before allowing password creation, stores the returned access token, and loads `/auth/me`. The role and the documented `managed_class_ids`, `boy_id`, and `teacher_id` values control visible sections and actions. The server remains the authority for access control.

Classes are loaded from `/classes` and selected by name and returned ID. Teacher and boy accounts are further limited to their class from `/teachers/me` or `/boys/{id}`, and `general_admin` is limited to `managed_class_ids`. Failed class loads remain visible as errors.

Known CRUD fields use Arabic forms for classes, boys, teachers, trips, tasks, and churches. Other resources retain JSON fallback. The app does not send an empty `church_id`; super-administrator teacher/boy writes add it only when a numeric church ID is explicitly selected.

### Current backend alignment (Dec 2026)

The app now follows the persons + assignments API: `/persons`, `/user-assignments`, `/roles`, `/teams`, `/team-members`, `/trip-attendance`, `/visits`, `/inventory/*`, `/lessons`, `/reference-folders`, `/service-years`, `/saas/plans`, `/face/*`, and the updated `/attendance`, `/follow-ups` and `/teacher-checks` payloads (`user_assignment_id`, `boy_assignment_id`, `teacher_assignment_id`).

`/auth/me` is parsed with `assignments`, `accessible_class_ids`, `managed_class_ids`, `available_roles`, and `subscription`. Role capabilities mirror the React app (class amin, stage amin, abona, super admin, teacher, boy, assistant, inventory assistant).

Native screens included:
- **الحضور**: Friday sheet per class with bulk save, row edit/delete, auto-save every 10 seconds while dirty, and a local draft backup.
- **الافتقاد**: boys/servant follow-up list with the day's logs and a quick add dialog (`POST /follow-ups`).
- **متابعة الخدام**: weekly servant checks with bulk save, auto-save and local drafts.

Build the debug APK: `./gradlew :androidApp:assembleDebug` → `androidApp/build/outputs/apk/debug/androidApp-debug.apk`. A JDK 17+ is required (Android Studio's bundled JDK works). iOS shares the same Compose screens and needs macOS/Xcode to build.

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :shared:testAndroidHostTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…