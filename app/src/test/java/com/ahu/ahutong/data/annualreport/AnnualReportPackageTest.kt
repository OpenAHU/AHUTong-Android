package com.ahu.ahutong.data.annualreport

import java.io.File
import java.nio.file.Files
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnualReportPackageTest {

    private val goodManifest =
        """{"schemaVersion":1,"version":3,"year":2026,"entry":"index.html",""" +
            """"packageUrl":"https://annual.example.com/annual-2026-v3.zip","size":6073363,""" +
            """"sha256":"ca8614ef57a61a6cfcfbb793d866f924d4f3ad6f3f25ad7f524b4a65568e9888",""" +
            """"minAppBuild":null,"maxAppBuild":null,"publishedAt":"2026-12-16T05:43:39Z"}"""

    @Test
    fun `manifest parses a valid payload and rejects everything off-contract`() {
        val manifest = AnnualReportManifest.parse(goodManifest.toByteArray())
        assertNotNull(manifest)
        assertEquals(3, manifest.version)
        assertEquals(2026, manifest.year)
        assertEquals("index.html", manifest.entry)
        assertEquals(6073363, manifest.size)
        assertTrue(manifest.accepts(305005))

        assertNull(AnnualReportManifest.parse(goodManifest.replace("\"schemaVersion\":1", "\"schemaVersion\":2").toByteArray()))
        assertNull(AnnualReportManifest.parse(goodManifest.replace("https://annual.example.com/", "http://annual.example.com/").toByteArray()))
        assertNull(AnnualReportManifest.parse(goodManifest.replace("\"entry\":\"index.html\"", "\"entry\":\"../index.html\"").toByteArray()))
        assertNull(AnnualReportManifest.parse(goodManifest.replace("\"entry\":\"index.html\"", "\"entry\":\"/index.html\"").toByteArray()))
        assertNull(AnnualReportManifest.parse(goodManifest.replace("ca8614ef", "CA8614EF").toByteArray()))
        assertNull(AnnualReportManifest.parse(goodManifest.replace("\"size\":6073363", "\"size\":999999999").toByteArray()))
        assertNull(AnnualReportManifest.parse(goodManifest.replace("\"year\":2026", "\"year\":\"2026\"").toByteArray()))
        assertNull(AnnualReportManifest.parse("not json".toByteArray()))
        assertNull(AnnualReportManifest.parse("[]".toByteArray()))
    }

    @Test
    fun `loopback http is only allowed when asked for`() {
        val loopback = goodManifest.replace("https://annual.example.com/", "http://127.0.0.1:8765/")
        assertNull(AnnualReportManifest.parse(loopback.toByteArray()))
        assertNotNull(AnnualReportManifest.parse(loopback.toByteArray(), allowLoopbackHttp = true))
    }

    @Test
    fun `app build gate follows min and max`() {
        val gated = goodManifest.replace("\"minAppBuild\":null", "\"minAppBuild\":305006").replace("\"maxAppBuild\":null", "\"maxAppBuild\":305010")
        val manifest = AnnualReportManifest.parse(gated.toByteArray())!!
        assertFalse(manifest.accepts(305005))
        assertTrue(manifest.accepts(305006))
        assertTrue(manifest.accepts(305010))
        assertFalse(manifest.accepts(305011))
    }

    @Test
    fun `signature verifies only for the exact manifest bytes`() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val pem = "-----BEGIN PUBLIC KEY-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(pair.public.encoded) +
            "\n-----END PUBLIC KEY-----\n"
        val bytes = goodManifest.toByteArray()
        val signer = Signature.getInstance("SHA256withRSA").apply { initSign(pair.private); update(bytes) }
        val signature = signer.sign()

        assertTrue(AnnualReportManifestVerifier.verify(bytes, signature, pem))
        assertFalse(AnnualReportManifestVerifier.verify(bytes + " ".toByteArray(), signature, pem))
        assertFalse(AnnualReportManifestVerifier.verify(bytes, signature.copyOf().also { it[0] = (it[0] + 1).toByte() }, pem))
        val other = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val otherPem = "-----BEGIN PUBLIC KEY-----\n" + Base64.getMimeEncoder().encodeToString(other.public.encoded) + "\n-----END PUBLIC KEY-----"
        assertFalse(AnnualReportManifestVerifier.verify(bytes, signature, otherPem))
        assertFalse(AnnualReportManifestVerifier.verify(bytes, ByteArray(0), pem))
    }

    @Test
    fun `embedded public key is a 2048-bit RSA key`() {
        val body = ANNUAL_REPORT_PUBLIC_KEY_PEM.lineSequence().filterNot { it.startsWith("-----") }.joinToString("")
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getMimeDecoder().decode(body)))
            as java.security.interfaces.RSAPublicKey
        assertEquals("RSA", key.algorithm)
        assertEquals(2048, key.modulus.bitLength())
    }

    private fun zip(files: Map<String, String>): File {
        val file = Files.createTempFile("annual-pkg-", ".zip").toFile()
        ZipOutputStream(file.outputStream()).use { out ->
            files.forEach { (name, content) ->
                out.putNextEntry(ZipEntry(name))
                out.write(content.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `zip extracts and finds the entry, dot-slash prefixes included`() {
        val dir = Files.createTempDirectory("annual-extract-").toFile()
        val ok = AnnualReportZip.extract(zip(mapOf("./index.html" to "<html>", "fonts/a.woff2" to "x", "music.mp3" to "y")), dir, "index.html")
        assertNull(ok)
        assertEquals("<html>", File(dir, "index.html").readText())
        assertEquals("x", File(dir, "fonts/a.woff2").readText())
        assertEquals("y", File(dir, "music.mp3").readText())
    }

    @Test
    fun `zip rejects traversal, missing entry and escapes`() {
        val dir1 = Files.createTempDirectory("annual-extract-").toFile()
        assertNotNull(AnnualReportZip.extract(zip(mapOf("index.html" to "a", "../evil.txt" to "b")), dir1, "index.html"))
        assertFalse(File(dir1.parentFile, "evil.txt").exists())
        val dir2 = Files.createTempDirectory("annual-extract-").toFile()
        assertNotNull(AnnualReportZip.extract(zip(mapOf("other.html" to "a")), dir2, "index.html"))
        val dir3 = Files.createTempDirectory("annual-extract-").toFile()
        assertNotNull(AnnualReportZip.extract(zip(mapOf("/abs.txt" to "a", "index.html" to "b")), dir3, "index.html"))
    }

    // ---------- 加密包（aes-256-gcm + keyUrl） ----------

    private val encryptedManifest = goodManifest.replace(
        "\"publishedAt\":\"2026-12-16T05:43:39Z\"}",
        "\"publishedAt\":\"2026-12-16T05:43:39Z\"," +
            "\"cipher\":\"aes-256-gcm\",\"iv\":\"AAECAwQFBgcICQoL\",\"keyUrl\":\"https://annual.example.com/key?version=3\"}"
    )

    @Test
    fun `encrypted manifest requires a 12-byte iv and a key url`() {
        val parsed = AnnualReportManifest.parse(encryptedManifest.toByteArray())!!
        assertTrue(parsed.encrypted)
        assertEquals("AAECAwQFBgcICQoL", parsed.iv)
        assertEquals("https://annual.example.com/key?version=3", parsed.keyUrl)
        assertFalse(AnnualReportManifest.parse(goodManifest.toByteArray())!!.encrypted)

        // 缺 iv / iv 长度不对 / 缺 keyUrl / 未知算法 / 明文 keyUrl 都拒
        assertNull(AnnualReportManifest.parse(encryptedManifest.replace(",\"iv\":\"AAECAwQFBgcICQoL\"", "").toByteArray()))
        assertNull(AnnualReportManifest.parse(encryptedManifest.replace("AAECAwQFBgcICQoL", "AAECAwQFBgcI").toByteArray()))
        assertNull(AnnualReportManifest.parse(encryptedManifest.replace(",\"keyUrl\":\"https://annual.example.com/key?version=3\"", "").toByteArray()))
        assertNull(AnnualReportManifest.parse(encryptedManifest.replace("aes-256-gcm", "rot13").toByteArray()))
        assertNull(AnnualReportManifest.parse(encryptedManifest.replace("https://annual.example.com/key", "http://annual.example.com/key").toByteArray()))
        // 回环 http 的 keyUrl 在 debug 联调下放行
        val loopback = encryptedManifest
            .replace("https://annual.example.com/annual-2026-v3.zip", "http://127.0.0.1:8765/annual-2026-v3.zip")
            .replace("https://annual.example.com/key", "http://127.0.0.1:8765/key")
        assertNotNull(AnnualReportManifest.parse(loopback.toByteArray(), allowLoopbackHttp = true))
    }

    private fun encryptGcm(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(plain)
    }

    @Test
    fun `gcm decrypt round-trips and rejects wrong key or tampered bytes`() {
        val key = ByteArray(32) { it.toByte() }
        val iv = ByteArray(12) { (it + 1).toByte() }
        val plain = ByteArray(200_000) { (it % 251).toByte() }
        val sealed = encryptGcm(plain, key, iv)
        assertEquals(plain.size + 16, sealed.size)

        fun decrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray? {
            val out = java.io.ByteArrayOutputStream()
            val ok = AnnualReportCrypto.decryptGcm(data.inputStream(), out, key, iv)
            return if (ok) out.toByteArray() else null
        }

        assertTrue(decrypt(key, iv, sealed)!!.contentEquals(plain))
        // 小包（非整块）也走同一路径
        val tiny = encryptGcm("hi".toByteArray(), key, iv)
        assertEquals("hi", String(decrypt(key, iv, tiny)!!))

        assertNull(decrypt(ByteArray(32) { (it + 7).toByte() }, iv, sealed))
        assertNull(decrypt(key, iv, sealed.copyOf().also { it[100] = (it[100] + 1).toByte() }))
        assertNull(decrypt(key, iv, sealed.copyOf().also { it[sealed.lastIndex] = (it[sealed.lastIndex] + 1).toByte() }))
        assertNull(decrypt(key, iv, sealed.copyOf(sealed.size - 1)))
        assertNull(decrypt(ByteArray(16), iv, sealed))
        assertNull(decrypt(key, ByteArray(16), sealed))
    }

    @Test
    fun `key endpoint response parses only a 32-byte base64 key`() {
        val key = ByteArray(32) { (it * 3).toByte() }
        val body = ("{\"key\":\"" + Base64.getEncoder().encodeToString(key) + "\"}").toByteArray()
        assertTrue(AnnualReportCrypto.parseKey(body)!!.contentEquals(key))
        assertNull(AnnualReportCrypto.parseKey("{\"key\":\"AAAA\"}".toByteArray()))
        assertNull(AnnualReportCrypto.parseKey("not json".toByteArray()))
        assertNull(AnnualReportCrypto.parseKey("{}".toByteArray()))
    }
}
