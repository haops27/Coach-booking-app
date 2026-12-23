package com.veque.android.feature.staff_finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

data class RecordReceiptDialogState(
    val visible: Boolean = false,
    val bookingId: String = "",
    val bookingCode: String = "",
    val claimId: String? = null,
    val amountVndInput: String = "",
    val method: String = "BANK_TRANSFER", // BANK_TRANSFER | CASH
    val referenceText: String = "",
    val receivedAtVnInput: String = "",
    val amountError: String? = null,
    val referenceError: String? = null,
    val receivedAtError: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val submitError: String? = null,
    val submitErrorCode: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val infoMessage: String? = null,
) {
    val canSubmit: Boolean
        get() = visible &&
            bookingId.isNotBlank() &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN
}

data class ReceiptValidationResult(
    val request: RecordPaymentReceiptRequest? = null,
    val amountError: String? = null,
    val referenceError: String? = null,
    val receivedAtError: String? = null,
)

object StaffFinanceValidator {
    const val REFERENCE_MIN_LENGTH = 2
    const val REFERENCE_MAX_LENGTH = 120
    const val REVIEW_NOTE_MIN_LENGTH = 2
    const val REVIEW_NOTE_MAX_LENGTH = 300
    private val VALID_METHODS = setOf("BANK_TRANSFER", "CASH")
    private val VALID_REVIEW_DECISIONS = setOf("NEEDS_REVIEW", "REJECTED")

    private val vnInputFormatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd/MM/uuuu HH:mm", Locale.forLanguageTag("vi-VN"))
        .withResolverStyle(ResolverStyle.STRICT)

    fun formatCurrentVnInput(now: Instant = Instant.now()): String =
        vnInputFormatter.format(now.atZone(VeQueFormatters.vietnamZone))

    fun formatIsoToVnInput(isoUtc: String?, fallbackNow: Instant = Instant.now()): String {
        val instant = VeQueFormatters.parseIsoInstant(isoUtc) ?: fallbackNow
        return vnInputFormatter.format(instant.atZone(VeQueFormatters.vietnamZone))
    }

    fun parseVnInputToUtcIso(raw: String): Pair<String?, String?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return null to "Vui lòng nhập thời điểm thực nhận theo giờ Việt Nam (dd/MM/yyyy HH:mm)."
        }
        val parsed = runCatching { LocalDateTime.parse(trimmed, vnInputFormatter) }.getOrNull()
            ?: return null to "Định dạng thời gian không hợp lệ. Dùng 24h giờ VN, ví dụ 22/12/2026 15:30."
        return parsed.atZone(VeQueFormatters.vietnamZone).toInstant().toString() to null
    }

    fun validateReceipt(
        claimId: String?,
        amountVndInput: String,
        method: String,
        referenceText: String,
        receivedAtVnInput: String,
    ): ReceiptValidationResult {
        val parsedAmount = amountVndInput.trim().toLongOrNull()
        val amountError = when {
            amountVndInput.isBlank() -> "Vui lòng nhập số tiền thực nhận (VND nguyên)."
            parsedAmount == null -> "Số tiền phải là số nguyên VND hợp lệ."
            parsedAmount <= 0L -> "Số tiền thực nhận phải lớn hơn 0 đ."
            else -> null
        }

        val trimmedRef = referenceText.trim()
        val refError = when {
            trimmedRef.length < REFERENCE_MIN_LENGTH ->
                "Mã tham chiếu đối chiếu phải từ $REFERENCE_MIN_LENGTH đến $REFERENCE_MAX_LENGTH ký tự."
            trimmedRef.length > REFERENCE_MAX_LENGTH ->
                "Mã tham chiếu đối chiếu không vượt quá $REFERENCE_MAX_LENGTH ký tự."
            else -> null
        }

        val (utcIso, timeError) = parseVnInputToUtcIso(receivedAtVnInput)
        val safeMethod = if (method in VALID_METHODS) method else "BANK_TRANSFER"

        if (amountError != null || refError != null || timeError != null || parsedAmount == null || utcIso == null) {
            return ReceiptValidationResult(
                request = null,
                amountError = amountError,
                referenceError = refError,
                receivedAtError = timeError,
            )
        }

        return ReceiptValidationResult(
            request = RecordPaymentReceiptRequest(
                claimId = claimId,
                amountVnd = parsedAmount,
                method = safeMethod,
                referenceText = trimmedRef,
                receivedAt = utcIso,
            ),
        )
    }

    fun validateReviewNote(decision: String, reviewNote: String): Pair<ReviewPaymentClaimRequest?, String?> {
        if (decision !in VALID_REVIEW_DECISIONS) {
            return null to "Quyết định đối soát không hợp lệ."
        }
        val trimmed = reviewNote.trim()
        if (trimmed.length !in REVIEW_NOTE_MIN_LENGTH..REVIEW_NOTE_MAX_LENGTH) {
            return null to "Bắt buộc nhập ghi chú phản hồi từ $REVIEW_NOTE_MIN_LENGTH đến $REVIEW_NOTE_MAX_LENGTH ký tự."
        }
        return ReviewPaymentClaimRequest(decision = decision, reviewNote = trimmed) to null
    }

    fun formatBusinessRuleMessage(code: String, fallbackMessage: String): String = when (code) {
        "DUPLICATE_PAYMENT_REFERENCE" ->
            "Mã tham chiếu giao dịch đã tồn tại (chống cộng tiền 2 lần). Vui lòng đối chiếu lại sao kê trước khi ghi nhận. ($fallbackMessage)"
        "CLAIM_ALREADY_MATCHED" ->
            "Khai báo này đã được đối soát khớp trước đó. ($fallbackMessage)"
        "CLAIM_NOT_REVIEWABLE" ->
            "Khai báo hiện không ở trạng thái cho phép đối soát hoặc ghi nhận. ($fallbackMessage)"
        else -> fallbackMessage
    }
}

