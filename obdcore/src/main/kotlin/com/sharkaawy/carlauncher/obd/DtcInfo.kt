package com.sharkaawy.carlauncher.obd

/**
 * Plain-language meaning of the generic (SAE J2012) trouble codes. A code names a circuit or a symptom, not a
 * broken part — "P0171" is "running lean", it can be a vacuum leak, a dirty sensor or a weak pump.
 * Manufacturer-specific codes (P1xxx, most B/C codes…) are not listed on purpose: guessing would mislead.
 */
object DtcInfo {
    private val table: Map<String, Pair<String, String>> = buildMap {
        fun add(code: String, ar: String, en: String) { put(code, ar to en) }

        add("P0016", "عدم توافق بين إشارة عمود المرفق وعمود الكامات", "Crankshaft / camshaft position correlation")
        add("P0100", "عطل في دائرة حساس تدفق الهواء (MAF)", "Mass air flow sensor circuit")
        add("P0101", "حساس تدفق الهواء (MAF) قراءته خارج المعدل", "Mass air flow sensor range / performance")
        add("P0102", "حساس تدفق الهواء (MAF) إشارة منخفضة", "Mass air flow sensor low input")
        add("P0103", "حساس تدفق الهواء (MAF) إشارة مرتفعة", "Mass air flow sensor high input")
        add("P0105", "عطل في دائرة حساس ضغط الشفط (MAP)", "Manifold pressure sensor circuit")
        add("P0106", "حساس ضغط الشفط (MAP) قراءته خارج المعدل", "Manifold pressure sensor range / performance")
        add("P0107", "حساس ضغط الشفط (MAP) إشارة منخفضة", "Manifold pressure sensor low input")
        add("P0108", "حساس ضغط الشفط (MAP) إشارة مرتفعة", "Manifold pressure sensor high input")
        add("P0110", "عطل في دائرة حساس حرارة هواء الشفط", "Intake air temperature sensor circuit")
        add("P0112", "حساس حرارة هواء الشفط إشارة منخفضة", "Intake air temperature sensor low input")
        add("P0113", "حساس حرارة هواء الشفط إشارة مرتفعة", "Intake air temperature sensor high input")
        add("P0115", "عطل في دائرة حساس حرارة المحرك", "Coolant temperature sensor circuit")
        add("P0116", "حساس حرارة المحرك قراءته خارج المعدل", "Coolant temperature sensor range / performance")
        add("P0117", "حساس حرارة المحرك إشارة منخفضة", "Coolant temperature sensor low input")
        add("P0118", "حساس حرارة المحرك إشارة مرتفعة", "Coolant temperature sensor high input")
        add("P0120", "عطل في دائرة حساس وضع الخانق (TPS)", "Throttle position sensor circuit")
        add("P0121", "حساس وضع الخانق قراءته خارج المعدل", "Throttle position sensor range / performance")
        add("P0122", "حساس وضع الخانق إشارة منخفضة", "Throttle position sensor low input")
        add("P0123", "حساس وضع الخانق إشارة مرتفعة", "Throttle position sensor high input")
        add("P0125", "حرارة المحرك لا تصل للمعدل المطلوب بسرعة كافية", "Coolant too cold for closed-loop control")
        add("P0128", "حرارة المحرك أقل من المعدل (غالباً الثرموستات)", "Coolant below thermostat regulating temperature")
        add("P0130", "عطل في دائرة حساس الأكسجين (الأمامي، بنك 1)", "O2 sensor circuit (bank 1, sensor 1)")
        add("P0131", "حساس الأكسجين الأمامي إشارة منخفضة (بنك 1)", "O2 sensor low voltage (bank 1, sensor 1)")
        add("P0132", "حساس الأكسجين الأمامي إشارة مرتفعة (بنك 1)", "O2 sensor high voltage (bank 1, sensor 1)")
        add("P0133", "حساس الأكسجين الأمامي بطيء الاستجابة (بنك 1)", "O2 sensor slow response (bank 1, sensor 1)")
        add("P0134", "حساس الأكسجين الأمامي لا يعطي إشارة (بنك 1)", "O2 sensor no activity (bank 1, sensor 1)")
        add("P0135", "عطل في سخّان حساس الأكسجين الأمامي (بنك 1)", "O2 sensor heater circuit (bank 1, sensor 1)")
        add("P0136", "عطل في دائرة حساس الأكسجين الخلفي (بنك 1)", "O2 sensor circuit (bank 1, sensor 2)")
        add("P0137", "حساس الأكسجين الخلفي إشارة منخفضة (بنك 1)", "O2 sensor low voltage (bank 1, sensor 2)")
        add("P0138", "حساس الأكسجين الخلفي إشارة مرتفعة (بنك 1)", "O2 sensor high voltage (bank 1, sensor 2)")
        add("P0139", "حساس الأكسجين الخلفي بطيء الاستجابة (بنك 1)", "O2 sensor slow response (bank 1, sensor 2)")
        add("P0140", "حساس الأكسجين الخلفي لا يعطي إشارة (بنك 1)", "O2 sensor no activity (bank 1, sensor 2)")
        add("P0141", "عطل في سخّان حساس الأكسجين الخلفي (بنك 1)", "O2 sensor heater circuit (bank 1, sensor 2)")
        add("P0171", "خليط الوقود فقير (هواء زائد أو وقود ناقص) — بنك 1", "System too lean (bank 1)")
        add("P0172", "خليط الوقود غني (وقود زائد) — بنك 1", "System too rich (bank 1)")
        add("P0174", "خليط الوقود فقير — بنك 2", "System too lean (bank 2)")
        add("P0175", "خليط الوقود غني — بنك 2", "System too rich (bank 2)")
        add("P0217", "ارتفاع حرارة المحرك عن الحد", "Engine over-temperature condition")
        add("P0230", "عطل في دائرة طلمبة البنزين", "Fuel pump primary circuit")
        add("P0300", "احتراق خاطئ (تفويت اشتعال) عشوائي في أكثر من أسطوانة", "Random / multiple cylinder misfire")
        for (n in 1..8) {
            add("P020$n", "عطل في دائرة بخّاخ الأسطوانة $n", "Injector circuit, cylinder $n")
            add("P030$n", "احتراق خاطئ (تفويت اشتعال) في الأسطوانة $n", "Cylinder $n misfire")
            add("P035${n}", "عطل في دائرة ملف الإشعال (الأسطوانة $n)", "Ignition coil circuit (cylinder $n)")
        }
        add("P0325", "عطل في دائرة حساس الخبط", "Knock sensor circuit")
        add("P0335", "عطل في دائرة حساس عمود المرفق", "Crankshaft position sensor circuit")
        add("P0336", "حساس عمود المرفق قراءته خارج المعدل", "Crankshaft position sensor range / performance")
        add("P0340", "عطل في دائرة حساس عمود الكامات", "Camshaft position sensor circuit")
        add("P0341", "حساس عمود الكامات قراءته خارج المعدل", "Camshaft position sensor range / performance")
        add("P0400", "عطل في تدفق غاز العادم المعاد (EGR)", "Exhaust gas recirculation flow")
        add("P0401", "تدفق EGR غير كافٍ", "EGR flow insufficient")
        add("P0402", "تدفق EGR زائد", "EGR flow excessive")
        add("P0403", "عطل في دائرة صمام EGR", "EGR control circuit")
        add("P0404", "صمام EGR قراءته خارج المعدل", "EGR range / performance")
        add("P0420", "كفاءة الشاحن الحفّاز (الكتلايزر) أقل من المطلوب — بنك 1", "Catalyst efficiency below threshold (bank 1)")
        add("P0430", "كفاءة الشاحن الحفّاز (الكتلايزر) أقل من المطلوب — بنك 2", "Catalyst efficiency below threshold (bank 2)")
        add("P0440", "عطل في نظام بخار الوقود (EVAP)", "Evaporative emission system")
        add("P0441", "تدفق تطهير نظام EVAP غير صحيح", "EVAP purge flow incorrect")
        add("P0442", "تسريب صغير في نظام EVAP (افحص غطاء البنزين)", "EVAP small leak (check the fuel cap)")
        add("P0443", "عطل في دائرة صمام تطهير EVAP", "EVAP purge valve circuit")
        add("P0446", "عطل في دائرة صمام تهوية EVAP", "EVAP vent control circuit")
        add("P0455", "تسريب كبير في نظام EVAP (غالباً غطاء البنزين)", "EVAP large leak (often the fuel cap)")
        add("P0456", "تسريب صغير جداً في نظام EVAP", "EVAP very small leak")
        add("P0457", "تسريب في EVAP — غطاء البنزين مفتوح أو غير محكم", "EVAP leak — fuel cap loose or missing")
        add("P0480", "عطل في دائرة مروحة التبريد 1", "Cooling fan 1 control circuit")
        add("P0481", "عطل في دائرة مروحة التبريد 2", "Cooling fan 2 control circuit")
        add("P0500", "عطل في حساس سرعة السيارة", "Vehicle speed sensor")
        add("P0505", "عطل في نظام التحكم في دوران الاستعداد", "Idle control system")
        add("P0506", "دوران الاستعداد أقل من المطلوب", "Idle speed lower than expected")
        add("P0507", "دوران الاستعداد أعلى من المطلوب", "Idle speed higher than expected")
        add("P0520", "عطل في دائرة حساس ضغط الزيت", "Oil pressure sensor circuit")
        add("P0524", "ضغط زيت المحرك منخفض جداً", "Engine oil pressure too low")
        add("P0560", "عطل في جهد نظام الشحن", "System voltage")
        add("P0562", "جهد النظام منخفض (افحص البطارية والدينامو)", "System voltage low (check battery and alternator)")
        add("P0563", "جهد النظام مرتفع", "System voltage high")
        add("P0600", "عطل في الاتصال بين الوحدات (Serial)", "Serial communication link")
        add("P0601", "خطأ في ذاكرة وحدة التحكم", "Control module memory checksum error")
        add("P0606", "عطل في معالج وحدة التحكم", "Control module processor")
        add("P0620", "عطل في دائرة التحكم بالدينامو", "Generator control circuit")
        add("P0700", "عطل في نظام ناقل الحركة (راجع كود وحدة القير)", "Transmission control system (read the TCM codes)")
        add("P0705", "عطل في حساس وضع ناقل الحركة (P/R/N/D)", "Transmission range sensor circuit")
        add("P0715", "عطل في حساس سرعة دخل القير", "Input / turbine speed sensor circuit")
        add("P0720", "عطل في حساس سرعة خرج القير", "Output speed sensor circuit")
        add("P0730", "نسبة تروس غير صحيحة", "Incorrect gear ratio")
        add("P0740", "عطل في دائرة قفل محوّل العزم (TCC)", "Torque converter clutch circuit")
        add("P0741", "قفل محوّل العزم (TCC) لا يعمل / يفلت", "Torque converter clutch stuck off")
        add("P0750", "عطل في صمام تبديل السرعات A", "Shift solenoid A")
        add("P0755", "عطل في صمام تبديل السرعات B", "Shift solenoid B")
        add("P2096", "خليط فقير بعد الشاحن الحفّاز (بنك 1)", "Post-catalyst fuel trim too lean (bank 1)")
        add("P2097", "خليط غني بعد الشاحن الحفّاز (بنك 1)", "Post-catalyst fuel trim too rich (bank 1)")
        add("P2106", "نظام الخانق الإلكتروني في وضع الأداء المحدود", "Throttle actuator — forced limited power")
        add("P2111", "الخانق الإلكتروني عالق مفتوح", "Throttle actuator stuck open")
        add("P2112", "الخانق الإلكتروني عالق مغلق", "Throttle actuator stuck closed")
        add("P2119", "الخانق الإلكتروني خارج المعدل", "Throttle body range / performance")
        add("P2135", "عدم توافق بين قراءتي حساس وضع الخانق", "Throttle position sensors A / B correlation")
        add("P2138", "عدم توافق بين قراءتي حساس دواسة البنزين", "Accelerator pedal sensors D / E correlation")
        add("P2176", "لم يتم تعلّم وضع الخانق (يحتاج إعادة ضبط)", "Throttle idle position not learned")
        add("P2187", "خليط فقير في دوران الاستعداد (بنك 1)", "System too lean at idle (bank 1)")
        add("P2188", "خليط غني في دوران الاستعداد (بنك 1)", "System too rich at idle (bank 1)")
        add("U0001", "عطل في شبكة الاتصال CAN", "High-speed CAN bus")
        add("U0073", "شبكة الاتصال CAN متوقفة", "Control module communication bus off")
        add("U0100", "فقد الاتصال بوحدة التحكم بالمحرك (ECM)", "Lost communication with the engine control module")
        add("U0101", "فقد الاتصال بوحدة ناقل الحركة (TCM)", "Lost communication with the transmission control module")
        add("U0121", "فقد الاتصال بوحدة الفرامل (ABS)", "Lost communication with the ABS module")
        add("U0140", "فقد الاتصال بوحدة الجسم (BCM)", "Lost communication with the body control module")
        add("U0155", "فقد الاتصال بلوحة العدادات", "Lost communication with the instrument cluster")
    }

    /** The description in the requested language, or null for codes we do not list. */
    fun describe(code: String, arabic: Boolean): String? =
        table[code.uppercase()]?.let { if (arabic) it.first else it.second }

    /** True for codes the carmaker defines (the standard does not): we do not guess their meaning. */
    fun isManufacturerSpecific(code: String): Boolean {
        val c = code.uppercase()
        if (c.length != 5) return false
        return when (c[0]) {
            // Generic: P0xxx, P2xxx, P34xx–P39xx. Carmaker: P1xxx, P30xx–P33xx.
            'P' -> c[1] == '1' || (c[1] == '3' && c[2] < '4')
            // Only B0xxx / C0xxx / U0xxx are generic.
            'B', 'C', 'U' -> c[1] != '0'
            else -> false
        }
    }
}
