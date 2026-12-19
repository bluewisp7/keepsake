package app.keepsake.gallery.data.backup

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The remembered backup PIN, with a fake in place of the Android Keystore. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupPinStoreTest {

    /** XORs with a key byte; a new key after destroyKey() makes old ciphertext fail, like a lost Keystore key. */
    private class FakeSealer : PinSealer {
        var key: Byte? = null
        var nextKey: Byte = 0x5a
        var failSeal = false
        var destroyed = 0

        override fun seal(plain: ByteArray): SealedPin {
            if (failSeal) throw IllegalStateException("keystore unavailable")
            val k = key ?: nextKey.also { key = it; nextKey++ }
            return SealedPin(byteArrayOf(k), ByteArray(plain.size) { (plain[it].toInt() xor k.toInt()).toByte() })
        }

        override fun open(sealed: SealedPin): ByteArray {
            val k = key ?: throw IllegalStateException("no key")
            if (sealed.iv.single() != k) throw javax.crypto.AEADBadTagException()
            return ByteArray(sealed.ciphertext.size) { (sealed.ciphertext[it].toInt() xor k.toInt()).toByte() }
        }

        override fun destroyKey() {
            key = null
            destroyed++
        }
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var sealer: FakeSealer
    private lateinit var store: BackupPinStore

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("backup_pin_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        sealer = FakeSealer()
        store = BackupPinStore({ prefs }, sealer)
    }

    @Test fun `nothing is stored at first`() {
        assertNull(store.load())
    }

    @Test fun `a remembered PIN pre-fills, and is not kept in plain text`() {
        assertTrue(store.remember("13579".toCharArray()))
        assertArrayEquals("13579".toCharArray(), store.load())
        assertFalse(prefs.all.values.any { it.toString().contains("13579") })
    }

    @Test fun `remembering again replaces the PIN`() {
        store.remember("1111".toCharArray())
        store.remember("22223333".toCharArray())
        assertArrayEquals("22223333".toCharArray(), store.load())
    }

    @Test fun `forget deletes the PIN and the key`() {
        store.remember("1234".toCharArray())
        store.forget()
        assertNull(store.load())
        assertTrue(prefs.all.isEmpty())
        assertNull(sealer.key)
    }

    @Test fun `a lost key forgets the stored PIN silently`() {
        store.remember("1234".toCharArray())
        sealer.destroyKey()
        sealer.seal(ByteArray(1)) // a new key, as after a restored device
        assertNull(store.load())
        assertTrue(prefs.all.isEmpty())
        assertNull(store.load())
    }

    @Test fun `damaged stored data forgets the PIN`() {
        store.remember("1234".toCharArray())
        prefs.edit().putString("ciphertext", "%%% not base64 %%%").commit()
        assertNull(store.load())
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun `half of an entry is cleaned up`() {
        prefs.edit().putString("iv", "AA==").commit()
        assertNull(store.load())
        assertTrue(prefs.all.isEmpty())
    }

    @Test fun `a failing key store keeps nothing`() {
        sealer.failSeal = true
        assertFalse(store.remember("1234".toCharArray()))
        assertTrue(prefs.all.isEmpty())
        assertEquals(1, sealer.destroyed)
    }
}
