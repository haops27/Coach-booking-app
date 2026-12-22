package com.veque.android.feature.staff_requests

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens

private val OVERALL_DECISION_OPTIONS = listOf(
    "ACCEPTED" to "Chấp nhận đáp ứng (mở báo giá)",
    "NEEDS_EDIT" to "Yêu cầu khách sửa",
    "REJECTED" to "Từ chối yêu cầu",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LuggageReviewDialog(
    state: ReviewDialogState,
    submitting: Boolean,
    onSelectOverallDecision: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onSelectLuggageDecision: (String, String) -> Unit,
    onLuggagePiecesChange: (String, String) -> Unit,
    onLuggageNoteChange: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.visible) return
    val stackButtons = LocalDensity.current.fontScale >= 1.3f
    val reasonRequired = state.decision == "NEEDS_EDIT" || state.decision == "REJECTED"

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LuggageReviewDialogContent(
            state = state,
            submitting = submitting,
            stackButtons = stackButtons,
            reasonRequired = reasonRequired,
            onSelectOverallDecision = onSelectOverallDecision,
            onReasonChange = onReasonChange,
            onSelectLuggageDecision = onSelectLuggageDecision,
            onLuggagePiecesChange = onLuggagePiecesChange,
            onLuggageNoteChange = onLuggageNoteChange,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LuggageReviewDialogContent(
    state: ReviewDialogState,
    submitting: Boolean,
    stackButtons: Boolean,
    reasonRequired: Boolean,
    onSelectOverallDecision: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onSelectLuggageDecision: (String, String) -> Unit,
    onLuggagePiecesChange: (String, String) -> Unit,
    onLuggageNoteChange: (String, String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Duyệt chỗ & hành lý (N03)",
                    style = MaterialTheme.typography.titleLarge,
                )
                InfoBanner("Duyệt ở bước này chỉ đánh giá khả năng đáp ứng, chưa phân bổ chỗ.")

                Text("1. Kết quả duyệt tổng yêu cầu", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OVERALL_DECISION_OPTIONS.forEach { (code, label) ->
                        FilterChip(
                            selected = state.decision == code,
                            onClick = { onSelectOverallDecision(code) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                VeQueTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = if (reasonRequired) "Lý do gửi khách (bắt buộc)" else "Ghi chú chung (tùy chọn)",
                    singleLine = false,
                    errorText = state.reasonError,
                    helperText = "${state.reason.trim().length} / 500 ký tự",
                )

                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

                Text("2. Duyệt từng nhóm hành lý", style = MaterialTheme.typography.titleSmall)
                if (state.luggageDecisions.isEmpty()) {
                    InfoBanner("Đơn này không có hành lý ký gửi. Bạn có thể gửi kết quả duyệt ngay.")
                } else {
                    state.luggageDecisions.forEach { item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = VeQueThemeTokens.semantic.surfaceSubtle,
                            border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "${item.description} (${item.totalPieces} kiện)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = item.decision == "ACCEPTED",
                                        onClick = { onSelectLuggageDecision(item.luggageItemId, "ACCEPTED") },
                                        label = { Text("Chấp nhận đủ") },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                    FilterChip(
                                        selected = item.decision == "PARTIAL",
                                        enabled = item.totalPieces > 1,
                                        onClick = { onSelectLuggageDecision(item.luggageItemId, "PARTIAL") },
                                        label = { Text("Một phần") },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                    FilterChip(
                                        selected = item.decision == "REJECTED",
                                        onClick = { onSelectLuggageDecision(item.luggageItemId, "REJECTED") },
                                        label = { Text("Từ chối") },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }

                                if (item.decision == "PARTIAL") {
                                    VeQueTextField(
                                        value = item.acceptedPiecesText,
                                        onValueChange = { onLuggagePiecesChange(item.luggageItemId, it) },
                                        label = "Số kiện chấp nhận (1 đến ${item.totalPieces - 1})",
                                        errorText = state.luggageErrors[StaffRequestDetailViewModel.piecesErrorKey(item.luggageItemId)],
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    )
                                    VeQueTextField(
                                        value = item.note,
                                        onValueChange = { onLuggageNoteChange(item.luggageItemId, it) },
                                        label = "Ghi chú nhận một phần (bắt buộc)",
                                        singleLine = false,
                                        errorText = state.luggageErrors[StaffRequestDetailViewModel.noteErrorKey(item.luggageItemId)],
                                        helperText = "${item.note.trim().length} / 300 ký tự",
                                    )
                                } else if (item.decision == "REJECTED") {
                                    VeQueTextField(
                                        value = item.note,
                                        onValueChange = { onLuggageNoteChange(item.luggageItemId, it) },
                                        label = "Lý do từ chối hành lý (bắt buộc)",
                                        singleLine = false,
                                        errorText = state.luggageErrors[StaffRequestDetailViewModel.noteErrorKey(item.luggageItemId)],
                                        helperText = "${item.note.trim().length} / 300 ký tự",
                                    )
                                } else {
                                    val acceptedErr = state.luggageErrors[StaffRequestDetailViewModel.piecesErrorKey(item.luggageItemId)]
                                        ?: state.luggageErrors[StaffRequestDetailViewModel.noteErrorKey(item.luggageItemId)]
                                    acceptedErr?.let { errText ->
                                        Text(
                                            text = errText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                state.submitError?.let { submitErr ->
                    ErrorBanner(submitErr)
                }

                if (stackButtons) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LoadingButton(
                            label = "Lưu kết quả duyệt",
                            loading = submitting,
                            loadingLabel = "Đang lưu…",
                            onClick = onSubmit,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !submitting,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Hủy")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !submitting,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Hủy")
                        }
                        LoadingButton(
                            label = "Lưu kết quả duyệt",
                            loading = submitting,
                            loadingLabel = "Đang lưu…",
                            onClick = onSubmit,
                            modifier = Modifier.weight(1.3f),
                        )
                    }
                }
            }
        }
}

@Preview(name = "LuggageReviewDialog Partial 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "LuggageReviewDialog Partial 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun LuggageReviewDialogPreview() {
    VeQueTheme {
        val stack = LocalDensity.current.fontScale >= 1.3f
        LuggageReviewDialogContent(
            state = ReviewDialogState(
                visible = true,
                decision = "ACCEPTED",
                reason = "Chấp nhận chỗ, nhận một phần thùng xốp",
                luggageDecisions = listOf(
                    EditableLuggageDecision("l1", "Vali quần áo ~20kg", 2, "ACCEPTED", "2", ""),
                    EditableLuggageDecision(
                        luggageItemId = "l2",
                        description = "Thùng xốp đặc sản",
                        totalPieces = 3,
                        decision = "PARTIAL",
                        acceptedPiecesText = "2",
                        note = "Khoang gầm chỉ nhận tối đa 2 thùng xốp lớn",
                    ),
                ),
            ),
            submitting = false,
            stackButtons = stack,
            reasonRequired = false,
            onSelectOverallDecision = {},
            onReasonChange = {},
            onSelectLuggageDecision = { _, _ -> },
            onLuggagePiecesChange = { _, _ -> },
            onLuggageNoteChange = { _, _ -> },
            onSubmit = {},
            onDismiss = {},
        )
    }
}
