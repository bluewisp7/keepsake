package app.keepsake.gallery.ui.base

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Project: Keepsake
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/**
 * Shared loading state and launchDataLoad logic for ViewModels.
 * Used by BaseViewModel and AndroidBaseViewModel to avoid duplication.
 */
internal class LoadingStateHelper(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    val _isFinished = MutableStateFlow(false)
    val isFinished: StateFlow<Boolean> = _isFinished

    val _operationFailed = MutableStateFlow(false)
    val operationFailed: StateFlow<Boolean> = _operationFailed

    val _hasStarted = MutableStateFlow(false)
    val hasStarted: StateFlow<Boolean> = _hasStarted

    val _progress = MutableStateFlow(0)
    val progress: StateFlow<Int> = _progress

    val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount

    fun <T> launchDataLoad(
        execution: suspend () -> T,
        onSuccess: (T) -> Unit = {},
        onFailure: (Exception) -> Unit = {}
    ) {
        _hasStarted.value = true
        _isLoading.value = true
        _progress.value = 0
        scope.launch {
            try {
                val result = withContext(ioDispatcher) {
                    execution()
                }
                onSuccess(result)
                _isFinished.value = true
            } catch (e: Exception) {
                onFailure(e)
                _operationFailed.value = true
            } finally {
                _isLoading.value = false
                _hasStarted.value = false
            }
        }
    }

    fun clearStates() {
        _isFinished.value = false
        _operationFailed.value = false
        _hasStarted.value = false
        _isLoading.value = false
    }

    fun clearIsFinished() {
        _isFinished.value = false
    }

    fun setIsFinished(value: Boolean) {
        _isFinished.value = value
    }

    fun clearOperationFailed() {
        _operationFailed.value = false
    }

    fun clearHasStarted() {
        _hasStarted.value = false
    }
}
