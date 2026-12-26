package com.ahu.ahutong.data.campusnet

import java.util.Base64
import kotlin.random.Random

/** 门户返回的 `result` / `msg` / `ret_code` 三元组。 */
data class CampusNetAuthResult(
    val success: Boolean,
    val message: String,
    val retCode: Int
)

/** 页面三态：未认证（默认）、已认证、未接入（门户不可达）。 */
enum class CampusNetLink {
    Unauthenticated,
    Authenticated,
    Unreachable
}

/** 探测结论：三态 + 门户原话（在线时的提示或失败原因）。 */
data class CampusNetProbe(
    val link: CampusNetLink,
    val message: String
)

/** `chkstatus` 里与本次认证相关的字段：门户眼里的本机地址。 */
data class CampusNetClientInfo(
    val ipv4: String,
    val ipv6: String,
    val mac: String,
    val nasIp: String
)

/**
 * 校园网（Dr.COM ePortal）协议原语。
 *
 * 抓包事实：
 * - 登录是 `GET http://172.16.253.3:803/eportal/portal/login?...`，`operate=portal_login`；
 * - `encrypt=1` 时明文参数「逐字节异或 0x77 → 两位小写十六进制」，空值保持为空；
 * - `is_base64encode=1` 时 `user_account` / `user_password` 先 base64 再混淆；
 * - 响应是 JSONP：`drNNNN({...})`，`result=1` 为成功；
 * - `GET /drcom/chkstatus`（80 端口）只用来取 `v46ip`（填 `wlan_user_ip`）并顺带证明门户可达；
 *   它的 `result` 在本部署实测恒为 `0`（设备已在线时同样报 0），不能当在线判据；
 * - 在线判据以登录接口的答复为准：门户先判「终端IP已在线」再验账号，已在线时回
 *   「终端IP已在线！」，因此用随机假账号 + 合规长度的假密码探测即可，不改动真实会话、不碰真实账号；
 * - 注销：门户成功页 `wc()` → `logout.init()`，本部署 `ac_logout=1` 时发
 *   `:803/eportal/portal/logout`；页面自己的请求只带 `login_method` / `user_account`（占位
 *   `drcom`）/ `user_password`（占位 `123`）/ `ac_logout` / `register_mode` / `wlan_user_ip` /
 *   `wlan_vlan_id` / `wlan_user_mac` / `jsVersion=4.5.2` / `program_index` / `page_index` +
 *   `encrypt=1`，不校验真实凭据；旧接口 `:801/eportal/?c=ACSetting&a=Logout` 与 `/drcom/logout`
 *   实测分别回 `Logout failed.` / `Logout Error(-1)`，不可用；
 * - 门户是否认这笔注销取决于它自己的在线表：`chkstatus` 报 0 / `online_list` 为空时，
 *   注销接口回「注销失败，可能不在线或者页面已过期，请刷新页面重试！」。
 *
 * 只做纯计算：不发请求、不依赖 Android 框架，JVM 单测可直接覆盖。
 *
 * 待补（尚未确认，改这里即可）：
 * - `callback` / `page_index` / `program_index` 的取值语义（抓包形态为「6 位随机串 + 秒级时间戳」）；
 * - `ret_code` 失败码表。
 */
object CampusNetProtocol {

    // 校园网认证门户为内网 captive portal，仅 80/803 明文 HTTP，认证前无法访问 HTTPS
    const val PORTAL_ORIGIN = "http://172.16.253.3:803" // NOSONAR
    const val LOGIN_PATH = "/eportal/portal/login"
    const val LOGOUT_PATH = "/eportal/portal/logout"

    /**
     * 门户探测本机地址的接口：返回 `v46ip`（门户眼里的本机 IPv4）。
     * 走 80 端口：`:803` 的同一路径返回 403，只有 `/eportal/` 下的路径挂在 803。
     */
    const val STATUS_PATH = "/drcom/chkstatus"

    const val STATUS_ORIGIN = "http://172.16.253.3" // NOSONAR

    /** 门户前端脚本版本与页面版本，对应抓包的 `jsVersion` / `v`。 */
    const val JS_VERSION = "4.5.2"
    const val PAGE_VERSION = "6694"

    /** 混淆键，由抓包反推为单字节 `'w'`。 */
    const val XOR_KEY = 0x77

