package de.autoapp.obd.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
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
 * Gemeinsame Bausteine im Stil von DocFlow: matte Karten mit Haarlinie (Radius 24), Pillen-Knöpfe,
 * Icon-Plaketten, Abschnittsüberschriften in Indigo. Ein Akzent, keine Verläufe, kein Leuchten.
 * Maße: Seitenrand 20 dp, Abstand zwischen Karten 12 dp, Knöpfe 46 dp hoch.
 */

val ScreenPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp)
val CardGap: Dp = 12.dp

val CardShape = RoundedCornerShape(24.dp)
val PillShape = RoundedCornerShape(50)

/** Matte Karte: Fläche, feine Haarlinie; im Hellen ein ganz leichter Schatten (wie DocFlows BentoSectionCard). */
@Composable
fun Modifier.cardSurface(shape: Shape = CardShape, color: Color? = null): Modifier {
    val c = colors()
    val lifted = if (c.isDark) this else this.dropShadow(shape, Shadow(radius = 10.dp, color = Color(0xFF0F172A), alpha = 0.05f, offset = DpOffset(0.dp, 2.dp)))
    return lifted.clip(shape).background(color ?: c.card).border(0.75.dp, c.border, shape)
}

/** Titel der Seite für die kleine Kopfzeile, die beim Scrollen erscheint (wie bei iOS). */
@Stable
class HeaderState {
    var title by mutableStateOf<String?>(null)
    var onBack by mutableStateOf<(() -> Unit)?>(null)
}

val LocalHeaderState = compositionLocalOf<HeaderState?> { null }

/** Scrollbare Seite. Ist der große Titel hinausgescrollt, blendet oben eine kleine Kopfzeile ein. */
@Composable
fun ScreenColumn(onRefresh: (suspend () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val counter = remember { AppearCounter() }
    val scroll = rememberScrollState()
    val header = remember { HeaderState() }
    CompositionLocalProvider(LocalAppear provides counter, LocalScreenScroll provides scroll, LocalHeaderState provides header) {
        RefreshBox(onRefresh) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(CardGap),
                content = content,
            )
            // nur beim Überschreiten der Schwelle neu aufbauen, nicht bei jedem Scroll-Bild
            val threshold = with(LocalDensity.current) { 52.dp.toPx() }
            val show by remember(threshold) { derivedStateOf { scroll.value > threshold } }
            CompactHeader(header, show)
        }
    }
}

