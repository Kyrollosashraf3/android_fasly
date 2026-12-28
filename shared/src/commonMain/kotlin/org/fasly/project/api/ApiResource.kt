package org.fasly.project.api

/**
 * One CRUD resource of the current backend (persons + assignments era).
 * Paths match the FastAPI openapi of the deployed server.
 */
data class ApiResource(
    val key: String,
    val title: String,
    val collectionPath: String,
    val itemPath: ((String) -> String)? = null,
    val supportsCreate: Boolean = false,
    val supportsUpdate: Boolean = false,
    val supportsDelete: Boolean = false,
    val classFilter: Boolean = false,
    val supportsReadItem: Boolean = true,
    val dateFilter: Boolean = false
)

val apiResources = listOf(
    ApiResource("persons", "الأشخاص", "/persons", { "/persons/$it" }, true, true, true),
    ApiResource("user-assignments", "التعيينات (أولاد وخدام)", "/user-assignments", { "/user-assignments/$it" }, true, true, true),
    ApiResource("classes", "الفصول", "/classes", { "/classes/$it" }, true, true, true),
    ApiResource("roles", "الأدوار", "/roles", { "/roles/$it" }, true, true, true),
    ApiResource("churches", "الكنائس", "/churches", { "/churches/$it" }, true, true, true),
    ApiResource("teams", "الفرق", "/teams", { "/teams/$it" }, true, true, true, classFilter = true),
    ApiResource("team-members", "أعضاء الفرق", "/team-members", { "/team-members/$it" }, true, true, true),
    ApiResource("attendance", "الحضور", "/attendance", { "/attendance/$it" }, true, true, true, classFilter = true, dateFilter = true),
    ApiResource("follow-ups", "الافتقاد", "/follow-ups", { "/follow-ups/$it" }, true, true, true, classFilter = true, dateFilter = true),
    ApiResource("teacher-checks", "متابعة الخدام", "/teacher-checks", { "/teacher-checks/$it" }, true, true, true, classFilter = true, dateFilter = true),
    ApiResource("trips", "الرحلات", "/trips", { "/trips/$it" }, true, true, true),
    ApiResource("trip-attendance", "حضور الرحلات", "/trip-attendance", { "/trip-attendance/$it" }, false, true, true),
    ApiResource("subscriptions", "اشتراكات الرحلات", "/subscriptions", { "/subscriptions/$it" }, true, true, true, supportsReadItem = false),
    ApiResource("tasks", "المسابقات والمهام", "/tasks", { "/tasks/$it" }, true, true, true),
    ApiResource("task-values", "تسميع المهام", "/task-values", { "/task-values/$it" }, true, true, true),
    ApiResource("visits", "الاعترافات", "/visits", { "/visits/$it" }, true, true, true, supportsReadItem = false),
    ApiResource("visit-requests", "طلبات مواعيد الاعتراف", "/visit-requests", { "/visit-requests/$it" }, true, false, false),
    ApiResource("visit-slots", "مواعيد الآباء", "/visit-slots", { "/visit-slots/$it" }, true, true, true, supportsReadItem = false),
    ApiResource("visit-fathers", "الآباء الكهنة", "/visit-fathers", supportsReadItem = false, classFilter = false),
    ApiResource("inventory-items", "أصناف المخزن", "/inventory/items", { "/inventory/items/$it" }, true, true, true),
    ApiResource("inventory-categories", "تصنيفات المخزن", "/inventory/categories", { "/inventory/categories/$it" }, true, true, true, supportsReadItem = false),
    ApiResource("inventory-locations", "أماكن التخزين", "/inventory/locations", { "/inventory/locations/$it" }, true, true, true, supportsReadItem = false),
    ApiResource("inventory-requests", "طلبات المخزن", "/inventory/requests", { "/inventory/requests/$it" }, true, false, false),
    ApiResource("inventory-issues", "تسليمات المخزن", "/inventory/issues", { "/inventory/issues/$it" }, true, false, false),
    ApiResource("inventory-movements", "حركة المخزن", "/inventory/movements", supportsReadItem = false),
    ApiResource("lessons", "المكتبة والمناهج", "/lessons", { "/lessons/$it" }, true, true, true),
    ApiResource("reference-folders", "مراجع الفصول", "/reference-folders", { "/reference-folders/$it" }, true, true, true, supportsReadItem = false),
    ApiResource("service-years", "سنوات الخدمة", "/service-years", { "/service-years/$it" }, true, true, false, supportsReadItem = false),
    ApiResource("saas-plans", "باقات فصلي", "/saas/plans", { "/saas/plans/$it" }, true, true, true, supportsReadItem = false)
)

