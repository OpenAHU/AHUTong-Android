package com.ahu.ahutong.data.annualreport

import com.google.gson.JsonParser
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 包体解密：AES-256-GCM（密文末尾 16 字节是 tag；密钥不对或被改过的密文在 doFinal 时抛 AEADBadTagException）。 */
object AnnualReportCrypto {
    const val KEY_BYTES = 32
    const val TAG_BYTES = 16

    /** 流式解密 input 到 output；成功返回 true。失败时 output 可能已写了半截，由调用方丢掉临时文件。 */
    fun decryptGcm(input: InputStream, output: OutputStream, key: ByteArray, iv: ByteArray): Boolean {
        if (key.size != KEY_BYTES || iv.size != AnnualReportManifest.IV_BYTES) return false
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, iv))
            // 始终留住最后 16 字节：前面的交给 update，末尾的 tag 交给 doFinal
            var carry = ByteArray(0)
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val combined = ByteArray(carry.size + read)
                System.arraycopy(carry, 0, combined, 0, carry.size)
                System.arraycopy(buffer, 0, combined, carry.size, read)
                if (combined.size > TAG_BYTES) {
                    val process = combined.size - TAG_BYTES
                    cipher.update(combined, 0, process)?.let { if (it.isNotEmpty()) output.write(it) }
                    carry = combined.copyOfRange(process, combined.size)
                } else {
                    carry = combined
                }
            }
            if (carry.size != TAG_BYTES) return false
            val tail = cipher.doFinal(carry)
            if (tail.isNotEmpty()) output.write(tail)
            output.flush()
            true
        } catch (_: AEADBadTagException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /** 密钥端点返回 `{"key":"<base64 32 字节>"}`；解析失败或长度不对返回 null。 */
    fun parseKey(body: ByteArray): ByteArray? = runCatching {
        val json = JsonParser.parseString(body.toString(Charsets.UTF_8)).asJsonObject
        Base64.getDecoder().decode(json.get("key").asString).takeIf { it.size == KEY_BYTES }
    }.getOrNull()
}
