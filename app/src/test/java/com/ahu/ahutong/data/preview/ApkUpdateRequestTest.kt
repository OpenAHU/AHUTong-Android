package com.ahu.ahutong.data.preview

import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.server.AhuTong
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Test
import kotlin.test.assertEquals

class ApkUpdateRequestTest {
    @Test fun `both channels include installed version and only beta sends subject`() = runBlocking {
        MockWebServer().use { server ->
            val api = AhuHttp.retrofit(server.url("/").toString()).create(AhuTong::class.java)
            for (subject in listOf(null, earlyAccessSubject("test-account"))) {
                server.enqueue(MockResponse().setBody("""{"versionCode":42,"force":true}"""))
                assertEquals(true, api.getApkUpdateInfo(subject).force)
                val url = checkNotNull(server.takeRequest().requestUrl)
                assertEquals("/api/check_apk_update", url.encodedPath)
                assertEquals(listOf(BuildConfig.VERSION_CODE.toString()), url.queryParameterValues("version"))
                assertEquals(listOfNotNull(subject), url.queryParameterValues("subject"))
            }
        }
    }
}
