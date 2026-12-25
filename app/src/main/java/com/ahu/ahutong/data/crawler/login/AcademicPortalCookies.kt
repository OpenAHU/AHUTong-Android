package com.ahu.ahutong.data.crawler.login

import com.ahu.ahutong.data.api.AHUCookieJar
import com.ahu.ahutong.data.crawler.manager.CookieManager
import com.ahu.ahutong.sdk.RustCampusBridge
import com.ahu.ahutong.sdk.RustSDK

/**
 * The three hosts a silent academic renewal has to reset.
 *
 * [AHUCookieJar.clearCookiesForUrl] only reaches cookies whose path is a prefix of the request
 * path, while the undergraduate session lives under `/student` and the CAS ticket under `/cas`:
 * a host-root URL never reaches them, so every cookie of the host is cleared by its own path.
 */
internal object AcademicPortalCookies {
    const val UNDERGRADUATE_HOST = "jw.ahu.edu.cn"
    const val GMIS_HOST = "gmis.ahu.edu.cn"
    const val CAS_HOST = "one.ahu.edu.cn"

    fun clear(host: String, jar: AHUCookieJar = CookieManager.cookieJar) {
        jar.allCookies.filter { it.domain.equals(host, ignoreCase = true) }
            .map { it.path }
            .distinct()
            .forEach { path -> jar.clearCookiesForUrl("https://$host$path") }
        if (RustCampusBridge.isInstalled() && jar === CookieManager.cookieJar && RustSDK.isNativeLoaded()) {
            RustSDK.clearCookiesForHostSafe(host)
        }
    }
}
