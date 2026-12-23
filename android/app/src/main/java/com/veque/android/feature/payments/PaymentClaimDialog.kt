package com.veque.android.feature.payments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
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
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.feature.booking.MoneySummaryDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

data class PayeeSnapshotInfo(
    val payeeName: String? = null,
    val payeeAccount: String? = null,
    val bankName: String? = null,
) {
    val hasAnyInfo: Boolean
        get() = !payeeName.isNullOrBlank() || !payeeAccount.isNullOrBlank() || !bankName.isNullOrBlank()
}

data class PaymentClaimDialogState(
    val isOpen: Boolean = false,
    val loadingPayments: Boolean = false,
    val loadError: String? = null,
    val payments: BookingPaymentsDto? = null,
    val payeeInfo: PayeeSnapshotInfo = PayeeSnapshotInfo(),
    val claimedVndInput: String = "",
    val claimedVndError: String? = null,
    val claimedPaidAtVnInput: String = "",
    val claimedPaidAtError: String? = null,
    val referenceText: String = "",
    val referenceTextError: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val submitError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val infoMessage: String? = null,
) {
    val canSubmit: Boolean
        get() = payments?.allowBankTransfer == true &&
            !loadingPayments &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN
}

data class PaymentClaimValidationResult(
    val request: CreatePaymentClaimRequest? = null,
    val claimedVndError: String? = null,
    val claimedPaidAtError: String? = null,
    val referenceTextError: String? = null,
)

object PaymentClaimValidator {
    const val REFERENCE_MIN_LENGTH = 2
    const val REFERENCE_MAX_LENGTH = 120
    private const val MAX_FUTURE_DRIFT_SECONDS = 600L

    private val vnInputFormatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd/MM/uuuu HH:mm", Locale.forLanguageTag("vi-VN"))
        .withResolverStyle(ResolverStyle.STRICT)

