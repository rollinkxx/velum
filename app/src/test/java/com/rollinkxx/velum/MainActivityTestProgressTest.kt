package com.rollinkxx.velum

import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * Baris pesan dasbor memuat dua jenis isi: **pesan sah** (hasil uji/hint keadaan) dan
 * **pesan kemajuan uji** yang hanya berlaku selama uji berjalan (N-04). Pesan kemajuan
 * wajib terlihat selama uji (bisa lebih dari 10 detik), lalu hilang tanpa menimpa pesan
 * sah terakhir.
 *
 * Tes ini memakai kontrak [VelumController.Ui] sebagaimana dipanggil controller
 * ([VelumController.runTraceTest], [VelumController.publishTestResult],
 * [VelumController.cancelPendingTest]). Controller sendiri tidak dapat dibuat di JVM
 * (AndroidKeyStore tidak tersedia di Robolectric), jadi yang diuji adalah perilaku baris
 * pesan pada Activity — bagian yang menjadi akar temuan ini.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityTestProgressTest {

    private var controller: ActivityController<MainActivity>? = null

    @Before
    fun setUp() {
        VelumLog.sink = { _, _, _, _ -> }
    }

    @After
    fun tearDown() {
        controller?.get()?.finish()
        controller = null
    }

    private fun launch(): MainActivity {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        return requireNotNull(controller).get()
    }

    private fun pesan(activity: MainActivity): String =
        activity.findViewById<TextView>(R.id.message).text.toString()

    @Test
    fun pesanKemajuanUjiTampilSaatUjiBerjalan() {
        val activity = launch()

        activity.setTestTextRes(R.string.test_waiting)
        assertEquals(
            "pesan kemajuan harus terlihat selama uji berjalan",
            activity.getString(R.string.test_waiting),
            pesan(activity)
        )

        // Uji tanpa handshake memutar endpoint sebelum mengulang.
        activity.setTestTextRes(R.string.test_searching)
        assertEquals(activity.getString(R.string.test_searching), pesan(activity))
    }

    @Test
    fun hasilFinalMenggantikanPesanKemajuan() {
        val activity = launch()
        activity.setMessageRes(R.string.test_off)

        activity.setTestTextRes(R.string.test_waiting)
        // publishTestResult menampilkan hasil final lewat showTest + setMessage.
        activity.setMessage(activity.getString(R.string.test_on))

        assertEquals(
            "hasil final harus menimpa pesan kemajuan",
            activity.getString(R.string.test_on),
            pesan(activity)
        )
    }

    @Test
    fun ujiBatalTanpaHasilKembaliKePesanSahTerakhir() {
        val activity = launch()
        activity.setMessageRes(R.string.test_off)

        activity.setTestTextRes(R.string.test_waiting)
        assertEquals(activity.getString(R.string.test_waiting), pesan(activity))

        // cancelPendingTest/DROP tanpa hasil sah terakhir memanggil showTest(null).
        activity.showTest(null)

        assertEquals(
            "pesan kemajuan tidak boleh tertinggal saat uji batal",
            activity.getString(R.string.test_off),
            pesan(activity)
        )
    }
}