data class ApiRoute(
    val title: String,
    val path: String,
    val method: String = "GET",
    val query: Map<String, String> = emptyMap(),
    val payloadHint: String? = null,
    val queryFields: List<String> = emptyList()
)

val dashboardRoutes = listOf(
    ApiRoute(
        "ملخص الرئيسية والتحليلات",
        "/dashboard/summary",
        queryFields = listOf(
            "class_id", "class_ids", "date_mode", "streak_n", "streak_from",
            "streak_to", "absent_n", "trend_n", "top_n", "teacher_trend_n"
        )
    ),
    ApiRoute("ملف ولد", "/dashboard/boys/{boyId}"),
    ApiRoute(
        "تحليلات الافتقاد",
        "/dashboard/follow-up",
        queryFields = listOf("class_id", "period", "teacher_id")
    ),
    ApiRoute("أعياد الميلاد", "/dashboard/birthdays", queryFields = listOf("class_id")),
    ApiRoute("أدائي", "/dashboard/my-performance"),
    ApiRoute("مهام مراجعة اليوم", "/dashboard/today-check/tasks", queryFields = listOf("class_id")),
    ApiRoute("مراجعة اليوم", "/dashboard/today-check", queryFields = listOf("class_id", "task_id", "gender")),
    ApiRoute("تصدير تفاصيل الخدام", "/dashboard/teachers/export"),
    ApiRoute("تصدير مراجعة اليوم", "/dashboard/today-check/export")
)

