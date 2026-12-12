package com.rollinkxx.velum

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class UpdateDownloadError { NETWORK, CHECKSUM_MISSING, CHECKSUM_MISMATCH, FILE }

sealed class UpdateDownloadState {
    object Idle : UpdateDownloadState()
    data class Running(val bytes: Long, val total: Long) : UpdateDownloadState()
    object Verifying : UpdateDownloadState()
    data class Ready(val file: File) : UpdateDownloadState()
    data class Failed(val error: UpdateDownloadError) : UpdateDownloadState()
    object Cancelled : UpdateDownloadState()
}

/** Reducer kecil agar transisi state unduhan bisa diuji tanpa jaringan. */
class UpdateDownloadTracker {
    var state: UpdateDownloadState = UpdateDownloadState.Idle
        private set

    fun start(total: Long) {
        state = UpdateDownloadState.Running(0L, total)
    }

    fun progress(bytes: Long, total: Long) {
        if (state is UpdateDownloadState.Running) {
            state = UpdateDownloadState.Running(bytes, total)
        }
    }

    fun verifying() {
        state = UpdateDownloadState.Verifying
    }

    fun ready(file: File) {
        state = UpdateDownloadState.Ready(file)
    }

    fun failed(error: UpdateDownloadError) {
        state = UpdateDownloadState.Failed(error)
    }

    fun cancelled() {
        state = UpdateDownloadState.Cancelled
    }
}

/**
 * Mengunduh APK + SHA256SUMS langsung dari URL aset rilis HTTPS, memverifikasi
 * checksum, lalu menyerahkan berkas final ke pemanggil. Tidak ada fallback browser.
 */
class UpdateDownloader {
    private companion object {
        const val MAX_APK_BYTES = 200L * 1024L * 1024L
    }

    fun download(
        apkUrl: String,
        checksumUrl: String,
        target: File,
        onState: (UpdateDownloadState) -> Unit,
        isCancelled: () -> Boolean
    ): UpdateDownloadState {
        val tracker = UpdateDownloadTracker()
        fun emit() = onState(tracker.state)
        var temp: File? = null
        return try {
            if (isCancelled()) {
                tracker.cancelled()
                emit()
                return tracker.state
            }
            target.parentFile?.mkdirs()
            target.delete()
            temp = File(target.parentFile, target.name + ".part")
            temp.delete()
            tracker.start(-1L)
            emit()
            downloadFile(apkUrl, temp, isCancelled) { bytes, total ->
                tracker.progress(bytes, total)
                emit()
            } ?: run {
                tracker.cancelled()
                emit()
                return tracker.state
            }
            if (isCancelled()) {
                tracker.cancelled()
                emit()
                return tracker.state
            }
            tracker.verifying()
            emit()
            val expected = UpdateChecksum.parse(fetchText(checksumUrl), target.name)
            if (expected == null) {
                tracker.failed(UpdateDownloadError.CHECKSUM_MISSING)
                emit()
                return tracker.state
            }
            val actual = UpdateChecksum.sha256(temp)
            if (!UpdateChecksum.matches(actual, expected)) {
                tracker.failed(UpdateDownloadError.CHECKSUM_MISMATCH)
                emit()
                return tracker.state
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            temp = null
            tracker.ready(target)
            emit()
            tracker.state
        } catch (_: IOException) {
            tracker.failed(UpdateDownloadError.NETWORK)
            emit()
            tracker.state
        } catch (_: SecurityException) {
            tracker.failed(UpdateDownloadError.NETWORK)
            emit()
            tracker.state
        } catch (_: Exception) {
            tracker.failed(UpdateDownloadError.FILE)
            emit()
            tracker.state
        } finally {
            temp?.delete()
            if (tracker.state !is UpdateDownloadState.Ready) target.delete()
        }
    }

    private fun downloadFile(
        url: String,
        target: File,
        isCancelled: () -> Boolean,
        progress: (Long, Long) -> Unit
    ): Unit? {
        val connection = openHttps(url)
        try {
            val total = connection.contentLengthLong
            if (total > MAX_APK_BYTES) throw IOException("APK terlalu besar")
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var bytes = 0L
                    progress(0L, total)
                    while (true) {
                        if (isCancelled()) return null
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        bytes += read
                        if (bytes > MAX_APK_BYTES) throw IOException("APK terlalu besar")
                        progress(bytes, total)
                    }
                }
            }
            if (isCancelled()) return null
            return Unit
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchText(url: String): String {
        val connection = openHttps(url)
        try {
            val input = connection.inputStream
            val buffer = ByteArray(4096)
            val text = StringBuilder()
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (text.length + read > 64 * 1024) throw IOException("checksum terlalu besar")
                text.append(String(buffer, 0, read, Charsets.UTF_8))
            }
            return text.toString()
        } finally {
            connection.disconnect()
        }
    }

    private fun openHttps(url: String): HttpURLConnection {
        val parsed = URL(url)
        if (parsed.protocol != "https") throw IOException("hanya HTTPS yang diizinkan")
        val connection = parsed.openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "Velum-Android")
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            throw IOException("HTTP $code")
        }
        if (connection.url.protocol != "https") {
            connection.disconnect()
            throw IOException("redirect bukan HTTPS")
        }
        return connection
    }
}
