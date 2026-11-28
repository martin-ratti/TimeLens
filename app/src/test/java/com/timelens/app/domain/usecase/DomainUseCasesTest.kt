package com.timelens.app.domain.usecase

import com.timelens.app.domain.model.DaySummary
import com.timelens.app.fakes.FakeUsageRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class DomainUseCasesTest {

    private lateinit var fakeRepository: FakeUsageRepository

    @Before
    fun setUp() {
        fakeRepository = FakeUsageRepository()
    }

    @Test
    fun `GetDailySummaryUseCase returns today summary from repository`() = runTest {
        val expected = DaySummary(
            date = LocalDate.now(),
            totalScreenTimeMs = 4500000L,
            totalUnlocks = 33,
            topApps = emptyList(),
            longestSession = null,
            peakHour = 18,
            productiveHour = 11,
            totalSessions = 14
        )
        fakeRepository.todaySummary = expected

        val useCase = GetDailySummaryUseCase(fakeRepository)
        val result = useCase()

        assertEquals(expected, result)
        assertEquals(4500000L, result.totalScreenTimeMs)
        assertEquals(33, result.totalUnlocks)
        assertEquals(11, result.productiveHour)
    }

    @Test
    fun `CheckUsagePermissionUseCase delegates to repository permission check`() {
        val useCase = CheckUsagePermissionUseCase(fakeRepository)

        fakeRepository.hasPermission = true
        assertTrue(useCase())

        fakeRepository.hasPermission = false
        assertFalse(useCase())
    }
}
