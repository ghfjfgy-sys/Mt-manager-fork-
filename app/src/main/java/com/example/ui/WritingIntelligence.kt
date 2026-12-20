package com.example.ui

/** Deterministic offline diagnostics. It does not verify factual accuracy or sources. */
internal object WritingIntelligence {
    data class Result(val score: Int, val report: String)

    fun analyze(title: String, body: String, kind: String): Result {
        val clean = body.trim()
        val words = Regex("[\\p{L}\\p{N}]+").findAll(clean).map { it.value }.toList()
        val paragraphs = clean.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() }
        val sentences = clean.split(Regex("[.!؟?]+|\\n")).map { it.trim() }.filter { it.length > 2 }
        val hasSource = Regex("https?://|doi\\s*:|المراجع|المصدر|المصادر|reference", RegexOption.IGNORE_CASE).containsMatchIn(clean)
        val hasCitation = Regex("\\[[0-9]{1,3}]|\\([A-Z][A-Za-z-]+,?\\s*20[0-9]{2}\\)").containsMatchIn(clean)
        val overclaims = listOf("يثبت بشكل قاطع", "بلا أي شك", "يعالج جميع", "دائماً", "مستحيل", "الأفضل في العالم", "100%").filter { clean.contains(it, true) }
        val transitions = listOf("لكن", "مع ذلك", "بالإضافة", "لذلك", "من جهة أخرى", "في المقابل", "على الرغم").count { clean.contains(it) }
        val longSentences = sentences.count { Regex("[\\p{L}\\p{N}]+").findAll(it).count() > 28 }
        val frequent = words.map { it.lowercase() }
            .filter { it.length >= 4 && it !in setOf("التي", "الذي", "هناك", "هذا", "هذه", "على", "منها", "يمكن", "حيث", "their", "that", "with", "from") }
            .groupingBy { it }.eachCount().filterValues { it >= 4 }.entries.sortedByDescending { it.value }.take(3)
        val target = when (kind) { "خبر علمي" -> 180; "مقال رأي" -> 350; else -> 250 }
        var score = 100
        val strengths = mutableListOf<String>()
        val findings = mutableListOf<String>()
        if (title.length in 12..90) strengths += "العنوان بطول مناسب."
        else { score -= 10; findings += if (title.isBlank()) "أضف عنواناً يحدد موضوع النص." else "اجعل العنوان أكثر تحديداً واختصاراً (12–90 حرفاً)." }
        if (words.size >= target) strengths += "حجم النص مناسب مبدئياً لهذا النوع."
        else { score -= 15; findings += "النص أقصر من الهدف الإرشادي (" + target + " كلمة؛ الحالي " + words.size + "). أضف سياقاً أو دليلاً، لا حشواً." }
        if (paragraphs.size >= 3) strengths += "النص مقسّم إلى فقرات."
        else { score -= 10; findings += "قسّم النص إلى ثلاث فقرات على الأقل، واجعل لكل فقرة فكرة رئيسية." }
        if (sentences.isNotEmpty() && longSentences * 3 <= sentences.size) strengths += "طول الجمل متوازن إجمالاً."
        else if (longSentences > 0) { score -= 8; findings += "هناك " + longSentences + " جملة طويلة جداً؛ جرّب تقسيمها." }
        if (hasSource || hasCitation) strengths += "توجد علامة مرجعية تحتاج إلى تدقيق يدوي."
        else { score -= 15; findings += "أضف إحالات إلى الدراسة الأصلية وتحقق من مطابقتها للادعاءات." }
        if (transitions > 0) strengths += "توجد أدوات ربط بين الأفكار."
        else { score -= 5; findings += "حسّن الانتقال المنطقي بين الفقرات عند الحاجة." }
        if (overclaims.isNotEmpty()) { score -= 12; findings += "راجع العبارات القطعية: " + overclaims.joinToString("، ") + ". هل تسمح الأدلة بهذا التعميم؟" }
        else strengths += "لم تُكتشف العبارات القطعية الشائعة في قائمة الفحص."
        if (frequent.isNotEmpty()) { score -= 5; findings += "قد يتكرر استخدام: " + frequent.joinToString("، ") { it.key + " (" + it.value + " مرات)" } + ". راجع التكرار دون التضحية بالدقة." }
        val kindAdvice = when (kind) {
            "خبر علمي" -> "للخبر: تأكد أن البداية تجيب عن ماذا حدث، ومن اكتشفه، وما أهميته."
            "مقال رأي" -> "للرأي: صرّح بأطروحتك، اعرض دليلاً مضاداً، ثم وضّح حدود موقفك."
            else -> "للمقال القصصي: افتح بمشهد أو سؤال موثوق، ثم اربط القصة بالدليل وسياقه."
        }
        if (findings.isEmpty()) findings += "لا توجد ملاحظات آلية بارزة؛ انتقل إلى مراجعة بشرية للمحتوى."
        val finalScore = score.coerceIn(0, 100)
        val report = buildString {
            append("تقييم بنيوي إرشادي: " + finalScore + "/100")
            append("\\nالكلمات: " + words.size + " • الفقرات: " + paragraphs.size + " • الجمل: " + sentences.size)
            append("\\n\\nنقاط جيدة\\n" + strengths.joinToString("\\n") { "✓ " + it }.ifBlank { "لا توجد نقاط كافية بعد." })
            append("\\n\\nأولويات التحسين\\n" + findings.joinToString("\\n") { "• " + it })
            append("\\n\\nتوجيه حسب النوع\\n" + kindAdvice)
            append("\\n\\nحدود الفحص: قواعد محلية لا تحكم على صحة النتائج أو أصالة النص أو جودة المصادر. لا يتم إرسال كتابتك إلى أي خادم.")
        }
        return Result(finalScore, report)
    }
}