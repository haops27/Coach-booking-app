package com.veque.android.feature.staff_changes

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Allows ViewModels in Stage 4.2 to inject Optional<StaffChangeGateway> cleanly before
 * Dev B binds StaffChangeRepository in Phase4DataModule, avoiding missing-binding errors
 * during parallel UI development.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class StaffChangeOptionalBindingModule {
    @BindsOptionalOf
    abstract fun bindOptionalStaffChangeGateway(): StaffChangeGateway
}
