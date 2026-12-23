package com.veque.android.app

import com.veque.android.feature.change.ChangeGateway
import com.veque.android.feature.change.ChangeRepository
import com.veque.android.feature.staff_changes.StaffChangeGateway
import com.veque.android.feature.staff_changes.StaffChangeRepository
import com.veque.android.feature.staff_finance.StaffRefundGateway
import com.veque.android.feature.staff_finance.StaffRefundRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Real Hilt bindings for Phase 4 Data Layer (Dev B — Chặng 4.2). */
@Module
@InstallIn(SingletonComponent::class)
abstract class Phase4DataModule {
    @Binds
    @Singleton
    abstract fun bindChangeGateway(impl: ChangeRepository): ChangeGateway

    @Binds
    @Singleton
    abstract fun bindStaffChangeGateway(impl: StaffChangeRepository): StaffChangeGateway

    @Binds
    @Singleton
    abstract fun bindStaffRefundGateway(impl: StaffRefundRepository): StaffRefundGateway
}
