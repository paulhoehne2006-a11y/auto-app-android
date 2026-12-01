package de.autoapp.obd.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Gemeinsame Bausteine im Stil „Nachtfahrt“ (DocFlow-Linie):
 * Glas-Karten mit Lichtkante (Radius 24), Pillen-Knöpfe mit Verlauf und Leuchten,
 * Umschalter mit gleitender Pille, große Zahlen mit Verlauf.
 * Maße: Seitenrand 18 dp, Abstand zwischen Karten 14 dp, Knöpfe 48 dp hoch.
 */

val ScreenPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp)
val CardGap: Dp = 14.dp

/** Platz, den die schwebende Leiste unten über dem Inhalt belegt (Seiten scrollen darunter durch). */
val LocalBottomBarSpace = compositionLocalOf { 0.dp }

val CardShape = RoundedCornerShape(24.dp)
val PillShape = RoundedCornerShape(50)

/** Glas-Fläche: matte Karte, oben eine feine Lichtkante, im Hellen ein weicher Schatten. */
@Composable
fun Modifier.glass(shape: Shape = CardShape, emphasized: Boolean = false): Modifier {
    val c = colors()
    val edge = Brush.verticalGradient(listOf(c.highlight, c.border, c.border))
    val fill = if (c.isDark) {
        Brush.verticalGradient(listOf(c.card.copy(alpha = if (emphasized) 0.96f else 0.88f), c.card.copy(alpha = if (emphasized) 0.92f else 0.78f)))
    } else {
        Brush.verticalGradient(listOf(c.card, c.card))
    }
    val lifted = if (c.isDark) this else this.dropShadow(shape, Shadow(radius = 18.dp, color = Color(0xFF1E1B4B), alpha = 0.07f, offset = DpOffset(0.dp, 6.dp)))
    return lifted.clip(shape).background(fill).border(0.75.dp, edge, shape)
}

/** Scrollbare Seite mit Standardabständen. Unten bleibt Platz für die schwebende Leiste. */
@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    val counter = remember { AppearCounter() }
    val scroll = rememberScrollState()
    val bottom = LocalBottomBarSpace.current
    CompositionLocalProvider(LocalAppear provides counter, LocalScreenScroll provides scroll) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll)
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp + bottom),
            verticalArrangement = Arrangement.spacedBy(CardGap),
            content = content,
        )
    }
}

/** Seitentitel „Verbrauch“ mit Untertitel und optionalem Element rechts. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = colors()
    if (onBack != null) RegisterBack(onBack)
    Row(Modifier.fillMaxWidth().appear().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconCircleButton(AppIcons.Back, "Zurück", onBack)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // Hauptseiten: großer, fetter Titel; Unterseiten (mit Zurück) etwas kleiner
            if (onBack == null) {
                Text(title, color = c.text, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.1).sp)
            } else {
                Text(title, color = c.text, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
            }
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
        }
        trailing()
    }
}

/** Abschnittsüberschrift in Indigo (wie bei DocFlow), optional mit kleiner Aktion rechts. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = colors()
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text.uppercase(), color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.3.sp,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            val press = rememberPress(0.92f)
            Text(
                action, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.then(press.scaleModifier).clip(PillShape).background(c.accentSoft.copy(alpha = 0.7f))
                    .then(press.clickModifier(onClick = onAction)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Karte: Glas mit Lichtkante, Radius 24. Antippbare Karten geben federnd nach. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    spacing: Dp = 12.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = rememberPress(0.975f)
    Column(
        modifier.appear()
            .then(if (onClick != null) press.scaleModifier else Modifier)
            .fillMaxWidth()
            .glass()
            .then(if (onClick != null) press.clickModifier(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Pillen-Knopf 48 dp: primary = Indigo-Violett-Verlauf mit Leuchten, sonst Glas. */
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
    val press = rememberPress(0.94f)
    val fg = if (primary) c.onAccent else c.text
    Row(
        modifier.then(press.scaleModifier).height(48.dp)
            .then(
                if (primary && enabled) Modifier.glow(PillShape, c.fillEnd, radius = 16.dp, alpha = { (if (c.isDark) 0.38f else 0.30f) + press.amount * 0.35f })
                else Modifier
            )
            .clip(PillShape)
            .then(
                if (primary) Modifier.background(c.fillBrush, alpha = if (enabled) 1f else 0.4f)
                else Modifier.background(c.cardHigh.copy(alpha = if (enabled) 1f else 0.5f)).border(0.75.dp, c.border, PillShape)
            )
            .then(press.clickModifier(enabled = enabled, onClick = onClick))
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (primary) fg else c.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = if (enabled) fg else fg.copy(alpha = 0.5f), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, letterSpacing = 0.1.sp)
    }
}

