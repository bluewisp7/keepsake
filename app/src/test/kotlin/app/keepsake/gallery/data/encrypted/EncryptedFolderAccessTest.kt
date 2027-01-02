package app.keepsake.gallery.data.encrypted

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.repository.ScanFolderStatus
import java.io.ByteArrayInputStream
import java.io.File
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Every way in and out of the encrypted folders, on real files, with the app dying in between. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EncryptedFolderAccessTest {

    @get:Rule val temporary = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs: SharedPreferences = context.getSharedPreferences("access_test", Context.MODE_PRIVATE)
    private val clock = FakeAttemptClock()
    private val appUnlocked = MutableStateFlow(true)
    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = TestScope(dispatcher)

    private lateinit var scanFolder: File
    private lateinit var privateFolder: File
    private lateinit var status: ScanFolderStatus
    private lateinit var session: EncryptedFolderSession
    private lateinit var access: EncryptedFolderAccess

    /** Runs when the stored delay is looked up, which is just before a password is tried. */
    private var beforePassword: () -> Unit = {}

    private val password = "correct horse"
    private val folder get() = File(scanFolder, EncryptedFolder.DIR_NAME)
    private val keyFile get() = File(folder, EncryptedFolder.KEY_FILE_NAME)
    private val partial get() = File(folder, EncryptedFolder.KEY_FILE_NAME + EncryptedFolder.PARTIAL_SUFFIX)
    private val privateCopy get() = privateFolder.listFiles().orEmpty().single()

    @Before fun setUpFolders() {
        scanFolder = temporary.newFolder("scan")
        privateFolder = File(temporary.root, "private")
        status = ScanFolderStatus.Available(scanFolder.path)
        restartApp()
    }

    /** What is on disk stays, everything in memory is gone. */
    private fun restartApp() {
        session = EncryptedFolderSession()
        access = EncryptedFolderAccess(
            session = session,
            scanFolderStatus = { status },
            copies = EncryptedKeyFileCopies { privateFolder },
            wrongPasswordDelay = WrongPasswordDelay({ beforePassword(); prefs }, clock),
            clock = clock,
            appUnlocked = appUnlocked,
            scope = CoroutineScope(dispatcher),
            io = dispatcher,
            iterations = EncryptedKeyFile.MIN_ITERATIONS
        )
    }

    private fun test(block: suspend TestScope.() -> Unit) = scope.runTest { block() }

    private suspend fun stateNow(): EncryptedFolderState {
        access.refresh()
        return access.state.value
    }

    private suspend fun confirm(): EncryptedFolderResult {
        val shown = checkNotNull(access.recoveryKeyToConfirm.value)
        return access.confirmRecoveryKey(shown.askedGroups.map { RecoveryKeyToConfirm.group(shown.key, it) })
    }

    /** Leaves the folders open and returns the recovery key. */
    private suspend fun setUpFully(): String {
        assertEquals(EncryptedFolderResult.Done, access.setUp(password.toCharArray()))
        val recoveryKey = String(checkNotNull(access.recoveryKeyToConfirm.value).key)
        assertEquals(EncryptedFolderResult.Done, confirm())
        assertEquals(EncryptedFolderState.Open, access.state.value)
        return recoveryKey
    }

    private fun addItem() {
        val id = EncryptedFileFormat.newId()
        session.withKey { folder, key ->
            File(folder, id.toHexId() + EncryptedFolder.METADATA_SUFFIX).outputStream().use {
                EncryptedFileFormat.encrypt(ByteArrayInputStream(ByteArray(3)), 3, it, key, EncryptedFileKind.METADATA, id)
            }
        }
    }

    private fun masterKey(): SecretKey = session.withKey { _, key -> key }

    private suspend fun unlock(with: String = password) = access.unlock(with.toCharArray())

    private fun flipByte(file: File, index: Int) =
        file.writeBytes(file.readBytes().also { it[index] = (it[index].toInt() xor 1).toByte() })

    private fun assertWrongPassword(result: EncryptedFolderResult) =
        assertTrue("$result", result is EncryptedFolderResult.WrongPassword)

    // ── setup ──

    @Test fun `setup ends open, with two equal key files`() = test {
        assertEquals(EncryptedFolderState.NotSetUp(), stateNow())
        val recoveryKey = setUpFully()
        assertTrue(session.isOpen.value)
        assertNull(access.recoveryKeyToConfirm.value)
        assertEquals(listOf(EncryptedFolder.KEY_FILE_NAME), folder.list()!!.toList())
        assertArrayEquals(keyFile.readBytes(), privateCopy.readBytes().copyOf(keyFile.length().toInt()))
        assertNotNull(EncryptedKeyFile.openWithRecoveryKey(keyFile.readBytes(), recoveryKey.toCharArray()))
    }

    @Test fun `nothing counts until the recovery key is typed back`() = test {
        access.setUp(password.toCharArray())
        assertFalse(keyFile.exists())
        assertFalse(session.isOpen.value)
        assertEquals(
            EncryptedFolderResult.WrongGroups,
            access.confirmRecoveryKey(listOf("22222".toCharArray(), "33333".toCharArray()))
        )
        assertFalse(keyFile.exists())
        assertNotNull(access.recoveryKeyToConfirm.value)
        assertEquals(EncryptedFolderResult.Done, confirm())
    }

    @Test fun `typed groups may be in small letters with spaces`() = test {
        access.setUp(password.toCharArray())
        val shown = access.recoveryKeyToConfirm.value!!
        assertEquals(2, shown.askedGroups.distinct().size)
        val typed = shown.askedGroups.map { " ${String(RecoveryKeyToConfirm.group(shown.key, it)).lowercase()} ".toCharArray() }
        assertEquals(EncryptedFolderResult.Done, access.confirmRecoveryKey(typed))
    }

    @Test fun `if the app dies before the recovery key is confirmed, setup starts over`() = test {
        access.setUp(password.toCharArray())
        assertTrue(partial.exists())
        restartApp()
        assertEquals(EncryptedFolderState.NotSetUp(wasInterrupted = true), stateNow())
        assertEquals(EncryptedFolderResult.Interrupted, access.confirmRecoveryKey(emptyList()))
        setUpFully()
        assertFalse(partial.exists())
    }

    @Test fun `if the app dies while the first key file is written, setup starts over`() = test {
        folder.mkdir()
        partial.writeBytes(ByteArray(40))
        assertEquals(EncryptedFolderState.NotSetUp(wasInterrupted = true), stateNow())
        setUpFully()
    }

    @Test fun `if the app dies before the private copy, the next unlock makes it`() = test {
        setUpFully()
        privateFolder.deleteRecursively()
        restartApp()
        assertEquals(EncryptedFolderState.Locked, stateNow())
        assertEquals(EncryptedFolderResult.Done, unlock())
        assertTrue(privateCopy.isFile)
    }

    @Test fun `cancelling setup leaves nothing behind`() = test {
        access.setUp(password.toCharArray())
        val shown = access.recoveryKeyToConfirm.value!!
        access.cancelRecoveryKey()
        assertFalse(folder.exists())
        assertTrue(shown.key.all { it == '\u0000' })
        assertEquals(EncryptedFolderState.NotSetUp(), access.state.value)
    }

    @Test fun `setup never touches an existing key file`() = test {
        setUpFully()
        val before = keyFile.readBytes()
        assertEquals(EncryptedFolderResult.AlreadySetUp, access.setUp("something else".toCharArray()))
        assertArrayEquals(before, keyFile.readBytes())
    }

    @Test fun `setup is refused while encrypted items exist, even without a key file`() = test {
        setUpFully()
        addItem()
        keyFile.delete()
        privateFolder.deleteRecursively()
        access.lockNow()
        assertEquals(EncryptedFolderState.NeedsKeyFile, stateNow())
        assertEquals(EncryptedFolderResult.AlreadySetUp, access.setUp(password.toCharArray()))
        assertFalse(keyFile.exists())
        assertEquals(EncryptedFolderResult.KeyFileMissing, unlock())
    }

    @Test fun `a key file that appears during setup wins`() = test {
        access.setUp(password.toCharArray())
        val other = EncryptedKeyFile.create("other password".toCharArray(), EncryptedKeyFile.MIN_ITERATIONS)
        keyFile.writeBytes(other.bytes)
        assertEquals(EncryptedFolderResult.AlreadySetUp, confirm())
        assertArrayEquals(other.bytes, keyFile.readBytes())
        assertEquals(EncryptedFolderState.Locked, access.state.value)
        assertFalse(session.isOpen.value)
    }

    @Test fun `items that appear during setup stop it`() = test {
        access.setUp(password.toCharArray())
        File(folder, "00.data").writeBytes(ByteArray(3))
        assertEquals(EncryptedFolderResult.AlreadySetUp, confirm())
        assertFalse(keyFile.exists())
        assertFalse(session.isOpen.value)
    }

    @Test fun `an unreadable key file that protects nothing is set aside, not deleted`() = test {
        folder.mkdir()
        keyFile.writeText("junk")
        assertEquals(EncryptedFolderState.NotSetUp(), stateNow())
        setUpFully()
        assertEquals("junk", File(folder, "vault.key.unusable-1").readText())
    }

    @Test fun `a short password is refused before anything is written`() = test {
        assertEquals(EncryptedFolderResult.PasswordTooShort, access.setUp("1234567".toCharArray()))
        assertFalse(folder.exists())
    }

    // ── unlocking ──

    @Test fun `only the right password opens`() = test {
        setUpFully()
        val key = masterKey()
        access.lockNow()
        assertEquals(EncryptedFolderState.Locked, access.state.value)
        assertEquals(EncryptedFolderResult.WrongPassword(0), unlock("wrong password"))
        assertFalse(session.isOpen.value)
        assertEquals(EncryptedFolderResult.Done, unlock())
        assertEquals(EncryptedFolderState.Open, access.state.value)
        assertArrayEquals(key.encoded, masterKey().encoded)
    }

    @Test fun `wrong passwords make even the right one wait`() = test {
        setUpFully()
        access.lockNow()
        repeat(3) { unlock("wrong password") }
        assertEquals(EncryptedFolderResult.WrongPassword(5_000), unlock("wrong password"))
        restartApp()
        assertEquals(EncryptedFolderResult.TryLater(5_000), unlock())
        assertEquals(5_000, access.remainingWaitMs())
        clock.elapsed += 5_000
        assertEquals(EncryptedFolderResult.Done, unlock())
        access.lockNow()
        assertEquals(EncryptedFolderResult.WrongPassword(0), unlock("wrong password"))
    }

    @Test fun `the recovery key opens only after a new password`() = test {
        val recoveryKey = setUpFully()
        access.lockNow()
        repeat(4) { unlock("wrong password") }
        assertEquals(EncryptedFolderResult.Done, access.unlockWithRecoveryKey(recoveryKey.lowercase().toCharArray()))
        assertTrue(access.needsNewPassword.value)
        assertFalse(session.isOpen.value)
        assertEquals(EncryptedFolderResult.PasswordTooShort, access.setNewPassword("short".toCharArray()))
        assertEquals(EncryptedFolderResult.Done, access.setNewPassword("brand new password".toCharArray()))
        assertTrue(session.isOpen.value)
        assertFalse(access.needsNewPassword.value)
        access.lockNow()
        assertWrongPassword(unlock())
        assertEquals(EncryptedFolderResult.Done, unlock("brand new password"))
    }

    @Test fun `a wrong recovery key is told from a mistyped one`() = test {
        setUpFully()
        access.lockNow()
        val other = EncryptedKeyFile.create(password.toCharArray(), EncryptedKeyFile.MIN_ITERATIONS).recoveryKey
        assertEquals(EncryptedFolderResult.WrongRecoveryKey, access.unlockWithRecoveryKey(other))
        assertEquals(EncryptedFolderResult.MistypedRecoveryKey, access.unlockWithRecoveryKey("ABC".toCharArray()))
        assertFalse(access.needsNewPassword.value)
    }

    @Test fun `leaving the app forgets a proven recovery key`() = test {
        val recoveryKey = setUpFully()
        access.lockNow()
        access.unlockWithRecoveryKey(recoveryKey.toCharArray())
        access.onAppStopped()
        access.onAppStarted()
        assertFalse(access.needsNewPassword.value)
        assertEquals(EncryptedFolderResult.Interrupted, access.setNewPassword("brand new password".toCharArray()))
        assertEquals(EncryptedFolderResult.Done, unlock())
    }

    // ── changing ──

    @Test fun `changing the password needs the current one and keeps the recovery key`() = test {
        val recoveryKey = setUpFully()
        val before = keyFile.readBytes()
        assertWrongPassword(access.changePassword("wrong password".toCharArray(), "brand new password".toCharArray()))
        assertArrayEquals(before, keyFile.readBytes())
        assertEquals(
            EncryptedFolderResult.Done,
            access.changePassword(password.toCharArray(), "brand new password".toCharArray())
        )
        assertTrue(session.isOpen.value)
        access.lockNow()
        assertWrongPassword(unlock())
        assertEquals(EncryptedFolderResult.Done, unlock("brand new password"))
        access.lockNow()
        assertEquals(EncryptedFolderResult.Done, access.unlockWithRecoveryKey(recoveryKey.toCharArray()))
    }

    @Test fun `an interrupted password change never brings the old password back`() = test {
        setUpFully()
        val oldCopy = privateCopy.readBytes()
        access.changePassword(password.toCharArray(), "brand new password".toCharArray())
        // the app died after the folder's file, before the private copy
        privateCopy.writeBytes(oldCopy)
        restartApp()
        assertWrongPassword(unlock())
        assertEquals(EncryptedFolderResult.Done, unlock("brand new password"))
        assertFalse(privateCopy.readBytes().contentEquals(oldCopy))
    }

    @Test fun `a password change that died before its rename did not happen`() = test {
        setUpFully()
        val newer = EncryptedKeyFile.changePassword(
            keyFile.readBytes(), masterKey(), "brand new password".toCharArray(), EncryptedKeyFile.MIN_ITERATIONS
        )
        partial.writeBytes(newer)
        restartApp()
        assertEquals(EncryptedFolderState.Locked, stateNow())
        assertWrongPassword(unlock("brand new password"))
        assertEquals(EncryptedFolderResult.Done, unlock())
    }

    @Test fun `a new recovery key counts only once it is confirmed`() = test {
        val oldKey = setUpFully()
        assertWrongPassword(access.replaceRecoveryKey("wrong password".toCharArray()))
        assertEquals(EncryptedFolderResult.Done, access.replaceRecoveryKey(password.toCharArray()))
        val newKey = String(access.recoveryKeyToConfirm.value!!.key)
        assertFalse(access.recoveryKeyToConfirm.value!!.isSetup)
        assertNotNull(EncryptedKeyFile.openWithRecoveryKey(keyFile.readBytes(), oldKey.toCharArray()))

        assertEquals(EncryptedFolderResult.Done, confirm())
        assertTrue(session.isOpen.value)
        access.lockNow()
        assertEquals(EncryptedFolderResult.WrongRecoveryKey, access.unlockWithRecoveryKey(oldKey.toCharArray()))
        assertEquals(EncryptedFolderResult.Done, access.unlockWithRecoveryKey(newKey.toCharArray()))
    }

    @Test fun `a password changed meanwhile is not undone by a new recovery key`() = test {
        setUpFully()
        access.replaceRecoveryKey(password.toCharArray())
        access.changePassword(password.toCharArray(), "brand new password".toCharArray())
        assertEquals(EncryptedFolderResult.Failed, confirm())
        access.lockNow()
        assertWrongPassword(unlock())
        assertEquals(EncryptedFolderResult.Done, unlock("brand new password"))
    }

    @Test fun `changes need open folders`() = test {
        setUpFully()
        access.lockNow()
        assertEquals(EncryptedFolderResult.Interrupted, access.replaceRecoveryKey(password.toCharArray()))
        assertEquals(
            EncryptedFolderResult.Interrupted,
            access.changePassword(password.toCharArray(), "brand new password".toCharArray())
        )
    }

    // ── damaged, missing and foreign key files ──

    @Test fun `a missing key file is restored from the private copy`() = test {
        setUpFully()
        addItem()
        val good = keyFile.readBytes()
        for (damage in listOf<(File) -> Unit>({ it.delete() }, { it.writeText("") }, { it.writeText("junk") })) {
            access.lockNow()
            damage(keyFile)
            restartApp()
            assertEquals(EncryptedFolderState.Locked, stateNow())
            assertWrongPassword(unlock("wrong password"))
            assertEquals(EncryptedFolderResult.Done, unlock())
            assertArrayEquals(good, keyFile.readBytes())
        }
    }

    @Test fun `a changed byte is mended from the private copy`() = test {
        val recoveryKey = setUpFully()
        val good = keyFile.readBytes()
        // key id, then a byte of each slot
        for (index in listOf(12, 50, 150)) {
            access.lockNow()
            flipByte(keyFile, index)
            assertEquals(EncryptedFolderResult.Done, unlock())
            assertArrayEquals(good, keyFile.readBytes())
        }
        access.lockNow()
        flipByte(keyFile, 150)
        assertEquals(EncryptedFolderResult.Done, access.unlockWithRecoveryKey(recoveryKey.toCharArray()))
    }

    @Test fun `a damaged private copy is ignored and replaced`() = test {
        setUpFully()
        val good = privateCopy.readBytes()
        flipByte(privateCopy, 50)
        access.lockNow()
        assertEquals(EncryptedFolderResult.Done, unlock())
        assertArrayEquals(good, privateCopy.readBytes())
    }

    @Test fun `another scan folder's private copy opens nothing here`() = test {
        setUpFully()
        addItem()
        access.lockNow()

        val firstScanFolder = scanFolder
        scanFolder = temporary.newFolder("other scan")
        status = ScanFolderStatus.Available(scanFolder.path)
        assertEquals(EncryptedFolderState.NotSetUp(), stateNow())
        access.setUp("second password".toCharArray())
        confirm()
        addItem()
        access.lockNow()
        assertEquals(2, privateFolder.listFiles()!!.size)

        // the same password, but the files here belong to another key
        val secondCopy = privateFolder.listFiles()!!.single {
            it.name.startsWith(EncryptedKeyFile.keyIdOf(keyFile.readBytes()))
        }
        keyFile.delete()
        secondCopy.delete()
        assertEquals(EncryptedFolderResult.KeyFileMissing, unlock())
        assertFalse(keyFile.exists())

        scanFolder = firstScanFolder
        status = ScanFolderStatus.Available(scanFolder.path)
        assertEquals(EncryptedFolderState.Locked, stateNow())
        assertEquals(EncryptedFolderResult.Done, unlock())
    }

    @Test fun `a foreign key file in the folder is left alone`() = test {
        setUpFully()
        addItem()
        access.lockNow()
        val foreign = EncryptedKeyFile.create("other password".toCharArray(), EncryptedKeyFile.MIN_ITERATIONS).bytes
        keyFile.writeBytes(foreign)
        assertWrongPassword(unlock())
        assertArrayEquals(foreign, keyFile.readBytes())
        // taking it away is all it needs
        keyFile.delete()
        assertEquals(EncryptedFolderResult.Done, unlock())
    }

    @Test fun `a key file from a newer version is left alone`() = test {
        setUpFully()
        access.lockNow()
        keyFile.writeBytes(keyFile.readBytes().also { it[8] = 9 })
        val newer = keyFile.readBytes()
        assertEquals(EncryptedFolderState.Locked, stateNow())
        assertEquals(EncryptedFolderResult.NewerVersion, unlock())
        assertEquals(EncryptedFolderResult.AlreadySetUp, access.setUp(password.toCharArray()))
        assertArrayEquals(newer, keyFile.readBytes())
    }

    @Test fun `a crash while the key file was replaced can leave only the temporary one`() = test {
        setUpFully()
        addItem()
        access.lockNow()
        keyFile.renameTo(partial)
        privateFolder.deleteRecursively()
        assertEquals(EncryptedFolderState.Locked, stateNow())
        assertEquals(EncryptedFolderResult.Done, unlock())
        assertTrue(keyFile.exists())
    }

    @Test fun `a folder that can't be written still opens`() = test {
        setUpFully()
        addItem()
        access.lockNow()
        keyFile.delete()
        folder.setWritable(false)
        try {
            assertEquals(EncryptedFolderResult.Done, unlock())
        } finally {
            folder.setWritable(true)
        }
    }

    // ── availability ──

    @Test fun `no scan folder means unavailable, and closes open folders`() = test {
        setUpFully()
        status = ScanFolderStatus.Unavailable
        assertEquals(EncryptedFolderState.Unavailable, stateNow())
        assertFalse(session.isOpen.value)
        assertEquals(EncryptedFolderResult.Unavailable, unlock())
        status = ScanFolderStatus.NotSet
        assertEquals(EncryptedFolderState.Unavailable, stateNow())
    }

    @Test fun `a folder that can't be listed is not taken for an empty one`() = test {
        folder.writeText("a file where the folder should be")
        assertEquals(EncryptedFolderState.Unavailable, stateNow())
        assertEquals(EncryptedFolderResult.Failed, access.setUp(password.toCharArray()))
    }

    @Test fun `switching the scan folder closes the folders of the old one`() = test {
        setUpFully()
        status = ScanFolderStatus.Available(temporary.newFolder("elsewhere").path)
        assertEquals(EncryptedFolderState.NotSetUp(), stateNow())
        assertFalse(session.isOpen.value)
    }

    @Test fun `looking again keeps open folders open`() = test {
        setUpFully()
        assertEquals(EncryptedFolderState.Open, stateNow())
        assertTrue(session.isOpen.value)
    }

    // ── locking ──

    @Test fun `a long time away, Keepsake's own lock and lock now all lock`() = test {
        setUpFully()
        val triggers = listOf<() -> Unit>(
            {
                access.onAppStopped()
                clock.elapsed += EncryptedFolderAccess.AWAY_LIMIT_MS
                access.onAppStarted()
            },
            { appUnlocked.value = false; appUnlocked.value = true },
            { access.lockNow() }
        )
        for (trigger in triggers) {
            assertEquals(EncryptedFolderState.Open, access.state.value)
            assertTrue(access.isPreviewHidden.value)
            trigger()
            assertEquals(EncryptedFolderState.Locked, access.state.value)
            assertFalse(session.isOpen.value)
            assertFalse(access.isPreviewHidden.value)
            assertEquals(EncryptedFolderResult.Done, unlock())
        }
    }

    @Test fun `a short visit to another app leaves them open, each time anew`() = test {
        setUpFully()
        repeat(3) {
            access.onAppStopped()
            advanceTimeBy(EncryptedFolderAccess.AWAY_LIMIT_MS - 1)
            clock.elapsed += EncryptedFolderAccess.AWAY_LIMIT_MS - 1
            assertTrue(access.isPreviewHidden.value)
            access.onAppStarted()
        }
        advanceTimeBy(2 * EncryptedFolderAccess.AWAY_LIMIT_MS)
        assertEquals(EncryptedFolderState.Open, access.state.value)
        assertTrue(session.isOpen.value)
    }

    @Test fun `they lock while the app is still away`() = test {
        setUpFully()
        access.onAppStopped()
        advanceTimeBy(EncryptedFolderAccess.AWAY_LIMIT_MS + 1)
        assertFalse(session.isOpen.value)
        assertEquals(EncryptedFolderState.Locked, access.state.value)
    }

    @Test fun `the screen going off while the app is away locks at once`() = test {
        access.lockOnScreenOff(context)
        setUpFully()
        access.onAppStopped()
        assertTrue(session.isOpen.value)
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(session.isOpen.value)
    }

    @Test fun `without an app lock the folders still open`() = test {
        appUnlocked.value = false
        restartApp()
        setUpFully()
        assertTrue(session.isOpen.value)
    }

    @Test fun `the screen going off locks and drops an unconfirmed recovery key`() = test {
        access.lockOnScreenOff(context)
        setUpFully()
        access.replaceRecoveryKey(password.toCharArray())
        val shown = access.recoveryKeyToConfirm.value!!
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(EncryptedFolderState.Locked, access.state.value)
        assertNull(access.recoveryKeyToConfirm.value)
        assertTrue(shown.key.all { it == '\u0000' })
    }

    @Test fun `an unlock that is running when the app locks opens nothing`() = test {
        setUpFully()
        access.lockNow()
        beforePassword = { access.lockNow() }
        assertEquals(EncryptedFolderResult.Interrupted, unlock())
        assertFalse(session.isOpen.value)
        assertEquals(EncryptedFolderState.Locked, access.state.value)
    }

    @Test fun `a setup recovery key survives a short visit to another app only`() = test {
        access.setUp(password.toCharArray())
        assertTrue(access.isPreviewHidden.value)
        access.onAppStopped()
        clock.elapsed += EncryptedFolderAccess.PENDING_KEY_AWAY_MS
        access.onAppStarted()
        assertNotNull(access.recoveryKeyToConfirm.value)

        access.onAppStopped()
        clock.elapsed += EncryptedFolderAccess.PENDING_KEY_AWAY_MS + 1
        access.onAppStarted()
        assertNull(access.recoveryKeyToConfirm.value)
        assertEquals(EncryptedFolderState.NotSetUp(wasInterrupted = true), access.state.value)
        assertFalse(access.isPreviewHidden.value)
    }

    @Test fun `the fingerprint prompt does not lock, leaving during it does`() = test {
        setUpFully()
        access.onPromptShown()
        access.onAppStopped()
        access.onAppStarted()
        access.onPromptClosed()
        assertTrue(session.isOpen.value)

        access.onPromptShown()
        access.onAppStopped()
        assertTrue(session.isOpen.value)
        access.onPromptClosed()
        assertFalse(session.isOpen.value)
    }

    @Test fun `a prompt that never ends locks after a while`() = test {
        setUpFully()
        access.onPromptShown()
        access.onAppStopped()
        advanceTimeBy(EncryptedFolderAccess.PROMPT_GRACE_MS - 1)
        assertTrue(session.isOpen.value)
        advanceTimeBy(2)
        assertFalse(session.isOpen.value)
    }

    // ── secrets ──

    @Test fun `every typed secret is wiped, whatever the result`() = test {
        val secrets = mutableListOf<CharArray>()
        fun secret(text: String) = text.toCharArray().also(secrets::add)

        access.setUp(secret("short"))
        access.setUp(secret(password))
        val recoveryKey = String(access.recoveryKeyToConfirm.value!!.key)
        val shown = access.recoveryKeyToConfirm.value!!
        access.confirmRecoveryKey(listOf(secret("22222"), secret("33333")))
        access.confirmRecoveryKey(shown.askedGroups.map { secret(String(RecoveryKeyToConfirm.group(shown.key, it))) })
        assertTrue(shown.key.all { it == '\u0000' })
        access.changePassword(secret("wrong password"), secret("brand new password"))
        access.replaceRecoveryKey(secret("wrong password"))
        access.lockNow()
        access.unlock(secret("wrong password"))
        access.unlockWithRecoveryKey(secret("ABC"))
        access.unlockWithRecoveryKey(secret(recoveryKey))
        access.setNewPassword(secret(password))
        status = ScanFolderStatus.Unavailable
        access.unlock(secret(password))

        assertEquals(emptyList<String>(), secrets.filterNot { it.all { char -> char == '\u0000' } }.map { String(it) })
    }
}
