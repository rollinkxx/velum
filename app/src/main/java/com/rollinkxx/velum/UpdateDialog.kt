package com.rollinkxx.velum

import android.app.Activity
import android.app.Dialog
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.min

/**
 * Dialog pembaruan dengan tipografi sistem sans-serif dan area progres berukuran
 * tetap, sehingga tombol tidak bergeser saat status berubah.
 */
class UpdateDialog(
    private val activity: Activity,
    release: UpdateResult.Available,
    private val listener: Listener
) {
    interface Listener {
        fun onDownload()
        fun onLater()
    }

    private val dialog = Dialog(activity, R.style.Theme_Velum_Dialog)
    private val content: View = LayoutInflater.from(activity)
        .inflate(R.layout.dialog_update, FrameLayout(activity), false)
    private val downloadButton: Button = content.findViewById(R.id.updateDownloadButton)
    private val laterButton: Button = content.findViewById(R.id.updateLaterButton)
    private val progress: ProgressBar = content.findViewById(R.id.updateProgress)
    private val status: TextView = content.findViewById(R.id.updateDialogStatus)
    private var lastPercentShown = -1

    init {
        content.findViewById<TextView>(R.id.updateDialogVersion).text = release.version
        content.findViewById<TextView>(R.id.updateDialogSize).text =
            release.apkSizeBytes?.let { VelumFormat.formatBytes(it) }
                ?: activity.getString(R.string.update_size_unknown)
        content.findViewById<TextView>(R.id.updateDialogChangelog).text =
            release.changelog.ifBlank { activity.getString(R.string.update_changelog_empty) }

        dialog.setContentView(content)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnCancelListener { listener.onLater() }
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.55f)
        }

        downloadButton.setOnClickListener { listener.onDownload() }
        laterButton.setOnClickListener { listener.onLater() }
    }

    fun show() {
        dialog.show()
        VelumInsets.applySystemBars(content)
        val metrics = activity.resources.displayMetrics
        val margin = (24 * metrics.density).toInt()
        val width = min(metrics.widthPixels - margin * 2, (420 * metrics.density).toInt())
        val height = min(metrics.heightPixels - margin * 2, (640 * metrics.density).toInt())
        dialog.window?.setLayout(width, height)
        dialog.window?.setGravity(Gravity.CENTER)
    }

    fun isShowing(): Boolean = dialog.isShowing

    fun findViewById(id: Int): View? = dialog.findViewById(id)

    fun setOnDismissListener(listener: () -> Unit) {
        dialog.setOnDismissListener { listener() }
    }

    fun setDownloading() {
        downloadButton.setText(R.string.update_cancel_download)
        laterButton.isEnabled = true
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        status.visibility = View.VISIBLE
        status.setText(R.string.update_downloading)
        lastPercentShown = -1
    }

    fun setProgress(bytes: Long, total: Long) {
        progress.visibility = View.VISIBLE
        status.visibility = View.VISIBLE
        if (total > 0L) {
            val percent = ((bytes * 100L) / total).toInt().coerceIn(0, 100)
            progress.isIndeterminate = false
            progress.max = 100
            progress.progress = percent
            // Teks status adalah live region: perbarui tiap 10% agar TalkBack tidak
            // mengumumkan setiap callback unduhan (satu per 64 KiB).
            if (percent == 100 || lastPercentShown < 0 || percent - lastPercentShown >= 10) {
                lastPercentShown = percent
                status.text = activity.getString(R.string.update_downloading_percent, percent)
            }
        } else {
            progress.isIndeterminate = true
            status.setText(R.string.update_downloading)
        }
    }

    fun setVerifying() {
        downloadButton.setText(R.string.update_cancel_download)
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        status.visibility = View.VISIBLE
        status.setText(R.string.update_verifying)
    }

    fun setStatus(message: String) {
        downloadButton.setText(R.string.update_download)
        progress.visibility = View.GONE
        status.visibility = View.VISIBLE
        status.text = message
    }

    fun setFailed(message: String) = setStatus(message)

    fun setCancelled() {
        downloadButton.setText(R.string.update_download)
        progress.visibility = View.GONE
        status.visibility = View.VISIBLE
        status.setText(R.string.update_download_cancelled)
    }

    fun dismiss() {
        dialog.dismiss()
    }
}