/** Runder Icon-Knopf 44 dp aus Glas (Einstellungen, Zurück). */
@Composable
fun IconCircleButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    val press = rememberPress(0.86f)
    Box(
        modifier.then(press.scaleModifier).size(44.dp)
            .glass(CircleShape, emphasized = true)
            .then(press.clickModifier(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = c.text, modifier = Modifier.size(20.dp))
    }
}

/** Plakette mit Symbol (40 dp, Akzent zart hinterlegt) – wie DocFlows Icon-Badge. */
@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = colors().accent, size: Dp = 40.dp) {
    val c = colors()
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.35f))
            .background(Brush.linearGradient(listOf(tint.copy(alpha = if (c.isDark) 0.22f else 0.14f), tint.copy(alpha = if (c.isDark) 0.08f else 0.06f))))
            .border(0.75.dp, tint.copy(alpha = 0.22f), RoundedCornerShape(size * 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Überschrift einer Karte („Erinnerungen“, „Serviceheft“). */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = colors().text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp, modifier = modifier)
}

/** Kleine graue Überschrift über einem Wert („Kilometerstand“). */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, color = colors().muted, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, modifier = modifier)
}

/** Großer Wert mit kleiner Einheit: „128.450 km“ – kräftig, mit feinem Verlauf, Ziffern gleich breit. */
@Composable
fun BigValue(value: String, unit: String?, color: Color = colors().text, size: Int = 34) {
    val c = colors()
    val brush = when (color) {
        c.text -> c.heroTextBrush
        c.accent -> c.accentBrush
        else -> null
    }
    val style = TextStyle(
        fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-size * 0.035).sp, fontFeatureSettings = TABULAR,
    )
    Row(verticalAlignment = Alignment.Bottom) {
        if (brush != null) Text(value, style = style.copy(brush = brush), maxLines = 1)
        else Text(value, color = color, style = style, maxLines = 1)
        if (unit != null) {
            Text(" $unit", color = c.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = (size * 0.16f).dp))
        }
    }
}

