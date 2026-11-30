# سيرفر الترخيص (Cloudflare Worker + D1)

مجاني. العنوان: `https://api.carlink.workers.dev` (اسم الـWorker `api` + النطاق الفرعي `carlink`).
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

**5) اختبار.** افتح `https://api.carlink.workers.dev/` في المتصفح، لازم يظهر `{"ok":true,"service":"carlink"}`.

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
- **`POST /api/check`** (الشاشات): بيرجّع رد موقّع بمفتاح السيرفر فيه الحالة (`active` أو `revoked` أو `unknown`)، وتاريخ انتهاء السنوي، والمهلة، ورسالة للعميل، وآخر نسخة، وعنوان جديد للسيرفر لو اتحدد. شاشة مش مسجّلة عندك بترجع `unknown` ومفيش حاجة بتتغير فيها (الرخص القديمة بتفضل شغّالة).
- **`POST /api/admin`** (تطبيقك): الطلب بيتوقّع على تليفونك بمفتاح المالك (الهيدر `X-Sig`)، من غير كلمة سر. كل طلب صالح 5 دقايق ومرة واحدة (`rid`).
  الأوامر: `list` `create` `renew` `revoke` `reinstate` `update` `delete` `setLatest` `setBase`.
- **النقل لشاشة جديدة** = `revoke` للقديمة + `create` للجديدة. **`delete`** بيمسح السجل بس، والشاشة بتحتفظ بملف رخصتها، فلقطع عميل استخدم `revoke`.
- العدّاد بيبدأ لما الشاشة تعرف بالإلغاء أول مرة (مش وقت ضغطك عليه).

## النقل لسيرفر تاني بعدين (ASP.NET Core + SQL Server)
اعمل نفس الـAPI بنفس شكل الرد، وبعدين من `setBase` ابعت العنوان الجديد: الشاشات بتتحول له تلقائياً (الرد موقّع). مفتاح السيرفر بتنقله معاك.
