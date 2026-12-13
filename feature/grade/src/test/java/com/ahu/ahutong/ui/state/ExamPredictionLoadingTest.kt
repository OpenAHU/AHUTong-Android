package com.ahu.ahutong.ui.state

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.grade.ExamCourseCodeSource
import com.ahu.ahutong.data.grade.ExamPredictionSnapshot
import com.ahu.ahutong.data.grade.ExamPredictionSource
import com.ahu.ahutong.data.grade.OwnCourse
import com.ahu.ahutong.data.grade.PredictedExam
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.ScheduleConfigBean
import com.ahu.ahutong.data.schedule.ScheduleReadModel
import com.ahu.ahutong.data.schedule.SemesterKey
import com.ahu.ahutong.testing.FakeExamSource
import com.ahu.ahutong.testing.FakeGradeBehavior
import com.ahu.ahutong.testing.FakeGradeSession
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule

/**
 * 预测页与正式排考解耦：不管个人考试列表里有没有未结束的考试，预测都照常给出。
 * 以前这里有一条“有未结束考试就清空预测”的规则，没排考的用户因此看不到预测。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExamPredictionLoadingTest {

    @get:Rule
    val instantTaskExecutor = InstantTaskExecutorRule()

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakePredictionSource : ExamPredictionSource {
        var fetchCount = 0

        override fun cached(): ExamPredictionSnapshot? = null

        override fun cachedAt(): Long = 0L

        override suspend fun fetch(): AhuResult<ExamPredictionSnapshot> {
            fetchCount += 1
            return AhuResult.Success(
                ExamPredictionSnapshot(
                    schemaVersion = ExamPredictionSnapshot.VERSION,
                    semester = SEMESTER.raw,
                    courses = listOf(
                        PredictedExam(
                            code = "GG61115",
                            baseCode = "GG61115",
                            name = "高等数学",
                            date = "2026-12-20",
                            start = "10:20",
                            end = "12:20"
                        )
                    )
                )
            )
        }
    }

    private class FakeScheduleReadModel : ScheduleReadModel {
        override fun canUseUndergraduateAcademics(): Boolean = true
        override fun reminderAccountKey(): String? = "2021001"
        override fun cachedSchedule(schoolTerm: String): List<Course>? = null
        override fun cachedScheduleFetchedAt(): Long? = null
        override fun schoolTermStartTime(schoolYear: String, schoolTerm: String): String? = null
        override fun currentSchoolTerm(): String = SEMESTER.raw
        override fun cachedSemesterKey(): SemesterKey = SEMESTER
        override fun cachedConfig(): ScheduleConfigBean = ScheduleConfigBean()
    }

    private class FakeCourseCodes : ExamCourseCodeSource {
        override suspend fun courses(semester: String?): List<OwnCourse> =
            listOf(OwnCourse(code = "GG61115", name = "高等数学"))
    }

    private fun exam(course: String, time: String) = Exam().apply {
        this.course = course
        this.time = time
        finished = false
    }

    private fun viewModel(exams: List<Exam>, source: FakePredictionSource) = ExamViewModel(
        FakeExamSource(exams = exams, cached = exams, cachedAtMillis = System.currentTimeMillis()),
        FakeGradeSession(),
        FakeGradeBehavior(),
        dispatcher,
        calendarSync = null,
        predictions = source,
        schedule = FakeScheduleReadModel(),
        courseCodes = FakeCourseCodes()
    )

    @Test
    fun `predictions are published while a confirmed upcoming exam exists`() = runTest(dispatcher) {
        val source = FakePredictionSource()
        val subject = viewModel(
            listOf(
                exam("高等数学(期末考试)", "2999-01-12 08:00~09:45"),
                exam("待安排的课程", "")
            ),
            source
        )

        subject.loadExam()
        advanceUntilIdle()
        subject.loadPrediction()
        advanceUntilIdle()

        assertTrue(subject.prediction.value.visible)
        assertEquals(listOf("GG61115"), subject.prediction.value.items.map { it.code })
    }

    @Test
    fun `refreshing exams later does not clear a published prediction`() = runTest(dispatcher) {
        val subject = viewModel(listOf(exam("高等数学(期末考试)", "2999-01-12 08:00~09:45")), FakePredictionSource())
        subject.loadExam()
        advanceUntilIdle()
        subject.loadPrediction()
        advanceUntilIdle()
        assertTrue(subject.prediction.value.visible)

        subject.loadExam(isRefresh = true)
        advanceUntilIdle()

        assertTrue(subject.prediction.value.visible)
        assertEquals(1, subject.data.value?.valueOrNull()?.size)
    }

    @Test
    fun `signed out or mock data keeps the prediction empty`() = runTest(dispatcher) {
        val source = FakePredictionSource()
        val subject = ExamViewModel(
            FakeExamSource(exams = emptyList(), cachedAtMillis = System.currentTimeMillis()),
            FakeGradeSession(loggedIn = false, user = null),
            FakeGradeBehavior(),
            dispatcher,
            calendarSync = null,
            predictions = source,
            schedule = FakeScheduleReadModel(),
            courseCodes = FakeCourseCodes()
        )

        subject.loadPrediction()
        advanceUntilIdle()

        assertTrue(!subject.prediction.value.visible)
        assertEquals(0, source.fetchCount)
    }

    private companion object {
        val SEMESTER = SemesterKey(raw = "2026-2027-1", schoolYear = "2026-2027", schoolTerm = "1")
    }
}
