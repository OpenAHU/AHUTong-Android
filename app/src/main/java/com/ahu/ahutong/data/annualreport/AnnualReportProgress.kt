package com.ahu.ahutong.data.annualreport

import org.json.JSONArray
import org.json.JSONObject

/** 统计进度的四段，顺序固定；H5 的等待页和原生兜底页都按这个顺序画。 */
enum class AnnualReportStage(val id: String, val label: String) {
    CARD("card", "校园卡流水"),
    TIMETABLE("timetable", "课表"),
    EXAM("exam", "考试安排"),
    ATTENDANCE("attendance", "考勤记录");
}

enum class AnnualReportStageState(val id: String) {
    PENDING("pending"),
    RUNNING("running"),
    DONE("done"),
    FAILED("failed");
}

data class AnnualReportStageProgress(
    val stage: AnnualReportStage,
    val state: AnnualReportStageState = AnnualReportStageState.PENDING,
    /** 进行中已完成的份数（页或学期）；总数可知时才给，校园卡流水最多 60 页但实际页数事先不知道。 */
    val done: Int? = null,
    val total: Int? = null,
    /** 失败时给用户看的原因。 */
    val reason: String? = null,
)

/**
 * 课表只补到本学期时给用户看的原因。H5 等待页见到「登录 / 验证 / 过期」会在这一行挂出重新登录，
 * 这句话必须避开这些词。
 */
internal const val TIMETABLE_CURRENT_SEMESTER_ONLY = "只读取到当前学期课表，可能存在数据误差"

/** 一次进度快照：四段都在，顺序固定。[revision] 只用于让重试等待期间的刷新（内容不变）也能重新推送。 */
data class AnnualReportProgress(
    val stages: List<AnnualReportStageProgress>,
    val revision: Long = 0
) {

    /** 契约里 setProgress 的参数：整数和原因不可知时为 null，键总是存在。 */
    fun toJson(): JSONObject = JSONObject().put(
        "stages",
        JSONArray().also { array ->
            stages.forEach { item ->
                array.put(
                    JSONObject()
                        .put("id", item.stage.id)
                        .put("label", item.stage.label)
                        .put("state", item.state.id)
                        .put("done", item.done ?: JSONObject.NULL)
                        .put("total", item.total ?: JSONObject.NULL)
                        .put("reason", item.reason ?: JSONObject.NULL)
                )
            }
        }
    )

    companion object {
        val IDLE = AnnualReportProgress(AnnualReportStage.entries.map { AnnualReportStageProgress(it) })
    }

    /** 原生兜底页用的文字版：一段一行。 */
    fun summary(): String = stages.joinToString("\n") { item ->
        val status = when (item.state) {
            AnnualReportStageState.PENDING -> "等待"
            AnnualReportStageState.RUNNING -> when {
                item.done != null && item.total != null -> "${item.done}/${item.total}"
                item.done != null -> "第 ${item.done + 1} 页"
                else -> "进行中"
            }
            AnnualReportStageState.DONE -> "完成"
            AnnualReportStageState.FAILED -> item.reason?.let { "失败：$it" } ?: "失败"
        }
        "${item.stage.label} $status"
    }
}

/** 仓库内部用：改一段就发一次整份快照。只在取数协程里顺序调用，不加锁。 */
class AnnualReportReporter(private val emit: (AnnualReportProgress) -> Unit) {
    private val stages = AnnualReportStage.entries.associateWith { AnnualReportStageProgress(it) }.toMutableMap()
    private var revision = 0L

    fun update(
        stage: AnnualReportStage,
        state: AnnualReportStageState,
        done: Int? = null,
        total: Int? = null,
        reason: String? = null
    ) {
        stages[stage] = AnnualReportStageProgress(stage, state, done, total, reason)
        emit(snapshot())
    }

    /** 等待重试（会话冷却）期间心跳：内容不变但 revision 前进，H5 的刷新超时随之顺延。 */
    fun keepAlive(stage: AnnualReportStage?) {
        emit(snapshot())
    }

    private fun snapshot(): AnnualReportProgress {
        revision++
        return AnnualReportProgress(AnnualReportStage.entries.map(stages::getValue), revision)
    }
}
