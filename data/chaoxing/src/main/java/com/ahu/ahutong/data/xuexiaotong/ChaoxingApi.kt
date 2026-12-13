package com.ahu.ahutong.data.xuexiaotong

import android.content.Context
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.ahu.ahutong.data.network.AhuHttp

class ChaoxingApi(private val context: Context) {

    private val UA = "Mozilla/5.0 (Linux; Android 10; HD1910) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.120 Mobile Safari/537.36"

    private val cookieJar = PersistentCookieJar(context)

    private val client: OkHttpClient = AhuHttp.plain(
        connectTimeoutSeconds = 15,
        readTimeoutSeconds = 15
    )
        .cookieJar(cookieJar)
        .build()

    fun hasSession(): Boolean = Store.hasCookie()

    fun clearSession() {
        client.dispatcher.cancelAll()
        Store.clearCookie()
        cookieJar.clear()
    }

    suspend fun loginByPassword(phone: String, pwd: String): String = withContext(Dispatchers.IO) {
        val uname = Aes.encrypt(phone.trim())
        val password = Aes.encrypt(pwd)

        val form = FormBody.Builder()
            .add("fid", "-1")
            .add("uname", uname)
            .add("password", password)
            .add("refer", "http%3A%2F%2Fi.mooc.chaoxing.com")
            .add("t", "true")
            .add("forbidotherlogin", "0")
            .add("validate", "")
            .add("doubleFactorLogin", "0")
            .add("independentId", "0")
            .add("independentNameId", "0")
            .build()

        val req = Request.Builder()
            .url("https://passport2.chaoxing.com/fanyalogin")
            .post(form)
            .header("User-Agent", UA)
            .header("Referer", "https://passport2.chaoxing.com/login")
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .build()

        client.newCall(req).execute().use { res ->
            val body = res.body?.string() ?: throw IOException("登录接口返回空")
            val data = try { JSONObject(body) } catch (e: Exception) { throw IOException("登录接口返回异常") }
            if (!data.optBoolean("status", false)) {
                val msg = data.optString("msg2", data.optString("msg", "用户名或密码错误"))
                throw IOException(msg)
            }
            val jumpUrl = data.optString("url", "")
            try { if (jumpUrl.isNotEmpty()) getText(jumpUrl) } catch (e: Exception) { }
            val domains = listOf(
     "https://mooc2-ans.chaoxing.com/visit/interaction",
     "https://mooc1.chaoxing.com/visit/interaction",
     "https://mobilelearn.chaoxing.com/page/active/stuActiveList?courseid=1&clazzid=1&cpi=1&ut=s&t=${System.currentTimeMillis()}&stuenc=1&fid=1",
     "https://i.mooc.chaoxing.com/space/index",
     "https://passport2-api.chaoxing.com/",
     "https://stat2-ans.chaoxing.com/"
    )
    for (d in domains) { try { getText(d) } catch (e: Exception) { } }

            val cookie = cookieJar.cookieString()
            Store.saveCookie(cookie)
            cookie
        }
    }

    suspend fun silentRelogin(): Boolean = withContext(Dispatchers.IO) {
        val cred = Store.getCredential() ?: return@withContext false
        val backup = cookieJar.snapshot()
        clearSession()
        try {
            loginByPassword(cred.first, cred.second)
            true
        } catch (e: CancellationException) {
            cookieJar.restoreSnapshot(backup)
            Store.saveCookie(cookieJar.cookieString())
            throw e
        } catch (e: Exception) {
            cookieJar.restoreSnapshot(backup)
            Store.saveCookie(cookieJar.cookieString())
            false
        }
    }

    suspend fun checkLogin(): Boolean = withContext(Dispatchers.IO) {
        try {
            val html = postText(
                "https://mooc2-ans.chaoxing.com/mooc2-ans/visit/courselistdata",
                "courseType=1&courseFolderId=0&query=&superstarClass=0&courseFolderSize=0",
                referer = "https://mooc2-ans.chaoxing.com/visit/interaction"
            )
            html.contains("course-list") || html.contains("learnCourse") || html.contains("course clearfix")
        } catch (e: Exception) { false }
    }

