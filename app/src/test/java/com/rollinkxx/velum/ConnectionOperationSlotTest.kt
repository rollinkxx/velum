package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionOperationSlotTest {
    @Test
    fun oldCompletionDoesNotClearNewOperation() {
        val slot = ConnectionOperationSlot<String>()
        slot.set("A")
        slot.set("B")

        assertFalse(slot.complete("A"))
        assertEquals("B", slot.get())
    }

    @Test
    fun cancelAfterOldCompletionStillTakesCurrentOperation() {
        val slot = ConnectionOperationSlot<String>()
        slot.set("A")
        slot.set("B")

        slot.complete("A")

        assertEquals("B", slot.take())
        assertNull(slot.get())
    }

    @Test
    fun completionClearsOnlyMatchingOperation() {
        val slot = ConnectionOperationSlot<String>()
        slot.set("A")

        assertTrue(slot.complete("A"))
        assertNull(slot.get())
    }
}
