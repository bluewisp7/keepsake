package app.keepsake.gallery.data.encrypted

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import app.keepsake.gallery.data.repository.ScanFolderStatus
import java.io.File
import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config

/** The fingerprint shortcut, with an ordinary key in place of the Android Keystore's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FingerprintUnlockTest {

    private class FakeFingerprintKey : FingerprintKey {
        var key: SecretKey? = null
        var failure: Exception? = null

        override fun isSupported() = true

        override fun createEncryptCipher(): Cipher {
            failure?.let { throw it }
            val created = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            key = created
            return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, created) }
        }

        override fun createDecryptCipher(iv: ByteArray): Cipher? {
            failure?.let { throw it }
            return key?.let {
                Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, it, GCMParameterSpec(128, iv)) }
            }
        }

        override fun destroy() {
            key = null
        }
    }

    @get:Rule val temporary = TemporaryFolder()

    private val prefs: SharedPreferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("fingerprint_test", Context.MODE_PRIVATE)
    private val fingerprintKey = FakeFingerprintKey()
    private val session = EncryptedFolderSession()
    private lateinit var scanFolder: File
    private lateinit var access: EncryptedFolderAccess
    private lateinit var fingerprint: FingerprintUnlock

    @Before fun openFolders() = runBlocking {
        scanFolder = temporary.newFolder("scan")
        access = EncryptedFolderAccess(
            session = session,
            scanFolderStatus = { ScanFolderStatus.Available(scanFolder.path) },
            copies = EncryptedKeyFileCopies { File(temporary.root, "private") },
            wrongPasswordDelay = WrongPasswordDelay({ prefs }, FakeAttemptClock()),
            clock = FakeAttemptClock(),
            appUnlocked = MutableStateFlow(true),
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            iterations = EncryptedKeyFile.MIN_ITERATIONS
        )
        fingerprint = FingerprintUnlock({ prefs }, fingerprintKey, session, access, Dispatchers.Unconfined)
        setUpFolders()
    }

    private suspend fun setUpFolders() {
        access.setUp("correct horse".toCharArray())
        val shown = access.recoveryKeyToConfirm.value!!
        access.confirmRecoveryKey(shown.askedGroups.map { RecoveryKeyToConfirm.group(shown.key, it) })
        assertTrue(session.isOpen.value)
    }

    private suspend fun turnOn() = assertTrue(fingerprint.finishTurningOn(fingerprint.beginTurningOn()!!))

    @Test fun `it is off until turned on, then opens the folders`() = runBlocking {
        assertFalse(fingerprint.isOn())
        assertNull(fingerprint.beginUnlock())
        turnOn()
        assertTrue(fingerprint.isOn())
        val key = session.withKey { _, key -> key.encoded }
        access.lockNow()
        assertEquals(EncryptedFolderResult.Done, fingerprint.finishUnlock(fingerprint.beginUnlock()!!))
        assertArrayEquals(key, session.withKey { _, opened -> opened.encoded })
    }

    @Test fun `turning it on needs open folders`() = runBlocking {
        val cipher = fingerprint.beginTurningOn()!!
        access.lockNow()
        assertNull(fingerprint.beginTurningOn())
        assertFalse(fingerprint.finishTurningOn(cipher))
        assertFalse(fingerprint.isOn())
        assertNull(fingerprintKey.key)
    }

    @Test fun `a key lost to a new fingerprint turns it off`() = runBlocking {
        turnOn()
        access.lockNow()
        fingerprintKey.key = null
        assertNull(fingerprint.beginUnlock())
        assertFalse(fingerprint.isOn())
        assertTrue(prefs.all.isEmpty())
        assertEquals(EncryptedFolderResult.Done, access.unlock("correct horse".toCharArray()))
    }

    @Test fun `a changed stored key turns it off`() = runBlocking {
        turnOn()
        access.lockNow()
        val cipher = fingerprint.beginUnlock()!!
        prefs.edit().putString("sealed", "AAAA" + prefs.getString("sealed", "")!!.drop(4)).commit()
        assertEquals(EncryptedFolderResult.Failed, fingerprint.finishUnlock(cipher))
        assertFalse(fingerprint.isOn())
        assertFalse(session.isOpen.value)
    }

    @Test fun `a passing Keystore failure leaves it on`() = runBlocking {
        turnOn()
        access.lockNow()
        for (failure in listOf(GeneralSecurityException(), ProviderException())) {
            fingerprintKey.failure = failure
            assertNull(fingerprint.beginUnlock())
            assertTrue(fingerprint.isOn())
        }
        fingerprintKey.failure = null
        assertNotNull(fingerprint.beginUnlock())
    }

    @Test fun `a cipher that was never accepted stores nothing`() = runBlocking {
        fingerprint.beginTurningOn()
        fingerprint.turnOff()
        assertFalse(fingerprint.isOn())
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun `it survives a password change and is off for another scan folder`() = runBlocking {
        turnOn()
        access.changePassword("correct horse".toCharArray(), "brand new password".toCharArray())
        access.lockNow()
        assertEquals(EncryptedFolderResult.Done, fingerprint.finishUnlock(fingerprint.beginUnlock()!!))

        access.lockNow()
        val cipher = fingerprint.beginUnlock()!!
        scanFolder = temporary.newFolder("other scan")
        setUpFolders()
        access.lockNow()
        assertFalse(fingerprint.isOn())
        assertEquals(EncryptedFolderResult.KeyFileMissing, fingerprint.finishUnlock(cipher))
        assertFalse(session.isOpen.value)
    }
}
