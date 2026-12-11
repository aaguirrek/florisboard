/*
 * Copyright (C) 2026 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.ime.keyboard3.interaction

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.util.fastForEachIndexed
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchPopupKey
import dev.patrickgold.florisboard.ime.window.ImeFormFactor
import kotlinx.coroutines.Job
import org.k3lp.lib.text.K3String
import org.k3lp.lib.text.K3StringOrDescriptor

data class LongPress(
    val anchorBounds: Rect = Rect.Zero,
    val simpleBounds: Rect = Rect.Zero,
    val simpleLabel: K3StringOrDescriptor = K3String.Empty,
    val simpleIndicateExtended: Boolean = false,
    val extendedBounds: Rect = Rect.Zero,
    val extendedKeys: List<TouchPopupKey> = emptyList(),
    val extendedFocusedIndex: Int = 0,
    val extendedJob: Job? = null,
) {
    fun shouldShowSimplePopup(): Boolean {
        return !simpleBounds.isEmpty
    }

    fun shouldShowExtendedPopup(): Boolean {
        return !extendedBounds.isEmpty
    }

    fun getNearestKeyIndex(position: Offset): Int {
        extendedKeys.fastForEachIndexed { index, extendedKey ->
            if (extendedKey.bounds.contains(position)) {
                return index
            }
        }
        return extendedFocusedIndex
    }

    companion object {
        val None = LongPress()
    }
}

fun computePopupAnchorBounds(
    keyBounds: Rect,
    formFactorType: ImeFormFactor.Type = ImeFormFactor.Type.PHONE_PORTRAIT,
): Rect {
    val w = when (formFactorType) {
        ImeFormFactor.Type.PHONE_PORTRAIT -> 0.10f
        ImeFormFactor.Type.PHONE_LANDSCAPE -> 0.08f
        ImeFormFactor.Type.TABLET_PORTRAIT -> 0.085f
        ImeFormFactor.Type.TABLET_LANDSCAPE,
        ImeFormFactor.Type.LARGE_TABLET,
        ImeFormFactor.Type.DESKTOP -> 0.065f
    }
    val heightFactor = when (formFactorType) {
        ImeFormFactor.Type.PHONE_PORTRAIT -> 0.9f
        ImeFormFactor.Type.PHONE_LANDSCAPE -> 0.85f
        else -> 0.9f
    }
    val h = (keyBounds.height * heightFactor).coerceAtLeast(0.05f)
    val rawX = keyBounds.bottomCenter.x - w / 2f
    val x = rawX.coerceIn(0f, (1f - w).coerceAtLeast(0f))
    val y = keyBounds.bottom - h * 2.3f
    return Rect(
        offset = Offset(x, y),
        size = Size(w, h),
    )
}

fun layoutExtendedLongPressKeys(
    extendedKeys: List<TouchPopupKey>,
    anchorBounds: Rect,
): List<TouchPopupKey> {
    if (extendedKeys.isEmpty()) return emptyList()
    val n = extendedKeys.size
    val nLeftMax = (anchorBounds.left / anchorBounds.width.coerceAtLeast(1e-4f)).toInt()
    val nRightMax = ((1f - anchorBounds.right) / anchorBounds.width.coerceAtLeast(1e-4f)).toInt()
    var nLeftUsed0 = 0
    var nRightUsed0 = 0
    var nLeftUsed1 = 0
    var nRightUsed1 = 0
    var nTopUsed1 = 0
    val isMultiLine = n > 5
    val raw = extendedKeys.mapIndexed { index, popupKey ->
        if (index == 0) {
            popupKey.withNewBounds(anchorBounds)
        } else {
            val (xFactor, yFactor) = when {
                isMultiLine && nRightUsed0 == 0 && nRightMax != 0 -> {
                    ++nRightUsed0 to 0
                }
                isMultiLine && nLeftUsed0 == 0 && nLeftMax != 0 -> {
                    -(++nLeftUsed0) to 0
                }
                isMultiLine && nTopUsed1 == 0 -> {
                    0 to -(++nTopUsed1)
                }
                isMultiLine && nRightUsed1 < nRightUsed0 && nRightUsed1 < nRightMax -> {
                    ++nRightUsed1 to -1
                }
                isMultiLine && nLeftUsed1 < nLeftUsed0 && nLeftUsed1 < nLeftMax -> {
                    -(++nLeftUsed1) to -1
                }
                nRightUsed0 <= nLeftUsed0 && nRightUsed0 < nRightMax || nLeftUsed0 >= nLeftMax -> {
                    ++nRightUsed0 to 0
                }
                else -> {
                    -(++nLeftUsed0) to 0
                }
            }
            popupKey.withNewBounds(
                anchorBounds.translate(
                    translateX = xFactor * anchorBounds.width,
                    translateY = yFactor * anchorBounds.height,
                )
            )
        }
    }

    val minLeft = raw.minOf { it.bounds.left }
    val maxRight = raw.maxOf { it.bounds.right }
    val shiftX = when {
        minLeft < 0f && (maxRight - minLeft) <= 1f -> -minLeft
        maxRight > 1f && (maxRight - minLeft) <= 1f -> 1f - maxRight
        else -> 0f
    }
    return raw.map { popupKey ->
        val shifted = if (shiftX != 0f) popupKey.bounds.translate(shiftX, 0f) else popupKey.bounds
        val clampedLeft = shifted.left.coerceIn(0f, (1f - shifted.width).coerceAtLeast(0f))
        popupKey.withNewBounds(
            Rect(
                offset = Offset(clampedLeft, shifted.top),
                size = Size(shifted.width.coerceAtMost(1f - clampedLeft), shifted.height),
            )
        )
    }
}
