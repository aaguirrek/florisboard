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
import dev.patrickgold.florisboard.ime.keyboard3.ImeLayerIds
import dev.patrickgold.florisboard.ime.keyboard3.hint.LongPressKeyHintPlacement
import dev.patrickgold.florisboard.ime.keyboard3.touch.CustomLayoutOverrides
import dev.patrickgold.florisboard.ime.keyboard3.touch.KeyOverride
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchKey
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchKeyboard
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchLayer
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchPopupKey
import dev.patrickgold.florisboard.ime.keyboard3.touch.applyCustomOverridesToKey
import dev.patrickgold.florisboard.ime.keyboard3.touch.applySplitBoundsToRow
import dev.patrickgold.florisboard.ime.window.ImeFormFactor
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.k3lp.lib.meta.source.SourceFileRef
import org.k3lp.lib.text.K3String
import org.k3lp.lib.text.asK3String
import org.k3lp.model.key.K3Key
import org.k3lp.model.key.K3KeyId

private object TestSourceRef : SourceFileRef {
    override fun toString() = "TestSourceRef"
}

private fun makeTestKey(id: String, output: String, bounds: Rect): TouchKey {
    val k3 = K3Key(
        id = K3KeyId(id),
        output = output.asK3String(),
        origin = TestSourceRef,
    )
    return TouchKey(
        bounds = bounds,
        hitbox = bounds,
        display = output.asK3String(),
        attrs = k3,
        flick = null,
        isShiftKey = false,
        isRepeatable = false,
        isSuitableForSpaceBarDisplayOverride = false,
        isSuitableForSimplePopup = true,
        isSuitableForExtendedPopup = true,
        extendedPopupKeys = emptyList(),
        longPressKeyHint = null,
        longPressKeyHintPlacement = LongPressKeyHintPlacement.TOP_END,
        shouldOverrideDisplayWithMultiTapKeys = false,
        shouldHighlightPendingMultiTapKey = false,
        multiTapKeys = emptyList(),
    )
}

