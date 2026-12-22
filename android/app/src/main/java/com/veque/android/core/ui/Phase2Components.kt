package com.veque.android.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.QuoteLineDto
import java.time.Instant

data class StatusPresentation(
    val label: String,
    val detail: String,
    val tone: BadgeTone,
)

/** Maps all 9 DDL values of bookings.status without using SUBMITTED or standalone success copy. */
fun bookingStatusPresentation(
    status: String,
    confirmationCode: String? = null,
): StatusPresentation = when (status) {
    "DRAFT" -> StatusPresentation(
        label = "Bản nháp",
        detail = "Chưa gửi nhà xe · Chưa giữ chỗ",
        tone = BadgeTone.NEUTRAL,
    )
    "PENDING_REVIEW" -> StatusPresentation(
        label = "Chờ nhà xe duyệt",
        detail = "Chưa phải vé · Chưa giữ chỗ",
        tone = BadgeTone.INFO,
    )
    "NEEDS_EDIT" -> StatusPresentation(
        label = "Cần điều chỉnh",
        detail = "Nhà xe đề nghị cập nhật yêu cầu",
        tone = BadgeTone.WARNING,
    )
    "WAITING_CUSTOMER" -> StatusPresentation(
        label = "Chờ bạn phản hồi",
        detail = "Đã có báo giá · Chưa giữ chỗ",
        tone = BadgeTone.WARNING,
    )
    "WAITING_CONFIRMATION" -> StatusPresentation(
        label = "Chờ xác nhận chỗ",
        detail = "Đã đồng ý báo giá · Chưa phân bổ chỗ",
        tone = BadgeTone.INFO,
    )
    "CONFIRMED" -> StatusPresentation(
        label = "Đã xác nhận chỗ",
        detail = if (confirmationCode.isNullOrBlank()) "Đã phân bổ chỗ" else "Mã xác nhận: $confirmationCode",
        tone = BadgeTone.SUCCESS,
    )
    "REJECTED" -> StatusPresentation(
        label = "Nhà xe từ chối",
        detail = "Yêu cầu không thể đáp ứng",
        tone = BadgeTone.ERROR,
    )
    "CANCELLED" -> StatusPresentation(
        label = "Đã hủy yêu cầu",
        detail = "Yêu cầu đã kết thúc",
        tone = BadgeTone.NEUTRAL,
    )
    "COMPLETED" -> StatusPresentation(
        label = "Đã hoàn tất chuyến",
        detail = "Chuyến đi đã kết thúc",
        tone = BadgeTone.SUCCESS,
    )
    else -> StatusPresentation(
        label = "Chưa xác định",
        detail = "Vui lòng tải lại dữ liệu mới nhất",
        tone = BadgeTone.NEUTRAL,
    )
}

fun luggageStatusPresentation(luggageStatus: String): StatusPresentation = when (luggageStatus) {
    "PENDING" -> StatusPresentation(
        label = "Chờ duyệt hành lý",
        detail = "Nhà xe chưa đánh giá khoang đồ",
        tone = BadgeTone.NEUTRAL,
    )
    "ACCEPTED" -> StatusPresentation(
        label = "Đã chấp nhận đủ",
        detail = "Chấp nhận toàn bộ hành lý",
        tone = BadgeTone.SUCCESS,
    )
    "PARTIAL" -> StatusPresentation(
        label = "Chấp nhận một phần",
        detail = "Xem số kiện nhận và ghi chú",
        tone = BadgeTone.WARNING,
    )
    "NEEDS_EDIT" -> StatusPresentation(
        label = "Cần sửa hành lý",
        detail = "Nhà xe yêu cầu khai lại kiện đồ",
        tone = BadgeTone.WARNING,
    )
    "REJECTED" -> StatusPresentation(
        label = "Từ chối hành lý",
        detail = "Không thể nhận hành lý đã khai",
        tone = BadgeTone.ERROR,
    )
    "NO_LUGGAGE" -> StatusPresentation(
        label = "Không có hành lý",
        detail = "Đơn không khai báo hành lý",
        tone = BadgeTone.NEUTRAL,
    )
    else -> StatusPresentation(
        label = "Chưa xác định",
        detail = "Tải lại để cập nhật trạng thái đồ",
        tone = BadgeTone.NEUTRAL,
    )
}

