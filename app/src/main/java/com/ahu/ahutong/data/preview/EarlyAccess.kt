package com.ahu.ahutong.data.preview

import androidx.annotation.Keep
import java.security.MessageDigest

/** Only an account can join early access; a device or guest is never a subject. */
fun earlyAccessSubject(userId: String?): String? = userId?.takeIf { it.isNotBlank() }?.let {
    MessageDigest.getInstance("SHA-256")
        .digest("user:$it".toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
}

enum class EarlyAccessChoice {
    Unknown, Yes, No, PendingLeave;

    fun encode(version: Int): String? = when (this) {
        Unknown -> null
        Yes -> "yes:$version"
        No -> "no"
        PendingLeave -> "leaving"
    }

    companion object {
        fun fromStorage(value: String?, version: Int): EarlyAccessChoice = when {
            value == "yes:$version" -> Yes
            // The legacy unversioned consent did not cover automatic diagnostics.
            value == "yes" || value == "leaving" || value?.startsWith("yes:") == true -> PendingLeave
            value == "no" || value == "deferred" -> No
            else -> Unknown
        }
    }
}

data class EarlyAccessState(
    val subject: String? = null,
    val choice: EarlyAccessChoice = EarlyAccessChoice.Unknown,
    val joined: Boolean? = null,
    val isLoading: Boolean = false,
)

data class EarlyAccessIdentity(val userId: String?, val generation: Long) {
    val subject: String? = earlyAccessSubject(userId)
}

fun interface EarlyAccessIdentitySource {
    fun current(): EarlyAccessIdentity
}

interface EarlyAccessChoiceStore {
    fun read(userId: String): EarlyAccessChoice
    fun write(userId: String, choice: EarlyAccessChoice)
}

@Keep
data class EarlyAccessRequest(val subject: String)

@Keep
data class EarlyAccessMembership(
    val subject: String? = null,
    val joined: Boolean? = null
)

interface EarlyAccessApi {
    suspend fun membership(subject: String): EarlyAccessMembership
    suspend fun join(subject: String): EarlyAccessMembership
    suspend fun leave(subject: String): EarlyAccessMembership
}
