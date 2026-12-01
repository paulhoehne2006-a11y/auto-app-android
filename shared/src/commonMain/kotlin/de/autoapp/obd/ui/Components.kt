package de.autoapp.obd.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Gemeinsame Bausteine. Stil: Apple (große Titel, ruhige Karten ohne harte Rahmen, Systemfarben)
 * trifft BMW (viel Schwarz, große Zahlen in dünner Schrift).
 * Maße: Seitenrand 18 dp, Abstand zwischen Karten 12 dp, Karten-Radius 20 dp, Knöpfe 48 dp hoch.
 */

val ScreenPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp)
val CardGap: Dp = 12.dp

/** Scrollbare Seite mit Standardabständen. */
@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    val counter = remember { AppearCounter() }
    CompositionLocalProvider(LocalAppear provides counter) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(CardGap),
            content = content,
        )
    }
}

/** Seitentitel „Mein Golf“ / „Verbrauch“ mit Untertitel und optionalem Element rechts. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = colors()
    if (onBack != null) RegisterBack(onBack)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconCircleButton(AppIcons.Back, "Zurück", onBack)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Hauptseiten: großer Titel wie bei iOS; Unterseiten (mit Zurück) etwas kleiner
            if (onBack == null) Text(title, color = c.text, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
            else Text(title, color = c.text, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 15.sp, lineHeight = 20.sp)
        }
        trailing()
    }
}

/** Karte: ruhige Fläche mit feiner Haarlinie, Radius 20. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    spacing: Dp = 12.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = colors()
    val shape = RoundedCornerShape(20.dp)
    val press = rememberPress(0.98f)
    Column(
        modifier.appear()
            .then(if (onClick != null) press.scaleModifier else Modifier)
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(0.5.dp, c.border, shape)
            .then(if (onClick != null) press.clickModifier(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Knopf 48 dp wie bei iOS: primary = Akzentfarbe, sonst graue Füllfläche. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val c = colors()
    val shape = RoundedCornerShape(14.dp)
    val bg = if (primary) c.accent else c.track
    val fg = if (primary) c.onAccent else c.accent
    val press = rememberPress(0.96f)
    Row(
        modifier.then(press.scaleModifier).height(48.dp)
            .clip(shape)
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .then(press.clickModifier(enabled = enabled, onClick = onClick))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = if (enabled) fg else fg.copy(alpha = 0.5f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Runder Icon-Knopf 44 dp (Einstellungen, Foto ändern, Zurück). */
@Composable
fun IconCircleButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    val press = rememberPress(0.88f)
    Box(
        modifier.then(press.scaleModifier).size(44.dp)
            .clip(CircleShape)
            .background(c.card)
            .then(press.clickModifier(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = c.text, modifier = Modifier.size(20.dp))
    }
}

/** Kleine graue Überschrift über einem Wert („Kilometerstand“). */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, color = colors().muted, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, modifier = modifier)
}

/** Großer Wert mit kleiner Einheit: „128.450 km“. */
@Composable
fun BigValue(value: String, unit: String?, color: Color = colors().text, size: Int = 34) {
    val c = colors()
    // Große Zahlen dünn wie im BMW-Cockpit
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, color = color, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Normal, letterSpacing = (-1).sp)
        if (unit != null) {
            Text(" $unit", color = c.muted, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

/** Kachel wie im Verbrauch-Entwurf: Label, Wert, Einheit. */
@Composable
fun StatTile(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val c = colors()
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(c.card).border(0.5.dp, c.border, shape).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = c.muted, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(value, color = c.text, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.5).sp, maxLines = 1)
        Text(unit, color = c.muted, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

/** Umschalter wie „3 Monate | 6 Monate | 12 Monate“. */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.track).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (on) c.segmentOn else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = c.text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

/** Fortschrittsbalken 6 dp (Tank). */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = colors().accent) {
    val c = colors()
    // Füllt sich beim Anzeigen und gleitet bei Änderungen
    val shown = remember { Animatable(0f) }
    LaunchedEffect(fraction) { shown.animateTo(fraction.coerceIn(0f, 1f), tween(1000, easing = FastOutSlowInEasing)) }
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.track)) {
        Box(Modifier.fillMaxWidth(shown.value).height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}

/** Zeile wie im Cockpit-Entwurf: Titel, Untertitel, rechts Wert oder Element. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    trailingColor: Color = colors().accent,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = colors()
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (trailingText != null) Text(trailingText, color = trailingColor, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        trailing()
    }
}

/** Trennlinie innerhalb einer Karte. */
@Composable
fun CardDivider() = Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors().border))

/** Kleiner Status-Chip mit Punkt („Keine Fehler“, „Batterie 12,6 V“). */
@Composable
fun StatusChip(text: String, dot: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pulse: Boolean = false) {
    val c = colors()
    val shape = RoundedCornerShape(20.dp)
    val press = rememberPress()
    Row(
        modifier.appear().then(press.scaleModifier).height(40.dp).clip(shape).background(c.card).border(0.5.dp, c.border, shape)
            .then(if (onClick != null) press.clickModifier(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PulseDot(dot, pulse)
        Spacer(Modifier.width(8.dp))
        // Neuer Text blendet weich über
        Crossfade(text, label = "chip") { Text(it, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
    }
}

/** Eingabefeld im App-Stil. */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    placeholder: String? = null,
    password: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val c = colors()
    OutlinedTextField(
        trailingIcon = trailingIcon,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = c.muted) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.text, unfocusedTextColor = c.text,
            focusedBorderColor = c.accent, unfocusedBorderColor = c.border,
            focusedLabelColor = c.accent, unfocusedLabelColor = c.muted,
            cursorColor = c.accent,
            focusedContainerColor = c.bg, unfocusedContainerColor = c.bg,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Einfacher Dialog mit Formular. [onConfirm] gibt true zurück, wenn die Eingabe gültig war. */
@Composable
fun FormDialog(
    title: String,
    confirmText: String = "Speichern",
    onDismiss: () -> Unit,
    onConfirm: () -> Boolean,
    error: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = colors()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        titleContentColor = c.text,
        textContentColor = c.text,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
                if (error != null) Text(error, color = c.bad, fontSize = 13.sp)
            }
        },
        confirmButton = { PillButton(confirmText, onClick = { if (onConfirm()) onDismiss() }) },
        dismissButton = { PillButton("Abbrechen", onClick = onDismiss, primary = false) },
    )
}

/** Schalter-Zeile für Einstellungen. */
@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = colors()
    ListRow(title, subtitle, onClick = { onChange(!checked) }) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                // Grün wie bei iOS
                checkedThumbColor = Color.White, checkedTrackColor = c.ok, checkedBorderColor = c.ok,
                uncheckedThumbColor = Color.White, uncheckedTrackColor = c.track, uncheckedBorderColor = c.track,
            ),
        )
    }
}

/** Hinweis „Beispielwerte“ in Warnfarbe. */
@Composable
fun SampleHint(text: String = "Beispielwerte – in den Einstellungen entfernbar") {
    Text(text, color = colors().warn, fontSize = 12.sp, lineHeight = 16.sp)
}
