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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe

class TrackpadCursorControllerTest : FunSpec({
    test("movements within deadzone do not activate trackpad or emit steps") {
        val controller = TrackpadCursorController(deadzonePx = 12f, stepXPx = 10f, stepYPx = 20f)
        controller.onDown(100f, 100f)

        val move1 = controller.onMove(105f, 102f)
        move1.becameActive.shouldBeFalse()
        move1.dx shouldBe 0
        move1.dy shouldBe 0

        val move2 = controller.onMove(94f, 95f)
        move2.becameActive.shouldBeFalse()
        move2.dx shouldBe 0
        move2.dy shouldBe 0
    }

    test("crossing deadzone activates trackpad and accumulates horizontal right and left steps") {
        val controller = TrackpadCursorController(deadzonePx = 12f, stepXPx = 10f, stepYPx = 20f)
        controller.onDown(100f, 100f)

        val activation = controller.onMove(125f, 100f)
        activation.becameActive.shouldBeTrue()
        activation.dx shouldBe 2
        activation.dy shouldBe 0

        val nextRight = controller.onMove(132f, 100f)
        nextRight.becameActive.shouldBeFalse()
        nextRight.dx shouldBe 1
        nextRight.dy shouldBe 0

        val moveLeft = controller.onMove(107f, 100f)
        moveLeft.becameActive.shouldBeFalse()
        moveLeft.dx shouldBe -2
        moveLeft.dy shouldBe 0
    }

    test("vertical drag emits up and down steps") {
        val controller = TrackpadCursorController(deadzonePx = 12f, stepXPx = 10f, stepYPx = 20f)
        controller.onDown(100f, 100f)

        val downStep = controller.onMove(100f, 145f)
        downStep.becameActive.shouldBeTrue()
        downStep.dx shouldBe 0
        downStep.dy shouldBe 2

        val upStep = controller.onMove(100f, 100f)
        upStep.becameActive.shouldBeFalse()
        upStep.dx shouldBe 0
        upStep.dy shouldBe -2
    }

    test("horizontal drift damping suppresses accidental line jumps during pure horizontal scrub") {
        val controller = TrackpadCursorController(deadzonePx = 12f, stepXPx = 10f, stepYPx = 20f)
        controller.onDown(100f, 100f)

        // Move far right while drifting slightly down (5px at a time, well below 0.75 * 20 = 15px per step)
        var totalDy = 0
        for (i in 1..6) {
            val steps = controller.onMove(100f + i * 15f, 100f + i * 4f)
            totalDy += steps.dy
        }
        totalDy shouldBe 0
    }

    test("reset clears active state and leftover sub-step accumulators") {
        val controller = TrackpadCursorController(deadzonePx = 12f, stepXPx = 10f, stepYPx = 20f)
        controller.onDown(100f, 100f)

        val act = controller.onMove(118f, 100f)
        act.becameActive.shouldBeTrue()
        act.dx shouldBe 1

        controller.reset()
        controller.onDown(50f, 50f)

        val smallAfterReset = controller.onMove(55f, 50f)
        smallAfterReset.becameActive.shouldBeFalse()
        smallAfterReset.dx shouldBe 0
        smallAfterReset.dy shouldBe 0
    }
})
