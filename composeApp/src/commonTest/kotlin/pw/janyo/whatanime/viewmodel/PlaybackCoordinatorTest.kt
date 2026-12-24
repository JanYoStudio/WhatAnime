package pw.janyo.whatanime.viewmodel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import pw.janyo.whatanime.model.PlaybackPhase
import pw.janyo.whatanime.model.PlaybackPreviewMetadata

class PlaybackCoordinatorTest {
    private class Driver(val emit: (PlaybackEvent) -> Unit = {}) : PlaybackDriver {
        val commands = mutableListOf<String>()
        val seeks = mutableListOf<Float>()
        val muted = mutableListOf<Boolean>()
        val looping = mutableListOf<Boolean>()
        var url = ""
        var plays = 0
        var closes = 0
        override fun load(url: String) { this.url = url }
        override fun play() {
            plays++
            commands += "play"
        }
        override fun pause() { commands += "pause" }
        override fun seekTo(seconds: Float) {
            seeks += seconds
            commands += "seek"
        }
        override fun setMuted(muted: Boolean) { this.muted += muted }
        override fun setLooping(looping: Boolean) { this.looping += looping }
        override fun close() {
            closes++
            commands += "close"
        }
    }

    private class Fixture {
        var time = 1_000L
        val drivers = mutableListOf<Driver>()
        val driver get() = drivers.last()
        val metadata = PlaybackPreviewMetadata("晴窗", "11", 438.5, 439.25, 0.637)
        val coordinator = PlaybackCoordinator(
            factory = { callback -> Driver(callback).also { drivers += it } },
            now = { time },
        )
        val state get() = coordinator.state.value

        fun start() {
            assertTrue(coordinator.play("https://example.invalid/clip", 1_000L, metadata))
        }

        fun ready() {
            start()
            driver.emit(PlaybackEvent.Ready)
            driver.emit(PlaybackEvent.DurationChanged(12f))
        }
    }

    @Test fun knownExpiredVideoDoesNotCreateOrLoadPlayer() {
        var factories = 0
        val coordinator = PlaybackCoordinator({ factories++; Driver() }, { 601001 })
        assertFalse(coordinator.play("https://example.invalid/v", 1000))
        assertEquals(0, factories)
        assertEquals(PlaybackPhase.Closed, coordinator.state.value.phase)
        assertTrue(coordinator.expiredNotice.value)
    }

    @Test fun closeInvalidatesLateCallbacksAndIsIdempotent() {
        val driver = Driver()
        var callback: (PlaybackEvent) -> Unit = {}
        val coordinator = PlaybackCoordinator({ callback = it; driver })
        coordinator.play("https://example.invalid/v?token=a")
        assertEquals("https://example.invalid/v?token=a&size=l", driver.url)
        coordinator.close()
        coordinator.close()
        callback(PlaybackEvent.Failed)
        assertEquals(PlaybackPhase.Closed, coordinator.state.value.phase)
        assertEquals(1, driver.closes)
    }

    @Test fun oldPlayerCannotFailNewPlayer() {
        val callbacks = mutableListOf<(PlaybackEvent) -> Unit>()
        val coordinator = PlaybackCoordinator({ callbacks += it; Driver() })
        coordinator.play("https://example.invalid/one")
        coordinator.play("https://example.invalid/two")
        callbacks[0](PlaybackEvent.Failed)
        assertEquals(PlaybackPhase.Loading, coordinator.state.value.phase)
        callbacks[1](PlaybackEvent.Ready)
        assertEquals(PlaybackPhase.Playing, coordinator.state.value.phase)
    }

    @Test fun retryRechecksExpiryRatherThanReusingOldBoolean() {
        var time = 1000L
        var factories = 0
        val coordinator = PlaybackCoordinator({ factories++; Driver() }, { time })
        coordinator.play("https://example.invalid/v", 1000)
        time = 601001
        assertFalse(coordinator.retry())
        assertEquals(1, factories)
        assertEquals(PlaybackPhase.Closed, coordinator.state.value.phase)
    }

