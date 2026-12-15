package com.daffa.jarvis

import java.util.Locale
import java.time.LocalDate
import java.time.ZoneId

data class LocalCommandResult(
    val reply: String,
    val actionType: String = "none",
    val actionQuery: String = "",
    val status: String = "Local command engine selesai memproses perintah.",
    val actionPayload: String = ""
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

        val rememberMatch = Regex(
            "^(?:jarvis\\s+)?(?:ingat bahwa|ingat|catat bahwa|catat)\\s+(.+)$",
            RegexOption.IGNORE_CASE
        ).find(message.trim())
        if (rememberMatch != null) {
            val note = rememberMatch.groupValues[1].trim()
            if (note.isNotBlank()) {
                return LocalCommandResult(
                    "Gue simpan ke memori pribadi lu.",
                    actionType = "memory_save",
                    actionQuery = note,
                    status = "Catatan pribadi siap disimpan."
                )
            }
        }

        // Alarm/routine requests belong to the central planner, not the calendar parser.
        val lowerOriginal = message.lowercase(Locale.ROOT)
        val isAlarmOrRoutine = listOf(
            "alarm", "bangunin", "bangunkan", "rutinitas", "routine", "putar youtube",
            "putarkan youtube", "youtube ini", "link youtube"
        ).any(lowerOriginal::contains) &&
            listOf("jadwalkan", "jadwalin", "atur", "buat", "setel", "pasang", "nanti")
                .any(lowerOriginal::contains)
        val hasRelativeDuration = Regex(
            "(?i)\\b(?:dalam|setelah|lagi)\\s+\\d+\\s*(?:detik|menit|mnt|jam|hours?|minutes?|seconds?)\\b"
        ).containsMatchIn(lowerOriginal)
        if (!isAlarmOrRoutine && !hasRelativeDuration) {
            val calendarRequest = parseCalendarRequest(message)
            if (calendarRequest != null) return calendarRequest
        }

        if (normalized in listOf("halo", "hai", "hello", "hi", "pagi", "selamat pagi", "selamat siang", "selamat malam")) {
            return LocalCommandResult("Halo. Jarvis siap membantu dengan perintah perangkat yang tersedia.")
        }

        val asksCapabilities = listOf(
            "fitur apa", "fitur jarvis", "fitur yang dimiliki", "fitur lu", "fitur kamu",
            "kemampuan", "skill", "skills", "kamu bisa apa", "lu bisa apa",
            "apa yang bisa", "apa saja yang bisa", "apa aja yang bisa",
            "kapasitas jarvis", "what can you do"
        ).any { normalized.contains(it) }
        if (asksCapabilities) {
            return LocalCommandResult(
                "Gue periksa profil kemampuan dan status operasional yang benar-benar tersedia di perangkat.",
                actionType = "self_awareness"
            )
        }

        if (normalized.contains("bantuan") || normalized == "help") {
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
    private fun parseCalendarRequest(message: String): LocalCommandResult? {
        val lower = message.lowercase(Locale.ROOT)
        val looksLikeScheduling = listOf("jadwal", "jadwalkan", "jadwalin", "meeting", "kalender")
            .any(lower::contains) &&
            listOf("buat", "bikin", "jadwal", "jadwalkan", "jadwalin", "masukkan", "masukin")
                .any(lower::contains)
        if (!looksLikeScheduling) return null

        val timeMatch = Regex(
            "(?i)\\bjam\\s*(\\d{1,2})(?:[:.](\\d{2}))?\\s*(pagi|siang|sore|malam)?\\b"
        ).find(lower)
        if (timeMatch == null) {
            return LocalCommandResult(
                "Bisa. Sebutkan hari dan jamnya, misalnya: 'Buat jadwal meeting besok jam 10'.",
                actionType = "calendar_need_details"
            )
        }

        val dayOffset = when {
            lower.contains("lusa") -> 2L
            lower.contains("besok") -> 1L
            lower.contains("hari ini") -> 0L
            else -> return LocalCommandResult(
                "Tanggalnya belum disebut. Contoh: 'Jadwalkan meeting besok jam 10'.",
                actionType = "calendar_need_details"
            )
        }

        var hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
        val period = timeMatch.groupValues[3]
        if (hour !in 0..23 || minute !in 0..59) {
            return LocalCommandResult("Jam yang disebut belum valid. Coba format jam 10 atau jam 10:30.")
        }
        if (period == "malam" && hour in 1..11) hour += 12
        if (period == "siang" && hour in 1..11) hour += 12
        if (period == "pagi" && hour == 12) hour = 0

        val date = LocalDate.now().plusDays(dayOffset)
        val startMillis = date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val endMillis = startMillis + 60L * 60L * 1000L

        val title = message
            .replace(Regex("(?i)\\b(jarvis|tolong|coba|buat|bikin|jadwalkan|jadwalin|jadwal|masukkan|masukin|ke|kalender)\\b"), " ")
            .replace(Regex("(?i)\\b(hari ini|besok|lusa)\\b"), " ")
            .replace(timeMatch.value, " ")
            .replace(Regex("[,.;!?]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "Jadwal baru" }

        return LocalCommandResult(
            "Gue siapkan draft kalender. Cek tanggal dan jamnya sebelum menekan Simpan.",
            actionType = "calendar_event",
            actionQuery = title.take(120),
            actionPayload = "$startMillis|$endMillis",
            status = "Draft acara kalender siap ditinjau."
        )
    }

}