/** Kachel: Label, Wert, Einheit. */
@Composable
fun StatTile(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val c = colors()
    Column(
        modifier.appear().glass(RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(label.uppercase(), color = c.muted, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.9.sp, maxLines = 1)
        Text(
            value, style = TextStyle(brush = c.heroTextBrush, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, fontFeatureSettings = TABULAR),
            maxLines = 1,
        )
        Text(unit, color = c.muted, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Umschalter wie „3 Monate | 6 Monate | 12 Monate“ – die Verlaufs-Pille gleitet federnd zur Auswahl. */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier.fillMaxWidth().appear().height(46.dp).glass(PillShape).padding(4.dp),
    ) {
        val n = options.size.coerceAtLeast(1)
        val itemWidth = maxWidth / n
        val x by animateDpAsState(itemWidth * selected.coerceIn(0, n - 1), spring(dampingRatio = 0.72f, stiffness = 420f), label = "segment")
        Box(
            Modifier.offset(x = x).width(itemWidth).fillMaxHeight()
                .glow(PillShape, c.fillEnd, radius = 12.dp, alpha = { if (c.isDark) 0.35f else 0.22f }, offsetY = 3.dp)
                .clip(PillShape).background(c.fillBrush)
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val color by animateColorAsState(if (on) c.onAccent else c.muted, tween(220), label = "segmentText")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(PillShape)
                        .clickable(interactionSource = null, indication = null, role = Role.Tab) {
                            if (!on) haptics.tick()
                            onSelect(i)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = color, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/** Fortschrittsbalken 8 dp mit Verlauf und leuchtender Spitze (Tank). */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = colors().accent) {
    val c = colors()
    // Füllt sich beim Anzeigen und gleitet bei Änderungen
    val shown = remember { Animatable(0f) }
    LaunchedEffect(fraction) { shown.animateTo(fraction.coerceIn(0f, 1f), tween(1400, easing = Motion.ExpoOut)) }
    val brush = if (color == c.accent) Brush.horizontalGradient(listOf(c.fillStart, c.accent2)) else Brush.horizontalGradient(listOf(color.copy(alpha = 0.75f), color))
    val head = if (color == c.accent) c.accent2 else color
    Box(
        modifier.fillMaxWidth().height(8.dp)
            .drawBehind {
                val r = CornerRadius(size.height / 2, size.height / 2)
                drawRoundRect(c.track, cornerRadius = r)
                val w = size.width * shown.value
                if (w <= 0f) return@drawBehind
                drawRoundRect(brush, size = size.copy(width = w), cornerRadius = r)
                // Leuchten an der Spitze
                drawCircle(
                    Brush.radialGradient(listOf(head.copy(alpha = 0.55f), Color.Transparent), center = Offset(w - size.height / 2, size.height / 2), radius = size.height * 2.2f),
                    radius = size.height * 2.2f, center = Offset(w - size.height / 2, size.height / 2),
                )
            }
    )
}

/** Zeile: Titel, Untertitel, rechts Wert oder Element. */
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
    val press = rememberPress(0.98f)
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp)
            .then(if (onClick != null) press.scaleModifier.then(press.clickModifier(onClick = onClick)) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.text, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (trailingText != null) {
            Text(trailingText, color = trailingColor, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, style = TextStyle(fontFeatureSettings = TABULAR))
        }
        trailing()
    }
}

/** Trennlinie innerhalb einer Karte. */
@Composable
fun CardDivider() = Box(Modifier.fillMaxWidth().height(0.75.dp).background(colors().border))

/** Status-Pille mit leuchtendem Punkt („Keine Fehler“, „Batterie 12,6 V“). */
@Composable
fun StatusChip(text: String, dot: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pulse: Boolean = false) {
    val c = colors()
    val press = rememberPress(0.94f)
    Row(
        modifier.appear().then(press.scaleModifier).height(44.dp).glass(PillShape)
            .then(if (onClick != null) press.clickModifier(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PulseDot(dot, pulse)
        Spacer(Modifier.width(10.dp))
        // Neuer Text rollt herein
        AnimatedContent(
            text,
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
            label = "chip",
        ) { Text(it, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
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
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.text, unfocusedTextColor = c.text,
            focusedBorderColor = c.accent, unfocusedBorderColor = c.border,
            focusedLabelColor = c.accent, unfocusedLabelColor = c.muted,
            cursorColor = c.accent,
            focusedContainerColor = c.cardHigh, unfocusedContainerColor = c.cardHigh,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Dialog mit Formular. [onConfirm] gibt true zurück, wenn die Eingabe gültig war. */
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
    // Dialog springt federnd auf
    val pop = remember { Animatable(0.9f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 500f)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .border(0.75.dp, Brush.verticalGradient(listOf(c.highlight, c.border)), RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        containerColor = c.card,
        titleContentColor = c.text,
        textContentColor = c.text,
        title = { Text(title, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp) },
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
    val haptics = LocalHapticFeedback.current
    val toggle = { v: Boolean -> haptics.tick(); onChange(v) }
    ListRow(title, subtitle, onClick = { toggle(!checked) }) {
        Switch(
            checked = checked,
            onCheckedChange = toggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = c.fillStart, checkedBorderColor = c.fillStart,
                uncheckedThumbColor = c.muted, uncheckedTrackColor = c.cardHigh, uncheckedBorderColor = c.border,
            ),
        )
    }
}

/** Leerer Zustand / Fehler: Symbol im leuchtenden Kreis, Titel, Text, optional ein Knopf (wie bei DocFlow). */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = colors()
    val bob by breathing(-3f, 3f, 2400)
    AppCard(padding = PaddingValues(horizontal = 24.dp, vertical = 30.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(64.dp).graphicsLayer { translationY = bob.dp.toPx() }
                    .glow(CircleShape, c.glow, radius = 22.dp, alpha = { 0.5f }, offsetY = 4.dp)
                    .clip(CircleShape).background(Brush.linearGradient(listOf(c.accentSoft, c.card)))
                    .border(0.75.dp, c.accent.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = c.accent, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.height(4.dp))
            Text(title, color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(text, color = c.muted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
            if (action != null && onAction != null) {
                Spacer(Modifier.height(6.dp))
                PillButton(action, onClick = onAction, icon = AppIcons.Refresh)
            }
        }
    }
}

/** Hinweis „Beispielwerte“ in Warnfarbe. */
@Composable
fun SampleHint(text: String = "Beispielwerte – in den Einstellungen entfernbar") {
    val c = colors()
    Row(
        Modifier.fillMaxWidth().appear().clip(RoundedCornerShape(16.dp)).background(c.warn.copy(alpha = 0.10f))
            .border(0.75.dp, c.warn.copy(alpha = 0.25f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Warning, null, tint = c.warn, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = c.warn, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
