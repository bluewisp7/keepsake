package app.keepsake.gallery.utils

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric only for android.util.Log, which AppLog.e calls on every failure
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafePreferencesTest {

    private val key = booleanPreferencesKey("grid")

    private class FailingDataStore(override val data: Flow<Preferences>, val writeError: Exception? = null) : DataStore<Preferences> {
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            throw writeError ?: IOException("disk")
        }
    }

    @Test fun `a first read that fails gives the defaults`() = runBlocking {
        val store = FailingDataStore(flow { throw IOException("disk") })
        val values = store.dataOrDefaults("test").toList()
        assertEquals(1, values.size)
        assertEquals(null, values.single()[key])
    }

    @Test fun `a later read error keeps what was read before`() = runBlocking {
        val store = FailingDataStore(flow {
            emit(preferencesOf(key to true))
            throw IOException("disk")
        })
        assertEquals(listOf(true), store.dataOrDefaults("test").toList().map { it[key] })
    }

    @Test fun `other errors are not swallowed`() = runBlocking {
        val store = FailingDataStore(flow { throw IllegalStateException("bug") })
        try {
            store.dataOrDefaults("test").toList()
            fail("expected the error")
        } catch (_: IllegalStateException) {
        }
    }

    @Test fun `a write error is logged, not thrown`() = runBlocking {
        FailingDataStore(flow { }).editOrLog("test") { it[key] = true }
    }

    @Test fun `a non-IO write error still throws`() = runBlocking {
        try {
            FailingDataStore(flow { }, writeError = IllegalStateException("bug")).editOrLog("test") { it[key] = true }
            fail("expected the error")
        } catch (_: IllegalStateException) {
        }
    }
}