    @Test fun playAndRetryPreservePreviewMetadata() = with(Fixture()) {
        start()
        val first = driver
        val initialId = state.sessionId
        assertEquals(metadata, state.metadata)
        assertEquals("https://example.invalid/clip?size=l", first.url)
        first.emit(PlaybackEvent.Failed)
        assertEquals(PlaybackPhase.Error, state.phase)
        assertFalse(state.isBuffering)
        assertTrue(coordinator.retry())
        assertEquals(2, drivers.size)
        assertEquals(1, first.closes)
        assertNotEquals(initialId, state.sessionId)
        assertEquals(PlaybackPhase.Loading, state.phase)
        assertEquals(metadata, state.metadata)
        assertEquals(first.url, driver.url)
        assertEquals(1, driver.plays)
    }

    @Test fun togglePlayPauseDispatchesDriverCommands() = with(Fixture()) {
        ready()
        coordinator.togglePlayPause()
        assertEquals(PlaybackPhase.Paused, state.phase)
        assertEquals(listOf("play", "pause"), driver.commands)
        coordinator.togglePlayPause()
        assertEquals(PlaybackPhase.Playing, state.phase)
        assertEquals(listOf("play", "pause", "play"), driver.commands)
    }

    @Test fun bufferingWhilePausedNeverResumesPlayback() = with(Fixture()) {
        ready()
        coordinator.togglePlayPause()
        val paused = state
        assertEquals(PlaybackPhase.Paused, paused.phase)
        repeat(2) {
            driver.emit(PlaybackEvent.Buffering)
            assertEquals(paused.copy(isBuffering = true), state)
            driver.emit(PlaybackEvent.Ready)
            assertEquals(paused, state)
        }
        assertEquals(1, driver.plays)
    }

    @Test fun bufferingWhilePlayingPreservesPlaybackPhase() = with(Fixture()) {
        ready()
        driver.emit(PlaybackEvent.PositionChanged(4.5f))
        val playing = state
        assertEquals(PlaybackPhase.Playing, playing.phase)
        assertFalse(playing.isBuffering)
        driver.emit(PlaybackEvent.Buffering)
        assertEquals(playing.copy(isBuffering = true), state)
        driver.emit(PlaybackEvent.Ready)
        assertEquals(playing, state)
    }

    @Test fun initialReadyRespectsPlaybackIntent() = with(Fixture()) {
        start()
        driver.emit(PlaybackEvent.Resumed)
        assertEquals(PlaybackPhase.Loading, state.phase)
        assertTrue(state.isBuffering)
        driver.emit(PlaybackEvent.Ready)
        assertEquals(PlaybackPhase.Playing, state.phase)
        assertFalse(state.isBuffering)

        start()
        driver.emit(PlaybackEvent.Paused)
        driver.emit(PlaybackEvent.Ready)
        assertEquals(PlaybackPhase.Paused, state.phase)
        assertFalse(state.isBuffering)
        assertEquals(1, driver.plays)
    }

    @Test fun endedIgnoresTrailingPauseAndPositionReset() = with(Fixture()) {
        ready()
        driver.emit(PlaybackEvent.PositionChanged(11.5f))
        driver.emit(PlaybackEvent.Buffering)
        driver.emit(PlaybackEvent.Ended)
        val ended = state
        assertEquals(PlaybackPhase.Ended, ended.phase)
        assertFalse(ended.isBuffering)
        assertEquals(12f, ended.currentSeconds)
        driver.emit(PlaybackEvent.Paused)
        assertEquals(ended, state)
        driver.emit(PlaybackEvent.PositionChanged(0f))
        assertEquals(ended, state)
        assertEquals(listOf("play"), driver.commands)
    }

