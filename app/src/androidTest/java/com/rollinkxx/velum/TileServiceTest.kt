package com.rollinkxx.velum

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ExecutorService

@RunWith(AndroidJUnit4::class)
class TileServiceTest {
    @Test
    fun destroyShutsDownWorker() {
        val service = VelumTileService()
        service.onDestroy()
        val field = VelumTileService::class.java.getDeclaredField("worker")
        field.isAccessible = true
        val executor = field.get(service) as ExecutorService
        assertTrue("worker tile harus shutdown", executor.isShutdown)
    }
}
