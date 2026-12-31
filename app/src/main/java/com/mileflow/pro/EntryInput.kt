package com.mileflow.pro

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val numberPattern = Regex("""(\d+|\d{1,3}(,\d{3})+)?(\.\d*)?""")
private val entryDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

/** Reads a typed number such as `1200`, `1,200` or `1,200.50`; null when it isn't one. */
fun parseNumber(text: String): Double? {
    val trimmed = text.trim()
    if (!numberPattern.matches(trimmed)) return null
    return trimmed.replace(",", "").toDoubleOrNull()
}

fun entryToday(nowMillis: Long = System.currentTimeMillis()): LocalDate =
    Instant.ofEpochMilli(nowMillis).atZone(BenefitWeekHelper.CALIFORNIA_ZONE).toLocalDate()

/** The current time for today's entries, or noon in California for an earlier [date]. */
fun entryTimestamp(date: LocalDate, nowMillis: Long = System.currentTimeMillis()): Long =
    if (date == entryToday(nowMillis)) {
        nowMillis
    } else {
        date.atTime(LocalTime.NOON).atZone(BenefitWeekHelper.CALIFORNIA_ZONE).toInstant().toEpochMilli()
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDateButton(date: LocalDate, onDateChange: (LocalDate) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }

    OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Date: ${date.format(entryDateFormatter)}")
    }

    if (showPicker) {
        // The picker works in UTC midnights.
        val todayUtcMillis = entryToday().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtcMillis
            }
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            onDateChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                        }
                        showPicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}
