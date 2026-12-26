package com.ahu.ahutong.ui.state

/**
 * 门户的登录失败原话 → 界面文案。
 * 门户把账号或密码错误回成英文（`authenticate fail` / `Authentication Fail!`），统一换成中文；
 * 其余答复（欠费、停机等）原样透传。
 */
internal fun portalAuthMessage(raw: String): String =
    if (raw.contains("authenticat", ignoreCase = true) && raw.contains("fail", ignoreCase = true)) {
        "账号或密码错误"
    } else {
        raw
    }
