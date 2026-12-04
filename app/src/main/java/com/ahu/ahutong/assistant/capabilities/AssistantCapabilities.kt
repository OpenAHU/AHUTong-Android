package com.ahu.ahutong.assistant.capabilities

import com.ahu.ahutong.assistant.AssistantCapability
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.ScheduleConfigBean
import com.ahu.ahutong.data.schoolbus.SchoolBusLine
import com.ahu.ahutong.data.schoolbus.SchoolBusPlanner

/**
 * AI 能力注册表的唯一装配点：只读能力 + 导航型动作能力。
 *
 * 这里不出现任何页面、ViewModel 或执行逻辑；删掉 AI 入口后，App 行为不变。
 */
object AssistantCapabilities {

    fun all(
        config: () -> ScheduleConfigBean?,
        cachedSchedule: () -> List<Course>?,
    ): List<AssistantCapability> = listOf(
        GetScheduleCapability(config = config, cached = cachedSchedule),
        FreeClassroomCapability(),
        GetGradesCapability(),
        GetGpaRankCapability(),
        GetExamsCapability(),
        CardBalanceCapability(),
        GetBillsCapability(),
        GetElectricityCapability(),
        GetElectricityConditionsCapability(),
        GetAttendanceCapability(),
        GetProgramCompletionCapability(),
        GetEvaluationTasksCapability(),
        GetCanteenRankingCapability(),
        GetLostFoundCapability(),
        GetNoticesCapability(),
        SearchCampusWallCapability(),
        ReadCampusTopicCapability(),
        QueryExpressPickupsCapability(),
        GetMailCapability(),
        GetPhoneBookCapability(),
        GetAssignmentsCapability(),
        GetWorkDetailCapability(),
        ConfirmHomeworkHelpCapability(),
        GetCourseTasksCapability(),
        GetWeatherCapability(),
        QuerySchoolBusCapability(load = { schoolBusLines() }),
        WebSearchCapability(),
        RechargeCardCapability(),
        RechargeElectricityCapability(),
        RechargeBathroomCapability(),
        RechargeNetworkCapability(),
        SendMailCapability(),
        PublishLostFoundCapability(),
        DeleteLostFoundCapability(),
        SwitchElectricityConditionCapability(),
        CreateCustomEventCapability(),
        SubmitEvaluationCapability(),
    ) + navigateCapabilities()

    private suspend fun schoolBusLines(): List<SchoolBusLine> =
        (AHURepository.getSchoolBus() as? AhuResult.Success)
            ?.value?.let { SchoolBusPlanner.parse(it.trips) }
            .orEmpty()
}
