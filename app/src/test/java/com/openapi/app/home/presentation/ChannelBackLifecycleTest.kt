package com.openapi.app.home.presentation

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChannelBackLifecycleTest {
    @Test
    fun `visible channel receives predictive progress and cancellation, hidden channel is inactive`() {
        val parent = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        parent.lifecycle.currentState = Lifecycle.State.RESUMED
        val channel = ChannelBackLifecycleOwner(parent.lifecycle)
        val dispatcher = OnBackPressedDispatcher()
        val events = mutableListOf<String>()
        dispatcher.addCallback(channel, object : OnBackPressedCallback(true) {
            override fun handleOnBackStarted(backEvent: BackEventCompat) { events += "start" }
            override fun handleOnBackProgressed(backEvent: BackEventCompat) { events += "progress:${backEvent.progress}" }
            override fun handleOnBackCancelled() { events += "cancel" }
            override fun handleOnBackPressed() { events += "complete" }
        })
        assertFalse(dispatcher.hasEnabledCallbacks())
        channel.setVisible(true)
        assertTrue(dispatcher.hasEnabledCallbacks())
        val event = BackEventCompat(0f, 0f, 0.4f, BackEventCompat.EDGE_LEFT)
        dispatcher.dispatchOnBackStarted(event)
        dispatcher.dispatchOnBackProgressed(event)
        dispatcher.dispatchOnBackCancelled()
        assertEquals(listOf("start", "progress:0.4", "cancel"), events)
        channel.setVisible(false)
        assertFalse(dispatcher.hasEnabledCallbacks())
        channel.setVisible(true)
        parent.lifecycle.currentState = Lifecycle.State.CREATED
        assertFalse(dispatcher.hasEnabledCallbacks())
        parent.lifecycle.currentState = Lifecycle.State.RESUMED
        assertTrue(dispatcher.hasEnabledCallbacks())
        dispatcher.onBackPressed()
        assertEquals("complete", events.last())
        channel.dispose()
    }
}
