package app.sada

import org.junit.Assert.*
import org.junit.Test

class SadaFeaturesTest {
    @Test fun clockFormatsMinutesAndHours() {
        assertEquals("0:00", SadaFormat.clock(0))
        assertEquals("0:00", SadaFormat.clock(-500))
        assertEquals("1:05", SadaFormat.clock(65_000))
        assertEquals("1:01:05", SadaFormat.clock(3_665_000))
    }

    @Test fun clockPreciseIncludesTenths() {
        assertEquals("0:04.5", SadaFormat.clockPrecise(4_560))
        assertEquals("1:00.0", SadaFormat.clockPrecise(60_000))
    }

    @Test fun fileSizeArabicAndEnglish() {
        assertEquals("", SadaFormat.fileSize(0, true))
        assertEquals("512 بايت", SadaFormat.fileSize(512, true))
        assertEquals("2 KB", SadaFormat.fileSize(2048, false))
        assertEquals("2.5 م.ب", SadaFormat.fileSize((2.5 * 1024 * 1024).toLong(), true))
        assertEquals("1.50 GB", SadaFormat.fileSize((1.5 * 1024 * 1024 * 1024).toLong(), false))
    }

    @Test fun safeExportNameSanitizesInvalidChars() {
        assertEquals("سورة الكهف_sada.m4a", SadaFormat.safeExportName("سورة الكهف.mp3", "m4a"))
        assertEquals("clip 1_sada.mp4", SadaFormat.safeExportName("clip:1/?.mkv", ".mp4"))
        assertEquals("Sada_sada.m4a", SadaFormat.safeExportName("   ", "m4a"))
    }

    @Test fun eqPresetsShapeFrequencyResponse() {
        assertEquals(0f, EqPreset.FLAT.targetGainDb(60), 0f)
        assertTrue(EqPreset.BASS.targetGainDb(60) > EqPreset.BASS.targetGainDb(1000))
        assertTrue(EqPreset.RECITATION.targetGainDb(2000) > EqPreset.RECITATION.targetGainDb(80))
        assertTrue(EqPreset.NIGHT.targetGainDb(100) < 0f)
        assertTrue(EqPreset.VOCAL.targetGainDb(2000) > 0f)
    }

    @Test fun themeAndLanguageFallbacks() {
        assertEquals(SadaThemeMode.MIDNIGHT, SadaThemeMode.fromId(999))
        assertEquals(SadaThemeMode.DYNAMIC, SadaThemeMode.fromId(1))
        assertEquals(SadaThemeMode.EMERALD, SadaThemeMode.fromId(2))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromId(999))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromId(2))
    }
}
