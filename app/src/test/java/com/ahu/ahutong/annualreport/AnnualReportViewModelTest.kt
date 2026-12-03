package com.ahu.ahutong.annualreport

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.annualreport.AnnualReportCapsuleStore
import com.ahu.ahutong.data.annualreport.AnnualReportDataSource
import com.ahu.ahutong.data.annualreport.AnnualReportPosterSection
import com.ahu.ahutong.data.annualreport.AnnualReportProgress
import com.ahu.ahutong.data.annualreport.AnnualReportSampleFactory
import com.ahu.ahutong.data.annualreport.AnnualReportSourceInput
import com.ahu.ahutong.ui.state.AnnualReportPageKind
import com.ahu.ahutong.ui.state.AnnualReportViewModel
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AnnualReportViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun buildsFullDynamicPagesAndSupportsQuizPrivacyAndCapsule() = runTest {
        val fakeDataSource = object : AnnualReportDataSource {
            override suspend fun collect(
                year: Int,
                forceRefresh: Boolean,
                onProgress: (AnnualReportProgress) -> Unit
            ): AhuResult<AnnualReportSourceInput> {
                onProgress(AnnualReportProgress(1, 5, "加载中"))
                return AhuResult.Success(AnnualReportSampleFactory.create(year, LocalDate.of(year, 12, 4)))
            }
        }
        val storedCapsules = mutableMapOf<Int, String>(2025 to "明年要拿国奖！")
        val fakeCapsuleStore = object : AnnualReportCapsuleStore {
            override suspend fun loadCapsule(year: Int): String? = storedCapsules[year]
            override suspend fun saveCapsule(year: Int, message: String) {
                storedCapsules[year] = message
            }
        }

        val vm = AnnualReportViewModel(fakeDataSource, fakeCapsuleStore, testDispatcher)
        advanceUntilIdle()

        val ready = assertIs<AnnualReportViewModel.UiState.Ready>(vm.state.value)
        assertTrue(AnnualReportPageKind.COVER in ready.pages)
        assertTrue(AnnualReportPageKind.QUIZ in ready.pages)
        assertTrue(AnnualReportPageKind.APP_USAGE in ready.pages)
        assertTrue(AnnualReportPageKind.CANTEEN in ready.pages)
        assertTrue(AnnualReportPageKind.TIMELINE in ready.pages)
        assertTrue(AnnualReportPageKind.PERSONA in ready.pages)
        assertTrue(AnnualReportPosterSection.ACADEMIC in ready.availablePosterSections)
        assertEquals("明年要拿国奖！", ready.lastYearCapsule)

        vm.selectQuizOption(1)
        vm.toggleHideMoney()
        vm.togglePosterSection(AnnualReportPosterSection.ACADEMIC)
        vm.saveCapsule("希望 2027 顺顺利利")
        advanceUntilIdle()

        val updated = assertIs<AnnualReportViewModel.UiState.Ready>(vm.state.value)
        assertEquals(1, updated.selectedQuizOption)
        assertTrue(updated.privacy.hideMoney)
        assertTrue(AnnualReportPosterSection.ACADEMIC in updated.excludedPosterSections)
        assertEquals("希望 2027 顺顺利利", updated.savedCapsule)
    }

    @Test
    fun exposesErrorStateWhenDataSourceFails() = runTest {
        val failingSource = object : AnnualReportDataSource {
            override suspend fun collect(
                year: Int,
                forceRefresh: Boolean,
                onProgress: (AnnualReportProgress) -> Unit
            ): AhuResult<AnnualReportSourceInput> = AhuResult.Failure(AhuError.Network)
        }
        val emptyCapsule = object : AnnualReportCapsuleStore {
            override suspend fun loadCapsule(year: Int): String? = null
            override suspend fun saveCapsule(year: Int, message: String) = Unit
        }

        val vm = AnnualReportViewModel(failingSource, emptyCapsule, testDispatcher)
        advanceUntilIdle()

        val error = assertIs<AnnualReportViewModel.UiState.Error>(vm.state.value)
        assertTrue(error.message.contains("网络"))
    }
}
