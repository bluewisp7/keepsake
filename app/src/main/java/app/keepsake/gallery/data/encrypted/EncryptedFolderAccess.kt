package app.keepsake.gallery.data.encrypted

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import app.keepsake.gallery.data.repository.ScanFolderResolver
import app.keepsake.gallery.data.repository.ScanFolderStatus
import app.keepsake.gallery.data.security.AuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the encrypted folders are ready for. */
sealed interface EncryptedFolderState {
    /** Not looked at yet. */
    data object Checking : EncryptedFolderState

    /** [wasInterrupted] when a setup was begun: the recovery key it showed is worthless now. */
    data class NotSetUp(val wasInterrupted: Boolean = false) : EncryptedFolderState

    data object Locked : EncryptedFolderState
    data object Open : EncryptedFolderState

    /** No scan folder, or it can't be read right now (a card that is out). */
    data object Unavailable : EncryptedFolderState

    /** There are encrypted files, but no key file that could open them. */
    data object NeedsKeyFile : EncryptedFolderState
}

sealed interface EncryptedFolderResult {
    data object Done : EncryptedFolderResult

    /** [waitMs] until the next try, 0 for none. */
    data class WrongPassword(val waitMs: Long) : EncryptedFolderResult

    /** The password was not tried, because of earlier wrong ones. */
    data class TryLater(val waitMs: Long) : EncryptedFolderResult

    data object PasswordTooShort : EncryptedFolderResult

    /** A real recovery key, but not of these folders. */
    data object WrongRecoveryKey : EncryptedFolderResult

    /** Not a recovery key at all, so there is a typing mistake. */
    data object MistypedRecoveryKey : EncryptedFolderResult

    /** The groups typed back are not those of the new recovery key. */
    data object WrongGroups : EncryptedFolderResult

    data object AlreadySetUp : EncryptedFolderResult
    data object KeyFileMissing : EncryptedFolderResult

    /** A newer Keepsake wrote the key file. */
    data object NewerVersion : EncryptedFolderResult

    /** The folders were locked meanwhile, so nothing was opened. */
    data object Interrupted : EncryptedFolderResult

    data object Unavailable : EncryptedFolderResult

    /** Reading or writing failed; everything is as it was before. */
    data object Failed : EncryptedFolderResult
}

/**
 * A new recovery key that counts only once the user typed back [askedGroups] (0 is the first).
 * [key] is wiped when that happened or the attempt ended. Never log it.
 */
class RecoveryKeyToConfirm(val key: CharArray, val askedGroups: List<Int>, val isSetup: Boolean) {
    companion object {
        const val GROUP_COUNT = 7
        const val GROUP_SIZE = 5
        const val ASKED_GROUPS = 2

        /** The characters of group [group] in the text form of a recovery key. */
        fun group(key: CharArray, group: Int): CharArray {
            val start = group * (GROUP_SIZE + 1)
            return key.copyOfRange(start, start + GROUP_SIZE)
        }
    }
}

