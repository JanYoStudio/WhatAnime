package pw.janyo.whatanime.ui.components

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import pw.janyo.whatanime.utils.PREVIEW_TTL_MILLIS
import kotlin.time.Clock

@Composable
fun ObservePreviewExpiry(savedAt: Long?, alreadyExpired: Boolean, onCheckExpiry: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val check by rememberUpdatedState(onCheckExpiry)
    LaunchedEffect(savedAt, alreadyExpired) {
        if (savedAt == null || alreadyExpired || savedAt >= Long.MAX_VALUE - PREVIEW_TTL_MILLIS) {
            return@LaunchedEffect
        }
        // 恰好十分钟仍可播放，首次过期在下一毫秒。
        val deadline = savedAt + PREVIEW_TTL_MILLIS + 1L
        val now = Clock.System.now().toEpochMilliseconds()
        if (deadline > now) delay(deadline - now)
        check()
    }
    DisposableEffect(lifecycleOwner, savedAt, alreadyExpired) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && savedAt != null && !alreadyExpired) check()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
