package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AnimatedStudentBadge(
    modifier: Modifier = Modifier,
    text: String = "Étudiant",
    compact: Boolean = false
) {
    val infiniteTransition = rememberInfiniteTransition(label = "student_gradient_transition")

    // Animated offset for moving gradient
    val offsetProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "gradient_offset"
    )

    // Animated pulse scale/alpha for glow
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    val violetGradientColors = listOf(
        Color(0xFF7C3AED), // Deep Violet
        Color(0xFFA855F7), // Bright Purple
        Color(0xFFE879F9), // Fuchsia Glow Accent
        Color(0xFFC084FC), // Lavender
        Color(0xFF6D28D9), // Electric Violet
        Color(0xFF7C3AED)  // Loop
    )

    val movingBrush = Brush.linearGradient(
        colors = violetGradientColors,
        start = Offset(offsetProgress, 0f),
        end = Offset(offsetProgress + 350f, 350f)
    )

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFE879F9).copy(alpha = glowAlpha),
            Color(0xFFA855F7).copy(alpha = 0.7f),
            Color(0xFFC084FC).copy(alpha = glowAlpha),
            Color(0xFF8B5CF6).copy(alpha = 0.5f)
        ),
        start = Offset(offsetProgress, offsetProgress),
        end = Offset(offsetProgress + 200f, 0f)
    )

    val cornerRadius = if (compact) 6.dp else 10.dp
    val hPadding = if (compact) 6.dp else 10.dp
    val vPadding = if (compact) 2.dp else 5.dp
    val fontSize = if (compact) 10.sp else 12.sp
    val iconSize = if (compact) 11.dp else 15.dp

    Box(
        modifier = modifier
            .shadow(
                elevation = if (compact) 2.dp else 4.dp,
                shape = RoundedCornerShape(cornerRadius),
                ambientColor = Color(0xFFA855F7).copy(alpha = 0.5f),
                spotColor = Color(0xFFC084FC).copy(alpha = 0.7f)
            )
            .clip(RoundedCornerShape(cornerRadius))
            .background(movingBrush)
            .border(
                width = 1.dp,
                brush = borderBrush,
                shape = RoundedCornerShape(cornerRadius)
            )
            .padding(horizontal = hPadding, vertical = vPadding)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.School,
                contentDescription = "Étudiant",
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
            Spacer(modifier = Modifier.width(if (compact) 3.dp else 6.dp))
            Text(
                text = text,
                fontSize = fontSize,
                fontWeight = FontWeight.Black,
                color = Color.White,
                letterSpacing = 0.4.sp
            )
            if (!compact) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.Stars,
                    contentDescription = null,
                    tint = Color(0xFFFDE047).copy(alpha = glowAlpha),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}
