package ru.family.control.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object FamilyColors {
    val Background = Color(0xFF08090D)
    val Surface = Color(0xFF12141B)
    val SurfaceElevated = Color(0xFF191C25)
    val GlassBorder = Color(0x26FFFFFF)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA5A8B3)
    val Accent = Color(0xFFC5B8FF)
    val AccentMint = Color(0xFF9EE8D0)
    val Danger = Color(0xFFFF858C)
}

private val DarkScheme = darkColorScheme(
    primary = FamilyColors.Accent,
    onPrimary = Color(0xFF19152A),
    secondary = FamilyColors.AccentMint,
    onSecondary = Color(0xFF10231E),
    background = FamilyColors.Background,
    onBackground = FamilyColors.TextPrimary,
    surface = FamilyColors.Surface,
    onSurface = FamilyColors.TextPrimary,
    surfaceVariant = FamilyColors.SurfaceElevated,
    onSurfaceVariant = FamilyColors.TextSecondary,
    error = FamilyColors.Danger
)

@Composable
fun FamilyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = MaterialTheme.typography,
        content = content
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.085f),
                        Color.White.copy(alpha = 0.035f),
                        FamilyColors.Surface.copy(alpha = 0.82f)
                    )
                )
            )
            .border(BorderStroke(1.dp, FamilyColors.GlassBorder), RoundedCornerShape(24.dp))
            .padding(20.dp),
        content = content
    )
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = FamilyColors.TextSecondary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                color = FamilyColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = FamilyColors.TextSecondary)
        }
        trailing?.invoke()
    }
}

@Composable
fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = FamilyColors.Accent,
            contentColor = Color(0xFF19152A),
            disabledContainerColor = FamilyColors.SurfaceElevated,
            disabledContentColor = FamilyColors.TextSecondary
        )
    ) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun StatusDot(modifier: Modifier = Modifier, color: Color = FamilyColors.AccentMint) {
    Spacer(
        modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
    )
}