val secondaryRoutes = listOf(
    // notifications
    ApiRoute("التنبيهات", "/notifications/inbox", queryFields = listOf("limit")),
    ApiRoute("غير المقروء", "/notifications/inbox/unread"),
    ApiRoute("تحديد الكل كمقروء", "/notifications/inbox/read-all", "PATCH"),
    ApiRoute("تعليم إشعار كمقروء", "/notifications/inbox/{inbox_id}/read", "PATCH"),
    ApiRoute("إرسال إشعار", "/notifications/send", "POST", payloadHint = "title و body و class_id و teacher_ids و link"),
    ApiRoute("سجل الإشعارات", "/notifications/log", queryFields = listOf("limit")),
    ApiRoute("مفتاح إشعارات الويب", "/notifications/vapid-key"),
    ApiRoute("إشعارات الويب", "/notifications/status", queryFields = listOf("class_id")),
    ApiRoute("حفظ اشتراك الإشعارات", "/notifications/subscription", "PUT", payloadHint = "endpoint و keys"),
    // auth
    ApiRoute("مستخدمو الدخول", "/auth/users", queryFields = listOf("role")),
    ApiRoute("تعديل فصول مستخدم", "/auth/users/{user_id}/classes", "PUT", payloadHint = "class_ids"),
    // people / classes / groups / teams
    ApiRoute("دليل الأشخاص", "/persons/directory"),
    ApiRoute("سجل الشخص", "/persons/{person_id}/history", queryFields = listOf("include")),
    ApiRoute("صور الشخص", "/persons/{person_id}/images"),
    ApiRoute("قالب استيراد الشعب", "/persons/import/template"),
    ApiRoute("استيراد الشعب", "/persons/import", "POST", queryFields = listOf("dry_run", "default_role", "default_class_id", "decisions")),
    ApiRoute("مجموعات الفصل", "/groups", queryFields = listOf("class_id")),
    ApiRoute("تعيين مجموعة", "/groups/assign", "POST", payloadHint = "teacher_id (assignment) و boy_ids (assignments)"),
    ApiRoute("إلغاء تعيين مجموعة", "/groups/unassign", "POST", payloadHint = "boy_ids و teacher_id اختياري"),
    ApiRoute("قالب المجموعات", "/groups/template", queryFields = listOf("class_id")),
    ApiRoute("تصدير المجموعات", "/groups/export", queryFields = listOf("class_id")),
    ApiRoute("إضافة أعضاء فريق بالجملة", "/team-members/bulk", "POST", payloadHint = "team_id و assignment_ids"),
    ApiRoute("إلغاء تعيين أعضاء فريق", "/team-members/unassign", "POST", payloadHint = "team_id و assignment_ids"),
    // attendance / follow-ups / checks
    ApiRoute("حفظ الحضور بالجملة", "/attendance/bulk", "POST", payloadHint = "date و items[{user_assignment_id, present, liturgy, note}]"),
    ApiRoute("حفظ متابعة الخدام بالجملة", "/teacher-checks/bulk", "POST", payloadHint = "date و items[{teacher_id, teacher_assignment_id, attend, prepare, liturgy, follow, teachers_meeting, note}]"),
    ApiRoute("تحديث قيم المهام بالجملة", "/task-values/bulk", "PATCH", payloadHint = "items"),
    // trips / subscriptions
    ApiRoute("حضور رحلة", "/trip-attendance", queryFields = listOf("trip_id")),
    ApiRoute("كشف حضور رحلة", "/trip-attendance/sheet/{trip_id}"),
    ApiRoute("حفظ حضور رحلة", "/trip-attendance/{trip_id}/attendance", "POST", payloadHint = "items[{boy_assignment_id, teacher_assignment_id, attend_flag}]"),
    ApiRoute("تعيين أولاد لرحلة", "/trip-attendance/{trip_id}/assign", "POST", payloadHint = "teacher_id و boy_ids"),
    ApiRoute("إلغاء تعيين أولاد من رحلة", "/trip-attendance/{trip_id}/unassign", "POST", payloadHint = "boy_ids"),
    ApiRoute("اشتراكات رحلة", "/subscriptions/trip/{trip_id}"),
    ApiRoute("أولاد الرحلة", "/subscriptions/trip/{trip_id}/boys"),
    ApiRoute("ملخص الاشتراكات", "/subscriptions/trip/{trip_id}/summary"),
    ApiRoute("ملخص اشتراك ولد", "/subscriptions/trip/{trip_id}/boy/{boy_id}/summary"),
    // locations
    ApiRoute("خريطة الزيارات", "/locations/map", queryFields = listOf("class_id", "person_type")),
    ApiRoute("تسجيل موقعي كولد", "/locations/boys/me", "POST", payloadHint = "latitude و longitude"),
    ApiRoute("آخر موقع لولد", "/locations/boys/{boy_id}/current"),
    ApiRoute("تسجيل موقع ولد", "/locations/boys/{boy_id}", "POST", payloadHint = "latitude و longitude"),
    ApiRoute("تسجيل موقع خادم", "/locations/teachers/{teacher_id}", "POST", payloadHint = "latitude و longitude"),
    // visits (confession appointments)
    ApiRoute("الآباء المتاحون للمواعيد", "/visit-fathers"),
    ApiRoute("مواعيد متاحة", "/visit-slots/available", queryFields = listOf("father_id", "date")),
    ApiRoute("مواعيد الاعتراف", "/visits", queryFields = listOf("person_id", "father_id", "date_from", "date_to")),
    ApiRoute("نظرة عامة على الاعتراف", "/visits/overview", queryFields = listOf("status", "class_id", "days")),
    ApiRoute("قبول طلب اعتراف", "/visit-requests/{request_id}/approve", "POST", payloadHint = "visit_date و visit_time و minutes"),
    ApiRoute("رفض طلب اعتراف", "/visit-requests/{request_id}/reject", "POST", payloadHint = "reason"),
    ApiRoute("إلغاء طلب اعتراف", "/visit-requests/{request_id}/cancel", "POST"),
    // inventory
    ApiRoute("سجل صنف", "/inventory/items/{item_id}/history"),
    ApiRoute("إدخال مخزون", "/inventory/stock-in", "POST", payloadHint = "item_id و qty و location_id"),
    ApiRoute("تسوية صنف", "/inventory/items/{item_id}/adjust", "POST", payloadHint = "qty و note"),
    ApiRoute("إعدام صنف", "/inventory/items/{item_id}/write-off", "POST", payloadHint = "qty و note"),
    ApiRoute("اعتماد طلب مخزن", "/inventory/requests/{request_id}/approve", "POST"),
    ApiRoute("رفض طلب مخزن", "/inventory/requests/{request_id}/reject", "POST", payloadHint = "reason"),
    ApiRoute("إلغاء طلب مخزن", "/inventory/requests/{request_id}/cancel", "POST"),
    ApiRoute("إغلاق طلب مخزن", "/inventory/requests/{request_id}/close", "POST"),
    ApiRoute("استرجاع تسليم", "/inventory/issues/{issue_id}/return", "POST", payloadHint = "items"),
    ApiRoute("إلغاء تسليم", "/inventory/issues/{issue_id}/void", "POST", payloadHint = "reason"),
    ApiRoute("الأصناف المستحقة (المخزن)", "/inventory/outstanding"),
    ApiRoute("ملخص المخزن", "/inventory/summary"),
    // lessons / plan / missions
    ApiRoute("أنواع الدروس", "/lesson-types"),
    ApiRoute("توزيع درس", "/lessons/{lesson_id}/assignments", "POST", payloadHint = "class_ids و date"),
    ApiRoute("تعديل توزيع درس", "/lesson-assigns/{assign_id}", "PATCH"),
    ApiRoute("إلغاء توزيع درس", "/lesson-assigns/{assign_id}", "DELETE"),
    ApiRoute("خدام توزيع درس", "/lesson-assigns/{assign_id}/missions", "PUT"),
    ApiRoute("خطة الفصل", "/plan", queryFields = listOf("class_id")),
    ApiRoute("إعادة ترتيب الخطة", "/plan/reorder", "POST"),
    ApiRoute("نظرة عامة على الخطة", "/plan/overview", queryFields = listOf("class_id")),
    ApiRoute("مهامي", "/missions/mine"),
    ApiRoute("كل المهام", "/missions", queryFields = listOf("class_id")),
    ApiRoute("قالب الدروس", "/lessons/import/template"),
    ApiRoute("استيراد الدروس", "/lessons/import", "POST", queryFields = listOf("dry_run")),
    ApiRoute("صور توزيع درس", "/lesson-assigns/{assign_id}/images"),
    ApiRoute("صور مرجع", "/reference-folders/{folder_id}/images"),
    ApiRoute("تحميل صورة", "/images/{image_id}/download"),
    ApiRoute("بحث المراجع", "/reference-folders/search", queryFields = listOf("q")),
    // promotions / service years
    ApiRoute("معاينة الترقية", "/promotions/preview", "POST"),
    ApiRoute("تنفيذ الترقية", "/promotions/commit", "POST"),
    ApiRoute("إغلاق خدمة الخدام", "/promotions/servants/close", "POST"),
    ApiRoute("دفعات الترقية", "/promotions/batches", queryFields = listOf("church_id")),
    // wallet / tokens / boy account
    ApiRoute("ميزانيات التوكنز", "/wallet/budgets"),
    ApiRoute("محفظة ولد", "/wallet/boys/{assignment_id}"),
    ApiRoute("إرسال توكنز", "/wallet/send", "POST", payloadHint = "boy_id و amount و note"),
    ApiRoute("تعديل توكنز", "/wallet/adjust", "POST", payloadHint = "boy_id و amount و note"),
    ApiRoute("ترتيب الفرق", "/wallet/teams/standings", queryFields = listOf("class_id")),
    ApiRoute("إرسال توكنز لفريق", "/wallet/teams/send", "POST", payloadHint = "team_id و amount و note"),
    ApiRoute("تعديل توكنز فريق", "/wallet/teams/adjust", "POST", payloadHint = "team_id و amount و note"),
    ApiRoute("حركات فريق", "/wallet/teams/{team_id}/entries"),
    ApiRoute("ملخص حسابي كولد", "/boy/me/overview"),
    ApiRoute("دفع رحلة بالتوكنز", "/boy/me/trips/{trip_id}/pay-tokens", "POST"),
    ApiRoute("تعديل ملفي كولد", "/boy/me/profile", "PATCH"),
    // face attendance
    ApiRoute("حالة وجوه الفصل", "/face/class/{class_id}"),
    ApiRoute("تسجيل الوجوه من الصور", "/face/class/{class_id}/register-from-photos", "POST"),
    ApiRoute("تسجيل وجه من آخر صورة", "/face/persons/{person_id}/register-from-latest-photo", "POST"),
    ApiRoute("مسح وجه شخص", "/face/persons/{person_id}", "DELETE"),
    // saas
    ApiRoute("مزايا الباقات", "/saas/features"),
    ApiRoute("الباقات المتاحة", "/saas/plans/public"),
    ApiRoute("اشتراك الكنيسة", "/saas/subscription", queryFields = listOf("church_id")),
    ApiRoute("تفعيل باقة لكنيسة", "/saas/churches/{church_id}/plan", "PUT", payloadHint = "plan_id"),
    ApiRoute("تعديل انتهاء الباقة", "/saas/churches/{church_id}/expiry", "PUT", queryFields = listOf("expiry_date")),
    // seed
    ApiRoute("تهيئة بيانات الكنائس", "/seed", "POST")
)
