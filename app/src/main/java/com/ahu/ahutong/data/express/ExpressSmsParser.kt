package com.ahu.ahutong.data.express

/**
 * 取件短信识别：先判定是不是取件通知，再按别名优先级取值，最后做格式校验。
 *
 * 纯函数、只依赖 [ExpressRules]，方便用样本短信做单测。
 */
object ExpressSmsParser {

    private val CODE_TOKEN = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?")
    private val CODE_SPLIT = Regex("[,，、/\\s]+")
    private val PHONE_LIKE = Regex("^1\\d{10}$")
    private val BRACKETS = Regex("[【】\\[\\]（）()「」《》\"'“”]+")
    private val WHITESPACE = Regex("\\s+")

    fun parse(rules: ExpressRules, sender: String, body: String, receivedAt: Long): List<ExpressPickup> {
        val text = normalize(body)
        if (text.isEmpty()) return emptyList()
        if (rules.statusBlacklist.any { text.contains(it) }) return emptyList()
        if (rules.expressSignals.none { text.contains(it) }) return emptyList()

        val codes = extractCodes(rules, text)
        if (codes.isEmpty()) return emptyList()

        val carrier = extractCarrier(rules, sender, text)
        // 分组只按取件站点：抽不到就留空（界面归「未识别取件点」），绝不用快递公司顶替
        val station = extractStation(rules, text)
        return codes.map { code ->
            ExpressPickup(
                id = "$receivedAt|$sender|$station|$code".replace(WHITESPACE, ""),
                code = code,
                station = station,
                carrier = carrier,
                sender = sender,
                receivedAt = receivedAt,
                body = body.trim(),
            )
        }
    }

    /** 别名按优先级逐个匹配（值可被「」『』引号包住），第一个产出合法取件码的别名胜出；支持一单多码。 */
    private fun extractCodes(rules: ExpressRules, text: String): List<String> {
        for (key in rules.codeKeys) {
            val regex = Regex(Regex.escape(key) + "\\s*(?:为|是|[:：])?\\s*[「『“\"']?\\s*([A-Za-z0-9][A-Za-z0-9\\-,，、/\\s]*)")
            val raw = regex.find(text)?.groupValues?.get(1)?.let { trimTail(it) } ?: continue
            val codes = raw.split(CODE_SPLIT).mapNotNull(::validCode)
            if (codes.isNotEmpty()) return codes
        }
        // 没有任何别名时按兜底句式找（「凭「7139-5092」到…取件」这类），规则来自数据文件
        for (pattern in rules.fallbackCodePatterns) {
            val raw = runCatching { Regex(pattern).find(text)?.groupValues?.get(1) }.getOrNull() ?: continue
            val code = raw.let { trimTail(it) }?.let(::validCode) ?: continue
            return listOf(code)
        }
        return emptyList()
    }

    private fun trimTail(raw: String): String = raw.trimEnd { !it.isLetterOrDigit() && it != '-' }

    /** 三段式 / 两段式 / 纯数字或字母数字混合；排除手机号与过短的乱码。 */
    private fun validCode(token: String): String? {
        val value = token.trim()
        if (value.isEmpty() || !CODE_TOKEN.matches(value)) return null
        if (value.none { it.isDigit() }) return null
        if (PHONE_LIKE.matches(value)) return null
        val digits = value.count { it.isDigit() }
        if (digits !in 4..10) return null
        if (value.length > 12) return null
        return value.uppercase()
    }

    /**
     * 取件站点：取件地址键 → 「已存至/已放入/已到达…」句式 → 配置里的站点句式 → 以驿站/柜体后缀结尾的短语。
     * 四步都抽不到才留空。
     */
    private fun extractStation(rules: ExpressRules, text: String): String {
        for (key in rules.addressKeys) {
            val value = stationAfter(Regex.escape(key) + "\\s*(?:为|是|[:：])?", text, rules)
            if (value.isNotBlank()) return value
        }
        val verbs = rules.stationVerbs.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        if (verbs.isNotEmpty()) {
            val value = stationAfter("(?:$verbs)", text, rules)
            if (value.isNotBlank()) return value
        }
        for (pattern in rules.stationPatterns) {
            val value = runCatching { Regex(pattern).find(text)?.groupValues?.get(1) }
                .getOrNull()?.let { cleanStation(rules, it) }
            if (!value.isNullOrBlank()) return value
        }
        val suffixes = rules.stationSuffixes.filter { it.isNotBlank() }
            .sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        // 没有动词时，找「在/到/至/于 + 以驿站、柜体后缀结尾」的短语
        val bySuffix = Regex("(?:在|到|至|于|位于|放在)([^\\s，。,；;！!【】（）()]{1,30}?(?:$suffixes))")
            .find(text)?.groupValues?.get(1)?.let { cleanStation(rules, it) }
        return bySuffix.orEmpty()
    }

    /** 取 [lead] 之后的短语（到标点为止），清掉「请及时取件」之类的尾巴。 */
    private fun stationAfter(lead: String, text: String, rules: ExpressRules): String {
        val raw = Regex("$lead[:：]?\\s*【?([^，。,；;！!\\n]{2,40})").find(text)?.groupValues?.get(1)
        return raw?.let { cleanStation(rules, it) }.orEmpty()
    }

    private fun cleanStation(rules: ExpressRules, raw: String): String {
        var value = BRACKETS.replace(raw, " ").replace(WHITESPACE, " ").trim()
        var changed = true
        while (changed && value.isNotEmpty()) {
            changed = false
            for (word in rules.stopWords) {
                if (value.endsWith(word) && value.length > word.length) {
                    value = value.removeSuffix(word).trim(); changed = true
                }
                if (value.startsWith(word) && value.length > word.length) {
                    value = value.removePrefix(word).trim(); changed = true
                }
            }
            val trimmed = value.trimEnd { !it.isLetterOrDigit() && it !in "号楼栋室层单元柜号" }
            if (trimmed != value) { value = trimmed; changed = true }
        }
        return value.take(40)
    }

    /**
     * 快递公司：签名是快递公司时以签名为准；签名是驿站/柜体品牌（菜鸟、丰巢等）时，
     * 取正文里出现的快递公司；都没有就留签名，再没有就留空。
     */
    private fun extractCarrier(rules: ExpressRules, sender: String, text: String): String {
        val signature = Regex("【([^】]{1,24})】").find(text)?.groupValues?.get(1).orEmpty()
        val signatureCarrier = rules.carriers.firstOrNull { signature.contains(it) }
        if (signatureCarrier != null && signatureCarrier !in STATION_BRANDS) return signatureCarrier
        rules.carriers.filter { text.contains(it) }.maxByOrNull { it.length }?.let { return it }
        return signatureCarrier ?: signature
    }

    private val STATION_BRANDS = setOf("菜鸟驿站", "菜鸟", "妈妈驿站", "驿站")

    private fun normalize(body: String): String = body.replace('\u3000', ' ').trim()
}
