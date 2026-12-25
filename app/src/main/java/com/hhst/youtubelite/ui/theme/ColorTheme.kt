package com.hhst.youtubelite.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Color themes for dark mode. Original keeps the neutral black look. */
enum class ColorTheme(val label: String, val background: Color, val surface: Color, val accent: Color) {
    Original("Original", Color.Black, Color(0xFF212121), Color.White),
    Saikou("Saikou", Color(0xFF151218), Color(0xFF26212B), Color(0xFFFF5DAE)),
    Oriax("Oriax", Color(0xFF191412), Color(0xFF2B231F), Color(0xFFFF9A2E)),
    RosePine("Rosé Pine", Color(0xFF191724), Color(0xFF26233A), Color(0xFFEBBCBA)),
    Catppuccin("Catppuccin", Color(0xFF1E1E2E), Color(0xFF313244), Color(0xFFCBA6F7)),
    OneDark("One Dark", Color(0xFF21252B), Color(0xFF2C313A), Color(0xFF61AFEF)),
    Gruvbox("Gruvbox", Color(0xFF282828), Color(0xFF3C3836), Color(0xFFFE8019)),
    Nord("Nord", Color(0xFF2E3440), Color(0xFF3B4252), Color(0xFF88C0D0)),
    Dracula("Dracula", Color(0xFF282A36), Color(0xFF383A4A), Color(0xFFBD93F9)),
    TokyoNight("Tokyo Night", Color(0xFF1A1B26), Color(0xFF292E42), Color(0xFF7AA2F7)),
    GitHub("GitHub", Color(0xFF0D1117), Color(0xFF21262D), Color(0xFF58A6FF)),
    Everforest("Everforest", Color(0xFF2D353B), Color(0xFF3D484D), Color(0xFFA7C080)),
    Kanagawa("Kanagawa", Color(0xFF1F1F28), Color(0xFF2A2A37), Color(0xFF7E9CD8)),
    Monokai("Monokai", Color(0xFF272822), Color(0xFF3E3D32), Color(0xFFF92672)),
    Solarized("Solarized", Color(0xFF002B36), Color(0xFF073642), Color(0xFF268BD2)),
}

object AppColorTheme {
    var current by mutableStateOf(ColorTheme.Original)
    var glass by mutableStateOf(true)
}
