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

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure-JVM PCM 16-bit mono to WAV encoder and RMS energy meter for Gemini voice dictation.
 */
object WavAudioEncoder {
    const val SAMPLE_RATE_HZ = 16_000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val MAX_RECORDING_SECONDS = 60
    const val MAX_PCM_BYTES = SAMPLE_RATE_HZ * 2 * MAX_RECORDING_SECONDS
    const val MIN_PCM_BYTES = SAMPLE_RATE_HZ * 2 / 4 // 0.25 seconds
    const val SPEECH_RMS_THRESHOLD = 1.8f
    const val TRAILING_SILENCE_MS = 2_600L
    const val INITIAL_NO_SPEECH_TIMEOUT_MS = 10_000L

    private const val WAV_HEADER_SIZE = 44

    fun shortsToLittleEndianPcm(samples: ShortArray, count: Int): ByteArray {
        val safeCount = count.coerceIn(0, samples.size)
        val out = ByteArray(safeCount * 2)
        for (i in 0 until safeCount) {
            val sample = samples[i].toInt()
            val outIndex = i * 2
            out[outIndex] = (sample and 0xFF).toByte()
            out[outIndex + 1] = ((sample ushr 8) and 0xFF).toByte()
        }
        return out
    }

    fun encodePcm16MonoToWav(
        pcmBytes: ByteArray,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
    ): ByteArray {
        val dataSize = pcmBytes.size
        val riffChunkSize = 36 + dataSize
        val byteRate = sampleRateHz * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8)

        val wav = ByteArray(WAV_HEADER_SIZE + dataSize)
        writeAscii(wav, 0, "RIFF")
        writeInt32LE(wav, 4, riffChunkSize)
        writeAscii(wav, 8, "WAVE")
        writeAscii(wav, 12, "fmt ")
        writeInt32LE(wav, 16, 16) // PCM subchunk size
        writeInt16LE(wav, 20, 1) // AudioFormat = 1 (PCM)
        writeInt16LE(wav, 22, CHANNELS)
        writeInt32LE(wav, 24, sampleRateHz)
        writeInt32LE(wav, 28, byteRate)
        writeInt16LE(wav, 32, blockAlign)
        writeInt16LE(wav, 34, BITS_PER_SAMPLE)
        writeAscii(wav, 36, "data")
        writeInt32LE(wav, 40, dataSize)
        pcmBytes.copyInto(wav, destinationOffset = WAV_HEADER_SIZE)
        return wav
    }

    /**
     * Maps 16-bit PCM signal RMS onto a smooth 0f..10f scale suitable for mic pulse animation
     * and simple speech activity detection.
     */
    fun computeNormalizedRms(samples: ShortArray, count: Int): Float {
        val safeCount = count.coerceIn(0, samples.size)
        if (safeCount == 0) return 0f
        var sumSquares = 0.0
        for (i in 0 until safeCount) {
            val v = samples[i].toDouble()
            sumSquares += v * v
        }
        val rms = sqrt(sumSquares / safeCount)
        if (rms <= 1.0) return 0f
        val dbfs = 20.0 * log10(rms / 32_768.0)
        // Map [-50 dBFS, -8 dBFS] onto [0f, 10f]
        val normalized = ((dbfs + 50.0) / 42.0) * 10.0
        return normalized.toFloat().coerceIn(0f, 10f)
    }

    private fun writeAscii(target: ByteArray, offset: Int, text: String) {
        for (i in text.indices) {
            target[offset + i] = text[i].code.toByte()
        }
    }

    private fun writeInt16LE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun writeInt32LE(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