fun financialStatusPresentation(
    quoteStatus: String,
    moneySummary: MoneySummaryDto,
): StatusPresentation = when {
    moneySummary.excessVnd > 0L -> StatusPresentation(
        label = "Dư tiền chờ xử lý",
        detail = "Dư: ${VeQueFormatters.formatVnd(moneySummary.excessVnd)}",
        tone = BadgeTone.WARNING,
    )
    moneySummary.dueVnd > 0L && moneySummary.remainingVnd == 0L -> StatusPresentation(
        label = "Đã ghi nhận đủ tiền",
        detail = "Đã thu: ${VeQueFormatters.formatVnd(moneySummary.netFundsVnd)}",
        tone = BadgeTone.SUCCESS,
    )
    moneySummary.dueVnd > 0L && moneySummary.netFundsVnd > 0L -> StatusPresentation(
        label = "Đã ghi nhận một phần",
        detail = "Còn phải trả: ${VeQueFormatters.formatVnd(moneySummary.remainingVnd)}",
        tone = BadgeTone.INFO,
    )
    moneySummary.dueVnd > 0L -> StatusPresentation(
        label = "Đã chốt nghĩa vụ tiền",
        detail = "Còn phải trả: ${VeQueFormatters.formatVnd(moneySummary.remainingVnd)}",
        tone = BadgeTone.INFO,
    )
    quoteStatus == "OFFERED" -> StatusPresentation(
        label = "Chờ phản hồi báo giá",
        detail = "Chưa phát sinh nghĩa vụ thu",
        tone = BadgeTone.WARNING,
    )
    quoteStatus == "ACCEPTED" -> StatusPresentation(
        label = "Đã đồng ý báo giá",
        detail = "Chờ xác nhận điều kiện tiền",
        tone = BadgeTone.INFO,
    )
    quoteStatus == "REQUESTED_EDIT" -> StatusPresentation(
        label = "Đang xin điều chỉnh giá",
        detail = "Chờ nhà xe cập nhật báo giá",
        tone = BadgeTone.WARNING,
    )
    quoteStatus == "SUPERSEDED" || quoteStatus == "WITHDRAWN" -> StatusPresentation(
        label = "Báo giá cũ đã hết hiệu lực",
        detail = "Chưa có nghĩa vụ tiền hiện hành",
        tone = BadgeTone.NEUTRAL,
    )
    else -> StatusPresentation(
        label = "Chưa có báo giá",
        detail = "Chưa phát sinh nghĩa vụ tiền",
        tone = BadgeTone.NEUTRAL,
    )
}

fun syncStatusPresentation(
    isOffline: Boolean,
    fetchedAtMillis: Long?,
    hasPendingReconcile: Boolean,
): StatusPresentation {
    val timeLabel = fetchedAtMillis?.let {
        VeQueFormatters.formatDateTimeVn(Instant.ofEpochMilli(it))
    }
    return when {
        hasPendingReconcile -> StatusPresentation(
            label = "Đang chờ đối soát",
            detail = "Còn thao tác gửi chưa rõ kết quả",
            tone = BadgeTone.WARNING,
        )
        isOffline -> StatusPresentation(
            label = "Dữ liệu lưu trên máy",
            detail = if (timeLabel != null) "Tải lúc $timeLabel" else "Chưa có mốc thời gian tải",
            tone = BadgeTone.WARNING,
        )
        else -> StatusPresentation(
            label = "Trực tuyến",
            detail = if (timeLabel != null) "Cập nhật $timeLabel" else "Dữ liệu mới nhất từ máy chủ",
            tone = BadgeTone.SUCCESS,
        )
    }
}

/**
 * Displays the 4 strictly independent statuses required by BR01 & BR02.
 * Switches from 2x2 grid to vertical stack automatically at large font scales (>= 1.3f).
 */
