package com.ahu.ahutong.data.network

/** Only closed vocabularies and numbers may cross into automatic diagnostics. */
class NetworkSummary internal constructor(
    val method: String,
    val service: String,
    val status: Int?,
    val elapsedMs: Long
) {
    companion object {
        @Volatile var listener: ((NetworkSummary) -> Unit)? = null

        internal fun create(method: String, host: String, status: Int?, elapsedMs: Long): NetworkSummary {
            val service = when {
                CampusHostPolicy.isCampusHost(host) -> "Campus"
                host == "openahu.org" || host == "openahu.muxyang.com" -> "OpenAHU"
                host == "localhost" || host == "127.0.0.1" -> "Local"
                else -> "External"
            }
            val verb = when (method) {
                "GET", "HEAD", "POST", "PUT", "DELETE", "PATCH", "OPTIONS" -> method
                else -> "OTHER"
            }
            return NetworkSummary(verb, service, status?.takeIf { it in 100..599 }, elapsedMs.coerceAtLeast(0))
        }
    }
}
