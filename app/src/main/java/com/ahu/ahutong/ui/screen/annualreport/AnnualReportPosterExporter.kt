package com.ahu.ahutong.ui.screen.annualreport

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ahu.ahutong.data.annualreport.AnnualPrivacyOptions
import com.ahu.ahutong.data.annualreport.AnnualReport
import com.ahu.ahutong.data.annualreport.AnnualReportPosterSection
import com.ahu.ahutong.data.annualreport.AppUsageSummaryCard
import com.ahu.ahutong.data.annualreport.CanteenUniverseCard
import com.ahu.ahutong.data.annualreport.DailyElectricityPoint
import com.ahu.ahutong.data.annualreport.MonthlySpendPoint
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 将个人年度报告用户勾选的全部模块渲染为一张高清竖向长图海报，并在底部附带安大通官方交流群二维码。
 * 严格遵守 [AnnualPrivacyOptions] 脱敏开关与模块可见性选择，全程在本地 Canvas 绘制。
 */
object AnnualReportPosterExporter {

    private const val WIDTH = 1080
    private const val MARGIN_X = 64f
    private const val CARD_PAD_X = 42f
    private const val CARD_PAD_Y = 38f
    private const val BLOCK_GAP = 32f
    private const val METRIC_BOX_HEIGHT = 112f
    /** 指标卡片底部 (112) + 视觉留白 (20) + 正文字顶 ascent (28) = 160，确保永不重合 */
    private const val METRIC_TO_TEXT_BASELINE = 160f
    private const val MAX_HEIGHT = 14_000
    private const val QQ_GROUP_NUMBER = "1006203134"
    private const val QQ_GROUP_QR_URL = "https://qm.qq.com/cgi-bin/qm/qr?group_code=$QQ_GROUP_NUMBER"

    private class PosterBlock(
        val height: Float,
        val draw: (canvas: Canvas, top: Float) -> Unit
    )