    @Test fun loopingEndSeeksAndPlaysAtExactDeadline() = with(Fixture()) {
        ready()
        coordinator.toggleLoop()
        driver.emit(PlaybackEvent.PositionChanged(12f))
        driver.emit(PlaybackEvent.Buffering)
        val before = state
        time = 601_000L
        driver.emit(PlaybackEvent.Ended)
        assertEquals(before.copy(currentSeconds = 0f, isBuffering = false), state)
        assertEquals(PlaybackPhase.Playing, state.phase)
        assertTrue(state.isLooping)
        assertEquals(listOf(0f), driver.seeks)
        assertEquals(listOf("play", "seek", "play"), driver.commands)
        assertFalse(coordinator.expiredNotice.value)
    }

    @Test fun loopingEndAfterDeadlineClosesAndNotifies() = with(Fixture()) {
        ready()
        coordinator.toggleLoop()
        time = 601_001L
        driver.emit(PlaybackEvent.Ended)
        assertEquals(PlaybackPhase.Closed, state.phase)
        assertEquals(listOf("play", "close"), driver.commands)
        assertTrue(driver.seeks.isEmpty())
        assertTrue(coordinator.expiredNotice.value)
        coordinator.acknowledgeExpired()
        assertFalse(coordinator.expiredNotice.value)
    }

    @Test fun endedToggleReplaysWithoutCreatingNewSession() = with(Fixture()) {
        ready()
        coordinator.toggleMute()
        val playing = state
        driver.emit(PlaybackEvent.Ended)
        assertEquals(PlaybackPhase.Ended, state.phase)
        time = 601_000L
        coordinator.togglePlayPause()
        assertEquals(playing, state)
        assertEquals(1, drivers.size)
        assertEquals(listOf(0f), driver.seeks)
        assertEquals(listOf("play", "seek", "play"), driver.commands)
    }

    @Test fun replayAfterDeadlineClosesAndNotifies() = with(Fixture()) {
        ready()
        driver.emit(PlaybackEvent.Ended)
        time = 601_001L
        assertFalse(coordinator.replay())
        assertEquals(PlaybackPhase.Closed, state.phase)
        assertTrue(coordinator.expiredNotice.value)
        assertEquals(listOf("play", "close"), driver.commands)
        assertTrue(driver.seeks.isEmpty())
    }

    @Test fun seekClampsPositionAndRejectsNonFiniteValues() = with(Fixture()) {
        start()
        driver.emit(PlaybackEvent.Ready)
        coordinator.seekTo(3f)
        assertEquals(0f, state.currentSeconds)
        driver.emit(PlaybackEvent.DurationChanged(12f))
        coordinator.seekTo(4.25f)
        assertEquals(4.25f, state.currentSeconds)
        coordinator.seekTo(-1f)
        assertEquals(0f, state.currentSeconds)
        coordinator.seekTo(15f)
        assertEquals(12f, state.currentSeconds)
        for (invalid in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            coordinator.seekTo(invalid)
            assertEquals(12f, state.currentSeconds)
        }
        assertEquals(listOf(0f, 4.25f, 0f, 12f), driver.seeks)
        assertEquals(PlaybackPhase.Playing, state.phase)
    }

    @Test fun seekFromEndedTransitionsToPaused() = with(Fixture()) {
        ready()
        driver.emit(PlaybackEvent.Ended)
        coordinator.seekTo(5.5f)
        assertEquals(PlaybackPhase.Paused, state.phase)
        assertEquals(5.5f, state.currentSeconds)
        driver.emit(PlaybackEvent.Buffering)
        driver.emit(PlaybackEvent.Ready)
        assertEquals(PlaybackPhase.Paused, state.phase)
        coordinator.seekTo(2f)
        assertEquals(2f, state.currentSeconds)
        assertEquals(listOf(5.5f, 2f), driver.seeks)
        assertEquals(1, driver.plays)
    }

