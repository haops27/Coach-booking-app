package com.veque.android.app

import com.veque.android.feature.booking.BookingGateway
import com.veque.android.feature.booking.BookingRepository
import com.veque.android.feature.staff_requests.StaffRequestGateway
import com.veque.android.feature.staff_requests.StaffRequestRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Real Hilt bindings for Phase 2 Data Layer (Dev B — Chặng 2.2). */
@Module
@InstallIn(SingletonComponent::class)
abstract class Phase2DataModule {
    @Binds
    @Singleton
    abstract fun bindBookingGateway(impl: BookingRepository): BookingGateway

    @Binds
    @Singleton
    abstract fun bindStaffRequestGateway(impl: StaffRequestRepository): StaffRequestGateway
}
