package com.veque.android.feature.staff_finance

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Allows ViewModels in Stage 4.2 to inject Optional<StaffRefundGateway> cleanly before
 * Dev B binds StaffRefundRepository in Phase4DataModule.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class StaffRefundOptionalBindingModule {
    @BindsOptionalOf
    abstract fun bindOptionalStaffRefundGateway(): StaffRefundGateway
}