    fun extractPayeeInfo(snapshot: JsonObject): PayeeSnapshotInfo = PayeeSnapshotInfo(
        payeeName = (snapshot["payeeName"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
        payeeAccount = (snapshot["payeeAccount"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
        bankName = (snapshot["bankName"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
    )

    fun formatCurrentVnInput(now: Instant = Instant.now()): String =
        vnInputFormatter.format(now.atZone(VeQueFormatters.vietnamZone))

    fun parseVnInputToUtcIso(raw: String, now: Instant = Instant.now()): Pair<String?, String?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return null to "Vui lòng nhập thời điểm chuyển tiền theo giờ Việt Nam (dd/MM/yyyy HH:mm)."
        }
        val parsedLocal = runCatching { LocalDateTime.parse(trimmed, vnInputFormatter) }.getOrNull()
            ?: return null to "Định dạng thời gian không hợp lệ. Dùng 24h giờ VN, ví dụ 22/12/2026 15:30."
        val instant = parsedLocal.atZone(VeQueFormatters.vietnamZone).toInstant()
        if (instant.isAfter(now.plusSeconds(MAX_FUTURE_DRIFT_SECONDS))) {
            return null to "Thời điểm chuyển tiền không được vượt quá hiện tại quá 10 phút."
        }
        return instant.toString() to null
    }

    fun validate(
        claimedVndInput: String,
        claimedPaidAtVnInput: String,
        referenceText: String,
        now: Instant = Instant.now(),
    ): PaymentClaimValidationResult {
        val parsedAmount = claimedVndInput.trim().toLongOrNull()
        val amountError = when {
            claimedVndInput.isBlank() -> "Vui lòng nhập số tiền đã chuyển (VND nguyên)."
            parsedAmount == null -> "Số tiền phải là số nguyên VND hợp lệ."
            parsedAmount <= 0L -> "Số tiền đã chuyển phải lớn hơn 0 đ."
            else -> null
        }

        val (utcIso, timeError) = parseVnInputToUtcIso(claimedPaidAtVnInput, now)

        val trimmedRef = referenceText.trim()
        val refError = when {
            trimmedRef.length < REFERENCE_MIN_LENGTH ->
                "Mã tham chiếu giao dịch phải từ $REFERENCE_MIN_LENGTH đến $REFERENCE_MAX_LENGTH ký tự."
            trimmedRef.length > REFERENCE_MAX_LENGTH ->
                "Mã tham chiếu giao dịch không vượt quá $REFERENCE_MAX_LENGTH ký tự."
            else -> null
        }

        if (amountError != null || timeError != null || refError != null || parsedAmount == null || utcIso == null) {
            return PaymentClaimValidationResult(
                request = null,
                claimedVndError = amountError,
                claimedPaidAtError = timeError,
                referenceTextError = refError,
            )
        }

        return PaymentClaimValidationResult(
            request = CreatePaymentClaimRequest(
                claimedVnd = parsedAmount,
                claimedPaidAt = utcIso,
                referenceText = trimmedRef,
            ),
        )
    }
}

@Composable
fun PaymentClaimDialog(
    state: PaymentClaimDialogState,
    isOffline: Boolean,
    onDismiss: () -> Unit,
    onRetryLoadPayments: () -> Unit,
    onClaimedVndChange: (String) -> Unit,
    onClaimedPaidAtChange: (String) -> Unit,
    onReferenceTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
) {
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
            PaymentClaimDialogContent(
                state = state,
                isOffline = isOffline,
                onDismiss = onDismiss,
                onRetryLoadPayments = onRetryLoadPayments,
                onClaimedVndChange = onClaimedVndChange,
                onClaimedPaidAtChange = onClaimedPaidAtChange,
                onReferenceTextChange = onReferenceTextChange,
                onSubmit = onSubmit,
                onCheckPendingResult = onCheckPendingResult,
            )
        }
    }
}

@Composable
internal fun PaymentClaimDialogContent(
    state: PaymentClaimDialogState,
    isOffline: Boolean,
    onDismiss: () -> Unit,
    onRetryLoadPayments: () -> Unit,
    onClaimedVndChange: (String) -> Unit,
    onClaimedPaidAtChange: (String) -> Unit,
    onReferenceTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val payments = state.payments

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Khai báo đã chuyển tiền",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        WarningBanner(
            message = "Chỗ chưa được giữ cho tới khi nhà xe xác nhận. Khai báo của bạn chỉ giúp nhà xe đối chiếu sao kê và không tự cộng vào tiền thực nhận.",
        )

        if (state.sendState != SendState.NOT_SENT || state.pendingOperation != null) {
            SendStateBanner(
                sendState = state.sendState,
                errorMessage = state.submitError,
                onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                onRetry = if (state.sendState == SendState.FAILED && !isOffline) onSubmit else null,
            )
        }

        state.infoMessage?.let { InfoBanner(it) }

        if (state.loadingPayments && payments == null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator()
                Text(
                    text = "Đang tải thông tin người nhận công bố…",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Đóng")
            }
            return
        }

        if (state.loadError != null && payments == null) {
            ErrorBanner(state.loadError)
            LoadingButton(
                label = "Thử tải lại thông tin thanh toán",
                loading = state.loadingPayments,
                loadingLabel = "Đang tải lại…",
                enabled = !isOffline,
                onClick = onRetryLoadPayments,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Đóng")
            }
            return
        }

        if (payments != null && !payments.allowBankTransfer) {
            InfoBanner(
                message = "Chuyến này không áp dụng chuyển khoản trước — chỉ nhận tiền mặt khi lên xe. Bạn không cần gửi khai báo chuyển tiền.",
            )
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Đã hiểu · Đóng")
            }
            return
        }

