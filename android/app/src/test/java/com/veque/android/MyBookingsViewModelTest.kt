package com.veque.android

import com.veque.android.core.network.AppError
import com.veque.android.feature.booking.BookingBucketFilter
import com.veque.android.feature.booking.FakeBookingGateway
import com.veque.android.feature.booking.MyBookingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MyBookingsViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun switchesThreeBucketsAndFiltersAccurately() = runTest {
        val gateway = FakeBookingGateway()
        val vm = MyBookingsViewModel(gateway)

        vm.load(BookingBucketFilter.ACTIVE)
        advanceUntilIdle()
        assertEquals(BookingBucketFilter.ACTIVE, vm.state.value.selectedBucket)
        assertTrue(vm.state.value.items.isNotEmpty())
        assertTrue(vm.state.value.items.all { it.status in setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER", "WAITING_CONFIRMATION") })
        assertTrue(vm.state.value.items.all { it.confirmationCode == null })

        vm.selectBucket(BookingBucketFilter.CONFIRMED)
        advanceUntilIdle()
        assertEquals(BookingBucketFilter.CONFIRMED, vm.state.value.selectedBucket)
        assertTrue(vm.state.value.items.all { it.status == "CONFIRMED" })
        assertTrue(vm.state.value.items.all { !it.confirmationCode.isNullOrBlank() })

        vm.selectBucket(BookingBucketFilter.HISTORY)
        advanceUntilIdle()
        assertEquals(BookingBucketFilter.HISTORY, vm.state.value.selectedBucket)
        assertTrue(vm.state.value.items.all { it.status in setOf("REJECTED", "CANCELLED", "COMPLETED") })
    }

    @Test
    fun showsUnknownPendingOperationBannerAndReconcilesToBooking() = runTest {
        val gateway = FakeBookingGateway()
        gateway.seedUnknownPendingOperation(
            clientKey = "91000000-0000-4000-8000-000000000055",
            resolvedBookingId = FakeBookingGateway.BOOKING_ID_PENDING,
        )
        val vm = MyBookingsViewModel(gateway)

        vm.load()
        advanceUntilIdle()

        assertEquals(1, vm.state.value.unknownOperations.size)
        val pending = vm.state.value.unknownOperations.first()

        vm.reconcileOperation(pending)
        advanceUntilIdle()

        assertTrue(vm.state.value.unknownOperations.isEmpty())
        assertEquals(FakeBookingGateway.BOOKING_ID_PENDING, vm.state.value.openBookingIdEvent)
        assertNotNull(vm.state.value.reconcileMessage)
    }

    @Test
    fun handlesOfflineFetchedAtAndErrorStates() = runTest {
        val gateway = FakeBookingGateway()
        gateway.simulateOffline = true
        val vm = MyBookingsViewModel(gateway)

        vm.load()
        advanceUntilIdle()

        assertTrue(vm.state.value.isOffline)
        assertEquals(Instant.ofEpochMilli(FakeBookingGateway.DEFAULT_FETCHED_AT_MILLIS), vm.state.value.fetchedAt)
        assertTrue(vm.state.value.items.isNotEmpty())

        // Error state
        gateway.simulateOffline = false
        gateway.simulatedError = AppError.ServerFailure("Máy chủ tạm thời gián đoạn.")
        vm.refresh()
        advanceUntilIdle()

        assertFalse(vm.state.value.isOffline)
        assertEquals("Máy chủ tạm thời gián đoạn.", vm.state.value.error)

        // Recovery
        gateway.simulatedError = null
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
    }

    @Test
    fun clearForSessionChangeImmediatelyClearsItemsAndPendingOperations() = runTest {
        val gateway = FakeBookingGateway()
        gateway.seedUnknownPendingOperation(
            clientKey = "91000000-0000-4000-8000-000000000066",
            resolvedBookingId = FakeBookingGateway.BOOKING_ID_PENDING,
        )
        val vm = MyBookingsViewModel(gateway)

        vm.load()
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isNotEmpty())
        assertEquals(1, vm.state.value.unknownOperations.size)

        vm.clearForSessionChange()

        assertTrue(vm.state.value.items.isEmpty())
        assertTrue(vm.state.value.unknownOperations.isEmpty())
        assertNull(vm.state.value.fetchedAt)
        assertNull(vm.state.value.error)
    }
}