    /** 抓包里 `wlan_user_mac` 恒为全零：门户按 IP 认人。 */
    const val DEFAULT_MAC = "000000000000"

    private const val LOGIN_METHOD = "1"
    private const val IS_BASE64_ENCODE = "1"
    private const val TERMINAL_TYPE = "1"
    private const val ENABLE_R3 = "0"
    private const val MAC_TYPE = "0"
    private const val BUSINESS_TYPE = "1"
    private const val WLAN_VLAN_ID = "0"
    private const val OPERATE_LOGIN = "portal_login"
    private const val LANG = "zh-cn"
    private const val AC_LOGOUT = "1"
    private const val REGISTER_MODE = "1"
    private const val LOGOUT_ACCOUNT = "drcom"
    private const val LOGOUT_PASSWORD = "123"

    /** 注销页那次抓包的页面版本号（与登录抓包的 `v` 同义，门户随发布变化）。 */
    private const val LOGOUT_PAGE_VERSION = "9839"

    private const val TOKEN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    /** 逐字节异或后转小写十六进制。 */
    fun obfuscate(plain: String, key: Int = XOR_KEY): String =
        plain.toByteArray(Charsets.UTF_8).joinToString("") { byte ->
            ((byte.toInt() and 0xFF) xor key).toString(16).padStart(2, '0')
        }

    /** [obfuscate] 的逆运算。 */
    fun deobfuscate(hex: String, key: Int = XOR_KEY): String {
        require(hex.length % 2 == 0) { "混淆串长度必须为偶数" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val high = hex[i * 2].digitToInt(16)
            val low = hex[i * 2 + 1].digitToInt(16)
            out[i] = (((high shl 4) or low) xor key).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    /** `is_base64encode=1`：账号与密码先 base64，再混淆。 */
    fun obfuscateCredential(plain: String): String =
        obfuscate(Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8)))

    /** [obfuscateCredential] 的逆运算，排错回读用。 */
    fun deobfuscateCredential(hex: String): String =
        String(Base64.getDecoder().decode(deobfuscate(hex)), Charsets.UTF_8)

    /** 去掉 JSONP 外壳：`dr1003({...})` → `{...}`；无外壳时原样返回。 */
    fun unwrapJsonp(body: String): String {
        val text = body.trim()
        val open = text.indexOf('(')
        val close = text.lastIndexOf(')')
        return if (open in 1 until close) text.substring(open + 1, close) else text
    }

    /** `result == 1` 判为成功，其余携带上游原文。 */
    fun authResult(result: Int, msg: String, retCode: Int): CampusNetAuthResult =
        CampusNetAuthResult(success = result == 1, message = msg, retCode = retCode)

    /** 门户对「本机是否已在线」的原话：已在线时回「终端IP已在线！」。 */
    fun isOnlineMessage(message: String): Boolean = message.contains("已在线")

    /** 用登录接口的答复判定三态：回「已在线」算已认证；其余（未在线时门户会回假账号的错）算未认证，不带该文案。 */
    fun probeFromAuth(auth: CampusNetAuthResult): CampusNetProbe = when {
        isOnlineMessage(auth.message) -> CampusNetProbe(CampusNetLink.Authenticated, auth.message)
        auth.success -> CampusNetProbe(CampusNetLink.Authenticated, "认证成功")
        else -> CampusNetProbe(CampusNetLink.Unauthenticated, "")
    }

