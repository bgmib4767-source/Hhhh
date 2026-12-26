package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CaptionSpeaker
import com.example.model.CaptionState
import com.example.ui.theme.JarvisCaptionWhite
import com.example.ui.theme.TextDim
import com.example.ui.theme.UserCaptionAmber
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrbCaptions(
    caption: CaptionState,
    modifier: Modifier = Modifier
) {
    val words = remember(caption.text) {
        caption.text.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
    }

    val burstProgress = remember { Animatable(1f) }
    val activeIdx = caption.activeWordIndex.coerceIn(-1, words.lastIndex)

    LaunchedEffect(caption.version, activeIdx) {
        if (activeIdx >= 0) {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
    }

    // Show a rolling window of words so caption stays within 3 clean centered lines
    val maxVisibleWords = 20
    val windowStart = if (words.size > maxVisibleWords && activeIdx >= maxVisibleWords - 4) {
        (activeIdx - (maxVisibleWords - 6)).coerceAtLeast(0)
    } else if (words.size > maxVisibleWords) {
        words.size - maxVisibleWords
    } else {
        0
    }
    val visibleWords = remember(words, windowStart) {
        words.subList(windowStart, words.size)
    }
    val activeColor = if (caption.speaker == CaptionSpeaker.USER) {
        UserCaptionAmber
    } else {
        JarvisCaptionWhite
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp, max = 104.dp)
            .padding(horizontal = 24.dp)
            .testTag("orb_captions"),
        contentAlignment = Alignment.Center
    ) {
        if (visibleWords.isEmpty()) return@Box

        // Subtle particle burst behind the assembling current word
        if (burstProgress.value < 0.99f && activeIdx >= 0) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            ) {
                val p = burstProgress.value
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val alpha = (1f - p) * 0.85f
                val dotColor = activeColor.copy(alpha = alpha)
                for (i in 0 until 14) {
                    val angle = (i / 14f) * (Math.PI * 2.0).toFloat() + (activeIdx * 0.7f)
                    val startDist = 28f + (i % 3) * 18f
                    val dist = startDist * (1f - p)
                    drawCircle(
                        color = dotColor,
                        radius = (2.6f * (1f - p * 0.5f)).dp.toPx().coerceAtLeast(1.2f),
                        center = Offset(
                            x = cx + cos(angle) * dist * density,
                            y = cy + sin(angle) * dist * 0.45f * density
                        )
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            maxLines = 3
        ) {
            visibleWords.forEachIndexed { localIdx, word ->
                val globalIdx = windowStart + localIdx
                val isCurrent = globalIdx == activeIdx
                val isPast = activeIdx >= 0 && globalIdx < activeIdx
                val isFuture = activeIdx >= 0 && globalIdx > activeIdx

                if (isFuture) {
                    return@forEachIndexed
                }

                val wordAlpha = when {
                    isCurrent -> 0.35f + 0.65f * burstProgress.value
                    isPast -> 0.58f
                    else -> 0.92f
                }
                val wordColor: Color = when {
                    isCurrent -> activeColor
                    isPast -> if (caption.speaker == CaptionSpeaker.USER) {
                        UserCaptionAmber.copy(alpha = 0.55f)
                    } else {
                        TextDim.copy(alpha = 0.92f)
                    }
                    else -> activeColor
                }

                Text(
                    text = word,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = if (isCurrent) 19.sp else 17.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = wordColor
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        alpha = wordAlpha
                        if (isCurrent) {
                            val s = 0.90f + 0.10f * burstProgress.value
                            scaleX = s
                            scaleY = s
                            translationY = (1f - burstProgress.value) * 6f
                        }
                    }
                )
            }
        }
    }
}
