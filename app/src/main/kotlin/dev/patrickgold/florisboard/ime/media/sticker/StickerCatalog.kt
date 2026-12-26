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
    private val basePikachuKeywords = listOf("pikachu", "pokemon", "pokémon", "pika", "rayo")

    private fun pika(num: Int, label: String, extraKeywords: List<String>): StickerItem {
        val padded = num.toString().padStart(2, '0')
        return StickerItem(
            id = "pika_$padded",
            label = label,
            glyph = "⚡",
            badgeText = label.uppercase().take(14),
            bgHex = 0xFF141414L,
            accentHex = 0xFFF0A30AL,
            keywords = (basePikachuKeywords + extraKeywords).distinct(),
            assetPath = "stickers/pikachu/pika_$padded.webp",
            mimeType = "image/webp",
            isAnimated = false,
        )
    }

    private val PikachuStickers: List<StickerItem> = listOf(
        pika(1, "Sorpresa", listOf("sorpresa", "asombrado", "wow")),
        pika(2, "Duda", listOf("duda", "sospecha", "serio")),
        pika(3, "Triste", listOf("triste", "apenado", "timido")),
        pika(4, "Enojado", listOf("enojado", "molesto", "grito")),
        pika(5, "Mareado", listOf("mareado", "confundido", "loco")),
        pika(6, "Desmayado", listOf("cansado", "desmayado", "sueno")),
        pika(7, "Tierno", listOf("tierno", "lindo", "feliz", "kawaii")),
        pika(8, "XD", listOf("xd", "risa", "jaja", "gracioso")),
        pika(9, "A dormir", listOf("dormir", "cama", "buenas noches", "sueno")),
        pika(10, "Llorando", listOf("llorando", "triste", "lagrimas", "pena")),
        pika(11, "Playita", listOf("lentes", "cool", "playa", "relax")),
        pika(12, "Hola", listOf("hola", "saludo", "feliz", "chao")),
        pika(13, "Risita", listOf("risa", "risita", "feliz", "contento")),
        pika(14, "Molesto", listOf("molesto", "enojado", "serio", "indignado")),
        pika(15, "Qué", listOf("detective", "meme", "sorprendido", "que")),
        pika(16, "Triste meme", listOf("detective", "triste", "meme", "pena")),
        pika(17, "Suspiro", listOf("suspiro", "triste", "cansado", "apenado")),
        pika(18, "Atento", listOf("mirando", "atento", "saludo")),
        pika(19, "Derp", listOf("derp", "gracioso", "meme", "raro")),
        pika(20, "Listo", listOf("feliz", "listo", "cute", "sonriendo")),
        pika(21, "De lado", listOf("sonriendo", "mirando", "perfil")),
        pika(22, "Primer plano", listOf("cara", "zoom", "tierno", "sorpresa")),
        pika(23, "Nervioso", listOf("nervioso", "sudor", "risa", "pena")),
        pika(24, "Con Caterpie", listOf("abrazo", "caterpie", "amigos", "tierno")),
        pika(25, "Besos", listOf("beso", "corazones", "amor", "love")),
        pika(26, "Enamorado", listOf("enamorado", "corazones", "amor", "love")),
        pika(27, "Indignado", listOf("brazos cruzados", "enojado", "indignado", "no")),
        pika(28, "Puchero", listOf("triste", "mirando", "tierno")),
        pika(29, "Sonrojado", listOf("sonrojado", "calor", "sorpresa", "verguenza")),
        pika(30, "Descansando", listOf("descanso", "toalla", "relax", "verde")),
        pika(31, "Carcajada", listOf("risa", "carcajada", "jaja", "gracioso")),
        pika(32, "Atrapado", listOf("salto", "divertido", "ventana")),
        pika(33, "Travieso", listOf("travieso", "picaro", "malvado", "sonrisa")),
        pika(34, "Dormidito", listOf("dormido", "sueno", "siesta", "cansado")),
        pika(35, "Asomado", listOf("hola", "asomado", "saludo", "feliz")),
        pika(36, "Sorprendido", listOf("sorprendido", "wow", "asombrado")),
        pika(37, "Llanto", listOf("llorando", "llanto", "triste", "drama")),
        pika(38, "Saltando", listOf("feliz", "saltando", "alegria", "fiesta")),
        pika(39, "Detective serio", listOf("detective", "serio", "sospecha", "pensando")),
        pika(40, "Bigote", listOf("bigote", "monoculo", "elegante", "gracioso")),
        pika(41, "Café", listOf("detective", "cafe", "cansado", "manana")),
        pika(42, "Rayo", listOf("rayo", "electricidad", "poder", "energia")),
        pika(43, "Saludando", listOf("hola", "saludando", "feliz", "cute")),
        pika(44, "Lupa", listOf("detective", "lupa", "buscando", "investigando")),
        pika(45, "Burla", listOf("lengua", "burla", "gracioso", "travieso")),
        pika(46, "Guiño", listOf("guino", "saludo", "hola", "si")),
        pika(47, "Serio", listOf("detective", "serio", "decepcion", "meh")),
        pika(48, "¡Oh!", listOf("sorprendido", "meme", "oh", "wow", "asombrado")),
        pika(49, "Sonrisa rara", listOf("incomodo", "sonrisa", "meme", "nervioso")),
        pika(50, "Abrazo", listOf("durmiendo", "abrazo", "kawaii", "tierno")),
        pika(51, "Acostado", listOf("cansado", "acostado", "flojera", "sueno")),
        pika(52, "¿Cómo estás?", listOf("hola", "como estas", "saludo", "pregunta")),
        pika(53, "Ya llegué", listOf("llegue", "saludo", "hola", "feliz")),
        pika(54, "Buenas noches", listOf("buenas noches", "dormir", "pijama", "sueno")),
        pika(55, "Te amo", listOf("te amo", "amor", "corazon", "love")),
        pika(56, "Amigos", listOf("amigos", "eevee", "bff", "abrazo")),
        pika(57, "Pichu feliz", listOf("pichu", "feliz", "brillo", "tierno")),
        pika(58, "Buenos días", listOf("buenos dias", "cafe", "manana", "saludo")),
        pika(59, "Hora del té", listOf("te", "cafe", "flores", "relax")),
    )

    val BuiltInPacks: List<StickerPack> = listOf(
        StickerPack(
            id = "pikachu_builtin",
            name = "Pikachu",
            icon = "⚡",
            stickers = PikachuStickers,
            source = "bundled",
        ),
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
