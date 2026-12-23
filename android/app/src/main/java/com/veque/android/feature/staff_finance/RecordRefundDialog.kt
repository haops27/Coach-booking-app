package com.veque.android.feature.staff_finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordRefundDialog(
    state: RecordRefundDialogState,
    sendState: SendState,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onAmountChange: (String) -> Unit,
    onMethodChange: (String) -> Unit,
    onRecipientNameChange: (String) -> Unit,
    onRecipientAccountChange: (String) -> Unit,
    onReferenceTextChange: (String) -> Unit,
    onPaidAtChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
) {
    if (!state.visible) return

    val locked = isSubmitting || sendState == SendState.SENDING || sendState == SendState.UNKNOWN

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Ghi nhận hoàn tiền · ${state.bookingCode}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InfoBanner(
                    message = "Chỉ ghi nhận sau khi nhà xe đã chi hoàn thực tế cho khách. Phần còn phải hoàn: ${VeQueFormatters.formatVnd(state.maxRemainingVnd)}.",
                )

                if (sendState == SendState.UNKNOWN || sendState == SendState.SENDING) {
                    SendStateBanner(
                        sendState = sendState,
                        errorMessage = state.submitError,
                        onCheckResult = if (sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                        onRetry = null,
                    )
                } else if (!state.submitError.isNullOrBlank()) {
                    ErrorBanner(message = state.submitError)
                }

                VeQueTextField(
                    value = state.amountVndInput,
                    onValueChange = onAmountChange,
                    label = "Số tiền đã chi hoàn (VND nguyên)",
                    enabled = !locked,
                    errorText = state.amountError,
                    helperText = state.parsedAmountVnd?.let { "Hiển thị: ${VeQueFormatters.formatVnd(it)}" },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                Text(
                    text = "Phương thức chi hoàn",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = state.method == "BANK_TRANSFER",
                        onClick = { onMethodChange("BANK_TRANSFER") },
                        enabled = !locked,
                        label = { Text("Chuyển khoản") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = state.method == "CASH",
                        onClick = { onMethodChange("CASH") },
                        enabled = !locked,
                        label = { Text("Tiền mặt") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }

                VeQueTextField(
                    value = state.recipientName,
                    onValueChange = onRecipientNameChange,
                    label = "Tên người nhận tiền hoàn (2–120 ký tự)",
                    enabled = !locked,
                    errorText = state.recipientNameError,
                )

                VeQueTextField(
                    value = state.recipientAccount,
                    onValueChange = onRecipientAccountChange,
                    label = "Số tài khoản / ngân hàng nhận (tùy chọn)",
                    enabled = !locked,
                )

                VeQueTextField(
                    value = state.referenceText,
                    onValueChange = onReferenceTextChange,
                    label = "Mã tham chiếu chi hoàn (2–120 ký tự)",
                    enabled = !locked,
                    errorText = state.referenceError,
                    helperText = "${state.referenceText.trim().length}/${StaffRefundUiState.MAX_TEXT_LENGTH} ký tự",
                )

                VeQueTextField(
                    value = state.paidAtVnInput,
                    onValueChange = onPaidAtChange,
                    label = "Thời điểm chi hoàn (24h · giờ Việt Nam)",
                    enabled = !locked,
                    errorText = state.paidAtError,
                    helperText = "Định dạng dd/MM/yyyy HH:mm (giờ Việt Nam)",
                )
            }
        },
        confirmButton = {
            LoadingButton(
                label = "Lưu phiếu chi hoàn",
                loading = isSubmitting || sendState == SendState.SENDING,
                loadingLabel = "Đang lưu…",
                enabled = !locked,
                onClick = onSubmit,
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Đóng")
            }
        },
    )
}

@Preview(name = "RecordRefundDialog DuplicateRef 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "RecordRefundDialog DuplicateRef 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun RecordRefundDialogDuplicateRefPreview() {
    VeQueTheme {
        RecordRefundDialog(
            state = RecordRefundDialogState(
                visible = true,
                obligationId = "ob-1",
                bookingCode = "VQ-20270202-A1B2C3",
                maxRemainingVnd = 300_000L,
                amountVndInput = "300000",
                method = "BANK_TRANSFER",
                recipientName = "Nguyễn Thị Hương",
                recipientAccount = "1234567890",
                referenceText = "VCB HOAN TIEN 231226 001",
                paidAtVnInput = "23/12/2026 19:20",
                referenceError = "Mã tham chiếu chi hoàn này đã được ghi nhận trước đó trong cùng nhà xe và phương thức.",
                submitError = "Mã tham chiếu chi hoàn này đã được ghi nhận trước đó trong cùng nhà xe và phương thức.",
            ),
            sendState = SendState.FAILED,
            isSubmitting = false,
            onDismiss = {},
            onAmountChange = {},
            onMethodChange = {},
            onRecipientNameChange = {},
            onRecipientAccountChange = {},
            onReferenceTextChange = {},
            onPaidAtChange = {},
            onSubmit = {},
            onCheckPendingResult = {},
        )
    }
}