/** Nach unten ziehen zum Aktualisieren – ruhiger Indigo-Kreis wie bei DocFlow, mit Klopfen beim Auslösen. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RefreshBox(onRefresh: (suspend () -> Unit)?, content: @Composable BoxScope.() -> Unit) {
    if (onRefresh == null) {
        Box(Modifier.fillMaxSize(), content = content)
        return
    }
    val c = colors()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var refreshing by remember { mutableStateOf(false) }
    val state = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            haptics.tick()
            refreshing = true
            scope.launch {
                try {
                    // kurz stehen lassen, damit es nicht flackert
                    kotlinx.coroutines.coroutineScope {
                        launch { onRefresh() }
                        launch { kotlinx.coroutines.delay(700) }
                    }
                } finally {
                    refreshing = false
                }
            }
        },
        state = state,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = c.cardHigh,
                color = c.accent,
            )
        },
        content = content,
    )
}

@Composable
private fun CompactHeader(header: HeaderState, show: Boolean) {
    val c = colors()
    val title = header.title ?: return
    val p by animateFloatAsState(if (show) 1f else 0f, tween(200), label = "kopfzeile")
    if (p < 0.01f) return
    Box(
        Modifier.fillMaxWidth().height(52.dp)
            .graphicsLayer { alpha = p }
            .background(c.bg)
            .drawBehind { drawRect(c.border, Offset(0f, size.height - 0.75.dp.toPx()), size.copy(height = 0.75.dp.toPx())) },
    ) {
        header.onBack?.let { back ->
            IconCircleButton(AppIcons.Back, "Zurück", back, Modifier.align(Alignment.CenterStart).padding(start = 12.dp))
        }
        Text(
            title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 64.dp).graphicsLayer { translationY = (1f - p) * 6.dp.toPx() },
        )
    }
}

/** Seitentitel wie DocFlows Kopfzeile: fetter Titel, Untertitel, optional Zurück und ein Element rechts. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = colors()
    if (onBack != null) RegisterBack(onBack)
    val header = LocalHeaderState.current
    SideEffect { header?.title = title; header?.onBack = onBack }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconCircleButton(AppIcons.Back, "Zurück", onBack)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title, color = c.text, fontSize = if (onBack == null) 28.sp else 22.sp, lineHeight = if (onBack == null) 34.sp else 28.sp,
                fontWeight = FontWeight.Bold, letterSpacing = if (onBack == null) (-0.6).sp else (-0.3).sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2)
        }
        trailing()
    }
}

/** Abschnittsüberschrift in Indigo wie bei DocFlow, optional mit kleiner Aktion rechts. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = colors()
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            val press = rememberPress(0.94f)
            Text(
                action, color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.then(press.scaleModifier).clip(PillShape).background(c.accentSoft.copy(alpha = 0.65f))
                    .then(press.clickModifier(onClick = onAction)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Karte: matt mit Haarlinie, Radius 24. Antippbare Karten geben beim Drücken leicht nach. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    spacing: Dp = 12.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val press = rememberPress(0.98f)
    Column(
        modifier.appear()
            .then(if (onClick != null) press.scaleModifier else Modifier)
            .fillMaxWidth()
            .cardSurface()
            .then(if (onClick != null) press.clickModifier(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Pillen-Knopf (DocFlows ActionPill): primary = Indigo gefüllt, sonst matte Fläche mit Haarlinie. */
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
    val press = rememberPress(0.95f)
    val fg = if (primary) c.onAccent else c.text
    Row(
        modifier.then(press.scaleModifier).heightIn(min = 46.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(PillShape)
            .then(if (primary) Modifier.background(c.accent) else Modifier.background(c.cardHigh).border(0.75.dp, c.border, PillShape))
            .then(press.clickModifier(enabled = enabled, onClick = onClick))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (primary) fg else c.accent, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Runder Icon-Knopf 40 dp (DocFlows IconButton). */
@Composable
fun IconCircleButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    val press = rememberPress(0.88f)
    Box(
        modifier.then(press.scaleModifier).size(40.dp)
            .clip(CircleShape)
            .background(c.cardHigh)
            .then(press.clickModifier(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = c.text, modifier = Modifier.size(20.dp))
    }
}

/** Plakette mit Symbol (DocFlows IconBadge): 40 dp, Radius 14, Akzent zart hinterlegt. */
@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = colors().accent, size: Dp = 40.dp) {
    val c = colors()
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.35f)).background(tint.copy(alpha = if (c.isDark) 0.14f else 0.10f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Überschrift einer Karte („Erinnerungen“, „Serviceheft“). */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = colors().text, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

/** Kleine graue Überschrift über einem Wert („Kilometerstand“). */
@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, color = colors().muted, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, modifier = modifier)
}

/** Großer Wert mit kleiner Einheit: „128.450 km“. Ändert sich der Wert, rollen die Ziffern um. */
@Composable
fun BigValue(value: String, unit: String?, color: Color = colors().text, size: Int = 32) {
    val c = colors()
    val style = TextStyle(
        fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-size * 0.025).sp, fontFeatureSettings = TABULAR,
    )
    Row(verticalAlignment = Alignment.Bottom) {
        RollingText(value, style, color)
        if (unit != null) {
            Text(" $unit", color = c.muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = (size * 0.17f).dp))
        }
    }
}

