package com.rollinkxx.velum

import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wireguard.android.backend.Tunnel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Degradasi berat dari host: delay 1000 ms + throttle 10 kbps dipasang workflow lewat
 * emulator console sebelum kelas ini dijalankan (`adb emu network delay/speed`).
 *
 * Emulator console tidak mendukung packet loss maupun blackhole, jadi kondisi ini yang
 * paling dekat dengan "jaringan buruk" yang bisa dipasang secara deterministik.
 *
 * Catatan perbaikan: versi pertama kelas ini menunggu tunnel UP tanpa pernah menekan
 * tombol sambung, sehingga selalu melaporkan `connectMs=-1` setelah 300 dtk. Angka itu
 * bukan bukti kegagalan aplikasi, melainkan bukti tes yang tidak menyambung.
 */
@RealNetwork
@RunWith(AndroidJUnit4::class)
class VelumAuditSevereDegradationTest : VelumAuditScenario("degradasi") {

    @Test
    fun severeDegradationKeepsTunnelUsable() {
        val argumen = InstrumentationRegistry.getArguments().getString("velumDelay")
        harness.resetState()
        harness.log("degradasi", "mulai", "delayArg" to (argumen ?: "TIDAK_ADA"))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<Button>(R.id.action).performClick() }
            val tersambung = harness.measureUntil(300_000) {
                VelumTunnel.state == Tunnel.State.UP && harness.dnsCanary(timeoutMs = 10_000)
            }
            harness.log(
                "degradasi",
                "tersambung",
                "connectMs" to tersambung,
                "tunnel" to VelumTunnel.state.name
            )
            assertTrue("tidak tersambung pada jaringan terdegradasi", tersambung >= 0)

            var sukses = 0
            repeat(SAMPEL) {
                Thread.sleep(3_000)
                if (harness.dnsCanary(timeoutMs = 10_000)) sukses++
            }
            harness.log("degradasi", "sampel", "sukses" to sukses, "total" to SAMPEL)
            harness.log("degradasi", "akhir", "tunnel" to VelumTunnel.state.name)
            assertTrue("tunnel turun sendiri di jaringan terdegradasi", VelumTunnel.state == Tunnel.State.UP)
            assertTrue("tidak ada data yang lewat di jaringan terdegradasi", sukses > 0)
        }
    }

    private companion object {
        const val SAMPEL = 8
    }
}
