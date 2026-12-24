package pw.janyo.whatanime.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class QuotaRefreshTracker {
    private val mutableDirty = MutableStateFlow(false)
    val dirty = mutableDirty.asStateFlow()

    fun markDirty() { mutableDirty.value = true }
    fun clear() { mutableDirty.value = false }
    fun consumeDirty(): Boolean = mutableDirty.compareAndSet(expect = true, update = false)
}
