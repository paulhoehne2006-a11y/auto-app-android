package de.autoapp.obd.ui

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.de
import de.autoapp.obd.data.parseGermanDate
import de.autoapp.obd.data.today
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Datumsfeld: eintippen (TT.MM.JJJJ) oder über das Kalender-Symbol auswählen. */
@Composable
fun DateField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val c = colors()
    var open by remember { mutableStateOf(false) }
    AppTextField(
        value, onValueChange, label, modifier,
        keyboardType = KeyboardType.Number, placeholder = "TT.MM.JJJJ",
        trailingIcon = {
            IconButton(onClick = { open = true }) {
                Icon(AppIcons.Calendar, contentDescription = "Kalender öffnen", tint = c.accent, modifier = Modifier.size(22.dp))
            }
        },
    )
    if (open) {
        CalendarDialog(
            initial = parseGermanDate(value),
            onPick = { onValueChange(it.de()); open = false },
            onDismiss = { open = false },
        )
    }
}

/** Kalender im App-Design. Wochentage und Monate kommen in der Sprache des Geräts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarDialog(initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val c = colors()
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: today()).toUtcMillis())
    val pickerColors = DatePickerDefaults.colors(
        containerColor = c.card,
        titleContentColor = c.muted,
        headlineContentColor = c.text,
        weekdayContentColor = c.muted,
        subheadContentColor = c.muted,
        navigationContentColor = c.text,
        yearContentColor = c.text,
        currentYearContentColor = c.accent,
        selectedYearContentColor = c.onAccent,
        selectedYearContainerColor = c.fillStart,
        dayContentColor = c.text,
        selectedDayContentColor = c.onAccent,
        selectedDayContainerColor = c.fillStart,
        todayContentColor = c.accent,
        todayDateBorderColor = c.accent,
        dividerColor = c.border,
    )
    val selected = state.selectedDateMillis?.let(::utcMillisToDate)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { selected?.let(onPick) }, enabled = selected != null) {
                Text("Übernehmen", color = c.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = c.muted) } },
        colors = pickerColors,
    ) {
        DatePicker(
            state = state,
            colors = pickerColors,
            showModeToggle = false,
            title = { Text("Datum wählen", color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(start = 24.dp, top = 18.dp)) },
            headline = {
                Text(
                    selected?.longDe() ?: "–", color = c.text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                )
            },
        )
    }
}

private val WEEKDAYS = mapOf(
    DayOfWeek.MONDAY to "Mo.", DayOfWeek.TUESDAY to "Di.", DayOfWeek.WEDNESDAY to "Mi.", DayOfWeek.THURSDAY to "Do.",
    DayOfWeek.FRIDAY to "Fr.", DayOfWeek.SATURDAY to "Sa.", DayOfWeek.SUNDAY to "So.",
)
private val MONTHS = listOf("Jan.", "Feb.", "März", "Apr.", "Mai", "Juni", "Juli", "Aug.", "Sep.", "Okt.", "Nov.", "Dez.")

/** "Fr., 29. Nov. 2026" */
private fun LocalDate.longDe(): String = "${WEEKDAYS[dayOfWeek]}, $day. ${MONTHS[month.number - 1]} $year"

/** Der Kalender rechnet in UTC-Mitternacht. */
private fun LocalDate.toUtcMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private fun utcMillisToDate(ms: Long): LocalDate = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date
