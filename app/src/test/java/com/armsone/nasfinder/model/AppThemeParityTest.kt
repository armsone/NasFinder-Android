package com.armsone.nasfinder.model

import androidx.compose.ui.graphics.Color
import com.armsone.nasfinder.ui.theme.paletteFor
import org.junit.Assert.assertEquals
import org.junit.Test

class AppThemeParityTest {
    @Test
    fun `four themes keep order and next wraps`() {
        assertEquals(
            listOf(
                AppTheme.AUTOMATIC,
                AppTheme.LIGHT,
                AppTheme.NIGHT,
                AppTheme.ULTRON,
            ),
            AppTheme.entries,
        )
        AppTheme.entries.forEachIndexed { index, theme ->
            assertEquals(AppTheme.entries[(index + 1) % AppTheme.entries.size], theme.next)
        }
    }

    @Test
    fun `legacy raw ids fold into the four themes and unknown values default to automatic`() {
        assertEquals(AppTheme.AUTOMATIC, AppTheme.fromStored("auto"))
        assertEquals(AppTheme.AUTOMATIC, AppTheme.fromStored("automatic"))
        assertEquals(AppTheme.LIGHT, AppTheme.fromStored("light"))
        assertEquals(AppTheme.AUTOMATIC, AppTheme.fromStored("system"))
        assertEquals(AppTheme.LIGHT, AppTheme.fromStored("medium"))
        assertEquals(AppTheme.LIGHT, AppTheme.fromStored("bkstyle"))
        assertEquals(AppTheme.LIGHT, AppTheme.fromStored("friday"))
        assertEquals(AppTheme.NIGHT, AppTheme.fromStored("night"))
        assertEquals(AppTheme.NIGHT, AppTheme.fromStored("dark"))
        assertEquals(AppTheme.NIGHT, AppTheme.fromStored("jarvis"))
        assertEquals(AppTheme.ULTRON, AppTheme.fromStored("ultron"))
        assertEquals(AppTheme.AUTOMATIC, AppTheme.fromStored("SKEUOMORPHIC"))
        assertEquals(AppTheme.AUTOMATIC, AppTheme.fromStored("REMOVED_OLD_ICON"))
        assertEquals(AppTheme.AUTOMATIC, AppTheme.fromStored(null))
    }

    @Test
    fun `automatic follows the device mode and manual themes stay fixed`() {
        assertEquals(paletteFor(AppTheme.LIGHT), paletteFor(AppTheme.AUTOMATIC, systemDark = false))
        assertEquals(paletteFor(AppTheme.NIGHT), paletteFor(AppTheme.AUTOMATIC, systemDark = true))
        listOf(AppTheme.LIGHT, AppTheme.NIGHT, AppTheme.ULTRON).forEach { theme ->
            assertEquals(paletteFor(theme, systemDark = false), paletteFor(theme, systemDark = true))
        }
        assertEquals("자동", AppTheme.AUTOMATIC.title)
    }

    @Test
    fun `light and night carry the playground colours`() {
        val light = paletteFor(AppTheme.LIGHT)
        assertEquals(Color(0xFFF7EFE3), light.background)
        assertEquals(Color(0xFFFFFAF1), light.elevated)
        assertEquals(Color(0xFF2A1F16), light.text)
        assertEquals(Color(0xFF9A4A12), light.accent)
        val night = paletteFor(AppTheme.NIGHT)
        assertEquals(Color(0xFF0C1420), night.background)
        assertEquals(Color(0xFF121C2B), night.elevated)
        assertEquals(Color(0xFFE3EDF7), night.text)
        assertEquals(Color(0xFF4CC2E6), night.accent)
    }

    @Test
    fun `ultron carries the requested page, text, secondary, accent, border and panel colours`() {
        val ultron = paletteFor(AppTheme.ULTRON)
        assertEquals(Color(0xFF121316), ultron.background)
        assertEquals(Color(0xFFE6E7EA), ultron.text)
        assertEquals(Color(0xFF8E929B), ultron.secondary)
        assertEquals(Color(0xFFB8BBC2), ultron.secondaryAlt)
        assertEquals(Color(0xFFF2566A), ultron.accent)
        assertEquals(Color(0xFF2B2E34), ultron.border)
        assertEquals(Color(0xFF1A1C20), ultron.elevated)
        assertEquals(Color(0xFF202328), ultron.surface)
        assertEquals(Color(0xFF272A30), ultron.pressed)
        assertEquals(Color(0xFF1A0508), ultron.onAccent)
    }
}
