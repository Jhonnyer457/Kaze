package com.hhst.youtubelite.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R
import com.hhst.youtubelite.ui.theme.AppColorTheme
import com.hhst.youtubelite.ui.theme.ColorTheme

@Composable
fun ColorThemeDialog(onSelect: (ColorTheme) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_colors)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
        text = {
            Column {
            val manager: com.hhst.youtubelite.extension.ExtensionManager = org.koin.compose.koinInject()
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_glass), Modifier.weight(1f))
                androidx.compose.material3.Switch(AppColorTheme.glass, onCheckedChange = { manager.setGlass(it) })
            }
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 380.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ColorTheme.entries.toList()) { theme ->
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.clip(shape).background(theme.background)
                            .border(2.dp, if (theme == AppColorTheme.current) theme.accent else theme.surface, shape)
                            .clickable { onSelect(theme) }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(theme.accent, theme.surface, theme.accent.copy(alpha = .6f)).forEach {
                                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(6.dp)).background(it))
                            }
                        }
                        Text(theme.label, Modifier.fillMaxWidth().padding(top = 6.dp), maxLines = 1,
                            color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            }
        },
    )
}
