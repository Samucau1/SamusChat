package com.samuschat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.samuschat.ui.call.CallContact
import com.samuschat.ui.theme.appAccentGradient

@Composable fun VoiceAvatar(person: CallContact, click: () -> Unit) {
    Box(Modifier.size(48.dp).border(2.dp, appAccentGradient(), RoundedCornerShape(16.dp))
        .clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Abrir perfil", onClick = click)
        .semantics { contentDescription = "Ver perfil de ${person.username}" }.padding(4.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Person, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        AppearanceImage(person.avatarUrl, null, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
        if (person.muted == true || person.cameraEnabled == true || person.sharing == true) {
            Text(when { person.sharing == true -> "▶"; person.cameraEnabled == true -> "▣"; else -> "●" },
                Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp)),
                color = if (person.muted == true && person.sharing != true && person.cameraEnabled != true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall)
        }
    }
}
@Composable fun MediaStateBadges(muted: Boolean, camera: Boolean, sharing: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (muted) Text("◉ Microfone silenciado", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
        if (camera) Text("▣ Câmera ligada", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        if (sharing) Text("▶ Transmitindo tela", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
    }
}
