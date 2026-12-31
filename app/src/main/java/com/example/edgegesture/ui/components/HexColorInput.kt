package com.example.edgegesture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t
import java.util.Locale

fun formatHexRgb(
    red: Int,
    green: Int,
    blue: Int,
): String {
    val r = red.coerceIn(0, 255)
    val g = green.coerceIn(0, 255)
    val b = blue.coerceIn(0, 255)
    return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
}

/**
 * Parses a 6-digit `#RRGGBB` / `RRGGBB` (or 8-digit `AARRGGBB` paste) hex color into RGB channels.
 */
fun parseHexRgb(raw: String): Triple<Int, Int, Int>? {
    val cleaned = raw.trim().removePrefix("#").trim()
    val rgbHex =
        when (cleaned.length) {
            6 -> cleaned
            8 -> cleaned.substring(2)
            else -> return null
        }
    if (!rgbHex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val r = rgbHex.substring(0, 2).toIntOrNull(16) ?: return null
    val g = rgbHex.substring(2, 4).toIntOrNull(16) ?: return null
    val b = rgbHex.substring(4, 6).toIntOrNull(16) ?: return null
    return Triple(r, g, b)
}

@Composable
fun HexColorInputRow(
    red: Int,
    green: Int,
    blue: Int,
    onColorChange: (Int, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val r = red.coerceIn(0, 255)
    val g = green.coerceIn(0, 255)
    val b = blue.coerceIn(0, 255)
    val canonicalHex = remember(r, g, b) { String.format(Locale.US, "%02X%02X%02X", r, g, b) }
    var text by remember { mutableStateOf(canonicalHex) }

    LaunchedEffect(canonicalHex) {
        val currentParsed = parseHexRgb(text)
        if (currentParsed == null || currentParsed != Triple(r, g, b)) {
            text = canonicalHex
        }
    }

    val isInvalid = text.isNotEmpty() && text.length != 6 && text.length != 8

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(r / 255f, g / 255f, b / 255f))
                    .border(
                        width = 1.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    ),
        )

        OutlinedTextField(
            value = text,
            onValueChange = { incoming ->
                val filtered =
                    incoming
                        .removePrefix("#")
                        .filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                        .uppercase(Locale.US)
                        .take(8)
                text = filtered
                val parsed = parseHexRgb(filtered)
                if (parsed != null && parsed != Triple(r, g, b)) {
                    haptics?.sliderTick()
                    onColorChange(parsed.first, parsed.second, parsed.third)
                }
            },
            label = { Text(t("Hex 色号", "Hex Color")) },
            prefix = {
                Text(
                    text = "#",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            placeholder = {
                Text(
                    text = "146C43",
                    fontFamily = FontFamily.Monospace,
                )
            },
            isError = isInvalid,
            singleLine = true,
            textStyle =
                MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                ),
            shape = RoundedCornerShape(14.dp),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            modifier = Modifier.weight(1f),
        )
    }
}
