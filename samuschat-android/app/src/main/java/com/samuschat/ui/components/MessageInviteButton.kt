package com.samuschat.ui.components

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.samuschat.SamusChatApplication
import com.samuschat.util.Constants
import com.samuschat.util.messageServerInvite
import com.samuschat.ui.server.ServerInvitePreview

@Composable
fun MessageInviteButton(content: String?) {
    val token = remember(content) { messageServerInvite(content, Constants.BASE_URL) } ?: return
    var open by remember(token) { mutableStateOf(false) }
    val context = LocalContext.current
    if (open) ServerInvitePreview(context.applicationContext as SamusChatApplication, token, { open = false }) {
        android.widget.Toast.makeText(context, "Servidor adicionado à sua lista.", android.widget.Toast.LENGTH_SHORT).show()
    }
    TextButton(onClick = { open = true }) { Text("Ver convite para servidor") }
}
