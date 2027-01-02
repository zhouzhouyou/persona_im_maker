package com.yuri.persona.mvi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface ViewState

interface ViewEvent

interface UIEvent

fun interface Reducer<S: ViewState, E: ViewEvent> {
    fun reduce(currentState: S, event: E): S
}

abstract class BaseViewModel<S: ViewState, E: ViewEvent, U: UIEvent>(
    initialState: S,
    private val reducer: Reducer<S, E>
): ViewModel() {
    private val _stateFlow = MutableStateFlow(initialState)
    protected val currentState: S get() = _stateFlow.value
    val state: StateFlow<S> by lazy {
        viewModelScope.launch { initialDataLoad() }
        _stateFlow.asStateFlow()
    }

    open suspend fun initialDataLoad() {

    }

    abstract fun sendUIEvent(event: U)

    protected fun sendEvent(event: E) {
        _stateFlow.value = reducer.reduce(_stateFlow.value, event)
    }
}