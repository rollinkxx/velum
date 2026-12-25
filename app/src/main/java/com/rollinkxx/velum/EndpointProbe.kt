package com.rollinkxx.velum

import android.os.SystemClock
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Memilih endpoint tunnel tercepat: mengukur RTT koneksi TCP:443 (proksi RTT ke
 * PoP anycast yang sama) secara paralel ke endpoint registrasi + kandidat anycast
 * Cloudflare, memakai pemenang selama 1 jam.
 *
 * Daftar kandidat berasal dari DNS-over-HTTPS bila penyegaran terakhir berhasil
 * ([refreshCandidates]), selain itu daftar statis [VelumUpstream.CANDIDATES]. Bila
 * [Prefs.manualEndpoint] diisi, seluruh pemilihan otomatis di sini dilewati.
 *
 * Best-effort total: kegagalan/keraguan apa pun mempertahankan endpoint lama.
 * Semua fungsi blocking: panggil dari thread latar.
 */
object EndpointProbe {
    private const val TAG = "Velum"
    private const val PROBE_PORT = 443
    private const val CONNECT_TIMEOUT_MS = 2000
    private const val TOTAL_TIMEOUT_SEC = 6L
    private const val FRESH_MS = 3600_000L
    private const val WG_PORT = VelumUpstream.WG_PORT

    /** DoH untuk penyegaran kandidat anycast; basi setelah 24 jam. */
    private const val DOH_URL =
        "https://cloudflare-dns.com/dns-query?name=engage.cloudflareclient.com&type=A"
    private const val DOH_URL_V6 =
        "https://cloudflare-dns.com/dns-query?name=engage.cloudflareclient.com&type=AAAA"
    private const val DOH_TIMEOUT_MS = 4000
    private const val DOH_FRESH_MS = 86_400_000L

    /**
     * Menyegarkan [Prefs.speedEndpoint] bila basi (>1 jam). Tidak pernah melempar;
     * kegagalan total mempertahankan nilai lama.
     *
     * Dilewati sepenuhnya bila [Prefs.manualEndpoint] diisi: pengguna sudah memilih
     * sendiri, dan menimpanya dengan hasil proba adalah pelanggaran niat.
     */
    fun refresh(prefs: Prefs) {
        try {
            if (!prefs.manualEndpoint.isNullOrBlank()) {
                VelumLog.d(TAG, "endpoint manual diisi: proba otomatis dilewati")
                return
            }
            // Versi sebelum 0.1.11 bisa menyimpan hasil proba IPv6 sebagai endpoint utama.
            // Nilai itu belum pernah terbukti handshake (itu tugas workingEndpoint), jadi
            // dilepas agar tidak terus dipakai sampai proba berikutnya.
            if (prefs.speedEndpoint?.let(VelumFormat::hostPart)?.let(VelumFormat::isIpv6) == true) {
                prefs.speedEndpoint = null
                prefs.speedEndpointAt = 0L
            }
            // Kandidat DoH disegarkan di jalur ini (murah: gerbang 24 jam sendiri).
            refreshCandidates(prefs)
            if (System.currentTimeMillis() - prefs.speedEndpointAt < FRESH_MS) return
            val ranked = measure(prefs)
            if (ranked.isEmpty()) return // gagal total: jangan sentuh apa pun
            val best = VelumProbePolicy.primaryChoice(ranked) ?: return // hanya IPv6: biarkan endpoint registrasi
            val regHost = prefs.endpoint?.let(VelumFormat::hostPart)
            prefs.speedEndpoint = VelumProbePolicy.speedEndpointFor(best, regHost)
            prefs.speedEndpointAt = System.currentTimeMillis()
            VelumLog.d(TAG, "endpoint tercepat: ${prefs.effectiveEndpoint} (${ranked.size} terukur)")
        } catch (e: Exception) {
            VelumLog.w(TAG, "proba endpoint gagal, pakai endpoint lama", e)
        }
    }

