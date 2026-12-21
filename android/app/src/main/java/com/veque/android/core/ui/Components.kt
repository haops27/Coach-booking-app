package com.veque.android.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class BadgeTone { NEUTRAL, INFO, SUCCESS, WARNING, ERROR }

@Composable
fun StatusBadge(
    label: String,
    modifier: Modifier = Modifier,
    tone: BadgeTone = BadgeTone.INFO,
) {
    val semantic = VeQueThemeTokens.semantic
    val (bg, fg) = when (tone) {
        BadgeTone.NEUTRAL -> semantic.neutralBg to semantic.neutralFg
        BadgeTone.INFO -> semantic.infoBg to semantic.infoFg
        BadgeTone.SUCCESS -> semantic.successBg to semantic.successFg
        BadgeTone.WARNING -> semantic.warningBg to semantic.warningFg
        BadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(modifier = modifier, color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            color = fg,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(14.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun InfoBanner(message: String, modifier: Modifier = Modifier) {
    val semantic = VeQueThemeTokens.semantic
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = semantic.infoBg,
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(14.dp),
            color = semantic.infoFg,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun WarningBanner(message: String, modifier: Modifier = Modifier) {
    val semantic = VeQueThemeTokens.semantic
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = semantic.warningBg,
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(14.dp),
            color = semantic.warningFg,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun EmptyState(title: String, description: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = VeQueThemeTokens.semantic.surfaceSubtle,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun OfflineFreshnessBanner(fetchedAt: Instant?, modifier: Modifier = Modifier) {
    val time = fetchedAt?.let {
        DateTimeFormatter.ofPattern("HH:mm, dd/MM/yyyy", Locale.forLanguageTag("vi-VN"))
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh")).format(it)
    }
    WarningBanner(
        message = if (time == null) "Ngoại tuyến · Chưa có dữ liệu đã tải."
        else "Ngoại tuyến · Dữ liệu tải lúc $time. Thông tin có thể đã thay đổi.",
        modifier = modifier,
    )
}

@Composable
fun LoadingButton(
    label: String,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loadingLabel: String = "Đang kiểm tra…",
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).semantics { contentDescription = "Đang xử lý" },
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(if (loading) loadingLabel else label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun VeQueTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    helperText: String? = null,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        label = { Text(label) },
        enabled = enabled,
        singleLine = singleLine,
        isError = errorText != null,
        keyboardOptions = keyboardOptions,
        visualTransformation = if (isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (isPassword) {
            {
                TextButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(if (passwordVisible) "Ẩn" else "Hiện", style = MaterialTheme.typography.labelMedium)
                }
            }
        } else null,
        supportingText = when {
            errorText != null -> ({ Text(errorText, color = MaterialTheme.colorScheme.error) })
            helperText != null -> ({ Text(helperText, color = MaterialTheme.colorScheme.onSurfaceVariant) })
            else -> null
        },
        shape = RoundedCornerShape(8.dp),
    )
}