@Composable
fun RecordReceiptDialog(
    state: RecordReceiptDialogState,
    onDismiss: () -> Unit,
    onAmountChange: (String) -> Unit,
    onMethodChange: (String) -> Unit,
    onReferenceChange: (String) -> Unit,
    onReceivedAtChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
) {
    if (!state.visible) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            RecordReceiptDialogContent(
                state = state,
                onDismiss = onDismiss,
                onAmountChange = onAmountChange,
                onMethodChange = onMethodChange,
                onReferenceChange = onReferenceChange,
                onReceivedAtChange = onReceivedAtChange,
                onSubmit = onSubmit,
                onCheckPendingResult = onCheckPendingResult,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordReceiptDialogContent(
    state: RecordReceiptDialogState,
    onDismiss: () -> Unit,
    onAmountChange: (String) -> Unit,
    onMethodChange: (String) -> Unit,
    onReferenceChange: (String) -> Unit,
    onReceivedAtChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val inputsEnabled = state.sendState != SendState.SENDING && state.sendState != SendState.UNKNOWN
    val isFromClaim = !state.claimId.isNullOrBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (isFromClaim) {
                "Xác nhận thực nhận · ${state.bookingCode}"
            } else {
                "Ghi thu tiền trực tiếp · ${state.bookingCode}"
            },
            style = MaterialTheme.typography.titleLarge,
        )

        InfoBanner(
            message = "Thao tác này ghi phiếu thu thực nhận vào sổ (append-only) và không tự xác nhận chỗ (bước N06/N07 thực hiện riêng).",
        )

        if (state.sendState == SendState.UNKNOWN) {
            SendStateBanner(
                sendState = SendState.UNKNOWN,
                errorMessage = state.submitError,
                onCheckResult = onCheckPendingResult,
            )
        } else if (!state.submitError.isNullOrBlank()) {
            ErrorBanner(state.submitError)
        }

        state.infoMessage?.let { InfoBanner(it) }

        Text("Phương thức thu tiền", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.method == "BANK_TRANSFER",
                onClick = { onMethodChange("BANK_TRANSFER") },
                label = { Text("Chuyển khoản") },
                enabled = inputsEnabled,
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = state.method == "CASH",
                onClick = { onMethodChange("CASH") },
                label = { Text("Tiền mặt") },
                enabled = inputsEnabled,
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }

        val amountPreview = state.amountVndInput.trim().toLongOrNull()
        VeQueTextField(
            value = state.amountVndInput,
            onValueChange = { raw -> onAmountChange(raw.filter(Char::isDigit)) },
            label = "Số tiền thực nhận (VND nguyên)",
            errorText = state.amountError,
            helperText = if (amountPreview != null && amountPreview > 0L) {
                "Hiển thị: ${VeQueFormatters.formatVnd(amountPreview)}"
            } else {
                "Số nguyên VND (> 0), không dùng số thập phân."
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = inputsEnabled,
        )

        VeQueTextField(
            value = state.referenceText,
            onValueChange = { next ->
                if (next.length <= StaffFinanceValidator.REFERENCE_MAX_LENGTH + 10) {
                    onReferenceChange(next)
                }
            },
            label = "Mã tham chiếu đối chiếu (2–120 ký tự)",
            singleLine = false,
            errorText = state.referenceError,
            helperText = "${state.referenceText.trim().length} / ${StaffFinanceValidator.REFERENCE_MAX_LENGTH} ký tự (chống trùng theo nhà xe & phương thức).",
            enabled = inputsEnabled,
        )

        VeQueTextField(
            value = state.receivedAtVnInput,
            onValueChange = onReceivedAtChange,
            label = "Thời điểm thực nhận (24h · giờ VN)",
            errorText = state.receivedAtError,
            helperText = "Định dạng dd/MM/yyyy HH:mm (Asia/Ho_Chi_Minh). Tự đổi sang UTC khi gửi.",
            enabled = inputsEnabled,
        )

        LoadingButton(
            label = "Lưu phiếu thu thực nhận",
            loading = state.sendState == SendState.SENDING,
            loadingLabel = "Đang ghi nhận phiếu thu…",
            enabled = state.canSubmit,
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("Đóng")
        }
    }
}

@Preview(name = "RecordReceiptDialog Normal 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "RecordReceiptDialog Normal 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun RecordReceiptDialogNormalPreview() {
    VeQueTheme {
        RecordReceiptDialogContent(
            state = RecordReceiptDialogState(
                visible = true,
                bookingId = "b-1",
                bookingCode = "VQ-20270202-A1B2C3",
                claimId = "claim-1",
                amountVndInput = "100000",
                method = "BANK_TRANSFER",
                referenceText = "VCB 221226 DEMO 001",
                receivedAtVnInput = "22/12/2026 22:30",
            ),
            onDismiss = {},
            onAmountChange = {},
            onMethodChange = {},
            onReferenceChange = {},
            onReceivedAtChange = {},
            onSubmit = {},
            onCheckPendingResult = {},
        )
    }
}

@Preview(name = "RecordReceiptDialog 409 Duplicate 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "RecordReceiptDialog 409 Duplicate 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun RecordReceiptDialogDuplicateRefPreview() {
    VeQueTheme {
        RecordReceiptDialogContent(
            state = RecordReceiptDialogState(
                visible = true,
                bookingId = "b-1",
                bookingCode = "VQ-20270202-A1B2C3",
                claimId = "claim-1",
                amountVndInput = "100000",
                method = "BANK_TRANSFER",
                referenceText = "VCB 221226 DEMO 001",
                receivedAtVnInput = "22/12/2026 22:30",
                sendState = SendState.FAILED,
                submitErrorCode = "DUPLICATE_PAYMENT_REFERENCE",
                submitError = StaffFinanceValidator.formatBusinessRuleMessage(
                    "DUPLICATE_PAYMENT_REFERENCE",
                    "Mã giao dịch VCB 221226 DEMO 001 đã được ghi nhận trước đó.",
                ),
            ),
            onDismiss = {},
            onAmountChange = {},
            onMethodChange = {},
            onReferenceChange = {},
            onReceivedAtChange = {},
            onSubmit = {},
            onCheckPendingResult = {},
        )
    }
}