        if (payments != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = VeQueThemeTokens.semantic.surfaceSubtle,
                border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Thông tin người nhận công bố (dữ liệu đồ án)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.payeeInfo.hasAnyInfo) {
                        state.payeeInfo.payeeName?.let { name ->
                            PayeeKeyValueRow(
                                label = "Người nhận",
                                value = name,
                                stackVertically = stackVertically,
                            )
                        }
                        state.payeeInfo.payeeAccount?.let { acc ->
                            PayeeKeyValueRow(
                                label = "Số tài khoản",
                                value = acc,
                                stackVertically = stackVertically,
                            )
                        }
                        state.payeeInfo.bankName?.let { bank ->
                            PayeeKeyValueRow(
                                label = "Ngân hàng",
                                value = bank,
                                stackVertically = stackVertically,
                            )
                        }
                    } else {
                        Text(
                            text = "Nhà xe chưa cập nhật chi tiết tài khoản nhận trong chính sách chuyến.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

                    payments.prepayVnd?.let { prepay ->
                        PayeeKeyValueRow(
                            label = if (payments.prepayRequired) "Cần trả trước (bắt buộc)" else "Mức trả trước dự kiến",
                            value = VeQueFormatters.formatVnd(prepay),
                            stackVertically = stackVertically,
                        )
                    }
                    PayeeKeyValueRow(
                        label = "Còn phải trả",
                        value = VeQueFormatters.formatVnd(payments.moneySummary.remainingVnd.coerceAtLeast(0L)),
                        stackVertically = stackVertically,
                    )
                }
            }
        }

        val parsedPreview = state.claimedVndInput.trim().toLongOrNull()
        VeQueTextField(
            value = state.claimedVndInput,
            onValueChange = { raw -> onClaimedVndChange(raw.filter(Char::isDigit)) },
            label = "Số tiền đã chuyển (VND nguyên)",
            errorText = state.claimedVndError,
            helperText = if (parsedPreview != null && parsedPreview > 0L) {
                "Hiển thị: ${VeQueFormatters.formatVnd(parsedPreview)}"
            } else {
                "Ví dụ: 100000 (số nguyên VND > 0, không dùng số thập phân)."
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = state.sendState != SendState.SENDING && state.sendState != SendState.UNKNOWN,
        )

        VeQueTextField(
            value = state.claimedPaidAtVnInput,
            onValueChange = onClaimedPaidAtChange,
            label = "Thời điểm chuyển tiền (24h giờ VN)",
            errorText = state.claimedPaidAtError,
            helperText = "Định dạng dd/MM/yyyy HH:mm (vd: 22/12/2026 15:30, giờ VN 24h). Tự đổi sang UTC khi gửi.",
            enabled = state.sendState != SendState.SENDING && state.sendState != SendState.UNKNOWN,
        )

        VeQueTextField(
            value = state.referenceText,
            onValueChange = { next ->
                if (next.length <= PaymentClaimValidator.REFERENCE_MAX_LENGTH + 10) {
                    onReferenceTextChange(next)
                }
            },
            label = "Mã tham chiếu / nội dung giao dịch",
            singleLine = false,
            errorText = state.referenceTextError,
            helperText = "${state.referenceText.trim().length} / ${PaymentClaimValidator.REFERENCE_MAX_LENGTH} ký tự (tối thiểu ${PaymentClaimValidator.REFERENCE_MIN_LENGTH}, vd: VCB 221226 100K).",
            enabled = state.sendState != SendState.SENDING && state.sendState != SendState.UNKNOWN,
        )

        if (isOffline) {
            WarningBanner("Thiết bị đang ngoại tuyến. Cần có mạng để gửi khai báo chuyển tiền.")
        }

        LoadingButton(
            label = "Khai báo đã chuyển tiền",
            loading = state.sendState == SendState.SENDING,
            loadingLabel = "Đang gửi khai báo…",
            enabled = state.canSubmit && !isOffline,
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

@Composable
private fun PayeeKeyValueRow(
    label: String,
    value: String,
    stackVertically: Boolean,
) {
    if (stackVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Preview(name = "PaymentClaimDialog 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "PaymentClaimDialog 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun PaymentClaimDialogPreview() {
    val samplePayments = BookingPaymentsDto(
        bookingId = "demo-booking-1",
        bookingCode = "VQ-20270202-A1B2C3",
        bookingStatus = "WAITING_CONFIRMATION",
        allowCashOnBoard = true,
        allowBankTransfer = true,
        prepayRequired = true,
        prepayVnd = 100_000L,
        payeeSnapshot = JsonObject(
            mapOf(
                "payeeName" to JsonPrimitive("Nhà xe A (Demo)"),
                "payeeAccount" to JsonPrimitive("DEMO-ACC-001"),
                "bankName" to JsonPrimitive("Ngân hàng Demo"),
            ),
        ),
        moneySummary = MoneySummaryDto(
            dueVnd = 200_000L,
            netFundsVnd = 0L,
            remainingVnd = 200_000L,
            excessVnd = 0L,
            pendingClaimVnd = 100_000L,
        ),
        fetchedAt = "2026-12-22T15:30:00Z",
    )
    VeQueTheme {
        PaymentClaimDialogContent(
            state = PaymentClaimDialogState(
                isOpen = true,
                payments = samplePayments,
                payeeInfo = PaymentClaimValidator.extractPayeeInfo(samplePayments.payeeSnapshot),
                claimedVndInput = "100000",
                claimedPaidAtVnInput = "22/12/2026 22:30",
                referenceText = "VCB 221226 100K VQ-A1B2C3",
            ),
            isOffline = false,
            onDismiss = {},
            onRetryLoadPayments = {},
            onClaimedVndChange = {},
            onClaimedPaidAtChange = {},
            onReferenceTextChange = {},
            onSubmit = {},
            onCheckPendingResult = {},
        )
    }
}
