package com.ahu.ahutong.data.network

import okhttp3.HttpUrl

/**
 * Authoritative matcher for school/campus hosts whose HTTP traffic must be executed by the Rust SDK.
 * Mirrors `sdk/src/endpoints.rs::is_campus_host`.
 */
object CampusHostPolicy {
    fun isCampusHost(host: String): Boolean {
        val normalized = host.trim().trimEnd('.').lowercase()
        return normalized == "ahu.edu.cn" ||
            normalized.endsWith(".ahu.edu.cn") ||
            normalized == "entryhz.qiye.163.com"
    }

    fun isCampusUrl(url: HttpUrl): Boolean = isCampusHost(url.host)
}
