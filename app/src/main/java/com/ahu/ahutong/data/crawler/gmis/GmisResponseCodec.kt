package com.ahu.ahutong.data.crawler.gmis

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.io.IOException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class GmisSessionExpiredException : IOException("研究生教务登录已失效，请重新登录")
class GmisProtocolException(message: String) : IOException(message)

/** Mirrors the public GMIS /Scripts/rajax.js codec; these constants are not user credentials. */
internal object GmisResponseCodec {
    val transcriptFilename = Regex("[A-Za-z0-9_-]{1,80}\\.pdf")
    private const val MISSING_ENGLISH_COURSE_NAMES = "fasle"
    private val key by lazy {
        val seed = "sopthsk!#032IJDS".reversed()
        (decrypt("ND7TLBY9Cx/SdS0R/7dqmg==", seed) +
            decrypt("==AVRFTTkU6hlHQpo3Q+3FXZ".reversed(), seed) +
            decrypt("2dLxnqs81pKORjc2MlklrQ==", seed)).toByteArray(Charsets.UTF_8)
    }

    fun decode(body: String): JsonElement = decodeJson(body).takeIf {
        it.isJsonArray || it.isJsonObject
    } ?: throw GmisProtocolException("研究生教务返回的数据格式不正确")

    fun decodeTranscriptFilename(body: String): String {
        val value = decodeJson(body, acceptPlainString = ::isTranscriptResult)
        val filename = value.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
        if (filename == MISSING_ENGLISH_COURSE_NAMES) {
            throw GmisProtocolException("部分课程缺少英文名称，请联系培养单位教学秘书维护后再打印")
        }
        return filename?.takeIf(transcriptFilename::matches)
            ?: throw GmisProtocolException("研究生教务返回的成绩单文件名无效")
    }

    private fun isTranscriptResult(value: String): Boolean =
        value == MISSING_ENGLISH_COURSE_NAMES || transcriptFilename.matches(value)

    private fun decodeJson(
        body: String,
        acceptPlainString: (String) -> Boolean = { false }
    ): JsonElement {
        val raw = body.trim().removePrefix("\uFEFF")
        if (raw.startsWith("<")) throw GmisSessionExpiredException()
        if (raw.isBlank()) throw GmisProtocolException("研究生教务返回了空响应")
        val json = if (raw.startsWith("{") || raw.startsWith("[")) raw else try {
            val encrypted = if (raw.startsWith('"')) JsonParser.parseString(raw).asString else raw
            if (raw.startsWith('"') && acceptPlainString(encrypted)) raw else decryptBytes(encrypted, key)
        } catch (e: Exception) {
            throw GmisProtocolException("研究生教务响应无法解码，请稍后重试")
        }
        if (json.trimStart().startsWith("<")) throw GmisSessionExpiredException()
        return try {
            JsonParser.parseString(json)
        } catch (e: Exception) {
            throw GmisProtocolException("研究生教务返回的数据格式不正确")
        }
    }

    private fun decrypt(data: String, key: String) = decryptBytes(data, key.toByteArray(Charsets.UTF_8))

    private fun decryptBytes(data: String, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return String(cipher.doFinal(Base64.getDecoder().decode(data.filterNot(Char::isWhitespace))), Charsets.UTF_8)
    }
}
