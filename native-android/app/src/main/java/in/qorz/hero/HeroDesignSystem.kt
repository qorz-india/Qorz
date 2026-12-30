package `in`.qorz.hero

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared visual primitives for the QORZ Hero redesign.
 * These are presentation-only: no booking, payment, location or API behavior.
 */
internal object HeroDesign {
    val Canvas = Color(0xFFFFFAF7)
    val Orange = Color(0xFFE76523)
    val Ink = Color(0xFF24282D)
    val Muted = Color(0xFF747B83)
    val Line = Color(0xFFE3E6E9)
    val Success = Color(0xFF218838)
    val Danger = Color(0xFFB23A32)
    val CardRadius = 20.dp
    val ControlRadius = 14.dp
}

@Composable
internal fun HeroSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = HeroDesign.Ink,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = HeroDesign.Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
internal fun HeroSurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HeroDesign.CardRadius),
        color = Color.White,
        border = BorderStroke(1.dp, HeroDesign.Line),
        shadowElevation = 2.dp
    ) {
        content()
    }
}

@Composable
internal fun HeroStatusPill(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = HeroDesign.Success
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.18f))
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = color,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


/** Reusable loading/empty/error panel; callbacks remain owned by the screen. */
@Composable
internal fun HeroFeedbackPanel(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    loading: Boolean = false
) {
    val tone = if (isError) HeroDesign.Danger else HeroDesign.Orange
    HeroSurfaceCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (loading) {
                androidx.compose.material3.CircularProgressIndicator(
                    color = tone,
                    strokeWidth = 2.dp
                )
            }
            Text(
                text = title,
                color = HeroDesign.Ink,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                text = message,
                color = HeroDesign.Muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(HeroDesign.ControlRadius)
                ) {
                    Text(actionLabel, color = tone, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
