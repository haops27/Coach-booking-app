package com.veque.android.app

import com.veque.android.feature.payments.PaymentGateway
import com.veque.android.feature.payments.PaymentRepository
import com.veque.android.feature.staff_finance.StaffFinanceGateway
import com.veque.android.feature.staff_finance.StaffFinanceRepository
import com.veque.android.feature.staff_requests.StaffSeatConfirmGateway
import com.veque.android.feature.staff_requests.StaffSeatConfirmRepository
import com.veque.android.feature.staff_trips.StaffTripManagementGateway
import com.veque.android.feature.staff_trips.StaffTripManagementRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Real Hilt bindings for Phase 3 Data Layer (Dev B — Chặng 3.2). */
@Module
@InstallIn(SingletonComponent::class)
abstract class Phase3DataModule {
    @Binds
    @Singleton
    abstract fun bindPaymentGateway(impl: PaymentRepository): PaymentGateway

    @Binds
    @Singleton
    abstract fun bindStaffFinanceGateway(impl: StaffFinanceRepository): StaffFinanceGateway

    @Binds
    @Singleton
    abstract fun bindStaffTripManagementGateway(impl: StaffTripManagementRepository): StaffTripManagementGateway

    @Binds
    @Singleton
    abstract fun bindStaffSeatConfirmGateway(impl: StaffSeatConfirmRepository): StaffSeatConfirmGateway
}
