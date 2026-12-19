package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: PagingVisibilityTest
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagingVisibilityTest {

    @Test
    fun `everything loaded waits for nothing`() {
        assertFalse(PagingVisibility.hasUnloadedItem(10..20, 100) { true })
    }

    @Test
    fun `one unloaded row in view is waiting`() {
        assertTrue(PagingVisibility.hasUnloadedItem(10..20, 100) { it != 15 })
    }

    @Test
    fun `footer items past the count are ignored`() {
        assertFalse(PagingVisibility.hasUnloadedItem(98..101, 100) { it < 100 })
    }

    @Test
    fun `empty viewport waits for nothing`() {
        assertFalse(PagingVisibility.hasUnloadedItem(emptyList(), 100) { false })
    }
}
