package com.samuschat.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ThemePicker() {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Aparência • ${LocalAppTheme.current.title}") }
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeOptions()
            TextButton(onClick = { open = false }) { Text("Concluir") }
        }
    }
}
@Composable private fun ThemeOptions() {
    val context = LocalContext.current
    val selected = LocalAppTheme.current
    Text("Aparência do aplicativo", style = MaterialTheme.typography.titleLarge)
    Text("Escolha suas cores. A preferência fica salva neste aparelho.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    AppTheme.values().forEach { option ->
        Surface(color = if (selected == option) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().selectable(selected == option, role = Role.RadioButton,
                onClick = { saveAppTheme(context, option) }).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(option.accent, option.panel, option.chat)), RoundedCornerShape(12.dp)))
                Text(option.title, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge)
                RadioButton(selected == option, onClick = null)
            }
        }
    }
}
