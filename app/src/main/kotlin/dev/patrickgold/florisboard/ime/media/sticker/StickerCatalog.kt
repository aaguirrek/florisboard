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

package dev.patrickgold.florisboard.ime.media.sticker

import dev.patrickgold.florisboard.ime.media.emoji.foldDiacritics

object StickerCatalog {
    val BuiltInPacks: List<StickerPack> = listOf(
        StickerPack(
            id = "reactions",
            name = "Reacciones",
            icon = "😂",
            stickers = listOf(
                StickerItem("react_jaja", "Jajaja", "😂", "JAJAJA", 0xFF1A1A2EL, 0xFFF5B700L, listOf("risa", "jaja", "laugh", "lol", "funny")),
                StickerItem("react_love", "Te quiero", "❤️", "LOVE YOU", 0xFF2B0A18L, 0xFFE51400L, listOf("amor", "corazón", "corazon", "love", "heart")),
                StickerItem("react_fire", "Brutal", "🔥", "BRUTAL", 0xFF261204L, 0xFFFA6800L, listOf("fuego", "fire", "lit", "genial", "awesome")),
                StickerItem("react_clap", "Bravo", "👏", "BRAVO!", 0xFF0A2418L, 0xFF008A00L, listOf("aplausos", "bravo", "clap", "congrats")),
                StickerItem("react_mind", "Wow", "🤯", "MIND BLOWN", 0xFF1B102AL, 0xFFAA00FFL, listOf("sorpresa", "wow", "amazing", "increible")),
                StickerItem("react_sad", "Triste", "🥺", "PORFA?", 0xFF141D2BL, 0xFF1BA1E2L, listOf("triste", "porfa", "please", "sad", "puppy")),
                StickerItem("react_ok", "Listo", "👌", "LISTO!", 0xFF0B2229L, 0xFF00ABA9L, listOf("ok", "listo", "perfecto", "done", "ready")),
                StickerItem("react_coffee", "Cafecito", "☕", "CAFÉ TIME", 0xFF261910L, 0xFFD28A4CL, listOf("café", "cafe", "coffee", "mañana", "morning")),
            ),
        ),
        StickerPack(
            id = "wp_metro",
            name = "WP Metro",
            icon = "🪟",
            stickers = listOf(
                StickerItem("metro_cobalto", "Cobalto", "💠", "COBALTO", 0xFF001D54L, 0xFF0050EFL, listOf("metro", "wp", "cobalt", "cobalto", "windows")),
                StickerItem("metro_pin", "Fijado", "📌", "PINNED", 0xFF0A2438L, 0xFF1BA1E2L, listOf("pin", "fijar", "tile", "metro")),
                StickerItem("metro_bolt", "Rápido", "⚡", "FAST AF", 0xFF1E1E0AL, 0xFFE3C800L, listOf("rayo", "rápido", "rapido", "fast", "speed")),
                StickerItem("metro_shield", "Incógnito", "🕶️", "PRIVATE", 0xFF121212L, 0xFF647687L, listOf("privado", "incógnito", "incognito", "stealth")),
                StickerItem("metro_star", "Top", "⭐", "STARRED", 0xFF1D1A08L, 0xFFF0A30AL, listOf("estrella", "top", "star", "favorito")),
                StickerItem("metro_rocket", "Deploy", "🚀", "SHIP IT!", 0xFF0D1D2CL, 0xFF0050EFL, listOf("cohete", "launch", "ship", "enviar", "rocket")),
                StickerItem("metro_music", "Vibes", "🎧", "CHILL", 0xFF1B0A24L, 0xFFD80073L, listOf("música", "musica", "music", "chill", "audifonos")),
                StickerItem("metro_code", "Bug Fixed", "🛠️", "FIXED!", 0xFF0C2014L, 0xFF60A917L, listOf("fix", "code", "dev", "hecho", "arreglado")),
            ),
        ),
        StickerPack(
            id = "greetings",
            name = "Saludos",
            icon = "👋",
            stickers = listOf(
                StickerItem("greet_hola", "Hola", "👋", "¡HOLA!", 0xFF08242CL, 0xFF00ABA9L, listOf("hola", "hello", "hi", "saludo")),
                StickerItem("greet_buenos_dias", "Buenos días", "☀️", "BUEN DÍA", 0xFF281D06L, 0xFFF0A30AL, listOf("buenos días", "dias", "morning", "sol")),
                StickerItem("greet_buenas_noches", "Buenas noches", "🌙", "A DORMIR", 0xFF0E132BL, 0xFF6A00FFL, listOf("noches", "night", "dormir", "sleep", "luna")),
                StickerItem("greet_gracias", "Gracias", "🙏", "GRACIAS!", 0xFF0A2218L, 0xFF008A00L, listOf("gracias", "thanks", "thank you")),
                StickerItem("greet_cumple", "Feliz día", "🥳", "FELIZ DÍA!", 0xFF2B0A22L, 0xFFF472D0L, listOf("fiesta", "cumple", "party", "birthday", "feliz")),
                StickerItem("greet_suerte", "Éxito", "🍀", "¡ÉXITO!", 0xFF0B240CL, 0xFF60A917L, listOf("éxito", "exito", "suerte", "luck")),
                StickerItem("greet_abrazo", "Abrazo", "🫂", "ABRAZO", 0xFF24121EL, 0xFFD80073L, listOf("abrazo", "hug", "cariño")),
                StickerItem("greet_nos_vemos", "Nos vemos", "✌️", "BYE!", 0xFF141E2EL, 0xFF1BA1E2L, listOf("chao", "bye", "adiós", "nos vemos")),
            ),
        ),
    )

    fun allStickers(): List<StickerItem> = BuiltInPacks.flatMap { it.stickers }

    fun search(query: String): List<StickerItem> {
        val q = foldDiacritics(query).trim()
        if (q.isEmpty()) return allStickers()
        return allStickers().filter { item ->
            foldDiacritics(item.label).contains(q) ||
                foldDiacritics(item.badgeText).contains(q) ||
                item.keywords.any { foldDiacritics(it).contains(q) }
        }
    }
}
