package com.openapi.feature.companion.fx

import org.junit.Assert.assertEquals
import org.junit.Test

class FxLifecyclePolicyTest {
    @Test fun requestedAssetLoadsBeforeBackgroundPrewarm() {
        assertEquals(listOf("c", "a", "b"), fxLoadOrder(listOf("a", "b", "c"), "c"))
        assertEquals(listOf("a", "b"), fxLoadOrder(listOf("a", "b"), "unknown"))
    }

    @Test fun oldGestureIsNotReplayedOnNewStage() {
        assertEquals(0L, fxStageGestureSeq(42, 42))
        assertEquals(43L, fxStageGestureSeq(43, 42))
    }
}
