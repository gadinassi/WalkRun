package com.example.walkrun.report

import com.example.walkrun.data.AiAnswer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

/** One request to Gemini at a time. It goes on when the user leaves the screen or turns the phone. */
object GeminiCoach {
    sealed interface State {
        data object Idle : State
        data object Asking : State
        /** Not approved yet: nothing in the app has changed. */
        data class Ready(val answer: AiAnswer) : State
        data class Failed(val problem: Gemini.Problem) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    fun ask(key: String, prompt: String, maxHr: Int, today: LocalDate = LocalDate.now()) {
        if (_state.value == State.Asking) return
        _state.value = State.Asking
        job = scope.launch {
            _state.value = when (val r = Gemini.ask(key, prompt, AiAnswer.SCHEMA)) {
                is Gemini.Reply.Failed -> State.Failed(r.problem)
                is Gemini.Reply.Text -> AiAnswer.parse(r.text, today, maxHr)?.let { State.Ready(it) } ?: State.Failed(Gemini.Problem.UNREADABLE)
            }
        }
    }

    /** Stops waiting, or puts away an answer that was used. */
    fun clear() {
        job?.cancel()
        _state.value = State.Idle
    }
}
