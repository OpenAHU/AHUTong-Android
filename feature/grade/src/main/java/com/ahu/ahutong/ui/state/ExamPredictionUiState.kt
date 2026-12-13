package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.grade.PredictedExam

/**
 * 考试预测页的数据。
 *
 * [visible] 在本人课表能匹配上服务端的考试安排时为真；它与个人排考是否公布无关，
 * 已出正式安排的课程由页面按课程剔除。
 */
data class ExamPredictionUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val items: List<PredictedExam> = emptyList(),
    val windowStart: String? = null,
    val windowEnd: String? = null,
    val generatedAt: String? = null,
    val incomplete: Boolean = false
)
