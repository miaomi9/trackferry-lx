package com.trackferry.nativeapp.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WaterStageTest {
    @Test
    fun waterIsThereWithoutASong() {
        // 没放歌也要有水面背景：配色不能是空的一片
        val calm = waterArtwork(null)
        assertNotEquals(calm.primary, calm.secondary)
    }

    @Test
    fun waterlineFollowsTheRaftAtHomeAndSinksElsewhere() {
        assertEquals(303f, waterlineAt(915f, 303f, 0f), 0.01f)
        assertEquals(915f * 0.86f, waterlineAt(915f, 303f, 1f), 0.01f)
        assertEquals(915f * 0.86f, waterlineAt(915f, null, 1f), 0.01f)
    }
}
