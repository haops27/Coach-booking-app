package com.veque.android.feature.payments

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Allows ViewModels in Stage 3.1 to inject Optional<PaymentGateway> cleanly before
 * Dev B binds PaymentRepository in Phase3DataModule (Stage 3.2), without modifying
 * AppModule or causing missing-binding errors during parallel development.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class PaymentOptionalBindingModule {
    @BindsOptionalOf
    abstract fun bindOptionalPaymentGateway(): PaymentGateway
}
