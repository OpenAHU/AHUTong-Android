package com.ahu.ahutong.data.attendance

/** 教务考勤（kqcard）记录。抓拍照片不在模型里，也不会被请求。 */
data class AttendanceRecord(
    val courseName: String,
    val courseCode: String,
    val teacher: String,
    val room: String,
    val building: String,
    val section: String,
    val classDate: String,
    val startTime: String,
    val endTime: String,
    val punchTime: String,
    val status: AttendanceStatus,
    val canAppeal: Boolean,
    /** accountBean.bh：申诉/详情定位这条记录用。 */
    val recordId: String = "",
    /** accountBean.jtNo，如 "3-5"：申诉接口的 jc 字段。 */
    val jtNo: String = "",
    /** stuClassBean.classNo：申诉接口的 classNo 字段。 */
    val classNo: String = "",
    /** notSupportAppealReason：服务端实际塞的是「申诉截止时间:…」提示。 */
    val appealDeadline: String = ""
)

/** 网页版申诉记录（/apply/selectList 的一行）。 */
data class AttendanceAppeal(
    val bh: String,
    /** 申诉要求改成状态（正常/迟到/缺勤/请假 的 code）。 */
    val aStatus: Int,
    /** 原考勤状态 code。 */
    val status: Int,
    val remark: String,
    /** 审核结果：首字符 0 未审核 / 1 通过 / 2 不通过。 */
    val flag: String,
    val applyDate: String,
    val auditDate: String,
    val auditUser: String
) {
    val targetLabel: String get() = AttendanceStatus.of(aStatus).label
    val originalLabel: String get() = AttendanceStatus.of(status).label
    val pending: Boolean get() = flag.startsWith("0")
    val resultLabel: String get() = when (flag.firstOrNull()) {
        '0' -> "未审核"
        '1' -> "通过"
        '2' -> "不通过"
        else -> ""
    }
}

enum class AttendanceStatus(val code: Int, val label: String) {
    NORMAL(1, "正常"),
    LATE(2, "迟到"),
    ABSENT(3, "缺勤"),
    LEAVE(5, "请假"),
    OTHER(0, "其他");

    companion object {
        fun of(code: Int): AttendanceStatus = entries.firstOrNull { it.code == code } ?: OTHER
    }
}

/** 申诉时可选的「申诉状态」：与网页版下拉一致，把记录改成该状态。 */
val ATTENDANCE_APPEAL_STATUSES: List<AttendanceStatus> =
    listOf(AttendanceStatus.NORMAL, AttendanceStatus.LATE, AttendanceStatus.ABSENT, AttendanceStatus.LEAVE)

const val ATTENDANCE_APPEAL_REMARK_MAX = 100

data class AttendancePage(
    val totalCount: Int,
    val records: List<AttendanceRecord>
)

class AttendanceAuthException(message: String) : Exception(message)
class AttendanceException(message: String) : Exception(message)
