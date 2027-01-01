# مواصفة مزامنة الفروع والسحابة — SmartStore Enterprise (المستقبلية)

هذا المستند يحدد التصميم المقترح لمشروع الخادم المنفصل عندما تقرر تفعيل المزامنة السحابية بين الفروع في نسخة `Enterprise`:

## 1. المبدأ الأساسي (Offline-First)
- يبقى التطبيق يعمل محلياً بالكامل باستخدام Room و`operation_journal`.
- تُسجَّل كل عملية مالية أو مخزنية بمعرّف فريد `operationId` (`UUID`) وتوقيت `createdAt` ومعرّف الجهاز `deviceId` ومعرّف الفرع `branchId`.
- لا يرسل التطبيق لقطات قاعدة بيانات كاملة أثناء المزامنة اليومية، بل **أحداثاً متزايدة قابلة للتكرار بأمان (Idempotent Events)**.

## 2. واجهات REST المقترحة
- `POST /v1/auth/login` → يرجع `accessToken` و`refreshToken` مع صلاحيات الفرع والدور (`ADMIN` / `SELLER` / `STOCK_MANAGER` / `CASHIER`).
- `POST /v1/sync/push` → يرفع دفعة أحداث من `operation_journal` (`sales`, `purchases`, `expenses`, `stock_transfers`).
- `GET /v1/sync/pull?cursor=<seq>&branchId=<id>` → يجلب الأحداث الجديدة منذ آخر `cursor` محفوظ محلياً.
- `GET /v1/warehouses/summary` → ملخص مجمّع لجميع المخازن والفروع.

## 3. سياسة حل التعارضات (Conflict Resolution)
- **المبيعات والفواتير والمصاريف:** لا تُحذف ولا تُستبدل؛ تُسجَّل كحركات Append-Only، والإلغاء يكون بسجل عكسي (`cancelsSaleId`).
- **تحويلات المخزون بين الفروع:** كل تحويل يملك `transferId` فريد لمنع تكرار الخصم أو الإضافة عند انقطاع الشبكة.
- **بيانات المنتجات (الاسم/السعر):** Last-Write-Wins مع تسجيل التغيير في `admin_audit_logs`.

## 4. الأمان
- HTTPS إلزامي + تثبيت الشهادة اختيارياً في `network_security_config.xml`.
- توقيع/تشفير الحمولات الحساسة وعزل بيانات كل مستأجر (`tenantId`) على مستوى قاعدة بيانات الخادم.
