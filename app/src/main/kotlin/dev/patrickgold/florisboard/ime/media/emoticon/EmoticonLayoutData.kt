/*
 * Copyright (C) 2020-2026 The FlorisBoard Contributors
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

package dev.patrickgold.florisboard.ime.media.emoticon

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

typealias EmoticonLayoutDataArrangement = List<List<EmoticonKeyData>>

@Serializable
data class EmoticonLayoutData(
    var type: String,
    var name: String,
    var direction: String,
    var arrangement: EmoticonLayoutDataArrangement = listOf()
) {
    companion object {
        private val jsonConfig = Json {
            ignoreUnknownKeys = true
        }

        fun fromJsonFile(path: String): EmoticonLayoutData? = null

        fun fromJsonString(json: String): EmoticonLayoutData? {
            return runCatching {
                jsonConfig.decodeFromString<EmoticonLayoutData>(json)
            }.getOrNull()
        }

        fun loadFromAssets(
            context: Context,
            path: String = "ime/media/emoticon/emoticons.json",
        ): EmoticonLayoutData? {
            return runCatching {
                context.assets.open(path).bufferedReader().use { it.readText() }
            }.mapCatching { raw ->
                fromJsonString(raw)
            }.getOrNull()
        }
    }
}
