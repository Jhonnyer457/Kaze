package com.kaze.app.ui.now

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How far a finger has pulled something from its place, in pixels. A new touch stops the spring of the last one. */
@Stable
internal class Pull(private val scope: CoroutineScope) {
    var far by mutableFloatStateOf(0f); private set
    private var moving: Job? = null

    fun by(more: Float) { moving?.cancel(); far += more }
    fun back(then: () -> Unit = {}) = to(0f, then)
    fun to(place: Float, then: () -> Unit = {}) {
        moving?.cancel()
        moving = scope.launch { animate(far, place, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> far = v }; then() }
    }
    fun reset() { moving?.cancel(); far = 0f }
}

@Composable
internal fun rememberPull(): Pull { val scope = rememberCoroutineScope(); return remember { Pull(scope) } }
