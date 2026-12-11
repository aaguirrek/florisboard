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

package dev.patrickgold.florisboard.ime.voice

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class VoiceTranscriptFormatterTest : FunSpec({
    test("returns empty string for blank or whitespace-only transcript") {
        VoiceTranscriptFormatter.formatForInsertion("", "", "") shouldBe ""
        VoiceTranscriptFormatter.formatForInsertion("   \n\t  ", "hola", "") shouldBe ""
    }

    test("capitalizes first character at sentence start including empty, period, and newline") {
        VoiceTranscriptFormatter.formatForInsertion("hola mundo", "", "") shouldBe "Hola mundo"
        VoiceTranscriptFormatter.formatForInsertion("como estas", "Hola.", "") shouldBe " Como estas"
        VoiceTranscriptFormatter.formatForInsertion("como estas", "Hola. ", "") shouldBe "Como estas"
        VoiceTranscriptFormatter.formatForInsertion("buenos dias", "Hola\n", "") shouldBe "Buenos dias"
        VoiceTranscriptFormatter.formatForInsertion("claro", "   ", "") shouldBe "Claro"
    }

    test("preserves casing mid-sentence and adds leading space when missing") {
        VoiceTranscriptFormatter.formatForInsertion("quiero cafe", "Hola", "") shouldBe " quiero cafe"
        VoiceTranscriptFormatter.formatForInsertion("quiero cafe", "Hola ", "") shouldBe "quiero cafe"
    }

    test("normalizes internal whitespace runs and inserts trailing space before adjacent word") {
        VoiceTranscriptFormatter.formatForInsertion("  muchas   gracias  ", "Hola ", "amigo") shouldBe "muchas gracias "
        VoiceTranscriptFormatter.formatForInsertion("muchas gracias", "Hola ", " amigo") shouldBe "muchas gracias"
    }

    test("does not insert leading space before standalone punctuation") {
        VoiceTranscriptFormatter.formatForInsertion(",", "Hola", "") shouldBe ","
        VoiceTranscriptFormatter.formatForInsertion("!", "Genial", "") shouldBe "!"
    }
})
