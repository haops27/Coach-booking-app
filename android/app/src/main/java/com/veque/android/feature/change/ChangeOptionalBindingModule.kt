package com.veque.android.feature.change

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Allows ViewModels in Stage 4.1 to inject Optional<ChangeGateway> cleanly before
 * Dev B binds ChangeRepository in Phase4DataModule (Stage 4.2), without modifying
 * AppModule or causing missing-binding errors during parallel development.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ChangeOptionalBindingModule {
    @BindsOptionalOf
    abstract fun bindOptionalChangeGateway(): ChangeGateway
}
