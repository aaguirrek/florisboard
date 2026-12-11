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

package dev.patrickgold.florisboard.ime.text.gestures

import androidx.compose.ui.geometry.Rect
import dev.patrickgold.florisboard.ime.assist.SmartTranslatorEngine
import dev.patrickgold.florisboard.ime.keyboard3.hint.LongPressKeyHintPlacement
import dev.patrickgold.florisboard.ime.keyboard3.interaction.isGlideEligibleKey
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchKey
import dev.patrickgold.florisboard.ime.keyboard3.touch.TouchLayer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.k3lp.lib.meta.source.SourceFileRef
import org.k3lp.lib.text.asK3String
import org.k3lp.model.key.K3Key
import org.k3lp.model.key.K3KeyId
import org.k3lp.model.layer.K3LayerId

private object AuditTestSourceRef : SourceFileRef {
    override fun toString() = "AuditTestSourceRef"
}

private fun makeAuditTouchKey(
    id: String,
    outputText: String? = null,
    bounds: Rect = Rect(0f, 0f, 0.1f, 0.25f),
    layerId: K3LayerId? = null,
    isRepeatable: Boolean = false,
): TouchKey {
    val k3 = K3Key(
        id = K3KeyId(id),
        output = outputText?.asK3String(),
        layerId = layerId,
        origin = AuditTestSourceRef,
    )
    return TouchKey(
        bounds = bounds,
        hitbox = bounds,
        display = (outputText ?: id).asK3String(),
        attrs = k3,
        flick = null,
        isShiftKey = false,
        isRepeatable = isRepeatable,
        isSuitableForSpaceBarDisplayOverride = outputText == " ",
        isSuitableForSimplePopup = outputText != null && outputText != " ",
        isSuitableForExtendedPopup = false,
        extendedPopupKeys = emptyList(),
        longPressKeyHint = null,
        longPressKeyHintPlacement = LongPressKeyHintPlacement.TOP_END,
        shouldOverrideDisplayWithMultiTapKeys = false,
        shouldHighlightPendingMultiTapKey = false,
        multiTapKeys = emptyList(),
    )
}

class AuditRegressionTest : FunSpec({
    test("K3String.toText() extracts single characters whereas toString() emits debug wrapper") {
        val letter = "a".asK3String()
        letter.toText() shouldBe "a"
        letter.toString() shouldNotBe "a"
    }

    test("isGlideEligibleKey accepts letter keys and rejects space, repeatable, and layer switches") {
        val letterKey = makeAuditTouchKey("k_q", "q")
        val spaceKey = makeAuditTouchKey("k_space", " ")
        val repeatableKey = makeAuditTouchKey("k_del", "x", isRepeatable = true)
        val layerKey = makeAuditTouchKey("k_shift", null, layerId = K3LayerId("shift"))

        isGlideEligibleKey(letterKey).shouldBeTrue()
        isGlideEligibleKey(spaceKey).shouldBeFalse()
        isGlideEligibleKey(repeatableKey).shouldBeFalse()
        isGlideEligibleKey(layerKey).shouldBeFalse()
    }

    test("extractGlideKeyCenters resolves QWERTY centers from TouchLayer using K3String.toText()") {
        val letters = "qwertyuiop"
        val keys = letters.mapIndexed { idx, ch ->
            val left = idx * 0.1f
            makeAuditTouchKey("k_$ch", ch.toString(), Rect(left, 0f, left + 0.1f, 0.25f))
        } + makeAuditTouchKey("k_space", " ", Rect(0.2f, 0.75f, 0.8f, 1.0f))

        val centers = extractGlideKeyCenters(TouchLayer(keys))
        centers shouldHaveSize 10
        centers.map { it.char } shouldBe letters.toList()
        centers[0].x shouldBe 0.05f
        centers[0].y shouldBe 0.125f
    }

    test("SmartTranslatorEngine handles NFD pre-decomposed accents cleanly without index corruption") {
        val nfdGreeting = "buenos di\u0301as"
        val nfdHowAreYou = "como esta\u0301s hoy"

        SmartTranslatorEngine.translateOffline(nfdGreeting, "es", "en") shouldBe "good morning"
        SmartTranslatorEngine.translateOffline(nfdHowAreYou, "es", "en") shouldBe "how are you today"
    }
})