@Composable
fun FourStatusPanel(
    bookingStatus: String,
    luggageStatus: String,
    quoteStatus: String,
    moneySummary: MoneySummaryDto,
    modifier: Modifier = Modifier,
    isOffline: Boolean = false,
    fetchedAtMillis: Long? = null,
    hasPendingReconcile: Boolean = false,
    confirmationCode: String? = null,
) {
    val booking = bookingStatusPresentation(bookingStatus, confirmationCode)
    val luggage = luggageStatusPresentation(luggageStatus)
    val finance = financialStatusPresentation(quoteStatus, moneySummary)
    val sync = syncStatusPresentation(isOffline, fetchedAtMillis, hasPendingReconcile)
    val stackVertically = LocalDensity.current.fontScale >= 1.3f

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "4 trạng thái độc lập",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stackVertically) {
                StatusTile("1. Yêu cầu / Chỗ", booking, Modifier.fillMaxWidth())
                StatusTile("2. Duyệt hành lý", luggage, Modifier.fillMaxWidth())
                StatusTile("3. Tài chính", finance, Modifier.fillMaxWidth())
                StatusTile("4. Đồng bộ mạng", sync, Modifier.fillMaxWidth())
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusTile("1. Yêu cầu / Chỗ", booking, Modifier.weight(1f))
                    StatusTile("2. Duyệt hành lý", luggage, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusTile("3. Tài chính", finance, Modifier.weight(1f))
                    StatusTile("4. Đồng bộ mạng", sync, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatusTile(
    heading: String,
    presentation: StatusPresentation,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "$heading: ${presentation.label}. ${presentation.detail}"
        },
        shape = RoundedCornerShape(10.dp),
        color = VeQueThemeTokens.semantic.surfaceSubtle,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatusBadge(label = presentation.label, tone = presentation.tone)
            Text(
                text = presentation.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun quoteLineKindLabel(kind: String): String = when (kind) {
    "FARE" -> "Tiền vé"
    "SURCHARGE" -> "Phụ thu"
    "LUGGAGE" -> "Hành lý"
    else -> "Khoản phí"
}

/**
 * Displays itemized quote lines (FARE / SURCHARGE / LUGGAGE) in exact integer Long VND.
 * Any null amount is strictly shown as "Chưa xác định", never replaced with 0 đ.
 */
@Composable
fun MoneyBreakdownCard(
    lines: List<QuoteLineDto>,
    totalVnd: Long?,
    prepayVnd: Long?,
    modifier: Modifier = Modifier,
    title: String = "Chi tiết báo giá",
    versionNo: Int? = null,
    quoteStatus: String? = null,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val hasUnknownLine = lines.any { it.amountVnd == null }
    val resolvedTotal = if (hasUnknownLine) null else totalVnd
    val remainingVnd = if (resolvedTotal != null && prepayVnd != null) {
        (resolvedTotal - prepayVnd).coerceAtLeast(0L)
    } else {
        null
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderStrong),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AdaptiveKeyValueRow(
                stackVertically = stackVertically,
                leading = {
                    val heading = if (versionNo != null) "$title (v$versionNo)" else title
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                trailing = {
                    val badge = when {
                        hasUnknownLine -> "Chưa đầy đủ" to BadgeTone.WARNING
                        quoteStatus == "OFFERED" -> "Đang hiệu lực" to BadgeTone.INFO
                        quoteStatus == "DRAFT" -> "Bản nháp" to BadgeTone.NEUTRAL
                        quoteStatus == "SUPERSEDED" -> "Đã thay thế" to BadgeTone.NEUTRAL
                        quoteStatus == "WITHDRAWN" -> "Đã thu hồi" to BadgeTone.ERROR
                        else -> null
                    }
                    if (badge != null) {
                        StatusBadge(label = badge.first, tone = badge.second)
                    }
                },
            )

            if (lines.isEmpty()) {
                Text(
                    text = "Chưa có dòng phí nào được lập.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                lines.forEach { line ->
                    val kindTag = quoteLineKindLabel(line.kind)
                    AdaptiveKeyValueRow(
                        stackVertically = stackVertically,
                        leading = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "$kindTag · ${line.description}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                        trailing = {
                            if (line.amountVnd == null) {
                                StatusBadge(label = "Chưa xác định", tone = BadgeTone.WARNING)
                            } else {
                                Text(
                                    text = VeQueFormatters.formatVnd(line.amountVnd),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
                }
            }

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            AdaptiveKeyValueRow(
                stackVertically = stackVertically,
                leading = {
                    Text(
                        text = "Tổng cộng",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                trailing = {
                    Text(
                        text = resolvedTotal?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (resolvedTotal == null) {
                            VeQueThemeTokens.semantic.warningFg
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                },
            )

            AdaptiveKeyValueRow(
                stackVertically = stackVertically,
                leading = {
                    Text(
                        text = "Tiền cọc / trả trước",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailing = {
                    Text(
                        text = prepayVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )

            AdaptiveKeyValueRow(
                stackVertically = stackVertically,
                leading = {
                    Text(
                        text = "Còn lại",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailing = {
                    Text(
                        text = remainingVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
        }
    }
}

@Composable
private fun AdaptiveKeyValueRow(
    stackVertically: Boolean,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
) {
    if (stackVertically) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            leading()
            trailing()
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                leading()
            }
            trailing()
        }
    }
}

/** Step header with accessible progress bar for 2-step forms. */
@Composable
fun StepHeader(
    currentStep: Int,
    title: String,
    modifier: Modifier = Modifier,
    totalSteps: Int = 2,
    subtitle: String? = null,
) {
    val safeTotal = totalSteps.coerceAtLeast(1)
    val safeStep = currentStep.coerceIn(1, safeTotal)
    val progress = safeStep.toFloat() / safeTotal.toFloat()
    val stackVertically = LocalDensity.current.fontScale >= 1.3f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "Bước $safeStep trên $safeTotal: $title"
            },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdaptiveKeyValueRow(
                stackVertically = stackVertically,
                leading = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
                trailing = {
                    StatusBadge(label = "Bước $safeStep/$safeTotal", tone = BadgeTone.INFO)
                },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = VeQueThemeTokens.semantic.surfaceSubtle,
            )
        }
    }
}

/**
 * Network send-state banner strictly separated from booking/luggage/finance states (SD08, BR01).
 */
@Composable
fun SendStateBanner(
    sendState: SendState,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    onCheckResult: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
) {
    val semantic = VeQueThemeTokens.semantic
    when (sendState) {
        SendState.NOT_SENT -> {
            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = semantic.infoBg,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Chưa gửi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.infoFg,
                    )
                    Text(
                        text = "Bản nháp được lưu cục bộ theo tài khoản của bạn. Chưa giữ chỗ trên chuyến.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.infoFg,
                    )
                }
            }
        }

        SendState.SENDING -> {
            Surface(
                modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                shape = RoundedCornerShape(10.dp),
                color = semantic.infoBg,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = semantic.infoFg,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Đang gửi",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.infoFg,
                        )
                        Text(
                            text = "Đã khóa mã thao tác chống trùng lặp. Vui lòng chờ phản hồi từ máy chủ.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.infoFg,
                        )
                    }
                }
            }
        }

        SendState.UNKNOWN -> {
            Surface(
                modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                shape = RoundedCornerShape(10.dp),
                color = semantic.warningBg,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Chưa xác định kết quả gửi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.warningFg,
                    )
                    Text(
                        text = "Mất phản hồi sau khi gửi. Máy chủ có thể đã ghi nhận thao tác — hãy kiểm tra lại kết quả trước khi tạo yêu cầu mới.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.warningFg,
                    )
                    if (onCheckResult != null) {
                        OutlinedButton(
                            onClick = onCheckResult,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Kiểm tra lại kết quả", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        SendState.FAILED -> {
            Surface(
                modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Không thể gửi yêu cầu",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = errorMessage ?: "Máy chủ từ chối thao tác. Dữ liệu hợp lệ trên biểu mẫu vẫn được giữ nguyên.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    if (onRetry != null) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Thử lại", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        SendState.SYNCED -> {
            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = semantic.successBg,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Đã đồng bộ với máy chủ",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.successFg,
                    )
                    Text(
                        text = "Thao tác đã được máy chủ ghi nhận.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.successFg,
                    )
                }
            }
        }
    }
}

// ================= PREVIEWS (360dp · 100% & 150%) =================

@Preview(name = "FourStatusPanel 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "FourStatusPanel 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun FourStatusPanelPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp)) {
            FourStatusPanel(
                bookingStatus = "WAITING_CUSTOMER",
                luggageStatus = "PARTIAL",
                quoteStatus = "OFFERED",
                moneySummary = MoneySummaryDto(),
                isOffline = false,
                fetchedAtMillis = 1_797_822_900_000L,
            )
        }
    }
}

@Preview(name = "MoneyBreakdownCard 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "MoneyBreakdownCard 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun MoneyBreakdownCardPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MoneyBreakdownCard(
                lines = listOf(
                    QuoteLineDto(1, "FARE", "Tiền vé 2 chỗ", 200_000L),
                    QuoteLineDto(2, "SURCHARGE", "Phụ thu cao điểm Tết (demo)", null),
                    QuoteLineDto(3, "LUGGAGE", "Phí 2 kiện hành lý (demo)", 30_000L),
                ),
                totalVnd = null,
                prepayVnd = null,
                versionNo = 2,
                quoteStatus = "DRAFT",
            )
        }
    }
}

@Preview(name = "StepHeader 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StepHeader 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StepHeaderPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp)) {
            StepHeader(
                currentStep = 1,
                totalSteps = 2,
                title = "Nhập hành khách, số chỗ & hành lý",
                subtitle = "Chuyến DEMO-TRIP-1 · TP Hồ Chí Minh → Nghệ An",
            )
        }
    }
}

@Preview(name = "SendStateBanner 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "SendStateBanner 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun SendStateBannerPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SendStateBanner(sendState = SendState.NOT_SENT)
            SendStateBanner(sendState = SendState.SENDING)
            SendStateBanner(sendState = SendState.UNKNOWN, onCheckResult = {})
            SendStateBanner(sendState = SendState.FAILED, onRetry = {})
        }
    }
}
