package com.ahu.ahutong.ui.plugin

import kotlin.test.Test
import kotlin.test.assertTrue

/** 面板实际输出的条目（本地 Go 服务 + 真实私钥）必须用内置公钥验得过：两边载荷格式逐字节一致。 */
class ComponentAttestationFixtureTest {
    @Test fun liveDashboardEntryVerifiesWithTheEmbeddedKey() {
        val entry = ComponentMarketPolicyTestFixture.entry
        val component = parseCatalog("""{"schemaVersion":1,"revision":"r","components":[$entry]}""", 305020, false).single()
        assertTrue(component.attested, "embedded key must verify the dashboard's attestation")
        assertTrue(component.sourceTrusted)
    }
}

internal object ComponentMarketPolicyTestFixture {
    val entry = """{"kind": "component", "id": "jzh_campus_card", "name": "\u91d1\u5be8\u8def\u6821\u56ed\u5361", "channel": "stable", "versionCode": 2000, "versionName": "0.2.0", "minAppVersion": 305020, "description": "\u4e00\u5361\u901a\u4f59\u989d / \u8d26\u5355 / \u7535\u8d39\u67e5\u8be2", "filename": "packages\\jzh_campus_card-0.2.0.ahup", "size": 1236928, "sha256": "dacff07d812afe7e95ee6c94f11a71eba25d56d03ad64684f925b553c89705b9", "url": "https://openahu.muxyang.com/components/jzh_campus_card/stable/2000/dacff07d812afe7e95ee6c94f11a71eba25d56d03ad64684f925b553c89705b9/package.bin", "install": "manual", "source": "official", "icon": "https://openahu.muxyang.com/components/jzh_campus_card/icon.png", "attestation": "lD610sR7qkIUzXENZfX0XDT5KVoIKL6wtQmNxdp6eCQ8z3i6OV57VhJvOVlrh5V7xYuzRuDITQnclJ7TnOpzkCUXb/yb0KQcFc3NrIKq55TwnPqss3dzdWvaBkcNhc2scoMVVMAFGOzg3vHQdndF7KBiFNOYrP9x2eNX95IfNMzbowclj+C8+FkVZZqG11cUwq74getJHUVeim6ClLPvEOYa1B70mpVb1dYTZ0nfTd5s4LU6DzrcdwkB6rYp+tsrB3TCGtTMGlznieWOFlrYOgSJXyZRqgCqOvSSQNTQ+VPGyjrBx1t5z66jMAtwWFyAbYJQ42VbE2vW4JfR1+8WRA=="}"""
}
