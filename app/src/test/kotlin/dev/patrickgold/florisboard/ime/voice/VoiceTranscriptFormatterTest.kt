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

    test("WavAudioEncoder builds valid 44-byte RIFF/WAVE PCM16 mono 16kHz header and payload") {
        val samples = shortArrayOf(0, 1000, -1000, Short.MAX_VALUE)
        val pcm = WavAudioEncoder.shortsToLittleEndianPcm(samples, samples.size)
        pcm.size shouldBe 8

        val wav = WavAudioEncoder.encodePcm16MonoToWav(pcm, sampleRateHz = 16_000)
        wav.size shouldBe 44 + pcm.size
        String(wav, 0, 4, Charsets.US_ASCII) shouldBe "RIFF"
        String(wav, 8, 4, Charsets.US_ASCII) shouldBe "WAVE"
        String(wav, 12, 4, Charsets.US_ASCII) shouldBe "fmt "
        String(wav, 36, 4, Charsets.US_ASCII) shouldBe "data"

        fun readU16LE(offset: Int): Int =
            (wav[offset].toInt() and 0xFF) or ((wav[offset + 1].toInt() and 0xFF) shl 8)
        fun readU32LE(offset: Int): Int =
            (wav[offset].toInt() and 0xFF) or
                ((wav[offset + 1].toInt() and 0xFF) shl 8) or
                ((wav[offset + 2].toInt() and 0xFF) shl 16) or
                ((wav[offset + 3].toInt() and 0xFF) shl 24)

        readU32LE(4) shouldBe 36 + pcm.size
        readU32LE(16) shouldBe 16 // PCM subchunk size
        readU16LE(20) shouldBe 1  // PCM format
        readU16LE(22) shouldBe 1  // Mono
        readU32LE(24) shouldBe 16_000
        readU32LE(28) shouldBe 32_000 // Byte rate
        readU16LE(32) shouldBe 2  // Block align
        readU16LE(34) shouldBe 16 // Bits per sample
        readU32LE(40) shouldBe pcm.size
        wav.copyOfRange(44, wav.size) shouldBe pcm
    }

    test("WavAudioEncoder computeNormalizedRms returns 0 for silence and bounded level for loud audio") {
        val silence = ShortArray(256) { 0 }
        WavAudioEncoder.computeNormalizedRms(silence, silence.size) shouldBe 0f

        val loud = ShortArray(256) { 12_000 }
        val loudRms = WavAudioEncoder.computeNormalizedRms(loud, loud.size)
        (loudRms > WavAudioEncoder.SPEECH_RMS_THRESHOLD) shouldBe true
        (loudRms <= 10f) shouldBe true
    }
})
