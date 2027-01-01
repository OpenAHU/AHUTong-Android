package com.ahu.ahutong.ui.plugin

import kotlin.test.Test
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.core.plugin.PluginIcon
import com.ahu.ahutong.core.plugin.PluginMeta
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 插件市场：清单新字段的解析与来源分档。 */
class ComponentMarketPolicyTest {
    private val hash = "a".repeat(64)
    private fun entry(extra: String = "") = """{"schemaVersion":1,"revision":"r","components":[{
        "kind":"component","id":"quzhi","name":"趣智校园","channel":"stable",
        "versionCode":3,"versionName":"0.1.2","minAppVersion":305020,
        "filename":"quzhi.ahup","size":29,"sha256":"$hash",
        "url":"https://openahu.muxyang.com/components/quzhi/stable/3/$hash/package.bin"$extra
    }]}"""

    @Test fun missingFieldsMeanAutoInstallFromTheOfficialSource() {
        val component = parseCatalog(entry(), 305020, false).single()
        assertEquals(ComponentInstall.AUTO, component.install)
        assertEquals(ComponentSource.OFFICIAL, component.source)
        assertNull(component.description)
        assertNull(component.icon)
        assertFalse(component.community)
    }

    @Test fun marketEntriesCarryInstallModeSourceDescriptionIconAndFingerprint() {
        val fingerprint = "B".repeat(64)
        val component = parseCatalog(entry(""",
            "install":"manual","source":"community","description":"扫码开水",
            "icon":"https://openahu.muxyang.com/components/quzhi/icon.png",
            "signerFingerprint":"$fingerprint""""), 305020, false).single()
        assertEquals(ComponentInstall.MANUAL, component.install)
        assertEquals(ComponentSource.COMMUNITY, component.source)
        assertEquals("扫码开水", component.description)
        assertEquals("https://openahu.muxyang.com/components/quzhi/icon.png", component.icon.toString())
        assertEquals(fingerprint.lowercase(), component.fingerprint)
        assertTrue(component.community)
    }

    @Test fun manualEntriesMustDeclareAMinimumHostVersion() {
        assertFails { parseCatalog(entry(""","install":"manual","source":"official"""").replace("\"minAppVersion\":305020,", ""), 305020, false) }
        assertFails { parseCatalog(entry(""","install":"sometimes""""), 305020, false) }
        assertFails { parseCatalog(entry(""","source":"unknown""""), 305020, false) }
        assertFails { parseCatalog(entry(""","icon":"https://evil.example.com/x.png""""), 305020, false) }
        assertFails { parseCatalog(entry(""","icon":"https://openahu.muxyang.com/other/icon.png""""), 305020, false) }
        assertFails { parseCatalog(entry(""","signerFingerprint":"abc""""), 305020, false) }
    }

    private val manifest = AhupManifest(
        "quzhi", "趣智校园", "扫码开水", 0L, "0.1.2", "dev", "org.example.Plugin", "icon.png",
        setOf("NETWORK", "PLUGIN_STORAGE"), "sig", 4, 2, "2.0.0", "b".repeat(64), "cert"
    )

    @Test fun officialComponentsOnlyAcceptTheTrustedHostKey() {
        val official = parseCatalog(entry(), 305020, false).single()
        assertTrue(official.accepts(manifest, AhupInstaller.SignatureStatus.TRUSTED))
        assertFalse(official.accepts(manifest, AhupInstaller.SignatureStatus.KNOWN))
        assertFalse(official.accepts(manifest, AhupInstaller.SignatureStatus.UNKNOWN))
        assertFalse(official.accepts(manifest, AhupInstaller.SignatureStatus.INVALID))
        assertFalse(official.accepts(manifest.copy(version = "0.1.3"), AhupInstaller.SignatureStatus.TRUSTED))
    }

    @Test fun communityComponentsAcceptAnyValidAuthorSignatureButHonorTheListedFingerprint() {
        val free = parseCatalog(entry(""","source":"community""""), 305020, false).single()
        assertTrue(free.accepts(manifest, AhupInstaller.SignatureStatus.KNOWN))
        assertTrue(free.accepts(manifest, AhupInstaller.SignatureStatus.UNKNOWN))
        assertFalse(free.accepts(manifest, AhupInstaller.SignatureStatus.INVALID))
        assertFalse(free.accepts(manifest, AhupInstaller.SignatureStatus.UNSIGNED))

        val pinned = parseCatalog(entry(""","source":"community","signerFingerprint":"${"c".repeat(64)}""""), 305020, false).single()
        assertFalse(pinned.accepts(manifest, AhupInstaller.SignatureStatus.KNOWN))
        assertTrue(pinned.accepts(manifest.copy(signerFingerprint = "C".repeat(64)), AhupInstaller.SignatureStatus.KNOWN))
    }

    @Test fun onlineSignaturePolicyDependsOnTheInstalledSource() {
        val official = parseCatalog(entry(), 305020, false).single()
        assertTrue(installAllowed(official, manifest, AhupInstaller.SignatureStatus.TRUSTED, null))
        assertFalse(installAllowed(official, manifest, AhupInstaller.SignatureStatus.KNOWN, null))
        val community = parseCatalog(entry(""","source":"community""""), 305020, false).single()
        assertTrue(installAllowed(community, manifest, AhupInstaller.SignatureStatus.KNOWN, null))
        assertFalse(installAllowed(community, manifest, AhupInstaller.SignatureStatus.KNOWN, "d".repeat(64)))
        assertFalse(installAllowed(community, manifest, AhupInstaller.SignatureStatus.UNSIGNED, null))
        // 安装时已按当时规则放行并记了来源，复核只要求合法签名；没有来源记录的老安装仍要宿主密钥。
        assertTrue(onlineSignatureAcceptable("community", AhupInstaller.SignatureStatus.UNKNOWN))
        assertTrue(onlineSignatureAcceptable("official", AhupInstaller.SignatureStatus.UNKNOWN))
        assertFalse(onlineSignatureAcceptable("official", AhupInstaller.SignatureStatus.UNSIGNED))
        assertFalse(onlineSignatureAcceptable(null, AhupInstaller.SignatureStatus.UNKNOWN))
        assertTrue(onlineSignatureAcceptable(null, AhupInstaller.SignatureStatus.TRUSTED))
    }

    private fun signEntry(key: java.security.PrivateKey, c: Component): String {
        val sig = java.security.Signature.getInstance("SHA256withRSA")
        sig.initSign(key)
        sig.update(ComponentAttestation.payload(c.id, c.sha256, c.code, "stable", c.install.name.lowercase(), c.source.name.lowercase()))
        return java.util.Base64.getEncoder().encodeToString(sig.sign())
    }

    @Test fun attestedOfficialEntriesTrustTheDashboardInsteadOfTheHostKey() {
        val pair = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val verifier = ComponentAttestation.verifier
        ComponentAttestation.verifier = { c ->
            runCatching {
                java.security.Signature.getInstance("SHA256withRSA").run {
                    initVerify(pair.public)
                    update(ComponentAttestation.payload(c.id, c.sha256, c.code, "stable", c.install.name.lowercase(), c.source.name.lowercase()))
                    verify(java.util.Base64.getDecoder().decode(c.attestation ?: return@runCatching false))
                }
            }.getOrDefault(false)
        }
        try {
            val plain = parseCatalog(entry(), 305020, false).single()
            assertFalse(plain.attested, "no attestation → old rule")
            assertFalse(plain.accepts(manifest, AhupInstaller.SignatureStatus.KNOWN))
            assertFalse(installAllowed(plain, manifest, AhupInstaller.SignatureStatus.KNOWN, null))

            val attested = plain.copy(attestation = signEntry(pair.private, plain))
            assertTrue(attested.attested)
            assertTrue(attested.accepts(manifest, AhupInstaller.SignatureStatus.KNOWN))
            assertTrue(attested.accepts(manifest, AhupInstaller.SignatureStatus.UNKNOWN))
            assertFalse(attested.accepts(manifest, AhupInstaller.SignatureStatus.INVALID))
            assertFalse(attested.accepts(manifest, AhupInstaller.SignatureStatus.UNSIGNED))
            assertTrue(installAllowed(attested, manifest, AhupInstaller.SignatureStatus.KNOWN, null))
            assertFalse(installAllowed(attested, manifest, AhupInstaller.SignatureStatus.KNOWN, "d".repeat(64)))
            // 改了 source 但没重新签名 → 验签失败 → 退回老规则。
            val tampered = attested.copy(source = ComponentSource.COMMUNITY)
            assertFalse(tampered.attested)
        } finally {
            ComponentAttestation.verifier = verifier
        }
    }

    @Test fun communityComponentsAreNeverAutoInstalled() {
        val official = parseCatalog(entry(), 305020, false).single()
        val manual = parseCatalog(entry(""","install":"manual""""), 305020, false).single()
        val community = parseCatalog(entry(""","source":"community""""), 305020, false).single()
        assertTrue(official.autoInstalls(installed = false))
        assertFalse(manual.autoInstalls(installed = false))
        assertFalse(community.autoInstalls(installed = false))
        assertTrue(community.autoInstalls(installed = true))
        assertTrue(manual.autoInstalls(installed = true))
    }

    @Test fun outdatedInstallsAreDetectedAgainstTheCatalog() {
        val item = parseCatalog(entry(), 305020, false).single()
        val spec = manifest.copy(entryClass = "org.example.Plugin")
        val meta = PluginMeta(spec.id, spec.title, "", PluginIcon.Resource(0), 0L, spec.version, "")
        val same = PluginDescriptor(spec, meta, "installation", item.sha256, item.code)
        val older = PluginDescriptor(spec, meta, "installation", "old-digest", item.code - 1)
        val noCode = PluginDescriptor(spec, meta, "installation", item.sha256, null)
        val local = PluginDescriptor(spec, meta, "installation", null, item.code)
        assertFalse(item.updates(same))
        assertTrue(item.updates(older))
        assertTrue(item.updates(noCode))
        assertFalse(item.updates(local))
        assertFalse(item.updates(null))
    }

    @Test fun uninstalledPluginsAreRememberedPerAccount() {
        val entries = setOf(uninstalledKey("quzhi", "s1") + "yes", uninstalledKey("locker", null) + "no")
        assertTrue(isPluginUninstalled(entries, "quzhi", "s1"))
        assertFalse(isPluginUninstalled(entries, "quzhi", "s2"))
        assertFalse(isPluginUninstalled(entries, "locker", null))
        assertFalse(isPluginUninstalled(entries, "locker", "s1"))
    }

    @Test fun communityDescriptorsDoNotOfferRestrictedCapabilities() {
        val spec = manifest.copy(entryClass = "org.example.Plugin", capabilities = setOf("NETWORK", "CARD_READ"))
        val meta = PluginMeta(spec.id, spec.title, "", PluginIcon.Resource(0), 0L, spec.version, "")
        val descriptor = PluginDescriptor(spec, meta, "installation", hash, 3, community = true)
        val official = PluginDescriptor(spec, meta, "installation", hash, 3)
        assertEquals(setOf(PluginCapability.NETWORK), descriptor.requestableCapabilities())
        assertTrue(descriptor.untrusted)
        assertEquals(setOf(PluginCapability.NETWORK, PluginCapability.CARD_READ), official.requestableCapabilities())
        assertFalse(official.untrusted)
    }
}
