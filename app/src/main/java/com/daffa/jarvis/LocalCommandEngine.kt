package com.daffa.jarvis

import java.util.Locale

data class LocalCommandResult(
    val reply: String,
    val actionType: String = "none",
    val actionQuery: String = "",
    val status: String = "Local command engine selesai memproses perintah."
)

object LocalCommandEngine {
    private val openCommand = Regex(
        "^(?:tolong |coba |bisa )?(?:buka|bukain|jalankan|open|launch|akses)\\s+(?:aplikasi\\s+)?(.+)$"
    )

    private val deviceKeywords = listOf(
        "baterai", "battery", "ram", "penyimpanan", "storage", "ruang kosong",
        "status perangkat", "kondisi perangkat", "kondisi hp", "status hp",
        "info hp", "cek hp", "cek perangkat", "device overview", "spesifikasi hp"
    )

    private val appAliases = mapOf(
        "wa" to listOf("whatsapp"),
        "chatgpt" to listOf("chatgpt"),
        "chatgptapp" to listOf("chatgpt"),
        "ig" to listOf("instagram"),
        "insta" to listOf("instagram"),
        "yt" to listOf("youtube"),
        "fb" to listOf("facebook"),
        "browser" to listOf("chrome", "browser"),
        "kamera" to listOf("kamera", "camera"),
        "camera" to listOf("kamera", "camera")
    )

    fun interpret(message: String, apps: List<LaunchableApp>): LocalCommandResult {
        val normalized = message
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s._-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace(Regex("^jarvis\\s+"), "")
            .trim()

        if (normalized.isBlank()) {
            return LocalCommandResult("Perintahnya belum terbaca. Coba ulangi.")
        }

        if (normalized in listOf("halo", "hai", "hello", "hi", "pagi", "selamat pagi", "selamat siang", "selamat malam")) {
            return LocalCommandResult("Halo. Jarvis siap membantu dengan perintah perangkat yang tersedia.")
        }

        if (normalized.contains("bantuan") || normalized == "help" ||
            normalized.contains("apa yang bisa") || normalized.contains("fitur jarvis")
        ) {
            return LocalCommandResult(
                "Perintah yang tersedia:\\n• Buka aplikasi, misalnya 'Buka WhatsApp'\\n• Baca status perangkat, misalnya 'Cek baterai dan penyimpanan'\\n• Ucapkan 'Bantuan' untuk melihat daftar ini."
            )
        }

        if (normalized in listOf("baca layar", "lihat layar", "apa di layar", "baca tampilan")) {
            return LocalCommandResult("Membaca teks layar.", actionType = "screen_read")
        }
        if (normalized in listOf("scroll bawah", "gulir bawah", "geser bawah")) {
            return LocalCommandResult("Menggulir layar ke bawah.", actionType = "screen_scroll_down")
        }
        if (normalized in listOf("scroll atas", "gulir atas", "geser atas")) {
            return LocalCommandResult("Menggulir layar ke atas.", actionType = "screen_scroll_up")
        }
        if (normalized in listOf("kembali", "tekan kembali")) {
            return LocalCommandResult("Kembali.", actionType = "screen_back")
        }
        if (normalized.startsWith("ketuk ")) {
            val target = normalized.removePrefix("ketuk ").trim()
            return if (target.isBlank()) LocalCommandResult("Sebutkan teks elemen yang ingin diketuk.")
            else LocalCommandResult("Mengetuk $target.", actionType = "screen_click", actionQuery = target)
        }

        if (deviceKeywords.any { normalized.contains(it) }) {
            return LocalCommandResult(
                "Sedang membaca informasi perangkat secara lokal.",
                actionType = "device_overview",
                status = "Perintah dikenali: pemeriksaan perangkat (read-only)."
            )
        }

        val openMatch = openCommand.find(normalized)
        if (openMatch != null) {
            val query = openMatch.groupValues[1]
                .replace(Regex("\\s+(dong|ya|sekarang|please|deh|lah|now)$"), "")
                .trim()
            if (query.isBlank()) {
                return LocalCommandResult("Sebutkan nama aplikasi yang ingin dibuka.")
            }

            if (apps.isEmpty()) {
                return LocalCommandResult(
                    "Daftar aplikasi masih dimuat. Tunggu sebentar lalu ulangi.",
                    status = "Daftar aplikasi belum siap."
                )
            }

            fun normalizeAppName(value: String): String =
                value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

            val normalizedQuery = normalizeAppName(query)
            val candidates = appAliases[normalizedQuery] ?: listOf(normalizedQuery)
            val exactMatches = apps.filter { app ->
                val normalizedLabel = normalizeAppName(app.label)
                val normalizedPackage = normalizeAppName(app.packageName)
                val normalizedPackageLeaf = normalizeAppName(app.packageName.substringAfterLast('.'))
                candidates.any { candidate ->
                    val normalizedCandidate = normalizeAppName(candidate)
                    normalizedLabel == normalizedCandidate ||
                        normalizedPackage == normalizedCandidate ||
                        normalizedPackageLeaf == normalizedCandidate
                }
            }
            val matches = if (exactMatches.isNotEmpty()) exactMatches else apps.filter { app ->
                val normalizedLabel = normalizeAppName(app.label)
                val normalizedPackage = normalizeAppName(app.packageName)
                candidates.any { candidate ->
                    val normalizedCandidate = normalizeAppName(candidate)
                    normalizedLabel.contains(normalizedCandidate) ||
                        normalizedPackage.contains(normalizedCandidate)
                }
            }

            return when (matches.size) {
                0 -> LocalCommandResult(
                    "Aplikasi '$query' tidak ditemukan. Coba nama aplikasi yang tampil di daftar aplikasi.",
                    status = "Aplikasi tidak ditemukan."
                )
                1 -> LocalCommandResult(
                    "Oke, gue buka ${matches.first().label}.",
                    actionType = "open_app",
                    actionQuery = matches.first().label,
                    status = "Perintah dikenali: membuka aplikasi."
                )
                else -> LocalCommandResult(
                    "Nama '$query' cocok dengan beberapa aplikasi: ${matches.take(4).joinToString { it.label }}. Perjelas nama aplikasinya.",
                    status = "Perintah ambigu. Tidak ada aplikasi yang dibuka."
                )
            }
        }

        return LocalCommandResult(
            "Mode offline aktif. Gue bisa membuka aplikasi dan membaca status perangkat. Untuk pertanyaan bebas, model bahasa lokal belum dipasang.",
            status = "Perintah belum didukung oleh local command engine."
        )
    }
}