/**
 * Project: Keepsake
 * File: EncryptedFolderAccess
 *
 * Setting up, unlocking and locking the encrypted folders. The only caller of
 * [EncryptedFolderSession.open] and [EncryptedFolderSession.lock], and independent of the app's own
 * lock: knowing the phone's or Keepsake's PIN is no help here.
 *
 * Setup: [setUp] writes the key file under its temporary name only, so nothing can be encrypted yet.
 * [confirmRecoveryKey] gives it its real name. If the app dies in between, the temporary file is
 * worthless and setup starts over. A replaced recovery key works the same way: the old one stays
 * valid until the new one is confirmed.
 *
 * Locking: whenever the screen goes off, Keepsake locks itself, the app is closed or [lockNow] is
 * called, and when the app was left for [AWAY_LIMIT_MS]. An unlock that is still running when the app
 * is left ends without opening anything. A recovery key that
 * waits to be confirmed survives leaving the app for a few minutes, because that is how it gets into
 * a password manager; it doesn't survive the screen going off.
 *
 * Every function that takes a CharArray wipes it. Never log a password, a key, a result or a state.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class EncryptedFolderAccess internal constructor(
    private val session: EncryptedFolderSession,
    private val scanFolderStatus: suspend () -> ScanFolderStatus,
    private val copies: EncryptedKeyFileCopies,
    private val wrongPasswordDelay: WrongPasswordDelay,
    private val clock: AttemptClock,
    appUnlocked: Flow<Boolean>,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val iterations: Int
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        session: EncryptedFolderSession,
        scanFolderResolver: ScanFolderResolver,
        authRepository: AuthRepository
    ) : this(
        session = session,
        scanFolderStatus = scanFolderResolver::getStatus,
        // not in any backup or transfer to another phone
        copies = EncryptedKeyFileCopies { File(context.noBackupFilesDir, PRIVATE_FOLDER) },
        wrongPasswordDelay = WrongPasswordDelay(
            { context.getSharedPreferences(DELAY_PREFERENCES, Context.MODE_PRIVATE) },
            SystemAttemptClock(context)
        ),
        clock = SystemAttemptClock(context),
        appUnlocked = authRepository.isAuthenticated,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        io = Dispatchers.IO,
        iterations = EncryptedKeyFile.DEFAULT_ITERATIONS
    ) {
        lockOnScreenOff(context)
    }

    private class PendingKey(
        val folder: File,
        /** The key file the new one is made from; null for a setup. */
        val previous: ByteArray?,
        val bytes: ByteArray,
        val masterKey: SecretKey,
        val shown: RecoveryKeyToConfirm
    )

    private class OpenedKeyFile(val folder: File, val bytes: ByteArray, val masterKey: SecretKey)

    // one change of the key files at a time
    private val operations = Mutex()

    // guards everything below it, and is never held while a key is derived or a file is read
    private val guard = Any()
    private var openedFolder: File? = null
    private var pending: PendingKey? = null
    private var recovered: OpenedKeyFile? = null
    private var lockCount = 0
    private var pendingDropCount = 0
    private var isAppStopped = false
    private var stoppedAtMs = 0L
    private var isPromptShowing = false
    private var awayLock: Job? = null

    private val _state = MutableStateFlow<EncryptedFolderState>(EncryptedFolderState.Checking)
    val state: StateFlow<EncryptedFolderState> = _state.asStateFlow()

    private val _recoveryKeyToConfirm = MutableStateFlow<RecoveryKeyToConfirm?>(null)

    /** The new recovery key while it waits for [confirmRecoveryKey]; it can't be shown again later. */
    val recoveryKeyToConfirm: StateFlow<RecoveryKeyToConfirm?> = _recoveryKeyToConfirm.asStateFlow()

    private val _needsNewPassword = MutableStateFlow(false)

    /** True after [unlockWithRecoveryKey], until [setNewPassword]. */
    val needsNewPassword: StateFlow<Boolean> = _needsNewPassword.asStateFlow()

    private val _isPreviewHidden = MutableStateFlow(false)

    /** Whether the recent apps screen must not show Keepsake: the folders or a recovery key are in view. */
    val isPreviewHidden: StateFlow<Boolean> = _isPreviewHidden.asStateFlow()

    init {
        // the first value is only how things stand. Without an app lock it is false all the time
        scope.launch { appUnlocked.drop(1).collect { isUnlocked -> if (!isUnlocked) lock() } }
    }

    // ── state ──

    /** Looks at the disk again. Call it when the screen appears and when the app comes back. */
    suspend fun refresh() = operations.withLock {
        withContext(io) {
            val folder = availableFolder()
            val found = if (folder == null) EncryptedFolderState.Unavailable else stateOnDisk(folder)
            synchronized(guard) {
                val isStillThere = folder != null && folder == openedFolder &&
                    found != EncryptedFolderState.Unavailable
                if (session.isOpen.value && isStillThere) return@withContext
                if (session.isOpen.value) lock()
                _state.value = found
            }
        }
    }

    private fun stateOnDisk(folder: File): EncryptedFolderState = try {
        when (copies.inspect(folder)) {
            EncryptedKeyFileCopies.Finding.NOT_SET_UP -> EncryptedFolderState.NotSetUp()
            EncryptedKeyFileCopies.Finding.SETUP_INTERRUPTED -> EncryptedFolderState.NotSetUp(wasInterrupted = true)
            EncryptedKeyFileCopies.Finding.PRESENT -> EncryptedFolderState.Locked
            EncryptedKeyFileCopies.Finding.LOST -> EncryptedFolderState.NeedsKeyFile
        }
    } catch (_: IOException) {
        EncryptedFolderState.Unavailable
    }

    private suspend fun availableFolder(): File? =
        (scanFolderStatus() as? ScanFolderStatus.Available)?.let { File(it.path, EncryptedFolder.DIR_NAME) }

    /** How long until a password may be tried, 0 for now. */
    suspend fun remainingWaitMs(): Long = withContext(io) { wrongPasswordDelay.remainingMs() }

    // ── setup and recovery key ──

    /** Makes a new master key. Success means [recoveryKeyToConfirm] has the key to show, not that setup is done. */
    suspend fun setUp(password: CharArray): EncryptedFolderResult = changing(password) { folder ->
        if (!EncryptedKeyFile.isValidPassword(password)) return@changing EncryptedFolderResult.PasswordTooShort
        val dropsBefore = synchronized(guard) { pendingDropCount }
        if (!isFree(folder)) return@changing EncryptedFolderResult.AlreadySetUp

        val created = EncryptedKeyFile.create(password, iterations)
        // read back from the disk and opened, so a key file that can't be used shows now
        EncryptedKeyFile.openWithPassword(copies.stage(folder, created.bytes), password)
        offer(folder, previous = null, created.bytes, created.masterKey, created.recoveryKey, dropsBefore)
    }

    /**
     * Makes a new recovery key to be confirmed; the old one works until then. Only while open, and
     * with the password, so that a phone left open is not enough to take the folders over.
     */
    suspend fun replaceRecoveryKey(password: CharArray): EncryptedFolderResult = changing(password) { folder ->
        if (!session.isOpen.value) return@changing EncryptedFolderResult.Interrupted
        val dropsBefore = synchronized(guard) { pendingDropCount }
        tryPassword(folder, password) { opened ->
            val replaced = EncryptedKeyFile.replaceRecoveryKey(opened.bytes, opened.masterKey)
            offer(folder, opened.bytes, replaced.bytes, opened.masterKey, replaced.recoveryKey, dropsBefore)
        }
    }

    private fun offer(
        folder: File,
        previous: ByteArray?,
        bytes: ByteArray,
        masterKey: SecretKey,
        recoveryKey: CharArray,
        dropsBefore: Int
    ): EncryptedFolderResult = synchronized(guard) {
        if (pendingDropCount != dropsBefore) {
            Arrays.fill(recoveryKey, '\u0000')
            return EncryptedFolderResult.Interrupted
        }
        forgetPending()
        val groups = (0 until RecoveryKeyToConfirm.GROUP_COUNT).shuffled(secureRandom)
            .take(RecoveryKeyToConfirm.ASKED_GROUPS).sorted()
        val shown = RecoveryKeyToConfirm(recoveryKey, groups, isSetup = previous == null)
        pending = PendingKey(folder, previous, bytes, masterKey, shown)
        _recoveryKeyToConfirm.value = shown
        updatePreview()
        EncryptedFolderResult.Done
    }

    /**
     * Ends a setup or a replacement. [typedGroups] are the asked groups in their order, in any case.
     * After a setup the folders are open.
     */
    suspend fun confirmRecoveryKey(typedGroups: List<CharArray>): EncryptedFolderResult =
        changing(*typedGroups.toTypedArray()) { folder ->
            val (key, locksBefore) = synchronized(guard) { pending to lockCount }
            // a card that was swapped meanwhile has nothing to do with this key
            if (key == null || key.folder != folder) return@changing EncryptedFolderResult.Interrupted
            if (!matches(key.shown, typedGroups)) return@changing EncryptedFolderResult.WrongGroups

            if (key.previous == null) {
                try {
                    copies.install(folder, key.bytes)
                } catch (_: KeyFileExistsException) {
                    endPending(key)
                    _state.value = stateOnDisk(folder)
                    return@changing EncryptedFolderResult.AlreadySetUp
                }
                copies.savePrivately(key.bytes)
                wrongPasswordDelay.reset()
                // opened before the key is dropped, so the screen never falls back to the setup
                finishOpening(folder, key.masterKey, locksBefore).also { endPending(key) }
            } else {
                if (!session.isOpen.value) return@changing EncryptedFolderResult.Interrupted
                // made from an older key file, it would bring back an older password
                val current = copies.candidates(folder).singleOrNull()?.bytes
                if (current?.contentEquals(key.previous) != true) {
                    endPending(key)
                    return@changing EncryptedFolderResult.Failed
                }
                copies.replace(folder, key.bytes)
                copies.savePrivately(key.bytes)
                endPending(key)
                EncryptedFolderResult.Done
            }
        }

    /** Gives up a setup or a replacement. Nothing was changed by either yet. */
    suspend fun cancelRecoveryKey() = operations.withLock {
        withContext(io) {
            val key = synchronized(guard) { pending.also { forgetPending() } }
            if (key != null && key.shown.isSetup) {
                copies.discardStaged(key.folder)
                synchronized(guard) {
                    if (!session.isOpen.value) _state.value = EncryptedFolderState.NotSetUp()
                }
            }
        }
    }

    private fun isFree(folder: File): Boolean = when (copies.inspect(folder)) {
        EncryptedKeyFileCopies.Finding.NOT_SET_UP, EncryptedKeyFileCopies.Finding.SETUP_INTERRUPTED -> true
        EncryptedKeyFileCopies.Finding.PRESENT, EncryptedKeyFileCopies.Finding.LOST -> false
    }

    private fun matches(shown: RecoveryKeyToConfirm, typedGroups: List<CharArray>): Boolean = synchronized(guard) {
        // wiped or replaced while this waited
        if (_recoveryKeyToConfirm.value !== shown || typedGroups.size != shown.askedGroups.size) return false
        shown.askedGroups.zip(typedGroups).all { (group, typed) ->
            val expected = RecoveryKeyToConfirm.group(shown.key, group)
            val actual = typed.filterNot { it.isWhitespace() }.map { it.uppercaseChar() }
            (actual == expected.toList()).also { Arrays.fill(expected, '\u0000') }
        }
    }

    // ── unlocking ──

    suspend fun unlock(password: CharArray): EncryptedFolderResult = changing(password) { folder ->
        val locksBefore = synchronized(guard) { lockCount }
        tryPassword(folder, password) { opened ->
            copies.makeEqual(folder, opened.bytes)
            finishOpening(folder, opened.masterKey, locksBefore)
        }
    }

    /**
     * Proves the recovery key. The folders stay closed until [setNewPassword]. Not held up by wrong
     * passwords: a recovery key can't be guessed, and this is the way out for whoever forgot theirs.
     */
    suspend fun unlockWithRecoveryKey(recoveryKey: CharArray): EncryptedFolderResult = changing(recoveryKey) { folder ->
        val locksBefore = synchronized(guard) { lockCount }
        val opened = openKeyFile(folder) { EncryptedKeyFile.openWithRecoveryKey(it, recoveryKey) }
            ?: return@changing EncryptedFolderResult.WrongRecoveryKey
        copies.makeEqual(folder, opened.bytes)
        synchronized(guard) {
            if (isLockedSince(locksBefore)) return@changing EncryptedFolderResult.Interrupted
            recovered = opened
            _needsNewPassword.value = true
            updatePreview()
        }
        EncryptedFolderResult.Done
    }

    /** Second half of [unlockWithRecoveryKey]: replaces the forgotten password and opens the folders. */
    suspend fun setNewPassword(newPassword: CharArray): EncryptedFolderResult = changing(newPassword) { folder ->
        if (!EncryptedKeyFile.isValidPassword(newPassword)) return@changing EncryptedFolderResult.PasswordTooShort
        val (opened, locksBefore) = synchronized(guard) { recovered to lockCount }
        if (opened == null || opened.folder != folder) return@changing EncryptedFolderResult.Interrupted
        storePassword(folder, opened, newPassword)
        wrongPasswordDelay.reset()
        finishOpening(folder, opened.masterKey, locksBefore)
    }

    /** Forgets a proven recovery key without setting a password. */
    fun cancelNewPassword() = synchronized(guard) { dropRecovered() }

    /** Changes the password; the recovery key stays valid. Only while open. */
    suspend fun changePassword(currentPassword: CharArray, newPassword: CharArray): EncryptedFolderResult =
        changing(currentPassword, newPassword) { folder ->
            if (!EncryptedKeyFile.isValidPassword(newPassword)) return@changing EncryptedFolderResult.PasswordTooShort
            if (!session.isOpen.value) return@changing EncryptedFolderResult.Interrupted
            tryPassword(folder, currentPassword) { opened ->
                storePassword(folder, opened, newPassword)
                EncryptedFolderResult.Done
            }
        }

    /** For [FingerprintUnlock]. */
    internal suspend fun unlockWithMasterKey(masterKey: SecretKey): EncryptedFolderResult = changing { folder ->
        val locksBefore = synchronized(guard) { lockCount }
        val keyId = EncryptedKeyFile.keyIdOf(masterKey)
        val candidate = copies.candidates(folder).firstOrNull {
            EncryptedKeyFile.keyIdOf(it.bytes) == keyId && (it.isCertain || copies.opensAnItem(folder, masterKey))
        } ?: return@changing EncryptedFolderResult.KeyFileMissing
        copies.makeEqual(folder, candidate.bytes)
        finishOpening(folder, masterKey, locksBefore)
    }

    /** Which key the current folder uses, or null when its key file is missing or unreadable. */
    internal suspend fun currentKeyId(): String? = withContext(io) {
        try {
            availableFolder()?.let(copies::keyIdIn)
        } catch (_: IOException) {
            null
        }
    }

    private fun storePassword(folder: File, opened: OpenedKeyFile, newPassword: CharArray) {
        val bytes = EncryptedKeyFile.changePassword(opened.bytes, opened.masterKey, newPassword, iterations)
        // never replace a working key file by one that wasn't tried
        EncryptedKeyFile.openWithPassword(bytes, newPassword)
        copies.replace(folder, bytes)
        copies.savePrivately(bytes)
    }

    private inline fun tryPassword(
        folder: File,
        password: CharArray,
        onOpened: (OpenedKeyFile) -> EncryptedFolderResult
    ): EncryptedFolderResult {
        val waitMs = wrongPasswordDelay.remainingMs()
        if (waitMs > 0) return EncryptedFolderResult.TryLater(waitMs)
        val opened = openKeyFile(folder) { EncryptedKeyFile.openWithPassword(it, password) }
        if (opened == null) {
            wrongPasswordDelay.recordFailure()
            return EncryptedFolderResult.WrongPassword(wrongPasswordDelay.remainingMs())
        }
        wrongPasswordDelay.reset()
        return onOpened(opened)
    }

    /** Null when nothing opens. @throws KeyFileMissingException when there is nothing for this folder to try */
    private inline fun openKeyFile(folder: File, open: (ByteArray) -> SecretKey): OpenedKeyFile? {
        val candidates = copies.candidates(folder)
        if (candidates.isEmpty()) throw KeyFileMissingException()
        var isOtherFolders = false
        for (candidate in candidates) {
            val masterKey = try {
                open(candidate.bytes)
            } catch (_: EncryptedKeyFileException.WrongKeyOrDamaged) {
                continue
            }
            if (candidate.isCertain || copies.opensAnItem(folder, masterKey)) {
                return OpenedKeyFile(folder, candidate.bytes, masterKey)
            }
            isOtherFolders = true
        }
        if (isOtherFolders) throw KeyFileMissingException()
        return null
    }

    private fun finishOpening(folder: File, masterKey: SecretKey, locksBefore: Int): EncryptedFolderResult =
        synchronized(guard) {
            dropRecovered()
            if (isLockedSince(locksBefore)) {
                _state.value = EncryptedFolderState.Locked
                return EncryptedFolderResult.Interrupted
            }
            session.open(folder, masterKey)
            openedFolder = folder
            _state.value = EncryptedFolderState.Open
            updatePreview()
            EncryptedFolderResult.Done
        }

    private fun isLockedSince(locksBefore: Int): Boolean = lockCount != locksBefore || isAppStopped

    /** Runs [block] with the encrypted folder off the main thread, turns failures into results and wipes [secrets]. */
    private suspend fun changing(
        vararg secrets: CharArray,
        block: suspend (folder: File) -> EncryptedFolderResult
    ): EncryptedFolderResult = try {
        operations.withLock {
            withContext(io) {
                val folder = availableFolder() ?: return@withContext EncryptedFolderResult.Unavailable
                try {
                    block(folder)
                } catch (_: EncryptedKeyFileException.UnsupportedVersion) {
                    EncryptedFolderResult.NewerVersion
                } catch (_: EncryptedKeyFileException.MistypedRecoveryKey) {
                    EncryptedFolderResult.MistypedRecoveryKey
                } catch (_: KeyFileMissingException) {
                    EncryptedFolderResult.KeyFileMissing
                } catch (_: IOException) {
                    EncryptedFolderResult.Failed
                }
            }
        }
    } finally {
        secrets.forEach { Arrays.fill(it, '\u0000') }
    }

    // ── locking ──

    fun lockNow() = lock()

    /** The app is no longer visible. Not to be called for a rotation. */
    fun onAppStopped() = synchronized(guard) {
        isAppStopped = true
        stoppedAtMs = clock.elapsedMs()
        when {
            // the system's own prompt can cover the app; leaving for real ends the prompt, or the time runs out
            isPromptShowing -> lockIfStillAwayAfter(PROMPT_GRACE_MS)
            session.isOpen.value -> lockIfStillAwayAfter(AWAY_LIMIT_MS)
            else -> lock()
        }
    }

    private fun lockIfStillAwayAfter(ms: Long) {
        awayLock?.cancel()
        awayLock = scope.launch {
            delay(ms)
            synchronized(guard) { if (isAppStopped) lock() }
        }
    }

    fun onAppStarted() = synchronized(guard) {
        if (!isAppStopped) return
        isAppStopped = false
        awayLock?.cancel()
        awayLock = null
        val awayMs = clock.elapsedMs() - stoppedAtMs
        // the system can freeze an app that is out of sight, and its timers with it
        if (awayMs >= AWAY_LIMIT_MS) lock()
        if (awayMs > PENDING_KEY_AWAY_MS) dropPending()
    }

    /** A fingerprint prompt is about to cover the app. Always followed by [onPromptClosed]. */
    fun onPromptShown() = synchronized(guard) { isPromptShowing = true }

    fun onPromptClosed() = synchronized(guard) {
        isPromptShowing = false
        if (isAppStopped) lock()
    }

    internal fun lockOnScreenOff(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) onScreenOff()
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
    }

    private fun onScreenOff() = synchronized(guard) {
        lock()
        dropPending()
    }

    private fun lock() = synchronized(guard) {
        lockCount++
        dropRecovered()
        session.lock()
        openedFolder = null
        if (_state.value == EncryptedFolderState.Open) _state.value = EncryptedFolderState.Locked
        updatePreview()
    }

    private fun endPending(key: PendingKey) = synchronized(guard) { if (pending === key) forgetPending() }

    // a setup or replacement that is still running must not show its key after this either
    private fun dropPending() {
        pendingDropCount++
        val wasSetup = pending?.shown?.isSetup == true
        forgetPending()
        // what a look at the disk would say now
        if (wasSetup) _state.value = EncryptedFolderState.NotSetUp(wasInterrupted = true)
    }

    private fun forgetPending() {
        pending?.let { Arrays.fill(it.shown.key, '\u0000') }
        pending = null
        _recoveryKeyToConfirm.value = null
        updatePreview()
    }

    private fun dropRecovered() {
        recovered = null
        _needsNewPassword.value = false
        updatePreview()
    }

    private fun updatePreview() {
        _isPreviewHidden.value = session.isOpen.value || pending != null || recovered != null
    }

    private class KeyFileMissingException : IOException("No key file for this folder")

    internal companion object {
        private const val PRIVATE_FOLDER = "encrypted_folder_keys"
        private const val DELAY_PREFERENCES = "encrypted_folder_delay"

        /** How long the system's prompt may keep the app out of sight before the folders lock anyway. */
        const val PROMPT_GRACE_MS = 30_000L

        /** How long the folders stay open while the user is in another app. */
        const val AWAY_LIMIT_MS = 5 * 60_000L

        /** How long a recovery key waits while the user is in another app, such as a password manager. */
        const val PENDING_KEY_AWAY_MS = 10 * 60_000L

        private val secureRandom = SecureRandom()
    }
}
