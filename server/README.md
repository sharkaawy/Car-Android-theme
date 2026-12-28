# سيرفر الترخيص (Cloudflare Worker + D1)

مجاني. العنوان: `https://api.carlaunch.app` (الدومين الخاص، مربوط بالـWorker كـ Custom domain)، والعنوان القديم `https://api.carlink.workers.dev` يظل شغالًا للنسخ القديمة (اسم الـWorker `api` + النطاق الفرعي `carlink`).

> **مهم عند النشر بـ wrangler:** ضع في `wrangler.toml` المحلي `workers_dev = true` و`routes = [{ pattern = "api.carlaunch.app", custom_domain = true }, { pattern = "carlaunch.app", custom_domain = true }, { pattern = "www.carlaunch.app", custom_domain = true }]`، وإلا قد يُغلق العنوان القديم أو يُزال الدومين.

> **الموقع:** على `https://carlaunch.app`. يُحوَّل `www.carlaunch.app` وصفحات الموقع المفتوحة على `api.carlaunch.app` إليه، أما الـ API والتنزيلات والعنوان القديم فتبقى كما هي.
الكود ملف واحد من غير مكتبات: `src/worker.js`. الاختبارات: `node --no-warnings server/test/test.mjs` (39 فحص) و`server/test/interop.mjs`.

## التثبيت من لوحة Cloudflare فقط (من غير كمبيوتر)

**1) مفتاح السيرفر.** افتح `server/tools/genkey.html` في المتصفح واضغط «اعمل مفتاح جديد».
- **العام:** ابعته لي، وأنا بحطه في التطبيق.
- **السري:** ما تبعتوش لحد. هتلزقه في الخطوة 4 بس.

**2) قاعدة البيانات.** *Storage & Databases ← D1 SQL Database ← Create* واسمها `carlink`. افتحها ← تبويب **Console** ← الزق محتوى `server/schema-console.sql` كله (من غير تعليقات، عشان الكونسول بيلزق كل حاجة في سطر واحد) ← **Execute**.

**3) الـWorker.** *Workers & Pages ← Create ← Start with Hello World* واسمه **`api`** ← Deploy ← **Edit code** ← امسح كل اللي فيه والزق محتوى `server/src/worker.js` كله ← **Deploy**.

**4) الربط والأسرار.** من الـWorker ← *Settings*:
- **Bindings ← Add ← D1 database:** الاسم `DB` والقاعدة `carlink`.
- **Variables and Secrets ← Add:**
  - `OWNER_PUBLIC_KEY` نوع **Text**، قيمتها نفس مفتاح المالك العام الموجود في `server/wrangler.toml`.
  - `SERVER_PRIVATE_KEY` نوع **Secret**، قيمتها المفتاح السري من الخطوة 1.
- **Deploy** بعد التعديل.

**5) اختبار.** افتح `https://api.carlink.workers.dev/` في المتصفح، لازم تظهر صفحة الموقع. ولو طلبتها من برنامج أو `curl` يرجع `{"ok":true,"service":"carlink"}`، و`/api/ping` يرجعها دايماً.

## استضافة ملفات التطبيقات (APK) على حسابك في Cloudflare (اختياري)
بدل ما التحديثات والتنزيل يعتمدوا على GitHub (واللي لازم يفضل Public)، الـWorker نفسه يقدر يقدّم الملفات: كل إصدار جديد بيترفع لوحده على Cloudflare، والتطبيقات الثلاثة بتعرف آخر نسخة وتنزّلها من عندك، وتقدر ترجّع الريبو Private.
مجاني، ومن غير كارت: بيستخدم **Workers KV** (الحد 25 ميجا للملف، وAPK أكبر تطبيق حوالي 11 ميجا).

1. *Storage & Databases ← KV ← Create a namespace* واسمه `apks`. انسخ **Namespace ID**.
2. من الـWorker `api` ← *Settings ← Bindings ← Add ← KV namespace:* الاسم `APKS` والـnamespace `apks` ← **Deploy**. (وحدّث `worker.js` بآخر نسخة من `server/src/worker.js`).
3. اعمل **API token**: *My Profile ← API Tokens ← Create Token ← Create Custom Token*، الصلاحية **Account ← Workers KV Storage ← Edit** ← أنشئه وانسخه.
4. من GitHub: *Settings ← Secrets and variables ← Actions ← New repository secret* لثلاثة أسرار: `CF_API_TOKEN` (الـtoken) و`CF_ACCOUNT_ID` (من صفحة Workers & Pages، يمين) و`CF_KV_NAMESPACE_ID` (من الخطوة 1).
5. من أول إصدار بعد كده، خطوة «Upload to Cloudflare» في الـbuild بترفع الثلاث ملفات وملف `manifest.json`، و`GET /dl/CarLauncher-vX.apk` بيقدّمهم، و`GET /api/latest` بيقول آخر نسخة لكل تطبيق.
   لو الأسرار مش موجودة الخطوة بتتخطّى وكل حاجة تفضل زي ما هي على GitHub.

