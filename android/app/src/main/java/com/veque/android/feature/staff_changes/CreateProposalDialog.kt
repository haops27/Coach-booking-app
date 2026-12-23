package com.veque.android.feature.staff_changes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateProposalDialog(
    state: CreateProposalDialogState,
    isSubmitting: Boolean,
    canSubmit: Boolean = true,
    onDismiss: () -> Unit,
    onFeeChange: (String) -> Unit,
    onTermsChange: (String) -> Unit,
    onSelectCandidate: (ReplacementBookingCandidate) -> Unit,
    onReplacementBookingIdChange: (String) -> Unit,
    onReplacementQuoteIdChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val title = when {
        state.isOperatorCancel -> "Lập phương án hoàn 100%"
        state.isChangeKind -> "Lập phương án đổi chuyến"
        else -> "Lập phương án hủy đơn"
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.submitError.isNullOrBlank()) {
                    ErrorBanner(message = state.submitError)
                }

                if (state.isOperatorCancel) {
                    InfoBanner(
                        message = "Nhà xe chủ động hủy chuyến: phí giữ lại cố định 0 đ, hoàn đủ 100% số tiền khách đã thanh toán thực tế.",
                    )
                }

                VeQueTextField(
                    value = if (state.isOperatorCancel) "0" else state.cancellationFeeInput,
                    onValueChange = onFeeChange,
                    label = "Phí hủy / đổi giữ lại (VND nguyên)",
                    enabled = !state.isOperatorCancel && !isSubmitting,
                    errorText = state.cancellationFeeError,
                    helperText = "Hiển thị: ${VeQueFormatters.formatVnd(state.parsedFeeVnd)}",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                if (state.isChangeKind) {
                    Text(
                        text = "Chọn đơn thay thế cùng khách / cùng nhà xe",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )

                    if (!state.replacementError.isNullOrBlank()) {
                        ErrorBanner(message = state.replacementError)
                    }

                    if (state.loadingReplacements) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.heightIn(max = 20.dp))
                            Text(
                                text = "Đang tìm đơn thay thế đủ điều kiện…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else if (state.replacementCandidates.isNotEmpty()) {
                        state.replacementCandidates.forEach { cand ->
                            val selected = cand.bookingId == state.selectedReplacementBookingId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = !isSubmitting, role = Role.RadioButton) {
                                        onSelectCandidate(cand)
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    VeQueThemeTokens.semantic.surfaceSubtle
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else VeQueThemeTokens.semantic.borderDefault,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "${cand.bookingCode} · ${cand.tripCode}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(cand.departureAt)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "Tổng báo giá: ${VeQueFormatters.formatVnd(cand.quoteTotalVnd)} · Đã thu sẵn: ${VeQueFormatters.formatVnd(cand.netFundsVnd)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Chưa tìm thấy đơn thay thế chờ xác nhận tự động. Bạn có thể nhập trực tiếp mã đơn thay thế và mã báo giá đã đồng ý.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    VeQueTextField(
                        value = state.selectedReplacementBookingId,
                        onValueChange = onReplacementBookingIdChange,
                        label = "Mã đơn thay thế",
                        enabled = !isSubmitting,
                    )
                    VeQueTextField(
                        value = state.selectedReplacementQuoteId,
                        onValueChange = onReplacementQuoteIdChange,
                        label = "Mã báo giá đã đồng ý của đơn thay thế",
                        enabled = !isSubmitting,
                    )
                }

                // Money impact preview
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = VeQueThemeTokens.semantic.surfaceSubtle,
                    border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Xem trước tác động tiền (VND nguyên)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        PreviewMoneyLine("Đã nhận thực đơn gốc", VeQueFormatters.formatVnd(state.netFundsOldVnd))
                        PreviewMoneyLine("Phí giữ lại", VeQueFormatters.formatVnd(state.parsedFeeVnd))
                        if (state.isChangeKind) {
                            PreviewMoneyLine("Dự kiến chuyển sang đơn mới", VeQueFormatters.formatVnd(state.estimatedTransferVnd))
                        }
                        HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                        PreviewMoneyLine(
                            label = if (state.isChangeKind) "Phần dư mở nghĩa vụ hoàn" else "Dự kiến mở nghĩa vụ hoàn",
                            value = VeQueFormatters.formatVnd(state.estimatedRefundVnd),
                            highlight = true,
                        )
                        if (state.isOperatorCancel) {
                            Text(
                                text = "Lưu ý: Nghĩa vụ hoàn tiền đã được mở sẵn khi nhà xe hủy chuyến (dự kiến hoàn bổ sung từ phương án này là 0 đ, hệ thống tái sử dụng nghĩa vụ hiện có).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                VeQueTextField(
                    value = state.terms,
                    onValueChange = onTermsChange,
                    label = "Điều khoản áp dụng gửi khách (5–1000 ký tự)",
                    enabled = !isSubmitting,
                    errorText = state.termsError,
                    helperText = "Đã nhập ${state.terms.trim().length}/${StaffChangeDetailUiState.MAX_TERMS_LENGTH} ký tự.",
                    singleLine = false,
                )
            }
        },
        confirmButton = {
            LoadingButton(
                label = "Gửi phương án cho khách",
                loading = isSubmitting,
                loadingLabel = "Đang gửi…",
                enabled = canSubmit && !isSubmitting,
                onClick = onSubmit,
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Hủy")
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewMoneyLine(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Preview(name = "CreateProposalDialog 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "CreateProposalDialog 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun CreateProposalDialogPreview() {
    val cand = ReplacementBookingCandidate(
        bookingId = "b-repl-1",
        bookingCode = "VQ-20270203-M9N8P7",
        tripCode = "DEMO-TRIP-2",
        departureAt = "2027-02-03T01:00:00Z",
        contactName = "Nguyễn Thị Hương",
        quoteId = "q-repl-1",
        quoteTotalVnd = 1_000_000L,
        quotePrepayVnd = 300_000L,
        netFundsVnd = 600_000L,
    )
    VeQueTheme {
        CreateProposalDialog(
            state = CreateProposalDialogState(
                visible = true,
                isOperatorCancel = false,
                isChangeKind = true,
                netFundsOldVnd = 1_000_000L,
                cancellationFeeInput = "100000",
                terms = "Giữ phí đổi 100.000 đ, chuyển tối đa phần còn thiếu sang đơn thay thế và mở nghĩa vụ hoàn phần dư.",
                replacementCandidates = listOf(cand),
                selectedReplacementBookingId = cand.bookingId,
                selectedReplacementQuoteId = cand.quoteId,
            ),
            isSubmitting = false,
            onDismiss = {},
            onFeeChange = {},
            onTermsChange = {},
            onSelectCandidate = {},
            onReplacementBookingIdChange = {},
            onReplacementQuoteIdChange = {},
            onSubmit = {},
        )
    }
}
