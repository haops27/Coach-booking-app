package com.veque.android.core.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object VeQueFormatters {
    val vietnamZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
    private val viLocale: Locale = Locale.forLanguageTag("vi-VN")
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", viLocale).withZone(vietnamZone)
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", viLocale).withZone(vietnamZone)
    private val localDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", viLocale)
    private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy", viLocale).withZone(vietnamZone)

    fun todayVn(): LocalDate = LocalDate.now(vietnamZone)

    fun parseIsoInstant(raw: String?): Instant? = raw?.takeIf { it.isNotBlank() }?.let {
        runCatching { Instant.parse(it) }.getOrNull()
    }

    fun formatTimeVn(instant: Instant): String = timeFormatter.format(instant)

    fun formatDateVn(instant: Instant): String = dateFormatter.format(instant)

    fun formatDateVn(date: LocalDate): String = localDateFormatter.format(date)

    fun formatDateTimeVn(instant: Instant): String = dateTimeFormatter.format(instant)

    fun formatIsoDateTimeVn(raw: String?): String =
        parseIsoInstant(raw)?.let(::formatDateTimeVn) ?: "Chưa xác định"

    /** Formats exact integer VND amount without Float/Double rounding. */
    fun formatVnd(amountVnd: Long): String {
        val negative = amountVnd < 0
        val digits = kotlin.math.abs(amountVnd).toString()
        val grouped = buildString {
            digits.forEachIndexed { idx, ch ->
                if (idx > 0 && (digits.length - idx) % 3 == 0) append('.')
                append(ch)
            }
        }
        return if (negative) "-$grouped đ" else "$grouped đ"
    }
}
