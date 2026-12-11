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

package dev.patrickgold.florisboard.ime.keyboard3.touch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.patrickgold.florisboard.ime.keyboard3.hint.LongPressKeyHintPlacement
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.k3lp.lib.meta.source.SourceFileRef
import org.k3lp.lib.text.asK3String
import org.k3lp.model.key.K3Key
import org.k3lp.model.key.K3KeyId

class TouchModelSplitTest : FreeSpec({
    val dummyOrigin = object : SourceFileRef {
        override fun toString() = "TouchModelSplitTest"
    }

    fun makeKeyRow(count: Int): List<TouchKey> {
        val w = 1f / count
        return (0 until count).map { idx ->
            val bounds = Rect(Offset(idx * w, 0f), Size(w, 0.25f))
            TouchKey(
                bounds = bounds,
                hitbox = bounds,
                display = "k$idx".asK3String(),
                attrs = K3Key(id = K3KeyId("k$idx"), output = "k".asK3String(), origin = dummyOrigin),
                flick = null,
                isShiftKey = false,
                isRepeatable = false,
                isSuitableForSpaceBarDisplayOverride = false,
                isSuitableForSimplePopup = true,
                isSuitableForExtendedPopup = false,
                extendedPopupKeys = emptyList(),
                longPressKeyHint = null,
                longPressKeyHintPlacement = LongPressKeyHintPlacement.TOP_END,
                shouldOverrideDisplayWithMultiTapKeys = false,
                shouldHighlightPendingMultiTapKey = false,
                multiTapKeys = emptyList(),
            )
        }
    }

    "split layout leaves center thumb gap without overlapping bounds" {
        val row = makeKeyRow(10)
        val split = applySplitBoundsToRow(row)
        split.size shouldBe 10

        val leftHalf = split.subList(0, 5)
        val rightHalf = split.subList(5, 10)

        leftHalf.first().bounds.left shouldBeLessThanOrEqual 0.001f
        leftHalf.last().bounds.right shouldBeLessThanOrEqual 0.421f

        rightHalf.first().bounds.left shouldBeGreaterThanOrEqual 0.579f
        rightHalf.last().bounds.right shouldBeGreaterThanOrEqual 0.999f

        // No key bounds overlap the center thumb gap (0.43..0.57)
        for (key in split) {
            (key.bounds.left < 0.57f && key.bounds.right > 0.43f).shouldBeFalse()
        }

        // Hitboxes partition [0f, 1f] cleanly
        leftHalf.first().hitbox.left shouldBe 0f
        leftHalf.last().hitbox.right shouldBe 0.5f
        rightHalf.first().hitbox.left shouldBe 0.5f
        rightHalf.last().hitbox.right shouldBe 1f
    }

    "split layout preserves 1-key rows unchanged" {
        val single = makeKeyRow(1)
        val split = applySplitBoundsToRow(single)
        split.size shouldBe 1
        (split.first().bounds == single.first().bounds).shouldBeTrue()
    }
})