## التثبيت بالكمبيوتر (Wrangler) بدل الخطوات 2 إلى 4
```
cd server
npx wrangler login
npx wrangler d1 create carlink          # الزق database_id في wrangler.toml
npx wrangler d1 execute carlink --remote --file=schema.sql
node tools/genkey.mjs                    # أو genkey.html
npx wrangler secret put SERVER_PRIVATE_KEY
npx wrangler deploy
```

## إزاي بيشتغل
- **`GET /api/latest`** (أي تطبيق، من غير تسجيل): آخر نسخة من كل تطبيق (`unit` و`owner` و`link`): رقم الإصدار والاسم والرابط والبصمة. **`GET /dl/<اسم الملف>`** بيقدّم الـAPK من KV.
- **`POST /api/check`** (الشاشات): بيرجّع رد موقّع بمفتاح السيرفر فيه الحالة (`active` أو `revoked` أو `unknown`)، وتاريخ انتهاء السنوي، والمهلة، ورسالة للعميل، وآخر نسخة، وعنوان جديد للسيرفر لو اتحدد. شاشة مش مسجّلة عندك بترجع `unknown` ومفيش حاجة بتتغير فيها (الرخص القديمة بتفضل شغّالة).
- **`POST /api/admin`** (تطبيقك): الطلب بيتوقّع على تليفونك بمفتاح المالك (الهيدر `X-Sig`)، من غير كلمة سر. كل طلب صالح 5 دقايق ومرة واحدة (`rid`).
  الأوامر: `list` `create` `renew` `revoke` `reinstate` `update` `delete` `setLatest` `setBase`.
- **النقل لشاشة جديدة** = `revoke` للقديمة + `create` للجديدة. **`delete`** بيمسح السجل بس، والشاشة بتحتفظ بملف رخصتها، فلقطع عميل استخدم `revoke`.
- العدّاد بيبدأ لما الشاشة تعرف بالإلغاء أول مرة (مش وقت ضغطك عليه).

## النقل لسيرفر تاني بعدين (ASP.NET Core + SQL Server)
اعمل نفس الـAPI بنفس شكل الرد، وبعدين من `setBase` ابعت العنوان الجديد: الشاشات بتتحول له تلقائياً (الرد موقّع). مفتاح السيرفر بتنقله معاك.

## Customer accounts (user name + password per customer)

The owner makes an account in the owner app (Licenses › Customers › Customer accounts), puts a licence in it (the licence row's **Account** button, or the
"Customer account" field when making a licence), and gives the customer the user name and password. The customer logs in on the **Activation** tab of the
Link app and sees the licences made for them; the file goes to the paired screen. A screen that is not activated also asks the server by itself (every hour)
and installs the licence kept for its id, so it needs no password: the id on the unit (Settings) is the link between the screen and the account.

Passwords are stored only as salted PBKDF2-SHA256 hashes. Five wrong tries lock an account for 15 minutes; a new password ends every session of that account.
The licence file is signed with the owner key: the unit checks that signature and its own id, so the server (or a stolen login) cannot make a licence.

A database made before this needs a one-time migration (the Worker works without it until accounts are used):

    npx wrangler d1 execute carlink --remote --file=migrate-accounts.sql


## الموقع (الصفحة الرئيسية)
الـWorker نفسه بيعرض موقع عربي (`/`) وإنجليزي (`/en`): الخدمات، التطبيقات (روابط التنزيل من `/api/latest`)، الخطط مع القطعة أو بدونها، ونموذج طلب. من غير دفع إلكتروني: الطلب بيتسجّل في جدول `orders`.
- **الأسعار والخطط:** في أول قسم `SITE` داخل `src/worker.js` (`plans`: `software` بدون القطعة و`withPart` مع القطعة، والعملة، وواتساب/إيميل للتواصل). الأرقام الحالية **تجريبية** وفوق الصفحة شريط بيقول كده؛ غيّر الأرقام واجعل `demo: false`.
- **الطلب:** السعر بيتحسب في السيرفر من `SITE.plans` (مش من الفورم). الحد 5 طلبات في الساعة للعنوان الواحد.
- **قاعدة بيانات قديمة:** شغّل مرة واحدة `migrate-orders.sql` (أو الزق آخر سطرين من `schema-console.sql` في الكونسول).
- **قراءة الطلبات:** طلب موقّع بمفتاح المالك `{"action":"orderList","status":"new"}` وتغيير الحالة `{"action":"orderSet","oid":1,"status":"contacted"}` (الحالات: `new` `contacted` `done` `cancelled`). شاشة الطلبات في تطبيق المالك لسه ما اتعملتش.

## إحصاءات زوّار الموقع (Cloudflare Web Analytics)

1. في لوحة Cloudflare افتح **Analytics & Logs ← Web Analytics ← Add a site**، واكتب `carlaunch.app`، واختر الإعداد اليدوي (**Manual / JS snippet**) لا التلقائي.
2. انسخ قيمة `token` فقط من الكود الظاهر (32 حرفًا).
3. من فولدر `server` نفّذ `npx wrangler secret put CF_BEACON` والصق الرمز عند السؤال.
4. لا حاجة لإعادة النشر: يظهر سكربت الإحصاءات في صفحات الموقع فورًا، ولا يستخدم cookies. ولإيقافه: `npx wrangler secret delete CF_BEACON`.
