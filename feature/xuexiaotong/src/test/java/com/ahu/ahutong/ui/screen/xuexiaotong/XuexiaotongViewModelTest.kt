package com.ahu.ahutong.ui.screen.xuexiaotong

import com.ahu.ahutong.data.xuexiaotong.Course
import com.ahu.ahutong.data.xuexiaotong.CustomEvent
import com.ahu.ahutong.data.xuexiaotong.RemindSetting
import com.ahu.ahutong.data.xuexiaotong.Work
import com.ahu.ahutong.data.yuketang.RainClassroomSessionExpired
import com.ahu.ahutong.testing.FakeChaoxingReminders
import com.ahu.ahutong.testing.FakeChaoxingSession
import com.ahu.ahutong.testing.FakeChaoxingSyncService
import com.ahu.ahutong.testing.FakeChaoxingStore
import com.ahu.ahutong.testing.FakeRainClassroomSync
import kotlinx.coroutines.flow.first
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout

/**
 * 学习通 ViewModel 的契约测试：三个协作方都是 fake，因此不连学习通、不碰存储、不需要设备。
 *
 * 这里钉住的几件事在界面上看不出来：状态从存储的哪几处读、开关是不是落盘、
 * 登出后提醒要重排、同步成功要写时间戳、同步失败也不能把已排的提醒丢下。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class XuexiaotongViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        session: FakeChaoxingSession,
        store: FakeChaoxingStore,
        reminders: FakeChaoxingReminders,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        rain: FakeRainClassroomSync = FakeRainClassroomSync(),
        service: FakeChaoxingSyncService? = null
    ) = XuexiaotongViewModel(
        session,
        store,
        reminders,
        service ?: FakeChaoxingSyncService(session, store, reminders),
        rain,
        dispatcher
    )

    @Test
    fun `an early toggle applies after the saved setting is restored`() = runTest(dispatcher) {
        val store = FakeChaoxingStore(showDone = true)
        val subject = viewModel(FakeChaoxingSession(), store, FakeChaoxingReminders(), dispatcher)
        subject.toggleShowDone()
        advanceUntilIdle()
        assertFalse(subject.showDone.value)
        assertFalse(store.showDone)
    }

    @Test
    fun `toggles are persisted through the store`() = runTest(dispatcher) {
        val store = FakeChaoxingStore()
        val subject = viewModel(FakeChaoxingSession(), store, FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()

        subject.toggleShowDone()
        subject.toggleDoneGray()
        subject.toggleShowEmptyCourses()

        assertTrue(subject.showDone.value)
        assertTrue(store.showDone)
        assertTrue(subject.doneGray.value)
        assertTrue(store.doneGray)
        assertTrue(subject.showEmptyCourses.value)
        assertTrue(store.showEmptyCourses)
    }

    @Test
    fun `schedule view is persisted through the store`() = runTest(dispatcher) {
        val store = FakeChaoxingStore()
        val subject = viewModel(FakeChaoxingSession(), store, FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()

        assertEquals(ScheduleView.MONTH, subject.scheduleView.value)

        subject.setScheduleView(ScheduleView.HOMEWORK)

        assertEquals(ScheduleView.HOMEWORK, subject.scheduleView.value)
        assertEquals("homework", store.scheduleView)
    }

    @Test
    fun `schedule view is restored from the store and unknown values fall back to month`() = runTest(dispatcher) {
        val day = viewModel(FakeChaoxingSession(), FakeChaoxingStore(scheduleView = "day"), FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()
        assertEquals(ScheduleView.DAY, day.scheduleView.value)

        val bogus = viewModel(FakeChaoxingSession(), FakeChaoxingStore(scheduleView = "year"), FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()
        assertEquals(ScheduleView.MONTH, bogus.scheduleView.value)
    }

    @Test
    fun `saving the reminder setting stores it and reschedules`() = runTest(dispatcher) {
        val store = FakeChaoxingStore()
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(FakeChaoxingSession(), store, reminders, dispatcher)
        advanceUntilIdle()

        subject.saveRemind(RemindSetting(enabled = true, leadMinutes = 15, onlyTodo = false))

        assertEquals(RemindSetting(enabled = true, leadMinutes = 15, onlyTodo = false), store.savedRemindSetting)
        assertEquals(1, reminders.rescheduleCount)
    }

    @Test
    fun `logout clears the session and the login data, then re-schedules reminders`() = runTest(dispatcher) {
        val session = FakeChaoxingSession()
        val store = FakeChaoxingStore(
            works = listOf(Work(title = "作业一")),
            lastSync = 42L
        )
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(session, store, reminders, dispatcher)
        advanceUntilIdle()

        subject.logout()

        assertFalse(subject.loggedIn.value)
        assertEquals(1, session.clearSessionCount)
        assertEquals(1, store.clearLoginDataCount)
        assertEquals(1, reminders.cancelCount)
        assertEquals(1, reminders.scheduleCount)
        assertTrue(subject.works.value.isEmpty())
        assertEquals(0L, subject.lastSync.value)
    }

    @Test
    fun `a successful sync stores the works and the timestamp, then reschedules`() = runTest(dispatcher) {
        val session = FakeChaoxingSession(works = listOf(Work(title = "作业一")))
        val store = FakeChaoxingStore(courses = listOf(Course(courseId = "c1", name = "高等数学")))
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(session, store, reminders, dispatcher)
        advanceUntilIdle()

        subject.syncWorks()
        advanceUntilIdle()

        assertEquals(1, session.silentReloginCount)
        assertEquals(1, session.syncWorksCount)
        assertEquals(listOf(Work(title = "作业一")), subject.works.value)
        assertTrue(store.lastSync > 0L)
        assertEquals(1, reminders.rescheduleCount)
        assertFalse(subject.syncing.value)
    }

    @Test
    fun `a failed sync reports the message and still reschedules`() = runTest(dispatcher) {
        val session = FakeChaoxingSession(syncFailure = IllegalStateException("网络连接失败"))
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(session, FakeChaoxingStore(), reminders, dispatcher)
        advanceUntilIdle()

        subject.syncWorks()
        advanceUntilIdle()

        assertEquals("网络连接失败", subject.syncProgress.value.message)
        assertFalse(subject.syncing.value)
        // 失败也要重排：已排的提醒基于旧数据，不能就这么留着。
        assertEquals(1, reminders.rescheduleCount)
    }

    @Test
    fun `a sync without a session does nothing`() = runTest(dispatcher) {
        val session = FakeChaoxingSession(hasSession = false)
        val subject = viewModel(session, FakeChaoxingStore(), FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()

        subject.syncWorks()
        advanceUntilIdle()

        assertFalse(subject.loggedIn.value)
        assertEquals(0, session.syncWorksCount)
    }

    @Test
    fun `custom events are persisted through the store`() = runTest(dispatcher) {
        val store = FakeChaoxingStore()
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(FakeChaoxingSession(), store, reminders, dispatcher)
        advanceUntilIdle()

        subject.addCustomEvent(CustomEvent(id = "e1", title = "考试"))
        subject.toggleCustomEventDone("e1")

        assertEquals(1, store.customEvents.size)
        assertTrue(store.customEvents.single().done)
        assertEquals(2, reminders.rescheduleCount)
    }

    @Test
    fun `login goes through the session port`() = runTest(dispatcher) {
        val session = FakeChaoxingSession()
        val subject = viewModel(session, FakeChaoxingStore(), FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()

        subject.login("13800000000", "secret")

        assertEquals(listOf("13800000000" to "secret"), session.loginCalls)
    }

    @Test
    fun `a rejected login surfaces the message and changes nothing`() = runTest(dispatcher) {
        val session = FakeChaoxingSession(
            hasSession = false,
            loginFailure = IllegalStateException("账号或密码错误")
        )
        val subject = viewModel(session, FakeChaoxingStore(), FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()

        val error = assertFailsWith<IllegalStateException> {
            subject.login("13800000000", "wrong")
        }

        assertEquals("账号或密码错误", error.message)
        assertFalse(subject.loggedIn.value)
    }

    @Test
    fun `a yuketang login saves the cookie and syncs once into the shared calendar`() = runTest(dispatcher) {
        val store = FakeChaoxingStore(works = listOf(Work(title = "作业一")))
        val reminders = FakeChaoxingReminders()
        val rain = FakeRainClassroomSync(
            works = listOf(Work(workId = "ykt_1", title = "大作业", source = Work.SOURCE_YUKETANG))
        )
        val subject = viewModel(FakeChaoxingSession(), store, reminders, dispatcher, rain)
        advanceUntilIdle()

        subject.onRainClassroomLoggedIn("sessionid=abc; csrftoken=xyz")
        advanceUntilIdle()

        assertEquals("sessionid=abc; csrftoken=xyz", rain.savedCookie)
        assertEquals(1, rain.syncCount)
        assertEquals(listOf("作业一", "大作业"), subject.works.value.map { it.title })
        assertEquals(1, reminders.rescheduleCount)
        assertEquals(
            listOf("正在同步雨课堂作业", "雨课堂作业同步完成"),
            drainRainMessages(subject)
        )
    }

    @Test
    fun `a failed yuketang sync keeps the previously synced homework`() = runTest(dispatcher) {
        val old = listOf(Work(workId = "ykt_1", title = "旧作业", source = Work.SOURCE_YUKETANG))
        val rain = FakeRainClassroomSync(works = old)
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(FakeChaoxingSession(), FakeChaoxingStore(), reminders, dispatcher, rain)
        advanceUntilIdle()
        subject.onRainClassroomLoggedIn("sessionid=abc")
        advanceUntilIdle()
        assertEquals(old, subject.works.value)

        rain.failure = IllegalStateException("网络连接失败")
        subject.onRainClassroomLoggedIn("sessionid=def")
        advanceUntilIdle()

        assertEquals(old, subject.works.value)
        assertEquals(1, reminders.rescheduleCount)
        assertEquals(
            "雨课堂作业同步失败",
            drainRainMessages(subject).last()
        )
    }

    @Test
    fun `an expired yuketang session asks to log in again and keeps the cookie slot`() = runTest(dispatcher) {
        val rain = FakeRainClassroomSync(failure = RainClassroomSessionExpired())
        val subject = viewModel(
            FakeChaoxingSession(), FakeChaoxingStore(), FakeChaoxingReminders(), dispatcher, rain
        )
        advanceUntilIdle()

        subject.onRainClassroomLoggedIn("sessionid=stale")
        advanceUntilIdle()

        assertEquals(0, rain.clearSessionCount)
        assertEquals("登录已过期，请重新登录", drainRainMessages(subject).last())
    }

    @Test
    fun `clearing yuketang data drops its cookie and homework but keeps chaoxing works`() = runTest(dispatcher) {
        val store = FakeChaoxingStore(works = listOf(Work(title = "作业一")))
        val rain = FakeRainClassroomSync(
            works = listOf(Work(workId = "ykt_1", title = "大作业", source = Work.SOURCE_YUKETANG))
        )
        val reminders = FakeChaoxingReminders()
        val subject = viewModel(FakeChaoxingSession(), store, reminders, dispatcher, rain)
        advanceUntilIdle()
        subject.onRainClassroomLoggedIn("sessionid=abc")
        advanceUntilIdle()

        subject.clearRainClassroomData()
        advanceUntilIdle()

        assertEquals(1, rain.clearSessionCount)
        assertEquals(listOf("作业一"), subject.works.value.map { it.title })
        assertEquals(2, reminders.rescheduleCount)
        assertEquals("雨课堂数据已清除", drainRainMessages(subject).last())
    }

    @Test
    fun `leaving chaoxing keeps the yuketang cookie and homework`() = runTest(dispatcher) {
        val store = FakeChaoxingStore(works = listOf(Work(title = "作业一")))
        val rain = FakeRainClassroomSync(
            works = listOf(Work(workId = "ykt_1", title = "大作业", source = Work.SOURCE_YUKETANG))
        )
        val subject = viewModel(
            FakeChaoxingSession(), store, FakeChaoxingReminders(), dispatcher, rain
        )
        advanceUntilIdle()
        subject.onRainClassroomLoggedIn("sessionid=abc")
        advanceUntilIdle()

        subject.logout()
        advanceUntilIdle()

        assertEquals(0, rain.clearSessionCount)
        assertTrue(rain.hasSession)
        assertEquals(listOf("大作业"), store.rainWorks.map { it.title })
    }

    @Test
    fun `exams are kept apart from homework and cleared on logout`() = runTest(dispatcher) {
        val exam = Work(workId = "ks_1", title = "期中测试", source = Work.SOURCE_EXAM)
        val subject = viewModel(
            FakeChaoxingSession(),
            FakeChaoxingStore(works = listOf(Work(title = "作业一")), examWorks = listOf(exam)),
            FakeChaoxingReminders(),
            dispatcher
        )
        advanceUntilIdle()

        assertEquals(listOf("作业一"), subject.works.value.map { it.title })
        assertEquals(listOf("ks_1"), subject.exams.value.map { it.workId })

        subject.logout()
        assertTrue(subject.works.value.isEmpty())
        assertTrue(subject.exams.value.isEmpty())
    }

    @Test
    fun `the exam view persists like the other views`() = runTest(dispatcher) {
        val store = FakeChaoxingStore(scheduleView = "exam")
        val subject = viewModel(FakeChaoxingSession(), store, FakeChaoxingReminders(), dispatcher)
        advanceUntilIdle()
        assertEquals(ScheduleView.EXAM, subject.scheduleView.value)

        subject.setScheduleView(ScheduleView.EXAM)
        assertEquals("exam", store.scheduleView)
    }

    @Test
    fun `a running exam fetch ignores repeated taps and shows the exams once done`() = runTest(dispatcher) {
        val exam = Work(workId = "ks_1", title = "考试：期中测试", source = Work.SOURCE_EXAM)
        val session = FakeChaoxingSession(examWorks = listOf(exam))
        val gate = CompletableDeferred<Unit>()
        session.examGate = gate
        val store = FakeChaoxingStore()
        val service = FakeChaoxingSyncService(session, store, FakeChaoxingReminders())
        val subject = viewModel(session, store, FakeChaoxingReminders(), dispatcher, service = service)
        advanceUntilIdle()

        subject.syncExams()
        subject.syncExams()
        advanceUntilIdle()

        assertEquals(1, service.examSyncCount)
        assertEquals(1, session.syncExamsCount)
        assertTrue(subject.examSyncing.value)
        assertEquals("正在抓取考试...", subject.examProgress.value.message)

        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(subject.examSyncing.value)
        assertEquals(listOf("ks_1"), subject.exams.value.map { it.workId })
        assertTrue(subject.works.value.isEmpty())
    }

    /** 取空通道里已有的雨课堂提示；没有则收尾，不卡住测试的虚拟时间。 */
    private suspend fun drainRainMessages(subject: XuexiaotongViewModel): List<String> = buildList {
        while (true) {
            val message = try {
                withTimeout(1_000) { subject.rainMessages.first() }
            } catch (_: TimeoutCancellationException) {
                null
            } ?: break
            add(message)
        }
    }
}
