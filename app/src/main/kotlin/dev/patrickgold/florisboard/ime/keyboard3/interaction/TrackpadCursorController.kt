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

import kotlin.math.abs

class TrackpadCursorController(
    private val deadzonePx: Float,
    private val stepXPx: Float,
    private val stepYPx: Float,
    private val requireHorizontalActivation: Boolean = true,
    private val allowVerticalSteps: Boolean = false,
) {
    data class CursorSteps(
        val dx: Int,
        val dy: Int,
        val becameActive: Boolean,
    )

    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastX: Float = 0f
    private var lastY: Float = 0f
    private var isActive: Boolean = false
    private var accumulatedX: Float = 0f
    private var accumulatedY: Float = 0f

    fun onDown(x: Float, y: Float) {
        downX = x
        downY = y
        lastX = x
        lastY = y
        isActive = false
        accumulatedX = 0f
        accumulatedY = 0f
    }

    fun onMove(x: Float, y: Float): CursorSteps {
        val becameActive: Boolean
        if (!isActive) {
            val totalDx = x - downX
            val totalDy = y - downY
            if (requireHorizontalActivation) {
                val absDx = abs(totalDx)
                val absDy = abs(totalDy)
                if (absDx < deadzonePx || absDx <= absDy * 1.5f) {
                    return CursorSteps(0, 0, false)
                }
            } else if (totalDx * totalDx + totalDy * totalDy < deadzonePx * deadzonePx) {
                return CursorSteps(0, 0, false)
            }
            isActive = true
            becameActive = true
            lastX = x
            lastY = y
            accumulatedX = totalDx
            accumulatedY = if (allowVerticalSteps) totalDy else 0f
        } else {
            becameActive = false
            accumulatedX += (x - lastX)
            if (allowVerticalSteps) {
                accumulatedY += (y - lastY)
            } else {
                accumulatedY = 0f
            }
            lastX = x
            lastY = y
        }

        val stepsX = if (stepXPx > 0f) (accumulatedX / stepXPx).toInt() else 0
        accumulatedX -= stepsX * stepXPx

        val stepsY = if (allowVerticalSteps && stepYPx > 0f) (accumulatedY / stepYPx).toInt() else 0
        if (allowVerticalSteps) {
            accumulatedY -= stepsY * stepYPx
            if (stepsX != 0 && abs(accumulatedY) < stepYPx * 0.75f) {
                accumulatedY *= 0.5f
            }
        }

        return CursorSteps(stepsX, stepsY, becameActive)
    }

    fun reset() {
        isActive = false
        accumulatedX = 0f
        accumulatedY = 0f
    }
}
