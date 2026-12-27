package si.mojefinance.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Prihodek = Color(0xFF00803C)
val Odhodek = Color(0xFFC0504D)

private val Light = lightColorScheme(
    primary = Color(0xFF1F3864),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E1F2),
    onPrimaryContainer = Color(0xFF0B1A33),
    secondary = Color(0xFF00803C),
    secondaryContainer = Color(0xFFD5EEDD),
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFF8F9FC),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9C2F0),
    onPrimary = Color(0xFF0B1A33),
    primaryContainer = Color(0xFF2B4A80),
    onPrimaryContainer = Color(0xFFD9E1F2),
    secondary = Color(0xFF7FD19B),
    secondaryContainer = Color(0xFF1E5133),
)

@Composable
fun MojeFinanceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
