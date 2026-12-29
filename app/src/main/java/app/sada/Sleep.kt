package app.sada

import java.util.Locale

data class Sleep(val deadline: Long, val fade: Long) {
    fun left(now: Long) = (deadline - now).coerceAtLeast(0)
    fun gain(now: Long) = if (fade <= 0) 1f else (left(now).toFloat() / fade).coerceIn(0f, 1f)
}

data class Segment(val id: String, val a: Long, val b: Long? = null) {
    fun loopAt(current: String?, position: Long) = current == id && b != null && position >= b
}

enum class EqPreset(val ar: String, val en: String) {
    FLAT("طبيعي", "Flat"),
    BASS("جهير عميق", "Deep Bass"),
    VOCAL("وضوح الصوت", "Vocal"),
    RECITATION("تلاوة وبودكاست", "Recitation & Podcast"),
    CINEMA("سينمائي", "Cinema"),
    ENERGETIC("حماسي", "Energetic"),
    SOFT("ناعم", "Soft"),
    NIGHT("استماع ليلي", "Night"),
    CUSTOM("مخصص", "Custom");

    fun targetGainDb(freqHz: Int): Float = when (this) {
        FLAT, CUSTOM -> 0f
        BASS -> when {
            freqHz < 120 -> 5.5f
            freqHz < 280 -> 3.5f
            freqHz < 600 -> 1.0f
            freqHz > 6000 -> 1.5f
            else -> 0f
        }
        VOCAL -> when {
            freqHz < 180 -> -2.0f
            freqHz in 800..4000 -> 3.5f
            freqHz > 6000 -> 1.5f
            else -> 0.5f
        }
        RECITATION -> when {
            freqHz < 120 -> -1.5f
            freqHz in 200..600 -> 1.0f
            freqHz in 1000..4500 -> 4.0f
            freqHz > 8000 -> 2.0f
            else -> 0f
        }
        CINEMA -> when {
            freqHz < 150 -> 4.0f
            freqHz in 200..700 -> -1.0f
            freqHz in 1000..3500 -> 2.0f
            freqHz > 5000 -> 3.5f
            else -> 0f
        }
        ENERGETIC -> when {
            freqHz < 180 -> 4.5f
            freqHz in 400..1500 -> -1.5f
            freqHz > 3000 -> 4.0f
            else -> 1.0f
        }
        SOFT -> when {
            freqHz < 150 -> 1.5f
            freqHz in 300..2500 -> 1.0f
            freqHz > 4000 -> -2.5f
            else -> 0f
        }
        NIGHT -> when {
            freqHz < 200 -> -3.5f
            freqHz in 800..3500 -> 2.5f
            freqHz > 6000 -> -2.0f
            else -> 0f
        }
    }
}

object SadaFormat {
    fun clock(ms: Long): String {
        val totalSeconds = ms.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun clockPrecise(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val tenths = (safe % 1000L) / 100L
        return "${clock(safe)}.$tenths"
    }

    fun fileSize(bytes: Long, arabic: Boolean): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f %s", bytes / gb, if (arabic) "ج.ب" else "GB")
            bytes >= mb -> String.format(Locale.US, "%.1f %s", bytes / mb, if (arabic) "م.ب" else "MB")
            bytes >= kb -> String.format(Locale.US, "%.0f %s", bytes / kb, if (arabic) "ك.ب" else "KB")
            else -> "$bytes ${if (arabic) "بايت" else "B"}"
        }
    }

    fun safeExportName(title: String, ext: String): String {
        val base = title.substringBeforeLast('.')
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), " ")
            .trim()
            .take(48)
            .ifBlank { "Sada" }
        val cleanExt = ext.trimStart('.').ifBlank { "mp4" }
        return "${base}_sada.$cleanExt"
    }
}
