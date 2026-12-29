package app.keepsake.gallery.data.encrypted

import app.keepsake.gallery.data.repository.EncryptedItemRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Project: Keepsake
 * File: EncryptedFolderIdleLock
 *
 * Locks the encrypted folders when Keepsake stays open on the screen and nobody touches it for
 * [IDLE_LIMIT_MS]. Leaving the app or the screen going off locks at once, without this
 * (EncryptedFolderAccess).
 *
 * Not idle, touched or not: while files are being moved, and while something [hold]s it, which a
 * playing video or slideshow does. The full time starts again after that.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class EncryptedFolderIdleLock internal constructor(
    isOpen: Flow<Boolean>,
    isMovingFiles: Flow<Boolean>,
    lock: () -> Unit,
    scope: CoroutineScope
) {
    @Inject constructor(
        session: EncryptedFolderSession,
        repository: EncryptedItemRepository,
        access: EncryptedFolderAccess
    ) : this(
        isOpen = session.isOpen,
        isMovingFiles = repository.progress.map { it != null },
        lock = access::lockNow,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    private val interactions = MutableStateFlow(0L)
    private val holds = MutableStateFlow(0)

    init {
        scope.launch {
            combine(isOpen, isMovingFiles, holds, interactions) { open, moving, holdCount, _ ->
                open && !moving && holdCount == 0
            }.collectLatest { canBeIdle ->
                if (!canBeIdle) return@collectLatest
                delay(IDLE_LIMIT_MS)
                lock()
            }
        }
    }

    fun onUserInteraction() = interactions.update { it + 1 }

    /** Keeps the folders from counting as idle until the returned function is called, once. */
    fun hold(): () -> Unit {
        holds.update { it + 1 }
        return { holds.update { it - 1 } }
    }

    companion object {
        const val IDLE_LIMIT_MS = 5 * 60_000L
    }
}