    suspend fun saveToGallery(
        context: Context,
        report: AnnualReport,
        privacy: AnnualPrivacyOptions,
        accentColorInt: Int,
        includedSections: Set<AnnualReportPosterSection> = AnnualReportPosterSection.entries.toSet(),
        aiPoem: String? = null
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = renderLongPoster(report, privacy, accentColorInt, includedSections, aiPoem)
            try {
                val fileName = "AHUTong_${report.year}_AnnualReport_Full_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AHUTong")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("无法创建相册图片")
                resolver.openOutputStream(uri)?.use { out ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "写入 PNG 失败" }
                } ?: error("无法打开相册输出流")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                uri
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun renderLongPoster(
        report: AnnualReport,
        privacy: AnnualPrivacyOptions,
        accentColorInt: Int,
        includedSections: Set<AnnualReportPosterSection>,
        aiPoem: String?
    ): Bitmap {
        val innerWidth = WIDTH - MARGIN_X * 2f - CARD_PAD_X * 2f

        val h1Paint = paint(64f, Color.WHITE, bold = true)
        val sectionTitlePaint = paint(38f, blend(accentColorInt, Color.WHITE, 0.25f), bold = true)
        val subHeadingPaint = paint(34f, Color.WHITE, bold = true)
        val bodyPaint = paint(30f, withAlpha(Color.WHITE, 224))
        val mutedPaint = paint(26f, withAlpha(Color.WHITE, 165))
        val metricValuePaint = paint(40f, blend(accentColorInt, Color.WHITE, 0.2f), bold = true)
        val metricLabelPaint = paint(24f, withAlpha(Color.WHITE, 170))

        val blocks = buildList {
            if (AnnualReportPosterSection.COVER in includedSections) {
                add(buildHeaderBlock(report, privacy, accentColorInt, innerWidth, h1Paint, subHeadingPaint, bodyPaint, mutedPaint))
            }
            if (AnnualReportPosterSection.APP_USAGE in includedSections) {
                report.appUsageCard?.let { usage ->
                    add(buildAppUsageBlock(report.year, usage, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint, metricValuePaint, metricLabelPaint))
                }
            }
            if (AnnualReportPosterSection.ACADEMIC in includedSections && (report.academicCard != null || report.attendanceCard != null)) {
                add(buildAcademicBlock(report, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint, metricValuePaint, metricLabelPaint))
            }
            if (AnnualReportPosterSection.GRADE in includedSections) {
                report.gradeCard?.let { gr ->
                    add(buildGradeBlock(gr, privacy, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint, metricValuePaint, metricLabelPaint))
                }
            }
            if (AnnualReportPosterSection.CANTEEN in includedSections) {
                report.canteenCard?.let { ct ->
                    add(buildCanteenBlock(ct, privacy, accentColorInt, innerWidth, sectionTitlePaint, subHeadingPaint, bodyPaint, mutedPaint, metricValuePaint, metricLabelPaint))
                }
            }
            if (AnnualReportPosterSection.TIMELINE in includedSections) {
                report.timelineCard?.let { tl ->
                    add(buildTimelineBlock(report.year, tl, accentColorInt, innerWidth, sectionTitlePaint, subHeadingPaint, bodyPaint))
                }
            }
            if (AnnualReportPosterSection.DORM_LIFE in includedSections) {
                report.dormLifeCard?.let { dl ->
                    add(buildDormBlock(dl, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint, mutedPaint, metricValuePaint, metricLabelPaint))
                }
            }
            if (AnnualReportPosterSection.EFFORT in includedSections) {
                report.effortCard?.let { ef ->
                    add(buildEffortBlock(ef, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint))
                }
            }
            if (AnnualReportPosterSection.SPECIAL_MOMENT in includedSections) {
                report.specialMomentCard?.let { sp ->
                    add(buildSpecialBlock(sp, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint))
                }
            }
            if (AnnualReportPosterSection.PERSONA in includedSections) {
                add(buildPersonaBlock(report, aiPoem, accentColorInt, innerWidth, sectionTitlePaint, bodyPaint, mutedPaint))
            }
            // 底部安大通官方交流群二维码名片始终保留
            add(buildQrFooterBlock(accentColorInt, innerWidth, subHeadingPaint, bodyPaint, mutedPaint))
        }

        val totalHeight = (96f + blocks.sumOf { it.height.toDouble() }.toFloat() + BLOCK_GAP * (blocks.size - 1) + 96f)
            .roundToInt()
            .coerceIn(1400, MAX_HEIGHT)

        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), totalHeight.toFloat(),
                intArrayOf(
                    0xFF0C1222.toInt(),
                    blend(0xFF15203A.toInt(), accentColorInt, 0.20f),
                    0xFF0F172A.toInt(),
                    0xFF090E1B.toInt()
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), totalHeight.toFloat(), bgPaint)

        var y = 84f
        blocks.forEach { block ->
            block.draw(canvas, y)
            y += block.height + BLOCK_GAP
        }

        return bitmap
    }

    private fun buildHeaderBlock(
        report: AnnualReport,
        privacy: AnnualPrivacyOptions,
        accent: Int,
        innerWidth: Float,
        h1Paint: Paint,
        subPaint: Paint,
        bodyPaint: Paint,
        mutedPaint: Paint
    ): PosterBlock {
        val ownerText = if (privacy.hideIdentity) {
            "一位安大同学的校园年度记忆"
        } else {
            val major = report.majorOrDepartment?.let { " · $it" }.orEmpty()
            "${report.studentName}$major"
        }
        val ownerLines = wrapLines(ownerText, innerWidth, subPaint, 2)
        val identity = report.identityCard
        val idLines = buildList {
            if (identity?.daysAtAhu != null) add("来到安大的第 ${identity.daysAtAhu} 天 · ${identity.stageBadge}")
            else if (identity != null) add(identity.stageBadge)
            identity?.stageSubtitle?.let { add(it) }
            val coords = listOfNotNull(identity?.campus, identity?.dormitoryLabel).joinToString(" · ")
            if (coords.isNotBlank()) add("驻守坐标：$coords")
        }.flatMap { wrapLines(it, innerWidth, bodyPaint, 2) }

        val hasProgress = identity?.collegeProgressPercent != null
        val height = CARD_PAD_Y * 2 +
            78f +
            ownerLines.size * 44f + 16f +
            idLines.size * 42f +
            (if (hasProgress) 82f else 0f) + 12f

        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 54f
            canvas.drawText("${report.year} 安大通年度报告", MARGIN_X + CARD_PAD_X, y, h1Paint)
            y += 54f
            ownerLines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, subPaint)
                y += 44f
            }
            y += 12f
            idLines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
            identity?.collegeProgressPercent?.let { pct ->
                y += 14f
                drawProgressRow(
                    canvas = canvas,
                    x = MARGIN_X + CARD_PAD_X,
                    y = y,
                    width = innerWidth,
                    label = "大学旅程进度",
                    valueText = "${"%.1f".format(Locale.CHINA, pct)}%",
                    fraction = pct / 100f,
                    accent = accent,
                    labelPaint = mutedPaint
                )
            }
        }
    }

    private fun buildAppUsageBlock(
        year: Int,
        usage: AppUsageSummaryCard,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint,
        valPaint: Paint,
        lblPaint: Paint
    ): PosterBlock {
        val lines = buildList {
            if (!usage.topFeatureName.isNullOrBlank()) {
                val timePart = usage.peakTimeLabel?.let { "，最常在 $it 使用" }.orEmpty()
                add("最常用功能：「${usage.topFeatureName}」$timePart，共使用 ${usage.topFeatureCount} 次")
            }
            if (!usage.busiestDayLabel.isNullOrBlank() && usage.busiestDayOpens > 0) {
                add("${usage.busiestDayLabel} 使用最多，单日打开了 ${usage.busiestDayOpens} 次安大通")
            }
            if (!usage.unusedPopularFeatureName.isNullOrBlank()) {
                add("大部分人都用过的「${usage.unusedPopularFeatureName}」功能，你一次都没用过")
            }
            if (!usage.modelBestUnderstoodMoment.isNullOrBlank()) {
                add(usage.modelBestUnderstoodMoment)
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val height = CARD_PAD_Y * 2 + 52f + METRIC_TO_TEXT_BASELINE + lines.size * 42f + 16f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("$year 安大通陪伴足迹", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 28f
            drawMetricStrip(
                canvas = canvas,
                x = MARGIN_X + CARD_PAD_X,
                y = y,
                width = innerWidth,
                items = listOf(
                    "全年打开" to "${usage.totalAppOpens} 次",
                    "最爱功能" to (usage.topFeatureName ?: "—"),
                    "生物钟标签" to (usage.chronotypeLabel ?: "—")
                ),
                valPaint = valPaint,
                lblPaint = lblPaint
            )
            y += METRIC_TO_TEXT_BASELINE
            lines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildAcademicBlock(
        report: AnnualReport,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint,
        valPaint: Paint,
        lblPaint: Paint
    ): PosterBlock {
        val ac = report.academicCard
        val at = report.attendanceCard
        val lines = buildList {
            if (ac != null && ac.topBuildings.isNotEmpty()) {
                add("常驻教学楼：" + ac.topBuildings.joinToString(" / ") { "${it.building}(${it.count}次)" })
            }
            if (ac != null && ac.crossBuildingSwitchCount > 0) {
                val route = ac.topCrossBuildingRoute?.let { "，最高频 $it(${ac.topCrossBuildingRouteCount}次)" }.orEmpty()
                add("跨楼奔袭：全年紧邻换楼 ${ac.crossBuildingSwitchCount} 次$route")
            }
            if (ac != null && ac.maxConsecutiveSessionsInDay >= 4) {
                val dayPart = ac.maxConsecutiveDayLabel?.let { "($it)" }.orEmpty()
                add("单日最长连堂：连上 ${ac.maxConsecutiveSessionsInDay} 节$dayPart" + (ac.lightestWeekdayLabel?.let { " · 最空工作日 $it" }.orEmpty()))
            }
            at?.let {
                add("教务考勤：共 ${it.totalRecords} 次打卡，准点率 ${it.onTimeRatePercent}%")
                it.buzzerBeater?.let { bb ->
                    add("最极限压哨：${bb.classDate}《${bb.courseName}》距上课仅剩 ${bb.secondsBeforeStart} 秒")
                }
                it.earliestArrival?.let { ea ->
                    add("最早到达：${ea.classDate}《${ea.courseName}》提前 ${ea.minutesBeforeStart} 分钟")
                }
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val hasMetrics = ac != null
        val height = CARD_PAD_Y * 2 + 52f + (if (hasMetrics) METRIC_TO_TEXT_BASELINE else 34f) + lines.size * 42f + 16f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("课堂足迹与考勤雷达", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 28f
            if (ac != null) {
                drawMetricStrip(
                    canvas = canvas,
                    x = MARGIN_X + CARD_PAD_X,
                    y = y,
                    width = innerWidth,
                    items = listOf(
                        "早八次数" to "${ac.earlyEightCount} 节",
                        "修读课程" to "${ac.distinctCourseCount} 门",
                        "累计课时" to "${ac.totalSessionCount} 节",
                        "晚课陪伴" to "${ac.nightSessionCount} 节"
                    ),
                    valPaint = valPaint,
                    lblPaint = lblPaint
                )
                y += METRIC_TO_TEXT_BASELINE
            } else {
                y += 34f
            }
            lines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildGradeBlock(
        gr: com.ahu.ahutong.data.annualreport.GradeHighlightCard,
        privacy: AnnualPrivacyOptions,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint,
        valPaint: Paint,
        lblPaint: Paint
    ): PosterBlock {
        val metrics = buildList {
            if (gr.totalCreditsEarned > 0.0) {
                add("累计学分" to "%.1f".format(Locale.CHINA, gr.totalCreditsEarned))
            }
            add("平均绩点" to if (privacy.hideGrade) "已隐藏" else (gr.gpaText ?: "—"))
            if (!gr.progressPercentText.isNullOrBlank()) {
                add("毕业进度" to gr.progressPercentText)
            }
        }
        val lines = buildList {
            if (!privacy.hideGrade && gr.rankJumpDelta != null && gr.rankJumpDelta > 0) {
                add("本年度专业排名跃升 +${gr.rankJumpDelta} 位")
            }
            if (!privacy.hideGrade && gr.topCourse != null) {
                add("年度高光课程：《${gr.topCourse.name}》（${gr.topCourse.gradeText} · ${gr.topCourse.credit} 学分）")
            }
            if (gr.heaviestCourse != null && gr.heaviestCourse.name != gr.topCourse?.name) {
                add("最硬核高学分课：《${gr.heaviestCourse.name}》（${gr.heaviestCourse.credit} 学分）")
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val hasProgress = gr.progressFraction != null
        val height = CARD_PAD_Y * 2 + 52f + METRIC_TO_TEXT_BASELINE + (if (hasProgress) 80f else 0f) + lines.size * 42f + 16f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("学业推进与高光课程", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 28f
            drawMetricStrip(
                canvas = canvas,
                x = MARGIN_X + CARD_PAD_X,
                y = y,
                width = innerWidth,
                items = metrics,
                valPaint = valPaint,
                lblPaint = lblPaint
            )
            y += METRIC_TO_TEXT_BASELINE
            if (gr.progressFraction != null) {
                drawProgressRow(
                    canvas = canvas,
                    x = MARGIN_X + CARD_PAD_X,
                    y = y,
                    width = innerWidth,
                    label = gr.programName ?: "培养方案完成度",
                    valueText = gr.progressPercentText ?: "${(gr.progressFraction * 100).roundToInt()}%",
                    fraction = gr.progressFraction,
                    accent = accent,
                    labelPaint = lblPaint
                )
                y += 80f
            }
            lines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildCanteenBlock(
        ct: CanteenUniverseCard,
        privacy: AnnualPrivacyOptions,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        subPaint: Paint,
        bodyPaint: Paint,
        mutedPaint: Paint,
        valPaint: Paint,
        lblPaint: Paint
    ): PosterBlock {
        val topLines = buildList {
            ct.favoriteCanteen?.let { add("年度本命食堂：$it（食堂消费占比 ${ct.canteenSharePercent}%）") }
            ct.favoriteWindowName?.let { win ->
                val streak = if (ct.longestWindowStreak >= 2) " · 最长连吃 ${ct.longestWindowStreak} 天" else ""
                add("最爱窗口：$win（${ct.favoriteWindowMeals} 餐$streak）")
            }
            ct.schoolComparison?.let { add("${it.badge}：${it.description}") }
            if (!ct.hiddenGemWindowName.isNullOrBlank() && ct.hiddenGemWindowName != ct.favoriteWindowName) {
                add("隐世宝藏窗口：${ct.hiddenGemWindowName}（${ct.hiddenGemWindowMeals} 餐 · ${ct.hiddenGemSchoolShareText ?: "小众好店"}）")
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val factLines = buildList {
            if (ct.weekendStayRatePercent != null) {
                add("校园节律：周末留校率 ${ct.weekendStayRatePercent}% · 最长连续在校 ${ct.longestActiveCampusStreakDays} 天")
            }
            if (ct.nonCanteenTopMerchants.isNotEmpty()) {
                add("食堂外常去：" + ct.nonCanteenTopMerchants.joinToString(" / ") { "${it.name}(${it.count}次)" })
            }
            ct.highSpendDayDetail?.let { hd ->
                val amt = if (privacy.hideMoney) "${hd.txnCount} 笔刷卡" else "¥${fenToYuan(hd.totalFen)}（${hd.txnCount} 笔）"
                add("最豪横的一天：${hd.day} · $amt")
            }
            if (ct.frugalDay != null && ct.frugalDayFen != null) {
                val ft = if (privacy.hideMoney) ct.frugalDay else "${ct.frugalDay}（仅花 ¥${fenToYuan(ct.frugalDayFen)}）"
                add("最克制校园日：$ft")
            }
            ct.rechargeHabit?.let { rh ->
                val threshold = if (!privacy.hideMoney && rh.avgPreRechargeBalanceFen != null) {
                    "，平均剩 ¥${fenToYuan(rh.avgPreRechargeBalanceFen)} 时充值"
                } else ""
                add("校园卡充值：全年共充 ${rh.rechargeCount} 次$threshold")
            }
            ct.earliestMorningPurchase?.let { ep ->
                add("最早清晨刷卡：${ep.day} ${ep.time} · ${ep.merchant}")
            }
            ct.latestNightPurchase?.let { np ->
                add("最晚深夜消费：${np.day} ${np.time} · ${np.merchant}")
            }
            if (ct.earlyEightBreakfastCount != null && ct.earlyEightTotalForMatch != null) {
                add("早八早餐率：${ct.earlyEightTotalForMatch} 个早八日里有 ${ct.earlyEightBreakfastCount} 次买到早饭")
            }
            if (ct.fastestPostClassSprintMinutes != null) {
                add("最快下课冲刺：下课仅 ${ct.fastestPostClassSprintMinutes} 分钟就刷上${ct.fastestPostClassCanteen ?: "食堂"}")
            }
            if (ct.crossParkTrips != null && ct.crossParkTargetCanteen != null) {
                add("跨园干饭：从${ct.homeParkName}跨园奔赴 ${ct.crossParkTrips} 次，最常去${ct.crossParkTargetCanteen}")
            }
            ct.lowestBalanceMoment?.let { lb ->
                val bal = if (privacy.hideMoney) "不足 1 元" else "¥${fenToYuan(lb.balanceFen)}"
                add("惊险余额瞬间：${lb.day} ${lb.time} 刷完只剩 $bal")
            }
            ct.bathroomStat?.let { bs ->
                add("浴室水控：全年刷卡洗浴 ${bs.count} 次")
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val hasMonthly = ct.monthlySpend.any { it.totalFen > 0 }
        val canteenBars = ct.canteenRanks.take(4)
        val hasHeatmap = ct.heatmapWeeks.isNotEmpty()

        val height = CARD_PAD_Y * 2 +
            52f + METRIC_TO_TEXT_BASELINE +
            topLines.size * 42f +
            (if (hasMonthly) 224f else 0f) +
            (if (canteenBars.isNotEmpty()) 52f + canteenBars.size * 68f else 0f) +
            (if (hasHeatmap) 220f else 0f) +
            factLines.size * 42f + 24f

        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("安大干饭宇宙与一卡通", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 28f
            drawMetricStrip(
                canvas = canvas,
                x = MARGIN_X + CARD_PAD_X,
                y = y,
                width = innerWidth,
                items = listOf(
                    "校园卡支出" to if (privacy.hideMoney) "已隐藏" else "¥${fenToYuanInt(ct.totalExpenseFen)}",
                    "解锁窗口" to "${ct.uniqueWindowCount} 家",
                    "正餐均价" to if (privacy.hideMoney) "已隐藏" else "¥${fenToYuan(ct.avgMealFen)}",
                    "活跃天数" to "${ct.activeDays} 天"
                ),
                valPaint = valPaint,
                lblPaint = lblPaint
            )
            y += METRIC_TO_TEXT_BASELINE
            topLines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
            if (hasMonthly) {
                y += 18f
                canvas.drawText(if (privacy.hideMoney) "全年各月刷卡活跃度" else "全年各月消费趋势", MARGIN_X + CARD_PAD_X, y, subPaint)
                y += 20f
                drawMonthlyBars(canvas, MARGIN_X + CARD_PAD_X, y, innerWidth, 130f, ct.monthlySpend, privacy.hideMoney, accent, mutedPaint)
                y += 186f
            }
            if (canteenBars.isNotEmpty()) {
                y += 16f
                canvas.drawText("常驻食堂偏爱榜", MARGIN_X + CARD_PAD_X, y, subPaint)
                y += 36f
                canteenBars.forEach { row ->
                    val valTxt = if (privacy.hideMoney) "${row.count} 餐" else "${row.count} 餐 · ¥${fenToYuanInt(row.totalFen)}"
                    drawProgressRow(canvas, MARGIN_X + CARD_PAD_X, y, innerWidth, row.name, valTxt, row.share, accent, mutedPaint)
                    y += 68f
                }
            }
            if (hasHeatmap) {
                y += 16f
                canvas.drawText("近期 16 周干饭热力图", MARGIN_X + CARD_PAD_X, y, subPaint)
                y += 24f
                drawHeatmap(canvas, MARGIN_X + CARD_PAD_X, y, innerWidth, 126f, ct.heatmapWeeks, accent)
                y += 180f
            }
            factLines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildTimelineBlock(
        year: Int,
        tl: com.ahu.ahutong.data.annualreport.AnnualTimelineCard,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        subPaint: Paint,
        bodyPaint: Paint
    ): PosterBlock {
        val wrappedEvents = tl.events.map { ev ->
            "${ev.dateLabel} · ${ev.title}" to wrapLines(ev.detail, innerWidth - 46f, bodyPaint, 2)
        }
        val bodyH = wrappedEvents.sumOf { (42f + it.second.size * 38f + 16f).toDouble() }.toFloat()
        val height = CARD_PAD_Y * 2 + 56f + bodyH + 10f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("$year 安大高光时间轴", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 48f
            val dotX = MARGIN_X + CARD_PAD_X + 12f
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blend(accent, Color.WHITE, 0.25f) }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, 110)
                strokeWidth = 4f
            }
            wrappedEvents.forEachIndexed { idx, (head, detailLines) ->
                val itemH = 42f + detailLines.size * 38f + 16f
                canvas.drawCircle(dotX, y - 10f, 10f, dotPaint)
                if (idx < wrappedEvents.lastIndex) {
                    canvas.drawLine(dotX, y + 4f, dotX, y + itemH - 18f, linePaint)
                }
                canvas.drawText(head, dotX + 32f, y, subPaint)
                var dy = y + 38f
                detailLines.forEach { dl ->
                    canvas.drawText(dl, dotX + 32f, dy, bodyPaint)
                    dy += 38f
                }
                y += itemH
            }
        }
    }

    private fun buildDormBlock(
        dl: com.ahu.ahutong.data.annualreport.DormLifeCard,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint,
        mutedPaint: Paint,
        valPaint: Paint,
        lblPaint: Paint
    ): PosterBlock {
        val lines = buildList {
            if (dl.peakElectricityDay != null && dl.peakElectricityKwh != null) {
                add("用电峰值日：${dl.peakElectricityDay}（${"%.1f".format(Locale.CHINA, dl.peakElectricityKwh)} 度）")
            }
            if (dl.lowestElectricityDay != null && dl.lowestElectricityKwh != null) {
                add("最省电日：${dl.lowestElectricityDay}（${"%.1f".format(Locale.CHINA, dl.lowestElectricityKwh)} 度）")
            }
            if (!dl.vacationRhythmHint.isNullOrBlank()) {
                add("离返校心跳：${dl.vacationRhythmHint}")
            }
            if (dl.expressTotalCount > 0) {
                val station = dl.topExpressStation?.let { "，常驻 $it" }.orEmpty()
                add("校园快递：记录 ${dl.expressTotalCount} 件，单日最高 ${dl.maxExpressSingleDay} 件$station")
            }
            dl.appearanceSummary?.let { ap ->
                add("美学偏好：${ap.uiThemeLabel} · ${ap.themeModeLabel}" + if (ap.hasCustomWallpaper) " · 自定义壁纸" else "")
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val hasChart = dl.electricityPoints.size >= 3
        val hasMetrics = dl.electricityTotalKwh != null
        val height = CARD_PAD_Y * 2 + 52f + (if (hasMetrics) METRIC_TO_TEXT_BASELINE else 34f) + (if (hasChart) 174f else 0f) + lines.size * 42f + 16f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("宿舍四季与生活碎片", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 28f
            if (dl.electricityTotalKwh != null) {
                drawMetricStrip(
                    canvas = canvas,
                    x = MARGIN_X + CARD_PAD_X,
                    y = y,
                    width = innerWidth,
                    items = listOf(
                        "统计期耗电" to "${"%.1f".format(Locale.CHINA, dl.electricityTotalKwh)} 度",
                        "约充满手机" to "${dl.equivalentPhoneCharges ?: 0} 次",
                        "统计天数" to "${dl.electricityDaysTracked} 天"
                    ),
                    valPaint = valPaint,
                    lblPaint = lblPaint
                )
                y += METRIC_TO_TEXT_BASELINE
            } else {
                y += 34f
            }
            if (hasChart) {
                drawElectricityBars(canvas, MARGIN_X + CARD_PAD_X, y - 18f, innerWidth, 118f, dl.electricityPoints, accent, mutedPaint)
                y += 158f
            }
            lines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildEffortBlock(
        ef: com.ahu.ahutong.data.annualreport.EffortAndGrowthCard,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint
    ): PosterBlock {
        val lines = buildList {
            if (ef.notePhotoCount > 0) {
                val top = ef.topNoteCourse?.let { "，最多《$it》(${ef.topNoteCourseCount}张)" }.orEmpty()
                add("课堂笔记板书：共拍摄 ${ef.notePhotoCount} 张$top")
                ef.firstNoteMoment?.let { add("今年第一张板书：$it") }
                ef.latestNightNoteMoment?.let { add("最晚拍板书时刻：$it") }
            }
            ef.repoDownloadSummary?.let { repo ->
                val folder = repo.topFolder?.let { "，最常翻阅 $it" }.orEmpty()
                add("资料库下载：${repo.fileCount} 份复习资料（${formatBytes(repo.totalBytes)}）$folder")
            }
            if (ef.totalWorksCount > 0) {
                add("学习通作业：已完成 ${ef.completedWorksCount}/${ef.totalWorksCount}" + (ef.avgCourseProgressPercent?.let { " · 平均章节进度 $it%" }.orEmpty()))
            }
            ef.assistantSummary?.let { ai ->
                add("安大通 AI 战友：${ai.sessionCount} 段对话 · ${ai.userMessageCount} 条提问 · ${ai.lateNightSessionCount} 次深夜陪伴")
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val height = CARD_PAD_Y * 2 + 64f + lines.size * 42f + 12f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("隐形努力与资料足迹", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 50f
            lines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildSpecialBlock(
        sp: com.ahu.ahutong.data.annualreport.SpecialMomentCard,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint
    ): PosterBlock {
        val lines = buildList {
            sp.sharedScheduleSynergy?.let { sy ->
                add("共享课表搭子：每周 ${sy.sharedFreeSlotCount} 大节共同空课 · ${sy.overlappingCourseNames.size} 门同框课")
                if (sy.overlappingCourseNames.isNotEmpty()) {
                    add("一起上过的课：${sy.overlappingCourseNames.take(4).joinToString("、")}")
                }
            }
        }.flatMap { wrapLines("· $it", innerWidth, bodyPaint, 2) }

        val height = CARD_PAD_Y * 2 + 64f + lines.size * 42f + 12f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("搭子默契卡", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 50f
            lines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
        }
    }

    private fun buildPersonaBlock(
        report: AnnualReport,
        aiPoem: String?,
        accent: Int,
        innerWidth: Float,
        titlePaint: Paint,
        bodyPaint: Paint,
        mutedPaint: Paint
    ): PosterBlock {
        val persona = report.personaCard
        val subtitleLines = wrapLines(persona.subtitle, innerWidth, bodyPaint, 2)
        val poemLines = aiPoem?.trim()?.takeIf { it.isNotEmpty() }?.let { wrapLines("「$it」", innerWidth - 44f, bodyPaint, 5) }.orEmpty()
        val poemBoxH = if (poemLines.isNotEmpty()) 52f + poemLines.size * 40f + 26f else 0f

        val height = CARD_PAD_Y * 2 + 54f + 58f + subtitleLines.size * 42f + 460f + 86f + poemBoxH + 12f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            var y = top + CARD_PAD_Y + 34f
            canvas.drawText("${report.year} 年度校园人格", MARGIN_X + CARD_PAD_X, y, titlePaint)
            y += 58f
            val personaTitlePaint = paint(50f, Color.WHITE, bold = true)
            canvas.drawText(ellipsize(persona.title, 16), MARGIN_X + CARD_PAD_X, y, personaTitlePaint)
            y += 48f
            subtitleLines.forEach { line ->
                canvas.drawText(line, MARGIN_X + CARD_PAD_X, y, bodyPaint)
                y += 42f
            }
            drawRadar(
                canvas = canvas,
                cx = WIDTH / 2f,
                cy = y + 215f,
                radius = 165f,
                values = listOf(
                    persona.radar.earlyBird,
                    persona.radar.foodieExplorer,
                    persona.radar.nightOwl,
                    persona.radar.academicDrive,
                    persona.radar.budgetMaster
                ),
                labels = listOf("早八耐力", "干饭探索", "深夜活跃", "学业推进", "精打细算"),
                accentColorInt = accent
            )
            y += 456f

            val tagBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 95) }
            val tagTextPaint = paint(28f, Color.WHITE, bold = true)
            var tx = MARGIN_X + CARD_PAD_X
            persona.tags.take(4).forEach { tag ->
                val w = tagTextPaint.measureText(tag) + 40f
                if (tx + w < WIDTH - MARGIN_X - CARD_PAD_X) {
                    canvas.drawRoundRect(RectF(tx, y - 34f, tx + w, y + 18f), 26f, 26f, tagBgPaint)
                    canvas.drawText(tag, tx + 20f, y + 2f, tagTextPaint)
                    tx += w + 16f
                }
            }
            y += 54f

            if (poemLines.isNotEmpty()) {
                val boxRect = RectF(
                    MARGIN_X + CARD_PAD_X,
                    y,
                    WIDTH - MARGIN_X - CARD_PAD_X,
                    y + poemBoxH - 12f
                )
                canvas.drawRoundRect(boxRect, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 36) })
                canvas.drawText("AI 定制年度寄语", boxRect.left + 22f, boxRect.top + 38f, mutedPaint)
                var py = boxRect.top + 82f
                poemLines.forEach { pl ->
                    canvas.drawText(pl, boxRect.left + 22f, py, bodyPaint)
                    py += 40f
                }
            }
        }
    }

    private fun buildQrFooterBlock(
        accent: Int,
        innerWidth: Float,
        subPaint: Paint,
        bodyPaint: Paint,
        mutedPaint: Paint
    ): PosterBlock {
        val qrSize = 216
        val qrBitmap = createQrBitmap(QQ_GROUP_QR_URL, qrSize)
        val height = 310f
        return PosterBlock(height) { canvas, top ->
            drawCard(canvas, top, height, accent)
            val qrLeft = MARGIN_X + CARD_PAD_X
            val qrTop = top + (height - qrSize) / 2f
            val bgRect = RectF(qrLeft - 14f, qrTop - 14f, qrLeft + qrSize + 14f, qrTop + qrSize + 14f)
            canvas.drawRoundRect(bgRect, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            if (qrBitmap != null) {
                canvas.drawBitmap(qrBitmap, qrLeft, qrTop, null)
                qrBitmap.recycle()
            }

            val textX = qrLeft + qrSize + 44f
            val textW = (MARGIN_X + CARD_PAD_X + innerWidth) - textX
            var ty = top + 74f
            canvas.drawText("扫码加入安大通官方交流群", textX, ty, subPaint)
            ty += 48f
            canvas.drawText("QQ 群号：$QQ_GROUP_NUMBER", textX, ty, paint(34f, blend(accent, Color.WHITE, 0.25f), bold = true))
            ty += 48f
            wrapLines("欢迎反馈建议、分享你的年度称号，和安大校友一起玩转安大通。", textW, bodyPaint, 2).forEach { line ->
                canvas.drawText(line, textX, ty, bodyPaint)
                ty += 38f
            }
            ty += 8f
            canvas.drawText("本报告全程在本机计算，不上传成绩与账单", textX, ty, mutedPaint)
        }
    }

    private fun createQrBitmap(content: String, sizePx: Int): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()

    private fun drawCard(canvas: Canvas, top: Float, height: Float, accent: Int) {
        val rect = RectF(MARGIN_X, top, WIDTH - MARGIN_X, top + height)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.WHITE, 19) }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = withAlpha(accent, 75)
        }
        canvas.drawRoundRect(rect, 36f, 36f, fill)
        canvas.drawRoundRect(rect, 36f, 36f, stroke)
    }

    private fun drawMetricStrip(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Float,
        items: List<Pair<String, String>>,
        valPaint: Paint,
        lblPaint: Paint
    ) {
        val gap = 16f
        val itemW = (width - gap * (items.size - 1)) / items.size.coerceAtLeast(1)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.WHITE, 16) }
        items.forEachIndexed { idx, (label, value) ->
            val left = x + idx * (itemW + gap)
            val rect = RectF(left, y, left + itemW, y + METRIC_BOX_HEIGHT)
            canvas.drawRoundRect(rect, 22f, 22f, bg)
            canvas.drawText(label, left + 18f, y + 36f, lblPaint)
            canvas.drawText(ellipsize(value, 10), left + 18f, y + 88f, valPaint)
        }
    }

    private fun drawProgressRow(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Float,
        label: String,
        valueText: String,
        fraction: Float,
        accent: Int,
        labelPaint: Paint
    ) {
        canvas.drawText(ellipsize(label, 22), x, y, paint(28f, Color.WHITE))
        val rightPaint = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(valueText, x + width, y, rightPaint)
        val barTop = y + 14f
        val barH = 14f
        canvas.drawRoundRect(
            RectF(x, barTop, x + width, barTop + barH),
            7f, 7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.WHITE, 36) }
        )
        canvas.drawRoundRect(
            RectF(x, barTop, x + width * fraction.coerceIn(0.05f, 1f), barTop + barH),
            7f, 7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blend(accent, Color.WHITE, 0.15f) }
        )
    }

    private fun drawMonthlyBars(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        points: List<MonthlySpendPoint>,
        hideMoney: Boolean,
        accent: Int,
        labelPaint: Paint
    ) {
        val maxVal = max(1L, points.maxOfOrNull { if (hideMoney) it.txnCount.toLong() else it.totalFen } ?: 1L)
        val gap = 12f
        val barW = (width - gap * (points.size - 1)) / points.size
        val centerLbl = Paint(labelPaint).apply { textAlign = Paint.Align.CENTER; textSize = 22f }
        points.forEachIndexed { idx, pt ->
            val v = if (hideMoney) pt.txnCount.toLong() else pt.totalFen
            val frac = (v.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val bh = if (v > 0) (frac * (height - 34f)).coerceAtLeast(10f) else 6f
            val left = x + idx * (barW + gap)
            val top = y + (height - 34f) - bh
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (v > 0) withAlpha(accent, (100 + 155 * frac).roundToInt()) else withAlpha(Color.WHITE, 32)
            }
            canvas.drawRoundRect(RectF(left, top, left + barW, y + height - 34f), 8f, 8f, p)
            canvas.drawText("${pt.month}", left + barW / 2f, y + height, centerLbl)
        }
    }

    private fun drawElectricityBars(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        points: List<DailyElectricityPoint>,
        accent: Int,
        labelPaint: Paint
    ) {
        val maxVal = max(0.5, points.maxOfOrNull { it.kwh } ?: 1.0)
        val gap = 10f
        val barW = (width - gap * (points.size - 1)) / points.size
        val centerLbl = Paint(labelPaint).apply { textAlign = Paint.Align.CENTER; textSize = 20f }
        points.forEachIndexed { idx, pt ->
            val frac = (pt.kwh / maxVal).toFloat().coerceIn(0f, 1f)
            val bh = (frac * (height - 32f)).coerceAtLeast(8f)
            val left = x + idx * (barW + gap)
            val top = y + (height - 32f) - bh
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, (95 + 160 * frac).roundToInt())
            }
            canvas.drawRoundRect(RectF(left, top, left + barW, y + height - 32f), 8f, 8f, p)
            if (idx == 0 || idx == points.lastIndex || idx == points.size / 2) {
                canvas.drawText(pt.dayLabel, left + barW / 2f, y + height, centerLbl)
            }
        }
    }

    private fun drawHeatmap(
        canvas: Canvas,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        weeks: List<List<Int>>,
        accent: Int
    ) {
        val cols = weeks.size.coerceAtLeast(1)
        val rows = 7
        val gap = 6f
        val cellW = (width - gap * (cols - 1)) / cols
        val cellH = (height - gap * (rows - 1)) / rows
        weeks.forEachIndexed { c, col ->
            col.take(rows).forEachIndexed { r, meals ->
                val left = x + c * (cellW + gap)
                val top = y + r * (cellH + gap)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = when {
                        meals <= 0 -> withAlpha(Color.WHITE, 26)
                        meals == 1 -> withAlpha(accent, 130)
                        else -> withAlpha(accent, 235)
                    }
                }
                canvas.drawRoundRect(RectF(left, top, left + cellW, top + cellH), 5f, 5f, p)
            }
        }
    }

    private fun drawRadar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        values: List<Float>,
        labels: List<String>,
        accentColorInt: Int
    ) {
        val count = values.size
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = withAlpha(Color.WHITE, 55)
        }
        for (ring in 1..4) {
            val r = radius * ring / 4f
            val p = Path()
            for (i in 0 until count) {
                val angle = -PI / 2 + i * 2 * PI / count
                val x = cx + r * cos(angle).toFloat()
                val y = cy + r * sin(angle).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            p.close()
            canvas.drawPath(p, gridPaint)
        }

        val dataPath = Path()
        for (i in 0 until count) {
            val angle = -PI / 2 + i * 2 * PI / count
            val r = radius * values[i].coerceIn(0.15f, 1f)
            val x = cx + r * cos(angle).toFloat()
            val y = cy + r * sin(angle).toFloat()
            if (i == 0) dataPath.moveTo(x, y) else dataPath.lineTo(x, y)
        }
        dataPath.close()

        canvas.drawPath(dataPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = withAlpha(accentColorInt, 115)
        })
        canvas.drawPath(dataPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = blend(accentColorInt, Color.WHITE, 0.35f)
        })

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(Color.WHITE, 230)
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }
        for (i in 0 until count) {
            val angle = -PI / 2 + i * 2 * PI / count
            val lx = cx + (radius + 46f) * cos(angle).toFloat()
            val ly = cy + (radius + 46f) * sin(angle).toFloat() + 10f
            canvas.drawText(labels[i], lx, ly, textPaint)
        }
    }

    /**
     * 智能词元换行：中文按字折行，但连续的 ASCII 数字、字母、小数点、冒号、横杠（如 19、3.86、2026-10-27）
     * 作为整体换行，彻底避免把数字劈成两行。
     */
    private fun wrapLines(text: String, maxWidth: Float, paint: Paint, maxLines: Int): List<String> {
        val tokens = mutableListOf<String>()
        val asciiBuf = StringBuilder()
        fun flushAscii() {
            if (asciiBuf.isNotEmpty()) {
                tokens += asciiBuf.toString()
                asciiBuf.clear()
            }
        }
        for (ch in text) {
            val keepTogether = ch in '0'..'9' || ch in 'a'..'z' || ch in 'A'..'Z' || ch in ".%-:/¥"
            if (keepTogether) {
                asciiBuf.append(ch)
            } else {
                flushAscii()
                tokens += ch.toString()
            }
        }
        flushAscii()

        val result = mutableListOf<String>()
        var current = StringBuilder()
        for (token in tokens) {
            val candidate = current.toString() + token
            if (paint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                if (result.size + 1 >= maxLines) {
                    val trimmed = current.toString().trimEnd()
                    result += (if (trimmed.length > 1) trimmed.dropLast(1) else trimmed) + "…"
                    return result
                }
                result += current.toString().trimEnd()
                current = StringBuilder(token.trimStart())
            } else {
                current.append(token)
            }
        }
        if (current.isNotEmpty()) result += current.toString().trimEnd()
        return result
    }

    private fun paint(size: Float, color: Int, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = size
        this.color = color
        if (bold) this.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun fenToYuan(fen: Long): String =
        String.format(Locale.CHINA, "%d.%02d", fen / 100, fen % 100)

    private fun fenToYuanInt(fen: Long): String =
        String.format(Locale.CHINA, "%.0f", fen / 100.0)

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(Locale.CHINA, bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> "%.1f MB".format(Locale.CHINA, bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.0f KB".format(Locale.CHINA, bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun ellipsize(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun blend(a: Int, b: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.argb(
            255,
            (Color.red(a) * inv + Color.red(b) * ratio).toInt(),
            (Color.green(a) * inv + Color.green(b) * ratio).toInt(),
            (Color.blue(a) * inv + Color.blue(b) * ratio).toInt()
        )
    }
}
