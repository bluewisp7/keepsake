package app.keepsake.gallery.ui.base

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

// ioDispatcher is a seam for tests; screens keep the default
abstract class BaseViewModel(ioDispatcher: CoroutineDispatcher = Dispatchers.IO) : ViewModel() {

    private val loadingState = LoadingStateHelper(viewModelScope, ioDispatcher)

    protected val _isLoading get() = loadingState._isLoading
    val isLoading: StateFlow<Boolean> = loadingState.isLoading

    protected val _isFinished get() = loadingState._isFinished
    val isFinished: StateFlow<Boolean> = loadingState.isFinished

    protected val _operationFailed get() = loadingState._operationFailed
    val operationFailed: StateFlow<Boolean> = loadingState.operationFailed

    protected val _hasStarted get() = loadingState._hasStarted
    val hasStarted: StateFlow<Boolean> = loadingState.hasStarted

    protected val _progress get() = loadingState._progress
    val progress: StateFlow<Int> = loadingState.progress

    protected val _totalCount get() = loadingState._totalCount
    val totalCount: StateFlow<Int> = loadingState.totalCount

    protected fun <T> launchDataLoad(
        execution: suspend () -> T,
        onSuccess: (T) -> Unit = {},
        onFailure: (Exception) -> Unit = {}
    ) {
        loadingState.launchDataLoad(execution, onSuccess, onFailure)
    }

    fun clearStates() = loadingState.clearStates()

    fun clearIsFinished() = loadingState.clearIsFinished()

    fun setIsFinished(value: Boolean) = loadingState.setIsFinished(value)

    fun clearOperationFailed() = loadingState.clearOperationFailed()

    fun clearHasStarted() = loadingState.clearHasStarted()
}
