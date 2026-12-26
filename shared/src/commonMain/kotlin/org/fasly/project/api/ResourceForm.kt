package org.fasly.project.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import org.fasly.project.auth.ClassOption

enum class FormValueType {
    TEXT,
    NUMBER,
    BOOLEAN,
    JSON
}

data class ResourceFormField(
    val name: String,
    val label: String,
    val type: FormValueType = FormValueType.TEXT,
    val required: Boolean = false,
    val classSelection: Boolean = false
)

private val classIdField = ResourceFormField(
    name = "class_id",
    label = "الفصل",
    required = true,
    classSelection = true
)

private val optionalClassField = ResourceFormField(
    name = "class_id",
    label = "الفصل",
    classSelection = true
)

fun fieldsForResource(resourceKey: String): List<ResourceFormField> = when (resourceKey) {
    "persons" -> listOf(
        ResourceFormField("full_name", "الاسم الكامل", required = true),
        ResourceFormField("gender", "النوع (m / f)"),
        ResourceFormField("birth_date", "تاريخ الميلاد (YYYY-MM-DD)"),
        ResourceFormField("phone", "الهاتف"),
        ResourceFormField("phone_2", "هاتف إضافي"),
        ResourceFormField("zone", "المنطقة"),
        ResourceFormField("address", "العنوان"),
        ResourceFormField("latitude", "خط العرض", FormValueType.NUMBER),
        ResourceFormField("longitude", "خط الطول", FormValueType.NUMBER),
        ResourceFormField("father_name", "أب الاعتراف"),
        ResourceFormField("national_id", "الرقم القومي"),
        ResourceFormField("skills", "المهارات (JSON)", FormValueType.JSON),
        ResourceFormField("note", "ملاحظات"),
        ResourceFormField("issue_flag", "علامة متابعة (true/false)", FormValueType.BOOLEAN)
    )
    "user-assignments" -> listOf(
        ResourceFormField("person_id", "معرّف الشخص", FormValueType.NUMBER, required = true),
        ResourceFormField("role_id", "معرّف الدور (1 ولد · 2 خادم · 3 أمين فصل …)", FormValueType.NUMBER, required = true),
        optionalClassField,
        ResourceFormField("service_year_id", "سنة الخدمة", FormValueType.NUMBER),
        ResourceFormField("is_active", "مفعّل (true/false)", FormValueType.BOOLEAN)
    )
    "classes" -> listOf(
        ResourceFormField("name", "اسم الفصل", required = true),
        ResourceFormField("academic_year", "السنة الدراسية", required = true),
        ResourceFormField("sort_order", "الترتيب", FormValueType.NUMBER),
        ResourceFormField("next_class_id", "الفصل التالي في الترقية", FormValueType.NUMBER),
        ResourceFormField("is_terminal", "آخر محطة (true/false)", FormValueType.BOOLEAN)
    )
    "churches" -> listOf(
        ResourceFormField("name", "اسم الكنيسة", required = true),
        ResourceFormField("region", "المنطقة"),
        ResourceFormField("address", "العنوان"),
        ResourceFormField("phone", "الهاتف"),
        ResourceFormField("phone_2", "هاتف إضافي"),
        ResourceFormField("is_active", "مفعّلة (true/false)", FormValueType.BOOLEAN)
    )
    "teams" -> listOf(
        ResourceFormField("team_name", "اسم الفريق", required = true),
        classIdField
    )
    "team-members" -> listOf(
        ResourceFormField("team_id", "معرّف الفريق", FormValueType.NUMBER, required = true),
        ResourceFormField("assignment_id", "معرّف التعيين (ولد أو خادم)", FormValueType.NUMBER, required = true)
    )
    "trips" -> listOf(
        ResourceFormField("name", "اسم الرحلة", required = true),
        ResourceFormField("cost", "التكلفة", FormValueType.NUMBER, required = true),
        optionalClassField,
        ResourceFormField("target_type", "النوع (boy / teacher)"),
        ResourceFormField("created_at", "التاريخ (YYYY-MM-DD)"),
        ResourceFormField("status", "الحالة")
    )
    "subscriptions" -> listOf(
        ResourceFormField("boy_assignment_id", "تعيين الولد (أو الخادم)", FormValueType.NUMBER),
        ResourceFormField("teacher_id", "تعيين الخادم (لرحلة الخدام)", FormValueType.NUMBER),
        ResourceFormField("trip_id", "معرّف الرحلة", FormValueType.NUMBER, required = true),
        ResourceFormField("type", "النوع (charge / recover)", required = true),
        ResourceFormField("value", "القيمة", FormValueType.NUMBER, required = true),
        ResourceFormField("payment_type", "طريقة الدفع (money / tokens)"),
        ResourceFormField("date", "التاريخ"),
        ResourceFormField("note", "ملاحظات")
    )
    "tasks" -> listOf(
        ResourceFormField("task_name", "اسم المسابقة أو المهمة", required = true),
        ResourceFormField("value", "القيمة", FormValueType.NUMBER, required = true),
        classIdField,
        ResourceFormField("created_at", "التاريخ (YYYY-MM-DD)"),
        ResourceFormField("status", "الحالة")
    )
    "task-values" -> listOf(
        ResourceFormField("task_id", "معرّف المهمة", FormValueType.NUMBER, required = true),
        ResourceFormField("boy_assignment_id", "تعيين الولد", FormValueType.NUMBER),
        ResourceFormField("action_date", "التاريخ"),
        ResourceFormField("received", "استلم الطايو (true/false)", FormValueType.BOOLEAN)
    )
    "attendance" -> listOf(
        ResourceFormField("user_assignment_id", "تعيين الولد", FormValueType.NUMBER, required = true),
        ResourceFormField("present", "حاضر (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("liturgy", "قداس (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("date", "التاريخ (YYYY-MM-DD)"),
        ResourceFormField("note", "ملاحظات")
    )
    "follow-ups" -> listOf(
        ResourceFormField("teacher_assignment_id", "تعيين الخادم المفتقد", FormValueType.NUMBER),
        ResourceFormField("boy_assignment_id", "تعيين الشخص المفتقَد (ولد أو خادم)", FormValueType.NUMBER),
        ResourceFormField("status", "الطريقة (call / visit / whatsapp / no_answer / other)", required = true),
        ResourceFormField("action_date", "التاريخ (YYYY-MM-DD)"),
        ResourceFormField("note", "ملاحظات")
    )
    "teacher-checks" -> listOf(
        ResourceFormField("teacher_id", "تعيين الخادم", FormValueType.NUMBER, required = true),
        ResourceFormField("teacher_assignment_id", "تعيين الخادم (نفس القيمة)", FormValueType.NUMBER),
        ResourceFormField("attend", "حضور (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("prepare", "تحضير الدرس (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("liturgy", "قداس (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("follow", "افتقاد (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("teachers_meeting", "اجتماع الخدام (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("date", "التاريخ (YYYY-MM-DD)"),
        ResourceFormField("note", "ملاحظات")
    )
    "inventory-items" -> listOf(
        ResourceFormField("name", "اسم الصنف", required = true),
        ResourceFormField("category_id", "معرّف التصنيف", FormValueType.NUMBER),
        ResourceFormField("unit", "الوحدة"),
        ResourceFormField("is_returnable", "يرجع للمخزن (true/false)", FormValueType.BOOLEAN),
        ResourceFormField("low_stock_threshold", "حد التنبيه", FormValueType.NUMBER),
        ResourceFormField("location_id", "مكان التخزين", FormValueType.NUMBER),
        ResourceFormField("description", "الوصف")
    )
    "inventory-categories", "inventory-locations" -> listOf(
        ResourceFormField("name", "الاسم", required = true),
        ResourceFormField("note", "ملاحظات")
    )
    else -> emptyList()
}

fun buildResourcePayload(
    fields: List<ResourceFormField>,
    values: Map<String, String>,
    extraJson: String,
    classes: List<ClassOption>,
    churchId: String?,
    includeChurchId: Boolean
): JsonObject {
    val extras = if (extraJson.isBlank()) {
        emptyMap()
    } else {
        (Json.parseToJsonElement(extraJson) as? JsonObject)?.toMap()
            ?: throw IllegalArgumentException("الحقول الإضافية يجب أن تكون كائن JSON.")
    }
    return buildJsonObject {
        extras.forEach { (key, value) -> put(key, value) }
        fields.forEach { field ->
            val text = values[field.name].orEmpty().trim()
            if (text.isEmpty()) {
                if (field.required) throw IllegalArgumentException("حقل ${field.label} مطلوب.")
                return@forEach
            }
            val value = when {
                field.classSelection -> classes.firstOrNull { it.id == text }?.rawId
                    ?: throw IllegalArgumentException("اختر فصلاً من القائمة المتاحة.")
                field.type == FormValueType.TEXT -> JsonPrimitive(text)
                field.type == FormValueType.BOOLEAN -> when (text.lowercase()) {
                    "true" -> JsonPrimitive(true)
                    "false" -> JsonPrimitive(false)
                    else -> throw IllegalArgumentException("حقل ${field.label} يقبل true أو false فقط.")
                }
                field.type == FormValueType.NUMBER -> {
                    text.toLongOrNull()?.let(::JsonPrimitive)
                        ?: text.toDoubleOrNull()?.let(::JsonPrimitive)
                        ?: throw IllegalArgumentException("حقل ${field.label} يجب أن يكون رقماً.")
                }
                else -> Json.parseToJsonElement(text)
            }
            put(field.name, value)
        }
        if (includeChurchId && !churchId.isNullOrBlank()) {
            val number = churchId.toLongOrNull()?.let(::JsonPrimitive)
                ?: churchId.toDoubleOrNull()?.let(::JsonPrimitive)
                ?: throw IllegalArgumentException("معرّف الكنيسة يجب أن يكون رقماً.")
            put("church_id", number)
        }
    }
}

fun initialFormValues(fields: List<ResourceFormField>, response: JsonElement?): Map<String, String> {
    val record = response as? JsonObject ?: return emptyMap()
    return fields.mapNotNull { field ->
        val value = record[field.name] ?: return@mapNotNull null
        val text = if (value is JsonPrimitive) value.contentOrNull.orEmpty() else value.toString()
        field.name to text
    }.toMap()
}
