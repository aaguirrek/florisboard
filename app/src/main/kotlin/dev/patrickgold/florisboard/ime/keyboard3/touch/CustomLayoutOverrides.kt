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

import dev.patrickgold.jetpref.datastore.model.PreferenceSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class KeyOverride(
    val label: String? = null,
    val output: String? = null,
    val longPressOutput: String? = null,
    val widthMultiplier: Float = 1.0f,
)

@Serializable
data class CustomLayoutOverrides(
    val enabled: Boolean = false,
    val splitHalfWidth: Float = 0.42f,
    val extraSymbolRow: List<String> = emptyList(),
    val keyOverrides: Map<String, KeyOverride> = emptyMap(),
    val autoSplitOnTabletLandscape: Boolean = true,
) {
    fun resolveKeyOverride(keyId: String, outputText: String?): KeyOverride? {
        if (!enabled) return null
        return keyOverrides[keyId]
            ?: outputText?.takeIf { it.isNotEmpty() }?.let { keyOverrides[it.lowercase()] }
    }

    companion object {
        val Default = CustomLayoutOverrides()

        private val jsonConfig = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }
    }

    object Serializer : PreferenceSerializer<CustomLayoutOverrides> {
        override fun serialize(value: CustomLayoutOverrides): String {
            return jsonConfig.encodeToString(value)
        }

        override fun deserialize(value: String): CustomLayoutOverrides {
            return runCatching { jsonConfig.decodeFromString<CustomLayoutOverrides>(value) }
                .getOrDefault(Default)
        }
    }
}
