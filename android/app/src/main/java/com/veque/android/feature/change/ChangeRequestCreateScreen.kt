package com.veque.android.feature.change

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.core.ui.bookingStatusPresentation
import com.veque.android.feature.booking.BookingDetailDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.trips.PublicTripSummaryDto
import com.veque.android.feature.trips.TripStopDto
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChangeRequestCreateScreen(
    state: ChangeRequestCreateUiState,
    onBack: () -> Unit,
    onRetryLoad: () -> Unit,
    onOpenExistingChangeRequest: () -> Unit,
    onSelectKind: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onSelectCandidateDate: (String) -> Unit,
    onRetryCandidates: () -> Unit,
    onSelectRequestedTrip: (String?) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onCreated: (ChangeRequestDetailDto) -> Unit,
    onConsumeCreatedEvent: () -> Unit,
) {
    LaunchedEffect(state.createdChangeRequest) {
        val created = state.createdChangeRequest
        if (created != null) {
            onCreated(created)
            onConsumeCreatedEvent()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Yêu cầu đổi / hủy đơn") },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("‹ Quay lại")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
            }

            when {
                state.loading && state.booking == null -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Đang tải thông tin đơn và chính sách đổi / hủy…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                state.booking == null && state.loadError != null -> {
                    ErrorBanner(message = state.loadError)
                    OutlinedButton(
                        onClick = onRetryLoad,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Thử tải lại")
                    }
                }

                state.booking != null && !state.isBookingEligible -> {
                    val hasOpenChange = state.booking.activeChangeRequest != null
                    EmptyState(
                        title = if (hasOpenChange) {
                            "Đơn đã có đề nghị đổi / hủy đang mở"
                        } else {
                            "Đơn hiện không thể tạo đề nghị mới"
                        },
                        description = if (hasOpenChange) {
                            "Mỗi đơn chỉ có một đề nghị đổi hoặc hủy đang xử lý tại một thời điểm. Bạn có thể xem tiến độ và phương án của nhà xe ngay bây giờ."
                        } else {
                            "Chỉ đơn đang chờ xác nhận chỗ hoặc đã xác nhận chỗ mới có thể gửi đề nghị đổi chuyến hoặc hủy đơn."
                        },
                    )
                    if (hasOpenChange) {
                        OutlinedButton(
                            onClick = onOpenExistingChangeRequest,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Xem đề nghị đang mở")
                        }
                    }
                }

                state.booking != null -> {
                    // Mandatory BR01 / BR09 warning banner
                    WarningBanner(
                        message = "Gửi đề nghị chưa làm mất chỗ hiện tại và chưa hoàn tiền tự động.",
                    )

                    if (state.sendState == SendState.SENDING ||
                        state.sendState == SendState.UNKNOWN ||
                        state.sendState == SendState.FAILED
                    ) {
                        SendStateBanner(
                            sendState = state.sendState,
                            errorMessage = state.submitError,
                            onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                            onRetry = if (state.sendState == SendState.FAILED && state.canSubmit) onSubmit else null,
                        )
                    } else if (!state.submitError.isNullOrBlank()) {
                        ErrorBanner(message = state.submitError)
                    }

                    BookingPolicySummaryCard(booking = state.booking)

                    // 1. Choose request kind (CANCEL | CHANGE only)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "1. Chọn loại đề nghị",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            KindOptionCard(
                                selected = state.selectedKind == ChangeRequestCreateUiState.KIND_CANCEL,
                                title = "Hủy đơn",
                                description = "Đề nghị hủy chỗ hiện tại và nhận phương án phí giữ lại / hoàn tiền dự kiến từ nhà xe.",
                                enabled = !state.isSubmitting && state.sendState != SendState.UNKNOWN,
                                onClick = { onSelectKind(ChangeRequestCreateUiState.KIND_CANCEL) },
                            )

                            KindOptionCard(
                                selected = state.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE,
                                title = "Đổi chuyến",
                                description = "Đề nghị chuyển sang chuyến khác cùng nhà xe. Chỉ đổi chỗ sau khi bạn đồng ý phương án mới.",
                                enabled = !state.isSubmitting && state.sendState != SendState.UNKNOWN,
                                onClick = { onSelectKind(ChangeRequestCreateUiState.KIND_CHANGE) },
                            )
                        }
                    }

                    // 2. Optional candidate trip selection when CHANGE is selected
                    if (state.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE) {
                        CandidateTripsSection(
                            state = state,
                            onSelectDate = onSelectCandidateDate,
                            onRetryCandidates = onRetryCandidates,
                            onSelectTrip = onSelectRequestedTrip,
                        )
                    }

                    // 3. Mandatory reason input (5..500 chars)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (state.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE) {
                                    "3. Lý do đề nghị (bắt buộc)"
                                } else {
                                    "2. Lý do đề nghị (bắt buộc)"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            VeQueTextField(
                                value = state.reason,
                                onValueChange = onReasonChange,
                                label = "Nhập lý do đổi chuyến hoặc hủy đơn",
                                errorText = state.reasonError,
                                helperText = "Đã nhập ${state.reasonTrimmedLength}/${ChangeRequestCreateUiState.MAX_REASON_LENGTH} ký tự (tối thiểu ${ChangeRequestCreateUiState.MIN_REASON_LENGTH} ký tự).",
                                singleLine = false,
                                enabled = !state.isSubmitting && state.sendState != SendState.UNKNOWN,
                            )
                        }
                    }

                    LoadingButton(
                        label = if (state.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE) {
                            "Gửi đề nghị đổi chuyến"
                        } else {
                            "Gửi đề nghị hủy đơn"
                        },
                        loading = state.isSubmitting || state.sendState == SendState.SENDING,
                        loadingLabel = "Đang gửi đề nghị…",
                        enabled = state.canSubmit,
                        onClick = onSubmit,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun BookingPolicySummaryCard(booking: BookingDetailDto) {
    val bookingStatus = bookingStatusPresentation(booking.status, booking.confirmationCode)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Đơn ${booking.code}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusBadge(label = bookingStatus.label, tone = bookingStatus.tone)
            }

            Text(
                text = "${booking.trip.originName} → ${booking.trip.destinationName}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "${booking.trip.operatorName} · ${VeQueFormatters.formatIsoDateTimeVn(booking.trip.departureAt)} · ${booking.currentRevision.seatCount} chỗ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Đã nhận thực: ${VeQueFormatters.formatVnd(booking.moneySummary.netFundsVnd)} · Tổng phí: ${VeQueFormatters.formatVnd(booking.moneySummary.dueVnd)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            Text(
                text = "Chính sách đổi / hủy đã chốt lúc đặt",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = VeQueThemeTokens.semantic.surfaceSubtle,
            ) {
                Text(
                    text = booking.trip.changeCancelRules.ifBlank { "Chưa có mô tả chi tiết chính sách đổi / hủy." },
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun KindOptionCard(
    selected: Boolean,
    title: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        VeQueThemeTokens.semantic.borderStrong
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateTripsSection(
    state: ChangeRequestCreateUiState,
    onSelectDate: (String) -> Unit,
    onRetryCandidates: () -> Unit,
    onSelectTrip: (String?) -> Unit,
) {
    val baseDate = runCatching { LocalDate.parse(state.baseDepartureDateIso) }
        .getOrNull() ?: VeQueFormatters.todayVn()
    val dateOptions = listOf(baseDate, baseDate.plusDays(1), baseDate.plusDays(2))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "2. Chọn chuyến muốn đổi cùng nhà xe (tùy chọn)",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Chỉ hiển thị các chuyến đang mở bán thuộc ${state.booking?.trip?.operatorName.orEmpty()}. Bạn có thể bỏ trống nếu muốn nhà xe tự gợi ý.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                dateOptions.forEach { date ->
                    val iso = date.toString()
                    FilterChip(
                        selected = state.candidateDateIso == iso,
                        onClick = { onSelectDate(iso) },
                        label = { Text(VeQueFormatters.formatDateVn(date)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            if (!state.requestedTripError.isNullOrBlank()) {
                ErrorBanner(message = state.requestedTripError)
            }

            KindOptionCard(
                selected = state.requestedTripId == null,
                title = "Chưa chọn chuyến cụ thể",
                description = "Gửi đề nghị để nhà xe tư vấn và lập phương án chuyến thay thế phù hợp.",
                enabled = !state.isSubmitting && state.sendState != SendState.UNKNOWN,
                onClick = { onSelectTrip(null) },
            )

            when {
                state.loadingCandidates -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.height(20.dp))
                        Text(
                            text = "Đang tìm chuyến cùng nhà xe…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                !state.candidateError.isNullOrBlank() -> {
                    WarningBanner(message = state.candidateError)
                    OutlinedButton(
                        onClick = onRetryCandidates,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Tải lại danh sách chuyến gợi ý")
                    }
                }

                state.candidateTrips.isEmpty() -> {
                    Text(
                        text = "Không có chuyến khác đang mở bán cùng nhà xe trong ngày đã chọn. Bạn có thể đổi ngày khác hoặc gửi đề nghị không kèm chuyến cụ thể.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> {
                    state.candidateTrips.forEach { trip ->
                        KindOptionCard(
                            selected = state.requestedTripId == trip.tripId,
                            title = "${trip.code} · ${VeQueFormatters.formatIsoDateTimeVn(trip.departureAt)}",
                            description = "Còn trống ${trip.availableSeats}/${trip.sellableCapacity} chỗ · Giá cơ sở ${VeQueFormatters.formatVnd(trip.baseFareVnd)}",
                            enabled = !state.isSubmitting && state.sendState != SendState.UNKNOWN,
                            onClick = { onSelectTrip(trip.tripId) },
                        )
                    }
                }
            }
        }
    }
}

// ================= PREVIEWS (360dp · 100% & 150%) =================

private fun previewSampleState(): ChangeRequestCreateUiState {
    val pickup = TripStopDto("stop-1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức, TP.HCM", true, false, "2027-02-02T01:00:00Z")
    val dropoff = TripStopDto("stop-2", 2, "Bến xe Bắc Vinh", "TP Vinh, Nghệ An", false, true, "2027-02-03T01:00:00Z")
    val booking = BookingDetailDto(
        bookingId = "booking-preview-1",
        code = "VQ-20270202-A1B2C3",
        status = "CONFIRMED",
        luggageStatus = "ACCEPTED",
        quoteStatus = "ACCEPTED",
        confirmationCode = "CF-20270202-8K2P9Q",
        rowVersion = 4,
        trip = BookingTripSnapshotDto(
            tripId = "trip-1",
            code = "DEMO-TRIP-1",
            operatorName = "Nhà xe A (Demo)",
            operatorPhone = "0900000001",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            arrivalEstimateAt = "2027-02-03T01:00:00Z",
            tripStatus = "OPEN",
            policyId = "policy-v1",
            childRules = "Trẻ em dưới 6 tuổi ngồi cùng người lớn.",
            luggageRules = "Miễn phí 1 kiện tối đa 20kg.",
            changeCancelRules = "Báo trước 48 giờ: hỗ trợ đổi chuyến cùng nhà xe hoặc hủy đơn giữ phí 100.000 đ (dữ liệu demo).",
        ),
        currentRevision = BookingRevisionDto(
            revisionId = "rev-1",
            revisionNo = 1,
            policyId = "policy-v1",
            pickupStop = pickup,
            dropoffStop = dropoff,
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            seatCount = 2,
            passengers = listOf(PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
            luggageItems = emptyList(),
            submittedAt = "2026-12-20T08:00:00Z",
        ),
        moneySummary = MoneySummaryDto(dueVnd = 400_000L, netFundsVnd = 400_000L, remainingVnd = 0L),
        nextStepText = "Đã xác nhận chỗ.",
        fetchedAt = "2026-12-23T12:00:00Z",
    )
    return ChangeRequestCreateUiState(
        bookingId = booking.bookingId,
        booking = booking,
        selectedKind = ChangeRequestCreateUiState.KIND_CHANGE,
        reason = "Gia đình đổi lịch về quê muộn hơn 1 ngày.",
        baseDepartureDateIso = "2027-02-02",
        candidateDateIso = "2027-02-03",
        candidateTrips = listOf(
            PublicTripSummaryDto(
                tripId = "trip-2",
                code = "DEMO-TRIP-2",
                operatorId = "op-a",
                operatorName = "Nhà xe A (Demo)",
                originId = "loc-hcm",
                originName = "TP Hồ Chí Minh",
                destinationId = "loc-na",
                destinationName = "Nghệ An",
                departureAt = "2027-02-03T01:00:00Z",
                baseFareVnd = 650_000L,
                sellableCapacity = 36,
                availableSeats = 14,
                allowCashOnBoard = true,
                allowBankTransfer = true,
                prepayRequired = false,
                status = "OPEN",
                rowVersion = 1,
            ),
        ),
        fetchedAt = Instant.parse("2026-12-23T12:00:00Z"),
    )
}

@Preview(name = "ChangeRequestCreate 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "ChangeRequestCreate 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun ChangeRequestCreateScreenPreview() {
    VeQueTheme {
        ChangeRequestCreateScreen(
            state = previewSampleState(),
            onBack = {},
            onRetryLoad = {},
            onOpenExistingChangeRequest = {},
            onSelectKind = {},
            onReasonChange = {},
            onSelectCandidateDate = {},
            onRetryCandidates = {},
            onSelectRequestedTrip = {},
            onSubmit = {},
            onCheckPendingResult = {},
            onCreated = {},
            onConsumeCreatedEvent = {},
        )
    }
}