/** Kachel: Label, Wert, Einheit. */
@Composable
fun StatTile(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val c = colors()
    Column(
        modifier.appear().cardSurface(RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, color = c.muted, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        RollingText(value, TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, fontFeatureSettings = TABULAR), c.text)
        Text(unit, color = c.muted, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

/** Umschalter wie „3 Monate | 6 Monate | 12 Monate“: die gewählte Pille gleitet federnd mit. */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = colors()
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier.fillMaxWidth().height(42.dp).clip(PillShape).background(c.cardHigh).border(0.75.dp, c.border, PillShape).padding(3.dp),
    ) {
        val n = options.size.coerceAtLeast(1)
        val itemWidth = maxWidth / n
        val x by animateDpAsState(itemWidth * selected.coerceIn(0, n - 1), spring(dampingRatio = 0.85f, stiffness = 500f), label = "segment")
        Box(
            Modifier.offset(x = x).width(itemWidth).fillMaxHeight()
                .clip(PillShape).background(c.segmentOn).border(0.75.dp, c.accent.copy(alpha = 0.28f), PillShape)
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val color by animateColorAsState(if (on) (if (c.isDark) c.onAccentSoft else c.accent) else c.muted, tween(180), label = "segmentText")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(PillShape)
                        .clickable(interactionSource = null, indication = null, role = Role.Tab) {
                            if (!on) haptics.tick()
                            onSelect(i)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = color, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

/** Fortschrittsbalken 6 dp (Tank, Kosten). Füllt sich beim Anzeigen und gleitet bei Änderungen. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = colors().accent) {
    val c = colors()
    val shown = remember { Animatable(0f) }
    LaunchedEffect(fraction) { shown.animateTo(fraction.coerceIn(0f, 1f), tween(700, easing = Motion.Decelerate)) }
    Box(
        modifier.fillMaxWidth().height(6.dp).drawBehind {
            val r = CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(c.track, cornerRadius = r)
            val w = size.width * shown.value
            if (w > 0f) drawRoundRect(color, size = size.copy(width = w), cornerRadius = r)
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
        modifier.fillMaxWidth().heightIn(min = 52.dp)
            .then(if (onClick != null) press.scaleModifier.then(press.clickModifier(onClick = onClick)) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (trailingText != null) {
            Text(trailingText, color = trailingColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = TextStyle(fontFeatureSettings = TABULAR))
        }
        trailing()
    }
}

/** Trennlinie innerhalb einer Karte. */
@Composable
fun CardDivider() = Box(Modifier.fillMaxWidth().height(0.75.dp).background(colors().border))

/** Status-Pille mit Punkt („Keine Fehler“, „Batterie 12,6 V“). */
@Composable
fun StatusChip(text: String, dot: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pulse: Boolean = false) {
    val c = colors()
    val press = rememberPress(0.95f)
    Row(
        modifier.appear().then(press.scaleModifier).height(42.dp).cardSurface(PillShape)
            .then(if (onClick != null) press.clickModifier(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        PulseDot(dot, pulse)
        Spacer(Modifier.width(8.dp))
        Text(text, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Eingabefeld (DocFlows Textfeld: matte Fläche, Haarlinie, Indigo im Fokus). */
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
    // springt leicht auf, wie ein iOS-Dialog
    val pop = remember { Animatable(0.94f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 600f)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }.border(0.75.dp, c.border, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        containerColor = if (c.isDark) c.cardHigh else c.card,
        titleContentColor = c.text,
        textContentColor = c.text,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.25).sp) },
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
                checkedThumbColor = c.onAccent, checkedTrackColor = c.accent, checkedBorderColor = c.accent,
                uncheckedThumbColor = c.muted, uncheckedTrackColor = c.cardHigh, uncheckedBorderColor = c.border,
            ),
        )
    }
}

/** Leerer Zustand (DocFlows EmptyStateCard): Symbol im Kreis, Titel, Text, optional ein Knopf. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = colors()
    AppCard(padding = PaddingValues(horizontal = 24.dp, vertical = 30.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = c.accent, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.height(2.dp))
            Text(title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(text, color = c.muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
            if (action != null && onAction != null) {
                Spacer(Modifier.height(6.dp))
                PillButton(action, onClick = onAction, icon = AppIcons.Refresh)
            }
        }
    }
}

/** Hinweis „Beispielwerte“ (DocFlows „ausstehend“-Farben). */
@Composable
fun SampleHint(text: String = "Beispielwerte – in den Einstellungen entfernbar") {
    val c = colors()
    Row(
        Modifier.fillMaxWidth().appear().clip(RoundedCornerShape(16.dp)).background(c.warn.copy(alpha = if (c.isDark) 0.08f else 0.07f))
            .border(0.75.dp, c.warn.copy(alpha = 0.22f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Warning, null, tint = c.warn, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = c.warn, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    }
}
