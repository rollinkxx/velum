package com.rollinkxx.velum

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Mengunci dashboard agar tetap memiliki satu-satunya kontrol aksi koneksi. */
@RunWith(AndroidJUnit4::class)
class MainActivityLayoutTest {

    private fun tombol(akar: View): List<Button> {
        val hasil = mutableListOf<Button>()
        if (akar is Button) hasil.add(akar)
        if (akar is ViewGroup) {
            for (i in 0 until akar.childCount) hasil.addAll(tombol(akar.getChildAt(i)))
        }
        return hasil
    }

    @Test
    fun hanyaAdaSatuTombolDanStatusTerbaca() {
        ActivityScenario.launch(MainActivity::class.java).use { skenario ->
            skenario.onActivity { aktivitas ->
                val semuaTombol = tombol(aktivitas.window.decorView)
                assertEquals(1, semuaTombol.size)
                assertEquals("⏻", semuaTombol[0].text.toString())
                assertEquals(
                    aktivitas.getString(R.string.ui_power_connect),
                    semuaTombol[0].contentDescription.toString()
                )

                val status = aktivitas.findViewById<TextView>(R.id.status)
                assertEquals(
                    aktivitas.getString(R.string.ui_status_off),
                    status.text.toString()
                )
                assertTrue(status.textSize >= 16f)

                val endpoint = aktivitas.findViewById<TextView>(R.id.endpoint)
                assertTrue(endpoint.text.toString().isNotBlank())
                assertNotNull(aktivitas.findViewById<TrafficGraphView>(R.id.trafficGraph))
            }
        }
    }
}