    /**
     * 探测用假账号：随机 10 位字母数字，不做「学号@后缀」这类格式假设。
     * 门户先判本机在线、再校验账号，所以在线时仍会先回「终端IP已在线！」。
     */
    fun probeAccount(random: Random = Random.Default): String =
        buildString { repeat(10) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) } }

    /** 探测用假密码：长度过门户校验即可，永远不会拿去真正认证。 */
    fun probePassword(random: Random = Random.Default): String =
        buildString { repeat(20) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) } }

    /**
     * 抓包里 `page_index` / `program_index` 的形态：6 位随机串 + 秒级时间戳。
     * 前缀是否参与校验尚未确认，此处按抓包形态生成。
     */
    fun pageToken(epochSeconds: Long, random: Random = Random.Default): String =
        buildString {
            repeat(6) { append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)]) }
            append(epochSeconds)
        }

    /**
     * `chkstatus` 地址：字段都是明文（不混淆），`jsVersion=4.X`、`v=3691` 与该接口一起抓包得到。
     * `program_index` / `page_index` 与登录共用同一次会话的值。
     */
    fun statusUrl(pageIndex: String, programIndex: String, callback: String = "dr1002"): String =
        STATUS_ORIGIN + STATUS_PATH +
            "?callback=$callback&program_index=$programIndex&page_index=$pageIndex" +
            "&jsVersion=4.X&v=3691&lang=zh"

    /**
     * 登录地址。参数顺序与抓包一致；[account] / [password] 传明文，内部负责 base64 与混淆。
     * `wlan_user_ip` 必须是本机地址（由调用方探测），`callback` 由调用方给。
     */
    fun loginUrl(
        account: String,
        password: String,
        userIp: String,
        userAgent: String,
        callback: String,
        pageIndex: String,
        programIndex: String,
        mac: String = DEFAULT_MAC
    ): String = PORTAL_ORIGIN + LOGIN_PATH + "?" + portalQuery(
        OPERATE_LOGIN, account, password, userIp, userAgent, callback, pageIndex, programIndex, mac
    )

    /**
     * 注销地址：逐参数对齐门户成功页自己发出的请求（见类注释）。门户注销不校验凭据，
     * 页面固定带占位账号 / 密码，因此这里不接收真实账号密码，也不在查询串里出现它们。
     */
    fun logoutUrl(
        userIp: String,
        callback: String,
        pageIndex: String,
        programIndex: String,
        mac: String = DEFAULT_MAC
    ): String {
        val query = listOf(
            "callback" to callback,
            "login_method" to obfuscate(LOGIN_METHOD),
            "user_account" to obfuscate(LOGOUT_ACCOUNT),
            "user_password" to obfuscate(LOGOUT_PASSWORD),
            "ac_logout" to obfuscate(AC_LOGOUT),
            "register_mode" to obfuscate(REGISTER_MODE),
            "wlan_user_ip" to obfuscate(userIp),
            "wlan_user_ipv6" to "",
            "wlan_vlan_id" to obfuscate(WLAN_VLAN_ID),
            "wlan_user_mac" to obfuscate(mac),
            "wlan_ac_ip" to "",
            "wlan_ac_name" to "",
            "jsVersion" to obfuscate(JS_VERSION),
            "program_index" to obfuscate(programIndex),
            "page_index" to obfuscate(pageIndex),
            "encrypt" to "1",
            "v" to LOGOUT_PAGE_VERSION,
            "lang" to "zh"
        )
        return PORTAL_ORIGIN + LOGOUT_PATH + "?" + query.joinToString("&") { (name, value) -> "$name=$value" }
    }

    private fun portalQuery(
        operate: String,
        account: String,
        password: String,
        userIp: String,
        userAgent: String,
        callback: String,
        pageIndex: String,
        programIndex: String,
        mac: String
    ): String {
        val query = listOf(
            "callback" to callback,
            "login_method" to obfuscate(LOGIN_METHOD),
            "is_base64encode" to obfuscate(IS_BASE64_ENCODE),
            "user_account" to obfuscateCredential(account),
            "user_password" to obfuscateCredential(password),
            "wlan_user_ip" to obfuscate(userIp),
            "wlan_user_ipv6" to "",
            "wlan_user_mac" to obfuscate(mac),
            "wlan_vlan_id" to obfuscate(WLAN_VLAN_ID),
            "wlan_ac_ip" to "",
            "wlan_ac_name" to "",
            "authex_enable" to "",
            "jsVersion" to obfuscate(JS_VERSION),
            "uuid" to "",
            "terminal_type" to obfuscate(TERMINAL_TYPE),
            "lang" to obfuscate(LANG),
            "user_agent" to obfuscate(userAgent),
            "enable_r3" to obfuscate(ENABLE_R3),
            "mac_type" to obfuscate(MAC_TYPE),
            "rcn" to "",
            "operate" to obfuscate(operate),
            "business_type" to obfuscate(BUSINESS_TYPE),
            "program_index" to obfuscate(programIndex),
            "page_index" to obfuscate(pageIndex),
            "encrypt" to "1",
            "v" to PAGE_VERSION,
            "lang" to "zh"
        )
        return query.joinToString("&") { (name, value) -> "$name=$value" }
    }
}
