package com.samuschat.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable fun MessageEditDialog(original: String, close: () -> Unit, save: (String) -> Unit) {
    var text by remember(original) { mutableStateOf(original) }
    AlertDialog(onDismissRequest = close, title = { Text("Editar mensagem") },
        text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Mensagem") }, maxLines = 6,
            isError = text.isBlank() || text.length > 2000, supportingText = { Text("${text.length}/2000") }) },
        confirmButton = { TextButton(onClick = { save(text); close() }, enabled = text.isNotBlank() && text.length <= 2000 && text != original) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancelar") } })
}