class FormFactorPointerAndLayoutTest : FunSpec({
    test("computePopupAnchorBounds and layoutExtendedLongPressKeys stay within 0..1 across all 6 form factors") {
        val sampleKeyPositions = listOf(
            Rect(0f, 0f, 0.1f, 0.25f),      // left edge key (e.g. 'q')
            Rect(0.45f, 0.25f, 0.55f, 0.5f), // center key (e.g. 'g')
            Rect(0.9f, 0f, 1.0f, 0.25f),    // right edge key (e.g. 'p')
        )
        val popupCounts = listOf(3, 7)

        for (formFactor in ImeFormFactor.Type.entries) {
            for (keyBounds in sampleKeyPositions) {
                val anchor = computePopupAnchorBounds(keyBounds, formFactor)
                anchor.left shouldBeGreaterThanOrEqual 0f
                anchor.right shouldBeLessThanOrEqual 1f
                anchor.width shouldBeGreaterThan 0f
                anchor.height shouldBeGreaterThan 0f

                for (count in popupCounts) {
                    val popups = (0 until count).map { idx ->
                        val ch = ('1' + idx).toString()
                        TouchPopupKey(
                            bounds = Rect.Zero,
                            display = ch.asK3String(),
                            data = K3Key(
                                id = K3KeyId("lp_$idx"),
                                output = ch.asK3String(),
                                origin = TestSourceRef,
                            ),
                        )
                    }
                    val laidOut = layoutExtendedLongPressKeys(popups, anchor)
                    laidOut.size shouldBe count
                    for (popup in laidOut) {
                        popup.bounds.left shouldBeGreaterThanOrEqual 0f
                        popup.bounds.right shouldBeLessThanOrEqual 1.0001f
                        popup.bounds.width shouldBeGreaterThan 0f
                        popup.bounds.height shouldBeGreaterThan 0f
                    }
                    val longPress = LongPress(
                        anchorBounds = anchor,
                        extendedBounds = anchor,
                        extendedKeys = laidOut,
                        extendedFocusedIndex = 0,
                    )
                    for ((idx, popup) in laidOut.withIndex()) {
                        longPress.getNearestKeyIndex(popup.bounds.center) shouldBe idx
                    }
                }
            }
        }
    }

    test("TouchKeyboard.findKey and TrackpadCursorController behave accurately in landscape and tablet") {
        val keys = (0 until 10).map { col ->
            val left = col * 0.1f
            val ch = "qwertyuiop"[col].toString()
            makeTestKey("k_$ch", ch, Rect(left, 0f, left + 0.1f, 0.25f))
        }
        val keyboard = TouchKeyboard(
            layers = mapOf(ImeLayerIds.Base to TouchLayer(keys)),
            rowCount = 4,
            minDeviceWidthMm = 0,
        )

        // Landscape 2400x1080 hit detection
        val landWidth = 2400f
        val landHeight = 560f
        val qNorm = Offset(120f / landWidth, 70f / landHeight)
        val pNorm = Offset(2280f / landWidth, 70f / landHeight)
        (keyboard.findKey(ImeLayerIds.Base, qNorm)?.attrs?.output as? K3String)?.toText() shouldBe "q"
        (keyboard.findKey(ImeLayerIds.Base, pNorm)?.attrs?.output as? K3String)?.toText() shouldBe "p"

        // Tablet 2560x1600 hit detection & trackpad scrub
        val tabletWidth = 2560f
        val tabletHeight = 720f
        val tNorm = Offset(1152f / tabletWidth, 90f / tabletHeight)
        (keyboard.findKey(ImeLayerIds.Base, tNorm)?.attrs?.output as? K3String)?.toText() shouldBe "t"

        val trackpad = TrackpadCursorController(deadzonePx = 12f, stepXPx = 16f, stepYPx = 32f)
        trackpad.onDown(1280f, 650f)
        val scrub = trackpad.onMove(1344f, 650f)
        scrub.becameActive.shouldBeTrue()
        scrub.dx shouldBe 4
        scrub.dy shouldBe 0
    }

    test("CustomLayoutOverrides serializer, resolveKeyOverride, applyCustomOverridesToKey, and split width work") {
        val original = CustomLayoutOverrides(
            enabled = true,
            splitHalfWidth = 0.38f,
            extraSymbolRow = listOf("@", "_", "/", "#"),
            keyOverrides = mapOf(
                "n" to KeyOverride(label = "ñ", output = "ñ", longPressOutput = "n", widthMultiplier = 1.3f),
            ),
            autoSplitOnTabletLandscape = true,
        )
        val encoded = CustomLayoutOverrides.Serializer.serialize(original)
        val decoded = CustomLayoutOverrides.Serializer.deserialize(encoded)
        decoded shouldBe original

        val disabled = original.copy(enabled = false)
        disabled.resolveKeyOverride("k_n", "n").shouldBeNull()
        val resolved = original.resolveKeyOverride("k_n", "n").shouldNotBeNull()
        resolved.output shouldBe "ñ"

        val rawN = K3Key(
            id = K3KeyId("n"),
            output = "n".asK3String(),
            width = 1.0,
            origin = TestSourceRef,
        )
        val (overriddenKey, applied) = applyCustomOverridesToKey(rawN, original)
        applied.shouldNotBeNull()
        (overriddenKey.output as? K3String)?.toText() shouldBe "ñ"
        overriddenKey.width shouldBe 1.3f.toDouble()

        val fullRow = (0 until 10).map { col ->
            val left = col * 0.1f
            makeTestKey("col_$col", "a", Rect(left, 0f, left + 0.1f, 0.25f))
        }
        val split = applySplitBoundsToRow(fullRow, halfWidth = original.splitHalfWidth)
        split.size shouldBe 10
        split[0].bounds.left shouldBe 0f
        split[4].bounds.right shouldBeLessThanOrEqual 0.3801f
        split[5].bounds.left shouldBeGreaterThanOrEqual 0.6199f
        split[9].bounds.right shouldBe 1f
        split[4].bounds.right.let { it < split[5].bounds.left }.shouldBeTrue()
        original.enabled.shouldBeTrue()
        disabled.enabled.shouldBeFalse()
    }
})
