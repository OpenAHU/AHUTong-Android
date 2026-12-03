package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.grade.PredictedExam

/**
 * 个人排考为空时的预测考试。
 *
 * [visible] 只在“教务已排、个人排考未公布”且本人课表能匹配上时为真；
 * 真实排考一出现，ViewModel 会把它清回默认值。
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