    private fun baseHeaders(referer: String?): Map<String, String> {
        val h = mutableMapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "zh-CN,zh;q=0.9",
            "User-Agent" to UA
        )
        if (referer != null) h["Referer"] = referer
        return h
    }

    private suspend fun get(url: String, referer: String? = null): Response = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).get().apply {
            baseHeaders(referer).forEach { (k, v) -> header(k, v) }
        }.build()
        client.newCall(req).execute()
    }

    private suspend fun getText(url: String, referer: String? = null): String = withContext(Dispatchers.IO) {
        val res = get(url, referer)
        res.use { r ->
            if (r.code in 200..299) r.body?.string() ?: "" else throw IOException("HTTP ${r.code} $url")
        }
    }

    private suspend fun postText(url: String, body: String, referer: String? = null): String =
        post(url, body.toRequestBody("application/x-www-form-urlencoded".toMediaType()), referer)

    private suspend fun postForm(url: String, form: FormBody, referer: String? = null): String =
        post(url, form, referer)

    private suspend fun post(url: String, body: RequestBody, referer: String?): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url)
                .post(body)
                .apply {
                    baseHeaders(referer).forEach { (k, v) -> header(k, v) }
                }.build()
            client.newCall(req).execute().use { r ->
                if (r.code in 200..299) r.body?.string() ?: "" else throw IOException("HTTP ${r.code} $url")
            }
        }

    suspend fun fetchCourses(): List<Course> = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("courseType", "1")
            .add("courseFolderId", "0")
            .add("query", "")
            .add("superstarClass", "0")
            .add("courseFolderSize", "0")
            .build()
        val html = postForm(
            "https://mooc2-ans.chaoxing.com/mooc2-ans/visit/courselistdata",
            form,
            "https://mooc2-ans.chaoxing.com/visit/interaction"
        )

        val courses = mutableListOf<Course>()
        val blocks = html.split("<div class=\"course clearfix")
        for (i in 1 until blocks.size) {
            val block = blocks[i]
            val info = Regex("""info="(\d+)_(\d+)"""").find(block) ?: continue
            val clazzId = info.groupValues[1]
            val cpi = info.groupValues[2]

            var name = Regex("""class="course-name[^"]*"[^>]*title="([^"]*)"""").find(block)
                ?.groupValues?.get(1)
                ?: Regex("""title="([^"]*)"[^>]*class="course-name""").find(block)?.groupValues?.get(1)
            if (name.isNullOrEmpty()) continue
            name = name.trim()

            val href = Regex("""href="(https?://mooc1\.chaoxing\.com/visit/stucoursemiddle[^"]*)"""").find(block)
                ?.groupValues?.get(1) ?: ""
            val courseId = Regex("""class="courseId"[^>]*value="(\d+)"""").find(block)
                ?.groupValues?.get(1) ?: ""

            val (startTs, endTs) = SyncThrottle.parseCoursePeriod(block)
            courses.add(Course(courseId, clazzId, cpi, name, href, endTs, startTs))
        }

        if (courses.isNotEmpty()) Store.saveCourses(courses)
        courses
    }

    suspend fun fetchCourseKeys(course: Course): CourseKeys = withContext(Dispatchers.IO) {
        val url = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=${course.courseId}" +
            "&clazzid=${course.clazzId}&cpi=${course.cpi}&ismooc2=1&v=2"

        var html: String
        var enc: String
        var workEnc: String
        try {
            val res = get(url, "https://mooc2-ans.chaoxing.com/visit/interaction")
            val finalUrl = res.request.url.toString()
            html = res.use { r ->
                if (r.code in 200..299) r.body?.string() ?: "" else throw IOException("HTTP ${r.code} $url")
            }
            enc = Regex("""[?&]enc=([a-f0-9]{32})""", RegexOption.IGNORE_CASE).find(finalUrl)?.groupValues?.get(1) ?: ""
            workEnc = extractHiddenValue(html, "workEnc")
        } catch (e: Exception) {
            html = ""; enc = ""; workEnc = ""
        }

        if (enc.isEmpty() && html.isNotEmpty()) {
            enc = Regex("""enc=([a-f0-9]{32})""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1) ?: ""
        }

        if (enc.isEmpty() || workEnc.isEmpty()) {
            try {
                getText("https://mooc2-ans.chaoxing.com/visit/interaction")
                val res2 = get(url, "https://mooc2-ans.chaoxing.com/visit/interaction")
                val finalUrl2 = res2.request.url.toString()
                html = res2.use { r -> r.body?.string() ?: "" }
                enc = Regex("""[?&]enc=([a-f0-9]{32})""", RegexOption.IGNORE_CASE).find(finalUrl2)?.groupValues?.get(1) ?: ""
                if (enc.isEmpty()) {
                    enc = Regex("""enc=([a-f0-9]{32})""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1) ?: ""
                }
                workEnc = extractHiddenValue(html, "workEnc")
            } catch (e: Exception) { }
        }

        if (workEnc.isEmpty() && enc.isNotEmpty()) {
            try {
                val listUrl = "https://mooc1.chaoxing.com/mooc2/work/list?courseId=${course.courseId}" +
                    "&classId=${course.clazzId}&cpi=${course.cpi}&ut=s&t=${System.currentTimeMillis()}" +
                    "&stuenc=$enc&enc=&status=0&pageNum=1"
                val listHtml = getText(listUrl, "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/stu")
                workEnc = Regex("""enc=([a-f0-9]{32})""", RegexOption.IGNORE_CASE).find(listHtml)?.groupValues?.get(1) ?: ""
            } catch (e: Exception) { }
        }

        if (enc.isEmpty() || workEnc.isEmpty()) {
            throw IOException("课程 ${course.name} 密钥解析失败")
        }
        CourseKeys(enc, workEnc)
    }

    private fun extractHiddenValue(html: String, id: String): String {
        val re = Regex("""<input[^>]*id=["']?$id["']?[^>]*value=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        val m = re.find(html)
        if (m != null) return m.groupValues[1]
        val re2 = Regex("""<input[^>]*value=["']([^"']*)["'][^>]*id=["']?$id["']?""", RegexOption.IGNORE_CASE)
        return re2.find(html)?.groupValues?.get(1) ?: ""
    }

    suspend fun fetchCourseWorks(
        course: Course,
        keys: CourseKeys,
        maxPages: Int = 50
    ): List<Work> =
        withContext(Dispatchers.IO) {
            val works = mutableListOf<Work>()
            val baseParams = "courseId=${course.courseId}&classId=${course.clazzId}&cpi=${course.cpi}" +
                "&ut=s&t=${System.currentTimeMillis()}&stuenc=${keys.enc}&enc=${keys.workEnc}"

            var pageNum = 1
            var totalPages = 1
            var hasMore = true

            while (hasMore && pageNum <= maxPages) {
                val url = "https://mooc1.chaoxing.com/mooc2/work/list?$baseParams&status=0&pageNum=$pageNum"
                val referer = "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/stu?courseid=${course.courseId}" +
                    "&clazzid=${course.clazzId}&cpi=${course.cpi}"
                val html = getText(url, referer)

                if (pageNum == 1) {
                    val totalMatch = Regex("""共(\d+)页""", RegexOption.IGNORE_CASE).find(html)
                        ?: Regex("""totalPage['":\s]+(\d+)""", RegexOption.IGNORE_CASE).find(html)
                    if (totalMatch != null) {
                        totalPages = totalMatch.groupValues[1].toIntOrNull() ?: 1
                    } else if (!html.contains("work/task")) {
                        hasMore = false; break
                    }
                }

                val liRe = Regex(
                    """<li[^>]*data="(https?://mooc1\.chaoxing\.com/mooc-ans/mooc2/work/task[^"]*)"[^>]*>([\s\S]*?)</li>"""
                )
                var pageWorks = 0
                for (m in liRe.findAll(html)) {
                    var detailUrl = m.groupValues[1].replace("&amp;", "&")
                    val liContent = m.groupValues[2]

                    var title = Regex("""<p[^>]*class="[^"]*overHidden2[^"]*"[^>]*>([^<]*)</p>""").find(liContent)
                        ?.groupValues?.get(1)?.trim()
                    if (title.isNullOrEmpty()) {
                        title = Regex("""aria-label="([^"]*?)"""").find(m.value)
                            ?.groupValues?.get(1)?.split(";")?.firstOrNull()?.trim()
                    }
                    if (title.isNullOrEmpty()) title = "未命名作业"

                    val statusRaw = Regex("""<p[^>]*class="[^"]*status[^"]*"[^>]*>([\s\S]*?)</p>""").find(liContent)
                        ?.groupValues?.get(1)?.replace(Regex("""<[^>]+>"""), "")?.trim() ?: ""

                    val workId = Regex("""workId=(\d+)""").find(detailUrl)?.groupValues?.get(1) ?: ""
                    val answerId = Regex("""answerId=(\d+)""").find(detailUrl)?.groupValues?.get(1) ?: ""

                    val color = Store.getCourseColorCached(course.courseId)
                        ?: CourseColors.byCourseId(course.courseId)
                    // 详情页偶发失败时，列表里的相对倒计时仍能提供截止时间兜底
                    val remainingEndTs = WorkDeadlineParser.parseRemaining(liContent)

                    works.add(
                        Work(
                            workId = workId, answerId = answerId, courseId = course.courseId,
                            courseName = course.name, title = title, status = statusRaw,
                            detailUrl = detailUrl, endTs = remainingEndTs,
                            colorBg = color.bg, colorText = color.text
                        )
                    )
                    pageWorks++
                }

                if (pageWorks == 0) { hasMore = false; break }
                if (pageNum >= totalPages) { hasMore = false } else { pageNum++; delay(800) }
            }
            works
        }

    /**
     * 单条状态校准：取一次课程密钥，再拉这门课的作业列表（最多 [maxPages] 页），
     * 找到指定作业返回最新状态。列表里找不到时返回 null，调用方保留缓存。
     */
    suspend fun refreshWorkStatus(
        course: Course,
        workId: String,
        maxPages: Int = 3
    ): Work? = withContext(Dispatchers.IO) {
        val keys = fetchCourseKeys(course)
        delay(600)
        fetchCourseWorks(course, keys, maxPages = maxPages)
            .firstOrNull { it.workId == workId }
    }

    /**
     * 只读获取作业详情页 HTML。命中风控验证页或登录页时抛异常，交由调用方熔断提示。
     * 已交作业会重定向到详情页，其中含答案区，调用方只解析题目区，不得读取答案。
     */
    suspend fun fetchWorkDetailHtml(work: Work): String = withContext(Dispatchers.IO) {
        val referer = "https://mooc1.chaoxing.com/mooc2/work/list?courseId=${work.courseId}"
        val res = get(work.detailUrl, referer)
        val finalHttpUrl = res.request.url
        val finalUrl = finalHttpUrl.toString()
        // 只带 host + path，避免把 enc 等查询参数写进对话和日志。
        val finalPage = finalHttpUrl.host +
            finalHttpUrl.encodedPath.ifBlank { "/" }.take(120)
        res.use { r ->
            val verifyPage = finalUrl.contains("antispiderShowVerify", ignoreCase = true)
            when {
                r.code == 202 || verifyPage ->
                    throw ChaoxingRiskControlException(
                        "学习通风控验证已触发（HTTP ${r.code}，最终页 $finalPage）"
                    )
                finalUrl.contains("passport2.chaoxing.com/login", ignoreCase = true) ->
                    throw IOException("学习通登录态已失效（HTTP ${r.code}，最终页 $finalPage），请回学习通页重新登录")
                r.code !in 200..299 ->
                    throw IOException("学习通页面返回 HTTP ${r.code}（$finalPage）")
                else -> r.body?.string() ?: ""
            }
        }
    }

    suspend fun fetchWorkDeadline(work: Work): Pair<Long, Long>? = withContext(Dispatchers.IO) {
        val url = work.detailUrl
        val referer = "https://mooc1.chaoxing.com/mooc2/work/list?courseId=${work.courseId}"
        val html = getText(url, referer)
        val referenceMillis = work.startTs?.takeIf { start ->
            start > 0L && work.endTs?.let { it >= start } == true
        } ?: System.currentTimeMillis()

        val timeRe = Regex("""作答时间:\s*<em>([\d-]+\s[\d:]+)</em>\s*至\s*<em>([\d-]+\s[\d:]+)</em>""")
        val m1 = timeRe.find(html)
        if (m1 != null) {
            WorkDeadlineParser.parseRange(m1.groupValues[1], m1.groupValues[2], referenceMillis)
                ?.let { return@withContext it }
        }
        val plainRe = Regex("""作答时间:\s*([\d-]+\s[\d:]+)\s*至\s*([\d-]+\s[\d:]+)""")
        val m2 = plainRe.find(html)
        if (m2 != null) {
            WorkDeadlineParser.parseRange(m2.groupValues[1], m2.groupValues[2], referenceMillis)
                ?.let { return@withContext it }
        }
        null
    }

    interface ProgressListener {
        fun onProgress(done: Int, total: Int, message: String)
    }

    suspend fun syncAllWorks(
        full: Boolean = false,
        semesterRange: LongRange? = null,
        onCourseListKnown: ((Int) -> Unit)? = null,
        onWorkListKnown: ((Int) -> Unit)? = null,
        listener: ProgressListener? = null,
    ): List<Work> = withContext(Dispatchers.IO) {
        listener?.onProgress(0, 0, "正在获取作业列表...")
        // 每次同步都刷新课程列表，新加入的课程无需退出登录即可看到
        val courses = try {
            fetchCourses()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Store.getCourses()
        }
        if (courses.isEmpty()) throw IOException("课程列表获取为空，请稍后重试")

        val eligible = courses.filter { it.isInSemesterRange(semesterRange) }
        onCourseListKnown?.invoke(eligible.count { !it.isEnded() })
        val eligibleIds = eligible.mapTo(mutableSetOf()) { it.courseId }
        val existing = Store.getChaoxingWorks()
        val existingByCourse = existing.groupBy { it.courseId }.mapValues { (_, v) ->
            v.associateBy { it.workId }
        }

        // 第一段只拉作业列表，先算出需要补详情的条数；第二段再逐条抓起止时间。
        val collected = mutableMapOf<String, List<Work>>()
        val failedCourses = mutableSetOf<String>()
        var courseDone = 0
        for (course in eligible) {
            if (course.isEnded()) {
                courseDone++
                listener?.onProgress(courseDone, eligible.size, "正在获取列表 $courseDone/${eligible.size}")
                continue
            }
            listener?.onProgress(courseDone, eligible.size, "正在获取列表 ${courseDone + 1}/${eligible.size}")
            try {
                val keys = fetchCourseKeys(course)
                delay(600)
                collected[course.courseId] = fetchCourseWorks(course, keys)
                delay(600)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failedCourses += course.courseId
            }
            courseDone++
            listener?.onProgress(courseDone, eligible.size, "正在获取列表 $courseDone/${eligible.size}")
        }

        val allWorks = mutableListOf<Work>()
        val pendingDetails = mutableListOf<Pair<Course, Work>>()
        for (course in courses) {
            val cached = existingByCourse[course.courseId]?.values.orEmpty()
            // 非本学期、已结课、列表失败：整课保留缓存，不删除旧数据
            if (course.courseId !in eligibleIds || course.isEnded() || course.courseId in failedCourses) {
                allWorks += cached
                continue
            }
            for (work in collected[course.courseId].orEmpty()) {
                val previous = existingByCourse[course.courseId]?.get(work.workId)
                if (SyncThrottle.needsDeadlineFetch(work, full)) {
                    pendingDetails += course to work
                } else {
                    val fallbackEnd = previous?.endTs ?: work.endTs
                    allWorks += work.copy(
                        startTs = previous?.startTs ?: fallbackEnd,
                        endTs = fallbackEnd,
                        rawStart = previous?.rawStart ?: "",
                        rawEnd = previous?.rawEnd ?: ""
                    )
                }
            }
        }

        onWorkListKnown?.invoke(pendingDetails.size)
        var done = 0
        for ((course, work) in pendingDetails) {
            val previous = existingByCourse[course.courseId]?.get(work.workId)
            var startTs = previous?.startTs ?: work.startTs
            var endTs = previous?.endTs ?: work.endTs
            try {
                val dl = fetchWorkDeadline(work.copy(startTs = startTs, endTs = endTs))
                if (dl != null) {
                    startTs = dl.first
                    endTs = dl.second
                }
                delay(800)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { }
            allWorks += work.copy(startTs = startTs ?: endTs, endTs = endTs,
                rawStart = previous?.rawStart ?: "", rawEnd = previous?.rawEnd ?: "")
            done++
            listener?.onProgress(done, pendingDetails.size, "正在同步作业 $done/${pendingDetails.size}")
        }

        if (allWorks.isEmpty() && Store.getChaoxingWorks().isNotEmpty()) {
            throw IOException("同步结果为空，已保留本地数据，请稍后重试")
        }

        Store.saveWorks(allWorks)
        Store.saveLastSync(System.currentTimeMillis())
        listener?.onProgress(1, 1, "同步完成")
        allWorks
    }

    /**
     * 只把「本学期」的课程视为可同步：按教务月份口径判断课程开始时间
     * （2–7 月一个学期，8–次年 1 月一个学期）。日期缺失时按未结课处理，避免误删。
     */
    private fun Course.isInSemesterRange(range: LongRange?): Boolean =
        with(SyncThrottle) { startsInSemester(range) }

    suspend fun syncCourseProgress(
        semesterRange: LongRange? = null,
        listener: ProgressListener? = null
    ): List<CourseProgress> =
        withContext(Dispatchers.IO) {
            listener?.onProgress(0, 0, "正在获取课程进度...")
            // 每次同步都刷新课程列表
            val courses = try {
                fetchCourses()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Store.getCourses()
            }
            if (courses.isEmpty()) throw IOException("课程列表获取为空，请稍后重试")

            val eligible = courses.filter { it.isInSemesterRange(semesterRange) }
            val eligibleIds = eligible.mapTo(mutableSetOf()) { it.courseId }
            val existingProgress = Store.getCourseProgress().associateBy { it.courseId }
            val result = mutableListOf<CourseProgress>()
            var done = 0
            val total = eligible.size

            for (course in eligible) {
                if (course.isEnded()) {
                    existingProgress[course.courseId]?.let { result.add(it) }
                    done++
                    listener?.onProgress(done, total, "已结课跳过：${course.name}")
                    continue
                }
                listener?.onProgress(done, total, "正在处理：${course.name}")
                try {
                    val url = "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/studentcourse" +
                        "?courseid=${course.courseId}&clazzid=${course.clazzId}&cpi=${course.cpi}&ut=s"
                    val html = getText(url, "https://mooc2-ans.chaoxing.com/visit/interaction")
                    val m = Regex("""已完成任务点[\s\S]*?<span[^>]*>(\d+)</span>\s*/\s*(\d+)""", RegexOption.IGNORE_CASE)
                        .find(html)
                    if (m != null) {
                        val finish = m.groupValues[1].toIntOrNull() ?: 0
                        val jobcount = m.groupValues[2].toIntOrNull() ?: 0
                        val percent = if (jobcount > 0) (finish * 100 / jobcount) else 0
                        result.add(CourseProgress(course.courseId, course.clazzId, course.cpi,
                            course.name, finish, jobcount, percent, System.currentTimeMillis()))
                    }
                    delay(800)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 单门课程失败时保留旧数据
                    val old = existingProgress[course.courseId]
                    if (old != null) result.add(old)
                }
                done++
                listener?.onProgress(done, total, "已完成 $done/$total 门课程")
            }

            // 非本学期课程保留旧进度，避免切换学期后数据凭空消失
            courses.filterNot { it.courseId in eligibleIds }.forEach { course ->
                existingProgress[course.courseId]?.let { result.add(it) }
            }

            if (result.isEmpty() && Store.getCourseProgress().isNotEmpty()) {
                throw IOException("课程进度获取为空，已保留本地数据，请稍后重试")
            }
            Store.saveCourseProgress(result)
            listener?.onProgress(total, total, "同步完成")
            result
        }

    /**
     * 抓一轮本学期未结课课程的考试列表，课程口径与作业一致。
     * 登录失效或风控直接中断、不落盘；单门课失败时保留这门课的旧考试。
     */
    suspend fun syncExams(
        semesterRange: LongRange? = null,
        listener: ProgressListener? = null
    ): List<Work> = withContext(Dispatchers.IO) {
        val courses = try {
            fetchCourses()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Store.getCourses()
        }
        if (courses.isEmpty()) throw IOException("课程列表获取为空，请稍后重试")

        val eligible = courses.filter { it.isInSemesterRange(semesterRange) && !it.isEnded() }
        val cached = Store.getExamWorks().groupBy { it.courseId }
        val collected = mutableMapOf<String, List<Work>>()
        var lastError: String? = null
        eligible.forEachIndexed { index, course ->
            listener?.onProgress(index, eligible.size, "正在抓取考试 ${index + 1}/${eligible.size}")
            try {
                val keys = fetchExamKeys(course)
                delay(600)
                collected[course.courseId] = fetchCourseExams(course, keys)
                delay(600)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ChaoxingLoginExpiredException || e is ChaoxingRiskControlException) throw e
                lastError = e.message
            }
        }
        if (collected.isEmpty() && lastError != null) {
            throw IOException("考试抓取失败（$lastError），已保留本地数据")
        }
        val result = courses.flatMap { collected[it.courseId] ?: cached[it.courseId].orEmpty() }
        Store.saveExamWorks(result)
        listener?.onProgress(1, 1, "抓取完成")
        result
    }

    /** 课程页里考试列表要用的两个密钥，和作业的 workEnc 在同一页；取不到不报错，列表照样试。 */
    private suspend fun fetchExamKeys(course: Course): ChaoxingExamParser.ExamKeys {
        val url = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=${course.courseId}" +
            "&clazzid=${course.clazzId}&cpi=${course.cpi}&ismooc2=1&v=2"
        val res = get(url, "https://mooc2-ans.chaoxing.com/visit/interaction")
        return res.use { r ->
            if (r.request.url.toString().contains("passport2.chaoxing.com/login", ignoreCase = true)) {
                throw ChaoxingLoginExpiredException("学习通登录态已失效，请回学习通页重新登录")
            }
            if (r.code !in 200..299) throw IOException("HTTP ${r.code}")
            ChaoxingExamParser.examKeys(r.body?.string().orEmpty())
        }
    }

    private suspend fun fetchCourseExams(
        course: Course,
        keys: ChaoxingExamParser.ExamKeys
    ): List<Work> {
        val url = "https://mooc1.chaoxing.com/exam/test?courseId=${course.courseId}" +
            "&classId=${course.clazzId}&ut=s&cpi=${course.cpi}&openc=${keys.openc}&enc=${keys.examEnc}"
        val referer = "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/stu?courseid=${course.courseId}" +
            "&clazzid=${course.clazzId}&cpi=${course.cpi}"
        val res = get(url, referer)
        val finalHttpUrl = res.request.url
        val finalUrl = finalHttpUrl.toString()
        // 只带 host + path，避免把 enc 等查询参数写进对话和日志。
        val finalPage = finalHttpUrl.host + finalHttpUrl.encodedPath.ifBlank { "/" }.take(120)
        val html = res.use { r ->
            val verifyPage = finalUrl.contains("antispiderShowVerify", ignoreCase = true)
            when {
                r.code == 202 || verifyPage ->
                    throw ChaoxingRiskControlException("学习通风控验证已触发（HTTP ${r.code}，最终页 $finalPage）")
                finalUrl.contains("passport2.chaoxing.com/login", ignoreCase = true) ->
                    throw ChaoxingLoginExpiredException(
                        "学习通登录态已失效（HTTP ${r.code}，最终页 $finalPage），请回学习通页重新登录"
                    )
                r.code !in 200..299 ->
                    throw IOException("学习通考试页返回 HTTP ${r.code}（$finalPage）")
                else -> r.body?.string() ?: ""
            }
        }
        if (!ChaoxingExamParser.isExamListPage(html)) {
            throw IOException("学习通考试页结构无法识别（$finalPage）")
        }
        val color = Store.getCourseColorCached(course.courseId) ?: CourseColors.byCourseId(course.courseId)
        return ChaoxingExamParser.parseExams(html, course, color)
    }
}
