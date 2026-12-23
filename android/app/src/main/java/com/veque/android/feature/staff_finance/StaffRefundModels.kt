package com.veque.android.feature.staff_finance

import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.change.RefundPaymentDto
import kotlinx.serialization.Serializable

/**
 * DTOs for manual refund tracking and recording (N10, SD15, AT11).
 * Strictly separated from payment_receipts and seat release logic (BR09).
 */
@Serializable
data class StaffRefundObligationItemDto(
    val obligationId: String,
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val changeRequestId: String? = null,
    val tripId: String,
    val tripCode: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val contactName: String,
    val contactPhone: String,
    val authorizedVnd: Long,
    val refundedVnd: Long,
    val refundRemainingVnd: Long,
    val status: String, // OPEN | CLOSED | VOID
    val reason: String,
    val rowVersion: Int,
    val payments: List<RefundPaymentDto> = emptyList(),
    val myPermissions: StaffPermissionsDto,
    val createdAt: String,
)

@Serializable
data class StaffRefundObligationsResponse(
    val fetchedAt: String,
    val items: List<StaffRefundObligationItemDto>,
)

@Serializable
data class RecordRefundPaymentRequest(
    val amountVnd: Long,
    val method: String, // BANK_TRANSFER | CASH
    val referenceText: String,
    val recipientName: String,
    val recipientAccount: String? = null,
    val paidAt: String,
)
