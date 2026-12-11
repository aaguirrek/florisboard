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

package dev.patrickgold.florisboard.ime.theme

import dev.patrickgold.florisboard.ime.extension.ExtensionController
import dev.patrickgold.florisboard.ime.extension.ExtensionManifest
import dev.patrickgold.florisboard.ime.extension.ThemeExtension
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.florisboard.lib.snygg.SnyggStylesheet
import java.io.File

class BundledWpThemeTest : FreeSpec({
    val extDir = File("src/main/assets/extensions/io.github.supsm.wp_florisboard")

    "preinstalled WP 8.1 Metro theme manifest and stylesheets are valid" {
        val manifestFile = File(extDir, "extension.json")
        manifestFile.exists().shouldBeTrue()

        val manifest = ExtensionController.ExtensionJson.decodeFromString<ExtensionManifest>(manifestFile.readText())
            .shouldBeInstanceOf<ThemeExtension.Manifest>()

        manifest.meta.id shouldBe "io.github.supsm.wp_florisboard"
        manifest.themes.map { it.id } shouldContainExactly listOf("wp_dark", "wp_light")

        for (component in manifest.themes) {
            val stylesheetFile = File(extDir, component.stylesheetPath())
            stylesheetFile.exists().shouldBeTrue()
            val stylesheet = SnyggStylesheet.fromJson(stylesheetFile.readText()).getOrThrow()
            stylesheet.rules.isNotEmpty().shouldBeTrue()
        }
    }
})
