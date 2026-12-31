package com.booru.app.core.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.booru.app.core.i18n.AppLanguage
import com.booru.app.core.i18n.Strings
import kotlinx.coroutines.delay

private const val ConfirmArmGuardMs = 450L

@Composable
fun AnimatedConfirmDeleteButton(
    onConfirmed: () -> Unit,
    lang: AppLanguage,
    modifier: Modifier = Modifier,
    initialIcon: ImageVector = Icons.Rounded.DeleteOutline,
    initialText: String? = null,
    confirmText: String = Strings.confirmDeleteAction(lang),
    resetTimeoutMs: Long = 3500L,
    height: Dp = 38.dp,
    compact: Boolean = false,
    idleContainerColor: Color = if (compact) Color.Transparent else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
    idleContentColor: Color = MaterialTheme.colorScheme.error,
    shape: androidx.compose.ui.graphics.Shape? = null,
    contentPadding: Dp? = null,
    fillContentWidth: Boolean = false,
    contentDescription: String = initialText ?: Strings.tr(lang, "Delete", "Удалить", "削除", "删除", "삭제", "حذف")
) {
    var isConfirming by remember { mutableStateOf(false) }
    var armedAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isConfirming) {
        if (isConfirming) {
            delay(resetTimeoutMs)
            isConfirming = false
        }
    }

    val animatedContainerColor by animateColorAsState(
        targetValue = if (isConfirming) MaterialTheme.colorScheme.error else idleContainerColor,
        animationSpec = Motion.effectsDefault(),
        label = "confirmDeleteContainer"
    )

    val animatedContentColor by animateColorAsState(
        targetValue = if (isConfirming) MaterialTheme.colorScheme.onError else idleContentColor,
        animationSpec = Motion.effectsDefault(),
        label = "confirmDeleteContent"
    )

    val pressSource = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            if (isConfirming) {
                if (SystemClock.uptimeMillis() - armedAt >= ConfirmArmGuardMs) {
                    isConfirming = false
                    onConfirmed()
                }
            } else {
                armedAt = SystemClock.uptimeMillis()
                isConfirming = true
            }
        },
        shape = shape ?: pressMorphShape(pressSource),
        interactionSource = pressSource,
        color = animatedContainerColor,
        contentColor = animatedContentColor,
        modifier = modifier
            .height(height)
            .semantics {
                this.contentDescription = if (isConfirming) confirmText else contentDescription
            }
    ) {
        AnimatedContent(
            targetState = isConfirming,
            transitionSpec = {
                (fadeIn(animationSpec = Motion.effectsDefault()) +
                    scaleIn(initialScale = 0.90f, animationSpec = Motion.spatialDefault()))
                    .togetherWith(
                        fadeOut(animationSpec = Motion.effectsFast()) +
                            scaleOut(targetScale = 0.90f, animationSpec = Motion.effectsDefault())
                    ).using(
                        SizeTransform(clip = false) { _, _ ->
                            Motion.spatialDefault()
                        }
                    )
            },
            contentAlignment = Alignment.Center,
            modifier = if (fillContentWidth) Modifier.fillMaxHeight().fillMaxWidth() else Modifier.fillMaxHeight(),
            label = "confirmDeleteContentAnim"
        ) { confirming ->
            if (confirming) {
                Row(
                    modifier = Modifier.padding(horizontal = contentPadding ?: 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = animatedContentColor
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = confirmText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = animatedContentColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = contentPadding ?: if (initialText != null) 12.dp else if (compact) 8.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = initialIcon,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                        tint = animatedContentColor
                    )
                    if (initialText != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = initialText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = animatedContentColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
