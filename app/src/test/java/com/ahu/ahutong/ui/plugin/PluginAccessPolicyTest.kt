package com.ahu.ahutong.ui.plugin

import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.core.plugin.PluginIcon
import com.ahu.ahutong.core.plugin.PluginMeta
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginAccessPolicyTest {
    private val manifest = AhupManifest(
        "sample", "Sample", "Summary", 0L, "1.0", "author", "declarative", "icon.png",
        setOf("SCHEDULE_READ"), "sig", 4, 2, "2", "fingerprint", "cert"
    )

    @Test fun grantsAreScopedToDeclaredCapabilitiesAndInstallation() {
        val entries = setOf("one:CAMERA", "one:NETWORK")
        val request = setOf(PluginCapability.NETWORK)
        assertEquals(request, allowedCapabilities(entries, "one:", request))
        assertTrue(allowedCapabilities(entries, "two:", request).isEmpty())
        assertTrue(allowedCapabilities(emptySet(), "one:", request).isEmpty())
    }

    @Test fun academicSnapshotsAreNativeOnlyAndNotAvailableToLegacyPackages() {
        for (cap in listOf("EXAM_READ", "GRADE_READ")) {
            val page = manifest.copy(capabilities = setOf(cap))
            val native = page.copy(entryClass = "example.AcademicPlugin")
            native.validate()
            assertFails { page.validate() }
            assertFails { native.copy(format = 3, apiLevel = 1).validate() }
        }
    }

    @Test fun legacyPackagesWithoutManualApprovalRequireTrustedNativeSignatures() {
        val native = manifest.copy(entryClass = "example.Sample")
        for (status in AhupInstaller.SignatureStatus.entries) {
            assertEquals(status == AhupInstaller.SignatureStatus.TRUSTED, installAllowed(native, status, null))
        }
        assertFalse(installAllowed(manifest, AhupInstaller.SignatureStatus.INVALID, null))
        assertFalse(installAllowed(manifest, AhupInstaller.SignatureStatus.UNSIGNED, null))
        assertTrue(installAllowed(manifest, AhupInstaller.SignatureStatus.UNKNOWN, null))
        assertFalse(installAllowed(manifest, AhupInstaller.SignatureStatus.TRUSTED, "other"))
    }

    @Test fun manualApprovalAllowsLocalPackagesWithoutWeakeningOnlineChecks() {
        val native = manifest.copy(entryClass = "example.Native")
        val unsigned = native.copy(signature = "", signerCert = "", signerFingerprint = "")
        val data = byteArrayOf(1)
        val status = AhupInstaller.verifySignature(unsigned, data, data)
        assertEquals(AhupInstaller.SignatureStatus.UNSIGNED, status)
        assertTrue(localInstallAllowed(unsigned, status, null))
        assertFalse(localInstallAllowed(unsigned, status, "previous"))
        assertFalse(localInstallAllowed(native, AhupInstaller.SignatureStatus.INVALID, null))
        assertTrue(localInstallAllowed(native, AhupInstaller.SignatureStatus.UNKNOWN, null))
        assertFalse(localInstallAllowed(native, AhupInstaller.SignatureStatus.KNOWN, "other"))
        assertEquals(AhupInstaller.SignatureStatus.INVALID,
            AhupInstaller.verifySignature(native.copy(signature = ""), data, data))
        assertTrue(AhupCandidate(unsigned, data, data, data, status, false, true).blocked)
        assertFalse(AhupCandidate(unsigned, data, data, data, status, false, false).blocked)
        assertFalse(localPackageDigest(data, data, data) == localPackageDigest(data, data + data, byteArrayOf()))
    }

    @Test fun localPackagesCannotObtainExamOrGradeGrants() {
        val caps = PluginCapability.entries.toSet()
        val spec = manifest.copy(entryClass = "example.Native", capabilities = caps.map { it.name }.toSet())
        val meta = PluginMeta(spec.id, spec.title, "", PluginIcon.Resource(0), 0L, spec.version, "")
        val local = PluginDescriptor(spec, meta, "install", null)
        val online = PluginDescriptor(spec, meta, "install", "digest")
        val allowed = caps.filterNot { it.name in restrictedLocalCapabilities }.toSet()
        assertEquals(caps - PluginCapability.EXAM_READ - PluginCapability.GRADE_READ - PluginCapability.CARD_READ -
            PluginCapability.CHAOXING_READ - PluginCapability.PROFILE_READ, allowed)
        assertEquals(allowed, local.requestableCapabilities())
        assertEquals(caps, online.requestableCapabilities())
        assertEquals(allowed, allowedCapabilities(caps.map { it.name }.toSet(), "", local.requestableCapabilities()))
    }

    @Test fun signedDemoFromPackagerMatchesHostWhenProvided() {
        val demo = System.getenv("AHUP_DEMO_FIXTURE")
        org.junit.Assume.assumeNotNull(demo)
        val entries = java.io.File(requireNotNull(demo)).inputStream().use(AhupInstaller::readZip)
        assertEquals(setOf("manifest.json", "page.json", "icon.png"), entries.keys)
        val spec = AhupManifest.parse(entries.getValue("manifest.json").decodeToString())
        spec.validate()
        val page = entries.getValue("page.json")
        val icon = entries.getValue("icon.png")
        assertTrue(parsePluginPage(page, spec).any { it.schedule })
        assertEquals(AhupInstaller.SignatureStatus.UNKNOWN, AhupInstaller.verifySignature(spec, page, icon))
        assertEquals(AhupInstaller.SignatureStatus.INVALID,
            AhupInstaller.verifySignature(spec.copy(capabilities = emptySet()), page, icon))
    }

    @Test fun rejectsUnrecognizedZipEntriesAndExcessivePayloads() {
        val bytes = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use {
            it.putNextEntry(java.util.zip.ZipEntry("unexpected.txt"))
            it.write(1)
            it.closeEntry()
        }
        assertFails { AhupInstaller.readZip(bytes.toByteArray().inputStream()) }
        assertFails { ByteArray(10).inputStream().readLimited(9) }
    }

    @Test fun declarationsAndPayloadAreBoundToV4() {
        manifest.validate()
        fun payload(m: AhupManifest) = signaturePayloadV4(m, byteArrayOf(1), byteArrayOf(2))
        assertFalse(payload(manifest).contentEquals(payload(manifest.copy(capabilities = emptySet()))))
        assertFalse(payload(manifest).contentEquals(payload(manifest.copy(domains = setOf("example.com")))))
        assertFails { manifest.copy(id = "../bad").validate() }
        assertFails { manifest.copy(iconFile = "plugin.apk").validate() }
        assertFails { manifest.copy(capabilities = setOf("BAD")).validate() }
        assertFails { manifest.copy(format = 3, apiLevel = 1).validate() }
        val page = """{"rows":[{"type":"schedule","title":"Courses"}]}""".encodeToByteArray()
        assertTrue(parsePluginPage(page, manifest).single().schedule)
        assertFails { parsePluginPage(page, manifest.copy(capabilities = emptySet())) }
    }

    private val hash = "0affa7df7c0c677ac8ff3f11db48798531ebb6e16da8dec28761635e84565373"
    private val fixture = """{"schemaVersion":1,"revision":"r","components":[{
        "kind":"component","id":"timetable","name":"课程表","channel":"stable",
        "versionCode":10001,"versionName":"1.0.1","minAppVersion":305000,"maxAppVersion":305999,
        "filename":"timetable.pkg","size":29,"sha256":"$hash",
        "url":"https://openahu.muxyang.com/components/timetable/stable/10001/$hash/package.bin"
    }]}"""

    @Test fun onlyOptedInCatalogRequestsIncludeTheSubject() {
        val stable = componentCatalogUrl(305013, "user-digest", false)
        assertEquals(setOf("versionCode"), stable.queryParameterNames)
        assertEquals("305013", stable.queryParameter("versionCode"))
        assertEquals("user-digest", componentCatalogUrl(305013, "user-digest", true).queryParameter("subject"))
        assertEquals(null, componentCatalogUrl(305013, null, true).queryParameter("subject"))
        assertTrue(parseCatalog(fixture.replace("stable", "preview"), 305013, true).single().preview)
    }

    @Test fun dashboardValidatesAudienceHostAndBounds() {
        assertEquals("timetable", parseCatalog(fixture, 305013, false).single().id)
        assertTrue(parseCatalog("""{"schemaVersion":1,"revision":"r","components":[]}""", 1, false).isEmpty())
        assertFails { parseCatalog(fixture, 306000, false) }
        assertFails { parseCatalog(fixture.replace("stable", "preview"), 305013, false) }
        assertFails { parseCatalog(fixture.replace("https:", "http:"), 305013, false) }
        assertFails { parseCatalog(fixture.replace("muxyang.com", "example.com"), 305013, false) }
        assertFails { parseCatalog(fixture.replace(":29,", ":25000001,"), 305013, false) }
        assertFails { parseCatalog(fixture.replace("components", "items"), 305013, false) }
    }

    @Test fun automaticUpdatesRequireTrustedIdentityAndNeverOverwriteLocalOrNewerPackages() {
        val item = parseCatalog(fixture, 305013, false).single()
        val matching = manifest.copy(id = item.id, version = item.version)
        for (status in AhupInstaller.SignatureStatus.entries) {
            assertEquals(status == AhupInstaller.SignatureStatus.TRUSTED, item.accepts(matching, status))
        }
        assertFalse(item.accepts(matching.copy(version = "wrong"), AhupInstaller.SignatureStatus.TRUSTED))
        assertFalse(item.accepts(matching.copy(id = "other"), AhupInstaller.SignatureStatus.TRUSTED))
        assertEquals(ComponentAction.DOWNLOAD, item.action(false, false, null, null))
        assertEquals(ComponentAction.SKIP, item.action(true, false, null, null))
        assertEquals(ComponentAction.SKIP, item.action(false, true, null, null))
        assertEquals(ComponentAction.SKIP, item.action(false, true, hash, item.code))
        assertEquals(ComponentAction.SKIP, item.action(false, true, "other", item.code + 1))
        assertEquals(ComponentAction.SKIP, item.action(false, true, "unknown-version", null))
        assertEquals(ComponentAction.REUSE, item.action(false, true, hash, null))
        assertEquals(ComponentAction.REUSE, item.action(false, true, hash, item.code - 1))
        assertEquals(ComponentAction.DOWNLOAD, item.action(false, true, "other", item.code - 1))
        assertEquals(ComponentAction.DOWNLOAD, item.action(false, true, "republished", item.code))
        assertFails { parseCatalog(fixture.replace("/stable/10001/", "/preview/10001/"), 305013, true) }
        assertFails { parseCatalog(fixture.replace("/10001/", "/10002/"), 305013, false) }
    }

    @Test fun disabledChoiceOutlivesUpdatesButDoesNotCrossAccounts() {
        val old = setOf("sample:signer:installation1:a:disabled", "sample:signer:installation1:a:NETWORK")
        val key = disabledKey("sample", "a")
        assertTrue(isPluginDisabled(old, "sample", "a"))
        assertFalse(isPluginDisabled(old, "sample", "b"))
        assertFalse(isPluginDisabled(old + (key + "no"), "sample", "a"))
        assertTrue(isPluginDisabled(setOf(key + "yes"), "sample", "a"))
        assertFalse(isPluginDisabled(setOf(key + "yes"), "sample", "b"))
        assertTrue(allowedCapabilities(old, "sample:signer:installation2:a:", setOf(PluginCapability.NETWORK)).isEmpty())
    }

    @Test fun downloadedBytesMustMatchLengthAndDigest() {
        val data = "OpenAHU component fixture v1\n".encodeToByteArray()
        val out = ByteArrayOutputStream()
        copyComponent(data.inputStream(), out, 29, hash)
        assertTrue(data.contentEquals(out.toByteArray()))
        assertFails { copyComponent(data.inputStream(), out, 28, hash) }
        assertFails { copyComponent(data.inputStream(), out, 30, hash) }
        assertFails { copyComponent(data.inputStream(), out, 29, "0".repeat(64)) }
    }
}
