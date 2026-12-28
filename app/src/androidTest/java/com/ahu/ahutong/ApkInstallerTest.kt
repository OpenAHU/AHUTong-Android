package com.ahu.ahutong

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApkInstallerTest {
    private val uri = Uri.parse("content://example.fileprovider/updates/test.apk")
    private val preferred = ComponentName("example.installer", "example.installer.Open")

    @Test fun explicitlyLaunchesDefaultWithReadOnlyUri() {
        val launched = mutableListOf<Intent>()
        launchApkInstaller(uri, { preferred }, { launched.add(it) })
        val request = launched.single()
        assertEquals(preferred, request.component)
        assertEquals(Intent.ACTION_VIEW, request.action)
        assertEquals(uri, request.data)
        assertEquals("application/vnd.android.package-archive", request.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, request.flags)
    }

    @Test(expected = ActivityNotFoundException::class)
    fun hiddenDefaultReportsFailure() {
        launchApkInstaller(uri, { null }, { error("Unexpected launch") })
    }

    @Test(expected = SecurityException::class)
    fun inaccessibleDefaultReportsFailure() {
        launchApkInstaller(uri, { preferred }, { throw SecurityException() })
    }

    @Test fun manualSelectionDoesNotPinFailedComponent() {
        val launched = mutableListOf<Intent>()
        launchApkInstaller(uri, { error("Unexpected lookup") }, { launched.add(it) }, chooseManually = true)
        val chooser = launched.single()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        val target = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(uri, target.data)
        assertNull(target.component)
        assertNull(target.`package`)
    }
}
