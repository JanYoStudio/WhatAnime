package pw.janyo.whatanime.model

import kotlin.test.*

class QuotaRefreshTrackerTest {
    @Test fun dirtyMarksCoalesceAndClearIsIdempotent() {
        val tracker = QuotaRefreshTracker()
        assertFalse(tracker.dirty.value)
        tracker.markDirty(); tracker.markDirty()
        assertTrue(tracker.dirty.value)
        tracker.clear(); tracker.clear()
        assertFalse(tracker.dirty.value)
        tracker.markDirty()
        assertTrue(tracker.dirty.value)
    }

    @Test fun consumeSucceedsOncePerDirtyPeriod() {
        val tracker = QuotaRefreshTracker()
        assertFalse(tracker.consumeDirty())
        tracker.markDirty(); tracker.markDirty()
        assertTrue(tracker.consumeDirty())
        assertFalse(tracker.consumeDirty())
        assertFalse(tracker.dirty.value)
        tracker.markDirty()
        assertTrue(tracker.consumeDirty())
    }
}