    @Test fun positionAndDurationEventsRejectInvalidValues() = with(Fixture()) {
        ready()
        driver.emit(PlaybackEvent.DurationChanged(7.75f))
        driver.emit(PlaybackEvent.PositionChanged(3.25f))
        assertEquals(7.75f, state.totalSeconds)
        assertEquals(3.25f, state.currentSeconds)
        val valid = state
        for (invalid in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            driver.emit(PlaybackEvent.PositionChanged(invalid))
            driver.emit(PlaybackEvent.DurationChanged(invalid))
            assertEquals(valid, state)
        }
        driver.emit(PlaybackEvent.PositionChanged(-3f))
        driver.emit(PlaybackEvent.DurationChanged(-2f))
        assertEquals(0f, state.currentSeconds)
        assertEquals(0f, state.totalSeconds)
    }

    @Test fun muteAndLoopForwardChangesAndResetOnNewSession() = with(Fixture()) {
        start()
        coordinator.toggleMute()
        coordinator.toggleLoop()
        assertTrue(state.isMuted)
        assertTrue(state.isLooping)
        coordinator.toggleMute()
        coordinator.toggleLoop()
        assertFalse(state.isMuted)
        assertFalse(state.isLooping)
        driver.emit(PlaybackEvent.MuteChanged(true))
        assertTrue(state.isMuted)
        assertEquals(listOf(true, false), driver.muted)
        coordinator.toggleLoop()
        assertEquals(listOf(true, false, true), driver.looping)
        driver.emit(PlaybackEvent.Ready)
        driver.emit(PlaybackEvent.DurationChanged(10f))
        driver.emit(PlaybackEvent.PositionChanged(4f))
        val previousId = state.sessionId
        assertTrue(coordinator.play("https://example.invalid/next"))
        assertNotEquals(previousId, state.sessionId)
        assertEquals(PlaybackPhase.Loading, state.phase)
        assertFalse(state.isMuted)
        assertFalse(state.isLooping)
        assertTrue(state.isBuffering)
        assertEquals(0f, state.currentSeconds)
        assertEquals(0f, state.totalSeconds)
        assertNull(state.metadata)
    }

    @Test fun inactivePhasesIgnoreUnsupportedPlaybackCommands() = with(Fixture()) {
        fun checkInactive(phase: PlaybackPhase) {
            val before = state
            assertEquals(phase, before.phase)
            coordinator.togglePlayPause()
            coordinator.seekTo(5f)
            coordinator.toggleLoop()
            coordinator.toggleMute()
            assertFalse(coordinator.replay())
            assertEquals(before, state)
        }

        checkInactive(PlaybackPhase.Closed)
        assertTrue(drivers.isEmpty())
        start()
        coordinator.togglePlayPause()
        coordinator.seekTo(5f)
        assertFalse(coordinator.replay())
        assertEquals(PlaybackPhase.Loading, state.phase)
        assertTrue(state.isBuffering)
        assertTrue(driver.seeks.isEmpty())
        assertEquals(listOf("play"), driver.commands)

        driver.emit(PlaybackEvent.Failed)
        checkInactive(PlaybackPhase.Error)
        assertEquals(listOf("play"), driver.commands)
        assertTrue(driver.muted.isEmpty())
        assertTrue(driver.looping.isEmpty())
    }

    @Test fun staleProgressAndControlEventsCannotMutateNewSession() = with(Fixture()) {
        ready()
        val old = driver
        ready()
        coordinator.toggleLoop()
        driver.emit(PlaybackEvent.PositionChanged(2f))
        val current = state
        assertEquals(1, old.closes)
        for (event in listOf(
            PlaybackEvent.PositionChanged(9f), PlaybackEvent.DurationChanged(99f),
            PlaybackEvent.MuteChanged(true), PlaybackEvent.Buffering, PlaybackEvent.Paused,
            PlaybackEvent.Ended, PlaybackEvent.Failed,
        )) {
            old.emit(event)
            assertEquals(current, state, "旧会话事件 $event")
        }
        assertEquals(listOf("play"), driver.commands)
        assertTrue(driver.seeks.isEmpty())
        assertFalse(coordinator.expiredNotice.value)
    }
}
