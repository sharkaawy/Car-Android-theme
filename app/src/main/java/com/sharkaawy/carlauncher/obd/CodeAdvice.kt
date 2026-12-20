package com.sharkaawy.carlauncher.obd

/**
 * What a trouble code means for the driver: how serious it is, which part of the car it belongs to, its usual causes and
 * whether the car can still be driven. Generic codes only; a carmaker's code gets the cautious middle answer.
 */
data class CodeAdvice(
    val code: String,
    /** 0 = minor, 1 = medium, 2 = serious. */
    val severity: Int,
    /** One of the [CarSystem] ids, or null when the code does not belong to one shown on the page. */
    val system: Int?,
    val causesAr: String?,
    val causesEn: String?,
) {
    fun causes(arabic: Boolean) = if (arabic) causesAr else causesEn

    /** Can the car be driven, in a sentence. A pending code has only been seen once, so it is spoken of more gently. */
    fun drive(arabic: Boolean, pending: Boolean): String = when {
        code.startsWith("P030") -> if (arabic) "خفّف السرعة وافحصها قريبًا، وإن كانت لمبة الفحص تومض فتوقّف: الاحتراق الخاطئ يتلف الرافد الحفاز."
            else "Drive gently and have it checked soon; if the check-engine light flashes, stop: misfires ruin the catalyst."
        severity == 2 && pending -> if (arabic) "ظهر مرة ولم يتأكد بعد، لكنه مهم: افحصها قريبًا." else "Seen once, not confirmed yet, but important: have it checked soon."
        severity == 2 -> if (arabic) "افحصها قريبًا، وتجنّب السفر الطويل والسرعات العالية حتى ذلك." else "Have it checked soon; avoid long trips and high speed until then."
        severity == 1 && pending -> if (arabic) "ظهر مرة ولم يتأكد بعد. يمكنك القيادة، وراقبه في الفحص القادم." else "Seen once, not confirmed yet. You can drive; watch it at the next scan."
        severity == 1 -> if (arabic) "يمكنك القيادة، وافحصها لدى فني خلال أسبوع." else "You can drive; have it checked within a week."
        else -> if (arabic) "لا يؤثر على القيادة الآن. راقبه أو افحصه في الصيانة القادمة." else "No effect on driving for now. Watch it or have it looked at the next service."
    }

    companion object {
        private val CAUSES: Map<String, Pair<String, String>> = mapOf(
            "P0171" to ("تسريب هواء بعد حساس MAF، أو حساس MAF متسخ، أو ضعف ضغط الوقود." to "An air leak after the MAF, a dirty MAF sensor, or low fuel pressure."),
            "P0174" to ("تسريب هواء بعد حساس MAF، أو حساس MAF متسخ، أو ضعف ضغط الوقود." to "An air leak after the MAF, a dirty MAF sensor, or low fuel pressure."),
            "P0172" to ("فلتر هواء مسدود، أو محقن يسرّب، أو حساس أكسجين ضعيف، أو ضغط وقود عالٍ." to "A blocked air filter, a leaking injector, a weak oxygen sensor or high fuel pressure."),
            "P0175" to ("فلتر هواء مسدود، أو محقن يسرّب، أو حساس أكسجين ضعيف، أو ضغط وقود عالٍ." to "A blocked air filter, a leaking injector, a weak oxygen sensor or high fuel pressure."),
            "P0300" to ("بواجي أو ملفات إشعال ضعيفة، أو تسريب هواء، أو وقود رديء أو ضغطه ضعيف." to "Worn spark plugs or coils, an air leak, poor fuel or low fuel pressure."),
            "P0420" to ("رافد حفاز ضعف أداؤه، أو حساس أكسجين خلفي ضعيف، أو تسريب في العادم." to "A tired catalyst, a weak rear oxygen sensor or an exhaust leak."),
            "P0430" to ("رافد حفاز ضعف أداؤه، أو حساس أكسجين خلفي ضعيف، أو تسريب في العادم." to "A tired catalyst, a weak rear oxygen sensor or an exhaust leak."),
            "P0440" to ("غطاء خزان الوقود غير محكم غالبًا، أو خرطوم أو صمام في نظام الأبخرة." to "Usually a loose fuel cap, or a hose or valve of the vapour system."),
            "P0442" to ("غطاء خزان الوقود غير محكم غالبًا، أو خرطوم صغير متشقق." to "Usually a loose fuel cap, or a small cracked hose."),
            "P0455" to ("غطاء خزان الوقود مفتوح أو غير محكم غالبًا، أو خرطوم مفصول." to "Usually an open or loose fuel cap, or a disconnected hose."),
            "P0456" to ("غطاء خزان الوقود غير محكم غالبًا، أو تسريب صغير جدًا." to "Usually a loose fuel cap, or a very small leak."),
            "P0457" to ("غطاء خزان الوقود مفتوح أو غير محكم." to "The fuel cap is open or loose."),
            "P0128" to ("ثرموستات عالق مفتوحًا غالبًا، أو حساس حرارة المحرك." to "Usually a thermostat stuck open, or the coolant temperature sensor."),
            "P0101" to ("حساس MAF متسخ، أو تسريب هواء، أو فلتر هواء مسدود." to "A dirty MAF sensor, an air leak or a blocked air filter."),
            "P0133" to ("حساس الأكسجين الأمامي قديم أو متسخ." to "The front oxygen sensor is old or dirty."),
            "P0135" to ("سخّان حساس الأكسجين تالف، أو فيوز أو توصيلة." to "A failed oxygen-sensor heater, a fuse or a connector."),
            "P0141" to ("سخّان حساس الأكسجين الخلفي تالف، أو فيوز أو توصيلة." to "A failed rear oxygen-sensor heater, a fuse or a connector."),
            "P0401" to ("ممرات إعادة تدوير العادم (EGR) مسدودة بالكربون، أو صمام EGR." to "Carbon-blocked EGR passages, or the EGR valve."),
            "P0505" to ("بوابة الخانق متسخة، أو صمام التباطؤ، أو تسريب هواء." to "A dirty throttle body, the idle valve, or an air leak."),
            "P0506" to ("بوابة الخانق متسخة أو تسريب هواء." to "A dirty throttle body or an air leak."),
            "P0507" to ("تسريب هواء أو بوابة خانق متسخة." to "An air leak or a dirty throttle body."),
            "P0562" to ("بطارية ضعيفة، أو دينامو لا يشحن جيدًا، أو أطراف البطارية مرتخية." to "A weak battery, an alternator not charging well, or loose battery terminals."),
            "P0016" to ("زيت المحرك قليل أو قديم، أو جنزير التوقيت ممدود." to "Low or old engine oil, or a stretched timing chain."),
            "P0011" to ("زيت المحرك قليل أو قديم، أو صمام توقيت الكامات (VVT)." to "Low or old engine oil, or the cam timing (VVT) valve."),
            "P0335" to ("حساس عمود المرفق أو توصيلته؛ قد تنطفئ السيارة فجأة." to "The crankshaft sensor or its wiring; the engine may stall."),
            "P0340" to ("حساس عمود الكامات أو توصيلته." to "The camshaft sensor or its wiring."),
            "P0500" to ("حساس سرعة السيارة أو توصيلته." to "The vehicle speed sensor or its wiring."),
            "P0217" to ("نقص سائل التبريد، أو مروحة لا تعمل، أو مضخة الماء، أو الثرموستات." to "Low coolant, a fan not working, the water pump or the thermostat."),
            "P0700" to ("عطل مسجّل في كمبيوتر ناقل الحركة: يُقرأ بجهاز يصل إليه." to "A fault stored by the gearbox computer: read it with a tool that reaches it."),
        )

        private fun misfireCause(n: Char) = ("بوجيه أو ملف إشعال الأسطوانة $n غالبًا، أو المحقن." to "Usually the spark plug or coil of cylinder $n, or its injector.")

        fun of(code: String): CodeAdvice {
            val c = code.uppercase()
            val n = if (c.length == 5) c.drop(1).toIntOrNull() ?: -1 else -1
            val p = c.startsWith("P0") && n >= 0
            val severity = when {
                !p -> 1
                n in 300..312 -> 2
                n in 217..218 || n in 520..524 || n in 335..336 || n == 87 -> 2
                n in 440..457 || n in 135..141 || n in 155..161 || n == 128 || n in 505..507 || n == 125 -> 0
                else -> 1
            }
            val system = when {
                c.startsWith("U") -> CarSystem.ENGINE
                !c.startsWith("P") -> null
                !p -> CarSystem.ENGINE
                n in 115..119 || n in 125..128 || n in 217..218 || n in 480..483 -> CarSystem.COOLING
                n in 130..167 || n in 400..499 -> CarSystem.EMISSIONS
                n in 560..563 || n in 620..622 -> CarSystem.BATTERY
                n in 100..299 -> CarSystem.FUEL
                else -> CarSystem.ENGINE
            }
            val causes = CAUSES[c] ?: if (p && n in 301..312) misfireCause(c.last()) else null
            return CodeAdvice(c, severity, system, causes?.first, causes?.second)
        }
    }
}

/** The parts of the car the page sums up, each with a level (-1 unknown, 0 fine, 1 look at it, 2 act on it) and one line. */
data class SystemCheck(val id: Int, val level: Int, val ar: String, val en: String) {
    fun text(arabic: Boolean) = if (arabic) ar else en
}

object CarSystem {
    const val ENGINE = 0
    const val FUEL = 1
    const val BATTERY = 2
    const val COOLING = 3
    const val EMISSIONS = 4
    const val LAMP = 5
    val ALL = listOf(ENGINE, FUEL, BATTERY, COOLING, EMISSIONS, LAMP)
}

/** The one-line answer at the top: 0 fine, 1 needs watching, 2 have it checked soon, 3 stop and have it checked. */
data class ScanVerdict(val level: Int, val titleAr: String, val bodyAr: String, val titleEn: String, val bodyEn: String) {
    fun title(arabic: Boolean) = if (arabic) titleAr else titleEn
    fun body(arabic: Boolean) = if (arabic) bodyAr else bodyEn
}
