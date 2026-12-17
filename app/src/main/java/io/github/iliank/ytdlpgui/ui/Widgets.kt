// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

// Building blocks styled like the desktop app's .card, .btn-*, .tag, chips and form rows.
package io.github.iliank.ytdlpgui.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val CardShape = RoundedCornerShape(8.dp)
val Mono = FontFamily.Monospace

@Composable
fun NocCard(
    modifier: Modifier = Modifier,
    border: Color = Noc.hairline,
    background: Color = Noc.surface,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(background)
            .border(1.dp, border, CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

enum class Btn { Primary, Secondary, Ghost }

@Composable
fun NocButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: Btn = Btn.Secondary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val fg = when (kind) {
        Btn.Primary, Btn.Ghost -> Noc.accent
        Btn.Secondary -> Noc.text
    }
    val border = when (kind) {
        Btn.Primary -> BorderStroke(1.dp, if (enabled) Noc.accent else Noc.divider)
        Btn.Secondary -> BorderStroke(1.dp, Noc.divider)
        Btn.Ghost -> null
    }
    if (kind == Btn.Ghost) {
        TextButton(onClick = onClick, enabled = enabled, modifier = modifier, shape = CardShape) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(17.dp), tint = fg)
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = if (enabled) fg else Noc.faint, style = MaterialTheme.typography.labelLarge)
        }
        return
    }
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 40.dp), shape = CardShape, border = border,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(17.dp), tint = if (enabled) fg else Noc.faint)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = if (enabled) fg else Noc.faint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

enum class TagKind { Accent, Accent2, Neutral, Outline }

@Composable
fun Tag(text: String, kind: TagKind = TagKind.Neutral, modifier: Modifier = Modifier) {
    val (bg, fg) = when (kind) {
        TagKind.Accent -> Noc.a800 to Noc.a100
        TagKind.Accent2 -> Noc.b800 to Noc.a100
        TagKind.Neutral -> Noc.n800 to Noc.n100
        TagKind.Outline -> Color.Transparent to Noc.accent
    }
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(if (kind == TagKind.Outline) Modifier.border(1.dp, Noc.accent, RoundedCornerShape(6.dp)) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = fg,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
    )
}

/** A toggleable chip: the desktop's preset/extras chips (accent-soft fill and accent border when on). */
@Composable
fun NocChip(label: String, on: Boolean, onClick: () -> Unit, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .clip(shape)
            .background(if (on) Noc.accentSoft else Color.Transparent)
            .border(1.dp, if (on) Noc.a600 else Noc.text.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = if (on) Noc.a300 else Noc.muted)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = if (on) Noc.a300 else Noc.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** A path token chip: literal folders in neutral, %(...)s fields in accent. */
@Composable
fun TokenChip(label: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    val literal = !label.contains("%(")
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .clip(shape)
            .background(if (literal) Noc.text.copy(alpha = 0.08f) else Noc.a900)
            .border(1.dp, if (literal) Noc.text.copy(alpha = 0.18f) else Noc.accent.copy(alpha = 0.4f), shape)
            .padding(start = 9.dp, end = if (trailing != null) 2.dp else 9.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (literal) Noc.n300 else Noc.a200, fontFamily = Mono, fontSize = 12.5.sp)
        trailing?.invoke()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, color = Noc.muted)
}

@Composable
fun Kicker(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Noc.accent, letterSpacing = 1.sp)
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        actions()
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun FlagText(text: String, modifier: Modifier = Modifier, color: Color = Noc.a300) {
    Text(text, modifier, fontFamily = Mono, fontSize = 11.5.sp, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** A labelled select, opening a menu of its options. */
@Composable
fun SelectRow(label: String, value: String, options: List<String>, onSelect: (String) -> Unit, hint: String? = null) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Noc.text.copy(alpha = 0.7f))
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(Noc.surface)
                    .border(1.dp, Noc.divider, CardShape)
                    .clickable { open = true }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ExpandMore, null, tint = Noc.muted)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Noc.surface) {
                options.forEach { opt ->
                    DropdownMenuItem(
                        text = { Text(opt, color = if (opt == value) Noc.a300 else Noc.text) },
                        onClick = {
                            open = false
                            onSelect(opt)
                        },
                    )
                }
            }
        }
        if (hint != null) FlagText(hint, color = Noc.muted)
    }
}

@Composable
fun ToggleRow(label: String, on: Boolean, onToggle: (Boolean) -> Unit, hint: String? = null) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).clickable { onToggle(!on) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) FlagText(hint, color = Noc.muted)
        }
        Switch(
            checked = on, onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Noc.a100, checkedTrackColor = Noc.accent,
                uncheckedThumbColor = Noc.n500, uncheckedTrackColor = Noc.surface, uncheckedBorderColor = Noc.divider,
            ),
        )
    }
}

/** The desktop's check-circle rows (file flags, queue behaviour). */
@Composable
fun CheckRow(label: String, on: Boolean, onToggle: () -> Unit, desc: String? = null, flag: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .border(1.dp, if (on) Noc.accent.copy(alpha = 0.45f) else Noc.text.copy(alpha = 0.12f), CardShape)
            .clickable(onClick = onToggle)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            if (on) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null,
            Modifier.size(20.dp), tint = if (on) Noc.accent else Noc.n700,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (desc != null) Text(desc, style = MaterialTheme.typography.bodySmall)
            if (flag != null) FlagText(flag, color = Noc.muted)
        }
    }
}

@Composable
fun NocTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    mono: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it, color = Noc.faint) } },
        singleLine = singleLine,
        minLines = minLines,
        trailingIcon = trailing,
        shape = CardShape,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = if (mono) Mono else Inter),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Noc.accent,
            unfocusedBorderColor = Noc.divider,
            focusedContainerColor = Noc.surface,
            unfocusedContainerColor = Noc.surface,
            cursorColor = Noc.accent,
            focusedLabelColor = Noc.accent,
            unfocusedLabelColor = Noc.muted,
        ),
    )
}

@Composable
fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit, note: String? = null) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).clickable(onClick = onClick).padding(vertical = 7.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) Noc.accent else Noc.divider, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(9.dp).clip(CircleShape).background(Noc.accent))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ConfirmDialog(
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Noc.surface,
        title = title?.let { { Text(it, style = MaterialTheme.typography.titleMedium) } },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirmLabel, color = Noc.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Noc.muted) } },
    )
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Noc.a400, track: Color = Noc.n800) {
    Box(modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(5.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}
