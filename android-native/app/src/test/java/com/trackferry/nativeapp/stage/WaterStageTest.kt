package com.trackferry.nativeapp.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterStageTest {
    @Test
    fun waterIsThereWithoutASong() {
        // 没放歌时照主题形象上色，透明的四周垫网页那层底色：上面偏蓝，下面偏暖，不能整片偏绿
        val calm = WaterField.of(IntArray(32 * 32), 32, cutout = true)
        val (topR, _, topB) = calm.at(0.5f, 0.05f).toList()
        val (lowR, _, lowB) = calm.at(0.5f, 0.95f).toList()
        assertTrue(topB > topR * 1.5f)
        assertTrue(lowR > lowB)
    }

    @Test
    fun waterlineFollowsTheRaftAtHomeAndSinksElsewhere() {
        assertEquals(303f, waterlineAt(915f, 303f, 0f), 0.01f)
        assertEquals(915f * 0.86f, waterlineAt(915f, 303f, 1f), 0.01f)
        assertEquals(915f * 0.86f, waterlineAt(915f, null, 1f), 0.01f)
    }
}
