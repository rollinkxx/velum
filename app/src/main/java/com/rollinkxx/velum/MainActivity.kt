package com.rollinkxx.velum

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.wireguard.android.backend.Tunnel

/**
 * Satu layar, satu tombol: Sambung atau Putuskan.
 *
 * Tidak ada menu, daftar, atau dialog lain. Status dan endpoint ditampilkan sebagai teks;
 * seluruh keputusan ada di [VelumController].
 */
class MainActivity : AppCompatActivity(), VelumController.Ui {

    private lateinit var statusView: TextView
    private lateinit var endpointView: TextView
    private lateinit var messageView: TextView
    private lateinit var actionButton: Button
    private lateinit var controller: VelumController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        statusView = findViewById(R.id.status)
        endpointView = findViewById(R.id.endpoint)
        messageView = findViewById(R.id.message)
        actionButton = findViewById(R.id.action)
        controller = VelumController(this, this)
        actionButton.setOnClickListener { onAction() }
        controller.applyCurrentState()
    }

    override fun onResume() {
        super.onResume()
        controller.applyCurrentState()
        controller.refreshStateAsync { refreshStaticInfo() }
    }

    override fun onDestroy() {
        controller.destroy()
        super.onDestroy()
    }

    private fun onAction() {
        when {
            controller.busy -> controller.cancelConnect()
            controller.state == Tunnel.State.UP -> controller.disconnect()
            else -> startVpnOrConnect()
        }
    }

    private fun startVpnOrConnect() {
        val consent = controller.vpnIntent()
        if (consent == null) {
            controller.connect()
            return
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(consent, REQ_VPN)
        } catch (_: Exception) {
            setMessageRes(R.string.err_no_settings)
        }
    }

    @Deprecated("API 24; ActivityResult API tidak diperlukan untuk satu izin")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_VPN) return
        if (resultCode == RESULT_OK) controller.connect() else setMessageRes(R.string.err_vpn_denied)
    }

    override fun setBusy(state: ConnectionUiState) = render(controller.state)

    override fun setStatusText(resId: Int) {
        statusView.setText(resId)
    }

    override fun setMessageRes(resId: Int) {
        messageView.setText(resId)
    }

    override fun setMessage(text: String) {
        messageView.text = text
    }

    override fun setTestTextRes(resId: Int) = Unit

    override fun showTest(result: VelumTestResult?) = Unit

    override fun render(state: Tunnel.State) {
        val up = state == Tunnel.State.UP
        statusView.setText(
            when (controller.connectionState) {
                ConnectionUiState.CONNECTING -> R.string.ui_status_connecting
                ConnectionUiState.DISCONNECTING -> R.string.ui_status_disconnecting
                ConnectionUiState.IDLE ->
                    if (up) R.string.ui_status_connected else R.string.ui_status_off
            }
        )
        actionButton.isEnabled = true
        actionButton.setText(
            when (controller.connectionState) {
                ConnectionUiState.IDLE ->
                    if (up) R.string.ui_action_disconnect else R.string.ui_action_connect
                else -> R.string.ui_action_cancel
            }
        )
        refreshStaticInfo()
    }

    override fun onConnectedVisual() {
        messageView.setText(R.string.ui_hint_connected)
    }

    override fun onDisconnectedVisual() {
        messageView.setText(R.string.ui_hint_off)
    }

    override fun refreshStaticInfo() {
        val endpoint = runCatching { Prefs.of(this).effectiveEndpoint }.getOrNull()
        endpointView.text = getString(
            R.string.ui_endpoint,
            endpoint ?: getString(R.string.ui_endpoint_none)
        )
    }

    private companion object {
        const val REQ_VPN = 1001
    }
}