    /**
     * Memilih kandidat **berbeda** dari [exclude] sebagai endpoint pengganti.
     *
     * `refresh()` tidak bisa dipakai untuk keperluan ini: ia memilih pemenang RTT, dan bila
     * pemenang itu justru endpoint yang sedang gagal handshake, hasilnya tidak berubah.
     * Di sini pemenang yang sama dengan endpoint sekarang sengaja dilewati.
     *
     * Keputusannya sendiri ada di [VelumEndpointChoice] (murni, teruji unit); fungsi ini
     * hanya mengukur, memasang hasilnya ke [Prefs], dan melaporkan apa yang benar-benar
     * terjadi. Blocking ≤ ~6 detik. Tidak pernah melempar.
     *
     * @return true HANYA bila endpoint efektif benar-benar berpindah. `false` berarti uji
     *   ulang akan memakai host yang sama, dan pemanggil tidak boleh berkata sebaliknya.
     */
    fun rotate(prefs: Prefs, exclude: String?): Boolean {
        // Endpoint manual mengalahkan rotasi: tidak ada "kandidat lain" yang sah bila
        // pengguna sudah mematok pilihannya sendiri.
        if (!prefs.manualEndpoint.isNullOrBlank()) {
            VelumLog.d(TAG, "endpoint manual diisi: rotasi dilewati")
            return false
        }
        val current = exclude?.let(VelumFormat::hostPart)
        return try {
            // Kandidat yang tidak lolos TCP:443 tetap dicoba: probe TCP bukan bukti
            // bahwa UDP WireGuard diblokir, dan fallback justru dibutuhkan di jaringan
            // yang memblokir salah satu jalur.
            val ranked = measure(prefs, includeUnprobed = true)
            val d = VelumEndpointChoice.rotate(
                ranked = ranked,
                currentHost = current,
                registrationHost = prefs.endpoint?.let(VelumFormat::hostPart),
            )
            if (d.host == null) {
                VelumLog.w(TAG, "putar endpoint: tidak ada kandidat lain yang terukur; Prefs tidak disentuh")
                return false
            }
            // Endpoint yang tadinya dianggap terbukti bekerja BARU SAJA gagal handshake,
            // jadi buktinya dilepas apakah ada pengganti maupun tidak — mempertahankannya
            // berarti aplikasi terus mengutamakan host yang baru saja terbukti tidak bisa
            // dipakai. Konsekuensinya (endpoint efektif bisa jatuh ke hasil proba atau ke
            // endpoint registrasi) sudah dihitung di `d.effectiveHost`, jadi laporannya
            // tidak pernah mengklaim perpindahan yang tidak terjadi.
            val changed = applyRotation(prefs, d)
            if (!changed) {
                VelumLog.d(
                    TAG,
                    "putar endpoint: tidak ada perpindahan nyata (efektif ${d.effectiveHost} " +
                        "= yang gagal); bukti endpoint lama tetap dilepas"
                )
                false
            } else {
                VelumLog.d(TAG, "endpoint diputar ke ${prefs.effectiveEndpoint} (${ranked.size} kandidat terukur)")
                true
            }
        } catch (e: Exception) {
            VelumLog.w(TAG, "putar endpoint gagal", e)
            false
        }
    }

    /**
     * Terapkan keputusan rotasi ke [Prefs]. `pendingEndpoint` harus dibersihkan:
     * nilai itu mengalahkan `speedEndpoint` di [Prefs.effectiveEndpoint], sehingga
     * kandidat sisa fallback yang gagal dapat menutupi endpoint baru dan membuat
     * rotasi terlihat berhasil padahal host efektif tidak berubah.
     */
    internal fun applyRotation(prefs: Prefs, decision: VelumEndpointChoice.Decision): Boolean {
        prefs.workingEndpoint = null
        prefs.pendingEndpoint = null
        prefs.speedEndpoint = decision.speedEndpoint
        prefs.speedEndpointAt = System.currentTimeMillis()
        return decision.changed
    }

    /**
     * Host terurut dari tercepat (endpoint registrasi + kandidat anycast); kosong bila
     * proba gagal total. Blocking ≤ ~6 detik.
     *
     * Diekspos untuk jalur verifikasi handshake di [VelumController]: pengukuran
     * dilakukan SEKALI per rotasi, lalu kandidat dipasang satu per satu lewat
     * [applyCandidate] sampai ada yang lolos handshake. (Jalur `rotate` yang lama
     * mengukur ulang pada SETIAP percobaan fallback — hingga 3 × 6 detik.)
     */
    fun measureRanked(prefs: Prefs, includeUnprobed: Boolean = false): List<String> =
        measure(prefs, includeUnprobed)

    /**
     * Penyegaran kandidat anycast dari DNS-over-HTTPS (`cloudflare-dns.com`, skema
     * `application/dns-json`), basi setelah 24 jam. Fallback bertingkat saat gagal:
     * daftar DoH lama tetap dipakai, dan bila belum pernah ada, daftar statis
     * [VelumUpstream.CANDIDATES]. Tidak pernah melempar.
     */
    fun refreshCandidates(prefs: Prefs) {
        try {
            if (System.currentTimeMillis() - prefs.dohCandidatesAt < DOH_FRESH_MS) return
            val ips = fetchDohAddresses()
                .filter(VelumFormat::isIpLiteral)
                .filter(VelumProbePolicy::isWarpIngressHost)
                .distinct()
                .take(VelumDoh.MAX_STORED)
            if (ips.isEmpty()) return // gagal total: pertahankan daftar lama/statis
            prefs.dohCandidates = ips.joinToString(",")
            prefs.dohCandidatesAt = System.currentTimeMillis()
            VelumLog.d(TAG, "kandidat anycast disegarkan dari DoH (${ips.size} alamat)")
        } catch (e: Exception) {
            VelumLog.w(TAG, "penyegaran kandidat DoH gagal; pakai daftar lama/statis", e)
        }
    }

