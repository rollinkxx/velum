package com.rollinkxx.velum

import android.content.Context
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Regresi UX: daftar aplikasi dulu dibaca di main thread (query + label untuk semua
 * aplikasi). Sekarang dimuat di worker; tombol Simpan ditahan sampai daftar terpasang
 * agar daftar kosong tidak tersimpan.
 */
@RunWith(AndroidJUnit4::class)
class AppExclusionActivityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        TestSupport.resetAppState(context)
    }

    @After
    fun tearDown() {
        TestSupport.resetAppState(context)
    }

    @Test
    fun daftarDimuatLaluSimpanDiaktifkan() {
        ActivityScenario.launch(AppExclusionActivity::class.java).use { scenario ->
            val enabled = AtomicBoolean(false)
            assertTrue(
                "tombol Simpan harus aktif setelah daftar selesai dimuat",
                TestSupport.waitFor(10_000) {
                    scenario.onActivity { activity ->
                        enabled.set(activity.findViewById<Button>(R.id.save).isEnabled)
                    }
                    enabled.get()
                }
            )
            scenario.onActivity { activity ->
                val list = activity.findViewById<LinearLayout>(R.id.appList)
                assertTrue("daftar tidak boleh kosong tanpa pesan", list.childCount > 0)
                val first = list.getChildAt(0) as? TextView
                assertNotEquals(
                    "teks 'Memuat aplikasi…' harus sudah diganti",
                    activity.getString(R.string.excluded_loading),
                    first?.text?.toString()
                )
            }
        }
    }
}
