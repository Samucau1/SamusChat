package com.samuschat.ui.home

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samuschat.ui.theme.ControlBackground
import com.samuschat.ui.theme.PanelBackground

fun visibleSpacePages(workplace: Boolean): List<Int> = if (workplace) listOf(0, 1, 2, 3) else listOf(0, 1, 3)

private val symbols = mapOf(
    1 to "M21 11.5a8.5 8.5 0 0 1-8.5 8.5H5l-3 2v-7.5A8.5 8.5 0 1 1 21 11.5Z",
    0 to "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0",
    2 to "M5 7h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2ZM8 7V5a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M3 12a22 22 0 0 0 18 0M12 12v3"
)

@Composable
fun SpaceNavigation(context: Context, account: String, selected: Int, workplace: Boolean, select: (Int) -> Unit) {
    val preferences = remember(context) { context.getSharedPreferences("space_navigation", Context.MODE_PRIVATE) }
    val preferenceKey = "collapsed:$account"
    var collapsed by remember(account) { mutableStateOf(preferences.getBoolean(preferenceKey, false)) }
    val labels = mapOf(1 to "Pessoal", 0 to "Comunidades", 2 to "Workplace", 3 to "Perfil")
    Surface(color = PanelBackground) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(modifier = Modifier.weight(1f), onClick = {
                    collapsed = !collapsed
                    preferences.edit().putBoolean(preferenceKey, collapsed).apply()
                }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (collapsed) "${labels[selected]} · Mostrar espaços" else "Espaços · Recolher", fontSize = 12.sp)
                        Icon(Icons.Default.ArrowDropDown, null, Modifier.rotate(if (collapsed) 0f else 180f))
                    }
                }
                IconButton(onClick = { select(3) }) { Icon(Icons.Default.Person, "Abrir perfil", tint = if (selected == 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (!collapsed) Surface(color = ControlBackground, shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(1, 0, 2).filter { it != 2 || workplace }.forEach { page ->
                        val symbol = remember(page) { ImageVector.Builder("space-$page", 24.dp, 24.dp, 24f, 24f)
                            .addPath(PathParser().parsePathString(symbols.getValue(page)).toNodes(), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f).build() }
                        TextButton(onClick = { select(page) }, modifier = Modifier.weight(1f).heightIn(min = 62.dp), shape = RoundedCornerShape(9.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (selected == page) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                contentColor = if (selected == page) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(symbol, null, Modifier.size(19.dp), tint = if (selected == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(labels.getValue(page), fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