    /** Mengambil alamat IPv4+IPv6 kandidat dari DoH; daftar kosong pada kegagalan apa pun. */
    private fun fetchDohAddresses(): List<String> =
        (fetchDoh(DOH_URL) + fetchDoh(DOH_URL_V6)).distinct().take(VelumDoh.MAX_STORED)

    private fun fetchDoh(url: String): List<String> {
        val conn: HttpURLConnection
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection)
            // DoH tidak boleh mengikuti redirect: tujuan lain bukan resolver yang dipercaya.
            conn.instanceFollowRedirects = false
            conn.connectTimeout = DOH_TIMEOUT_MS
            conn.readTimeout = DOH_TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/dns-json")
            conn.setRequestProperty("Connection", "close")
            conn.useCaches = false
            if (conn.responseCode !in 200..299) return emptyList()
            VelumDoh.parseAddresses(conn.inputStream.use { VelumIo.readUtf8Bounded(it, DOH_MAX_BYTES) })
        } catch (e: Exception) {
            VelumLog.d(TAG, "kueri DoH gagal", e)
            emptyList()
        }
    }

    /** Kandidat anycast: DoH digabung dengan daftar statis agar IPv4 tidak hilang. */
    private fun candidatesFor(prefs: Prefs): List<String> =
        VelumProbePolicy.candidatesFor(prefs.dohCandidates, VelumUpstream.CANDIDATES)

    /**
     * Memasang [host] hasil [measureRanked] sebagai kandidat aktif di [prefs] TANPA
     * mengukur ulang, memakai aturan keputusan yang persis sama dengan [rotate]
     * ([VelumEndpointChoice]): nama domain tidak pernah menjadi `speedEndpoint`,
     * literal IPv6 dibungkus kurung siku, dan bukti "terbukti bekerja" untuk host
     * sebelumnya selalu dilepas — pemanggil sedang mencari pengganti justru karena
     * host itu gagal handshake.
     *
     * @return true bila pemasangan benar-benar memindahkan endpoint efektif; `false`
     *   berarti kandidat ini tidak mengubah apa pun dan tidak layak diuji handshake.
     */
    /**
     * Menyiapkan port WireGuard cadangan untuk host ingress yang sama.
     * Endpoint manual tidak pernah diubah oleh mekanisme fallback otomatis.
     */
    fun applyPortCandidate(prefs: Prefs, host: String, port: Int): Boolean {
        if (!prefs.manualEndpoint.isNullOrBlank()) return false
        val endpoint = VelumPortFallback.endpointFor(host, port) ?: return false
        prefs.pendingEndpoint = endpoint
        VelumLog.i(TAG, "mencoba port WireGuard cadangan: $endpoint")
        return true
    }

    fun applyCandidate(prefs: Prefs, host: String, failingHost: String?): Boolean {
        if (!VelumProbePolicy.isWarpIngressHost(host)) return false
        val d = VelumEndpointChoice.rotate(
            ranked = listOf(host),
            currentHost = failingHost,
            registrationHost = prefs.endpoint?.let(VelumFormat::hostPart),
        )
        if (d.host == null || !d.changed) return false
        prefs.pendingEndpoint = d.speedEndpoint ?: prefs.endpoint
        return true
    }

    /**
     * Buang endpoint tersimpan yang bukan ingress WARP. Versi lama dapat menyimpan
     * alamat tepi web sebagai endpoint "tercepat"/"terbukti"; alamat itu bertahan
     * melewati pembaruan aplikasi dan membuat setiap percobaan handshake gagal.
     */
    fun sanitizeStoredEndpoints(prefs: Prefs): Boolean {
        var berubah = false
        // UI endpoint manual sudah dihapus sejak v1.0.0. Nilai yang tersisa dari versi
        // lama dapat menunjuk host di luar ingress consumer dan mengalahkan seluruh
        // pemilihan otomatis, sehingga tidak bisa dipulihkan tanpa menghapus data aplikasi.
        val manual = prefs.manualEndpoint
        if (manual != null && !VelumProbePolicy.isWarpIngressHost(VelumFormat.hostPart(manual))) {
            prefs.manualEndpoint = null
            berubah = true
        }
        val kerja = VelumProbePolicy.allowedStoredEndpoint(prefs.workingEndpoint)
        if (kerja != prefs.workingEndpoint) {
            prefs.workingEndpoint = kerja
            berubah = true
        }
        val cepat = VelumProbePolicy.allowedStoredEndpoint(prefs.speedEndpoint)
        if (cepat != prefs.speedEndpoint) {
            prefs.speedEndpoint = cepat
            if (cepat == null) prefs.speedEndpointAt = 0L
            berubah = true
        }
        val tunggu = VelumProbePolicy.allowedStoredEndpoint(prefs.pendingEndpoint)
        if (tunggu != prefs.pendingEndpoint) {
            prefs.pendingEndpoint = tunggu
            berubah = true
        }
        if (berubah) VelumLog.i(TAG, "endpoint tersimpan di luar ingress WARP dibersihkan")
        return berubah
    }

    /** Promosikan kandidat pending hanya setelah handshake baru terbukti. */
    fun promotePendingCandidate(prefs: Prefs) {
        val candidate = prefs.pendingEndpoint ?: return
        prefs.pendingEndpoint = null
        prefs.workingEndpoint = candidate
        prefs.speedEndpoint = if (candidate == prefs.endpoint) null else candidate
        prefs.speedEndpointAt = System.currentTimeMillis()
    }

    /** Buang kandidat belum terverifikasi dan cache RTT yang sama bila baru saja gagal. */
    fun discardPendingCandidate(prefs: Prefs) {
        val failed = prefs.pendingEndpoint
        prefs.pendingEndpoint = null
        if (VelumProbePolicy.shouldInvalidateSpeed(prefs.speedEndpoint, failed)) {
            prefs.speedEndpoint = null
            prefs.speedEndpointAt = 0L
        }
    }

    /** Host kandidat yang layak diprobe; nama domain tidak diprobe (lihat [tcpRttMs]). */
    private fun candidateHosts(prefs: Prefs): List<String> {
        val hosts = LinkedHashSet<String>()
        prefs.endpoint?.let(VelumFormat::hostPart)?.takeIf { it.isNotEmpty() }?.let { hosts.add(it) }
        hosts.addAll(candidatesFor(prefs))
        return hosts.filter { VelumFormat.isIpLiteral(it) && VelumProbePolicy.isWarpIngressHost(it) }
    }

    /**
     * Host terurut dari tercepat; kosong bila semua gagal. Blocking ≤ ~6 detik.
     *
     * [includeUnprobed] menambahkan kandidat yang gagal TCP:443 di urutan terakhir.
     * Dipakai jalur fallback: TCP:443 yang tertutup tidak membuktikan UDP WireGuard
     * juga tertutup, sedangkan pemilihan endpoint utama tetap hanya memakai hasil
     * pengukuran yang benar-benar berhasil.
     */
    private fun measure(prefs: Prefs, includeUnprobed: Boolean = false): List<String> {
        val hosts = candidateHosts(prefs)
        if (hosts.isEmpty()) return emptyList()
        val tasks = hosts.map { host -> Callable { host to tcpRttMs(host) } }
        val executor = Executors.newFixedThreadPool(hosts.size) { r ->
            Thread(r, "velum-probe").apply { isDaemon = true }
        }
        val measured = try {
            executor.invokeAll(tasks, TOTAL_TIMEOUT_SEC, TimeUnit.SECONDS)
                .mapNotNull {
                    try {
                        if (it.isCancelled) null else it.get()
                    } catch (_: Exception) {
                        null
                    }
                }
                .filter { it.second >= 0 }
                .sortedBy { it.second }
                .map { it.first }
        } catch (e: Exception) {
            VelumLog.d(TAG, "probe paralel gagal", e)
            emptyList()
        } finally {
            executor.shutdownNow()
        }
        if (!includeUnprobed) return VelumProbePolicy.preferIpv4(measured)
        return VelumProbePolicy.preferIpv4(measured + hosts.filter { it !in measured })
    }

    /** RTTms koneksi TCP, atau -1 bila gagal. */
    private fun tcpRttMs(host: String): Long {
        // InetAddress.getByName/getAllByName can ignore interruption while the platform
        // resolver waits on DNS. Probe candidates are supplied as IP literals (DoH and
        // the built-in list); skip a domain here rather than leaking an invokeAll worker.
        if (!VelumFormat.isIpLiteral(host)) return -1
        val start = SystemClock.elapsedRealtime()
        return try {
            Socket().use { s -> s.connect(InetSocketAddress(host, PROBE_PORT), CONNECT_TIMEOUT_MS) }
            SystemClock.elapsedRealtime() - start
        } catch (_: Exception) {
            // Ingress IPv6 mungkin tidak membuka TCP:443. Tetap sertakan kandidat di
            // urutan terakhir agar verifikasi handshake UDP dapat mencobanya; IPv4 yang
            // gagal TCP tetap dibuang seperti sebelumnya.
            if (VelumFormat.isIpv6(host)) Long.MAX_VALUE else -1
        }
    }

    private const val DOH_MAX_BYTES = 64 * 1024

}
