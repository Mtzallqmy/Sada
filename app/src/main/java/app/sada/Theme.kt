package app.sada

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

enum class SadaThemeMode(val id: Int, val ar: String, val en: String, val swatchPrimary: Color, val swatchSurface: Color) {
    MIDNIGHT(0, "ليلي صدى", "Sada Midnight", Color(0xFF22D3EE), Color(0xFF080C18)),
    DYNAMIC(1, "ديناميكي (أندرويد 12+)", "Material You", Color(0xFF6750A4), Color(0xFF1D1B20)),
    EMERALD(2, "زمردي عربي", "Arabian Emerald", Color(0xFFF5C451), Color(0xFF071512)),
    AMOLED(3, "أسود AMOLED", "AMOLED Black", Color(0xFF38BDF8), Color(0xFF000000)),
    LIGHT(4, "نهاري صافي", "Daylight", Color(0xFF4F46E5), Color(0xFFF7F9FC));

    companion object {
        fun fromId(id: Int): SadaThemeMode = entries.firstOrNull { it.id == id } ?: MIDNIGHT
    }
}

enum class AppLanguage(val id: Int, val ar: String, val en: String) {
    ARABIC(0, "العربية", "Arabic"),
    SYSTEM(1, "حسب الجهاز", "System"),
    ENGLISH(2, "English", "English");

    companion object {
        fun fromId(id: Int): AppLanguage = entries.firstOrNull { it.id == id } ?: ARABIC
    }
}

val LocalIsArabic = compositionLocalOf { true }

@Composable
fun txt(ar: String, en: String): String = if (LocalIsArabic.current) ar else en

@Composable
fun label(ar: String, en: String): String = txt(ar, en)

private val MidnightScheme = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF04222A),
    primaryContainer = Color(0xFF0E3A4A),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF1E103D),
    secondaryContainer = Color(0xFF2B1F4E),
    onSecondaryContainer = Color(0xFFE9DDFF),
    tertiary = Color(0xFF34D399),
    background = Color(0xFF080C18),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF080C18),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF162038),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF050811),
    surfaceContainerLow = Color(0xFF0D1326),
    surfaceContainer = Color(0xFF11192E),
    surfaceContainerHigh = Color(0xFF17213B),
    surfaceContainerHighest = Color(0xFF1E2B4B),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFFB7185)
)

private val EmeraldScheme = darkColorScheme(
    primary = Color(0xFFF5C451),
    onPrimary = Color(0xFF2B1E00),
    primaryContainer = Color(0xFF42310A),
    onPrimaryContainer = Color(0xFFFFE7A8),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF042B1E),
    secondaryContainer = Color(0xFF0D3D2E),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFF38BDF8),
    background = Color(0xFF071512),
    onBackground = Color(0xFFECFDF5),
    surface = Color(0xFF071512),
    onSurface = Color(0xFFECFDF5),
    surfaceVariant = Color(0xFF122B24),
    onSurfaceVariant = Color(0xFF99B8AE),
    surfaceContainerLowest = Color(0xFF040D0B),
    surfaceContainerLow = Color(0xFF0B1E19),
    surfaceContainer = Color(0xFF102721),
    surfaceContainerHigh = Color(0xFF15322A),
    surfaceContainerHighest = Color(0xFF1C3F35),
    outline = Color(0xFF2D5449),
    outlineVariant = Color(0xFF1A3A30),
    error = Color(0xFFFB7185)
)

private val AmoledScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF021E2E),
    primaryContainer = Color(0xFF082E42),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = Color(0xFFC084FC),
    onSecondary = Color(0xFF260A42),
    secondaryContainer = Color(0xFF30134F),
    onSecondaryContainer = Color(0xFFF3E8FF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF12141A),
    onSurfaceVariant = Color(0xFF9CA3AF),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF090A0F),
    surfaceContainer = Color(0xFF101218),
    surfaceContainerHigh = Color(0xFF171A22),
    surfaceContainerHighest = Color(0xFF1F242E),
    outline = Color(0xFF2D3340),
    outlineVariant = Color(0xFF1A1E26),
    error = Color(0xFFFB7185)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0891B2),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    tertiary = Color(0xFF059669),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF7F9FC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F9),
    surfaceContainer = Color(0xFFEDF2F7),
    surfaceContainerHigh = Color(0xFFE5ECF4),
    surfaceContainerHighest = Color(0xFFDCE5F0),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626)
)

@Composable
fun sadaColorScheme(mode: SadaThemeMode, context: Context = LocalContext.current): Pair<ColorScheme, Boolean> {
    val systemDark = isSystemInDarkTheme()
    return when (mode) {
        SadaThemeMode.MIDNIGHT -> MidnightScheme to true
        SadaThemeMode.EMERALD -> EmeraldScheme to true
        SadaThemeMode.AMOLED -> AmoledScheme to true
        SadaThemeMode.LIGHT -> LightScheme to false
        SadaThemeMode.DYNAMIC -> {
            val scheme = if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            scheme to systemDark
        }
    }
}

@Composable
fun SadaAppTheme(
    themeMode: SadaThemeMode,
    language: AppLanguage,
    onLightBarsChange: (Boolean) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val isArabic = when (language) {
        AppLanguage.ARABIC -> true
        AppLanguage.ENGLISH -> false
        AppLanguage.SYSTEM -> config.locales[0].language == "ar"
    }
    val (scheme, isDark) = sadaColorScheme(themeMode, context)
    SideEffect { onLightBarsChange(!isDark) }

    val shapes = Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(28.dp)
    )

    CompositionLocalProvider(
        LocalIsArabic provides isArabic,
        LocalLayoutDirection provides if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = shapes,
            content = content
        )
    }
}

@Composable
fun SadaBrandMark(
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val infinite = rememberInfiniteTransition(label = "brandWave")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "brandPhase"
    )
    val baseHeights = listOf(0.35f, 0.72f, 1f, 0.58f, 0.84f, 0.42f)
    Canvas(modifier = modifier) {
        val count = baseHeights.size
        val barWidth = size.width / (count * 1.8f)
        val gap = (size.width - count * barWidth) / (count + 1)
        for (i in 0 until count) {
            val dynamic = if (playing) {
                val wave = (kotlin.math.sin(phase + i * 0.9f) * 0.28f + 0.72f).coerceIn(0.25f, 1f)
                (baseHeights[i] * 0.5f + wave * 0.5f).coerceIn(0.22f, 1f)
            } else {
                baseHeights[i] * 0.78f
            }
            val barH = size.height * dynamic
            val x = gap + i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            val color = if (i < count / 2) secondary else primary
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun ResonanceVisualizer(
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val infinite = rememberInfiniteTransition(label = "stageWave")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "stagePhase"
    )
    val profile = listOf(
        0.22f, 0.38f, 0.58f, 0.44f, 0.76f, 0.94f, 0.68f, 0.85f,
        1.0f, 0.78f, 0.62f, 0.90f, 0.70f, 0.48f, 0.64f, 0.42f, 0.28f
    )
    Canvas(modifier = modifier) {
        val count = profile.size
        val barWidth = (size.width / (count * 2.1f)).coerceAtLeast(4f)
        val totalBarsWidth = count * barWidth
        val gap = (size.width - totalBarsWidth) / (count + 1)
        val gradient = Brush.horizontalGradient(listOf(secondary, primary, tertiary))
        for (i in 0 until count) {
            val factor = if (playing) {
                val s1 = kotlin.math.sin(phase + i * 0.55f)
                val s2 = kotlin.math.cos(phase * 1.5f - i * 0.35f)
                val mod = ((s1 + s2) * 0.22f + 0.78f).coerceIn(0.25f, 1.05f)
                (profile[i] * mod).coerceIn(0.16f, 0.96f)
            } else {
                (profile[i] * 0.55f).coerceIn(0.16f, 0.62f)
            }
            val barH = size.height * factor
            val x = gap + i * (barWidth + gap)
            val y = (size.height - barH) / 2f
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    primaryLabel: String? = null,
    onPrimaryClick: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            modifier = Modifier.size(84.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (primaryLabel != null && onPrimaryClick != null) {
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onPrimaryClick,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(primaryLabel)
            }
        }
        if (secondaryLabel != null && onSecondaryClick != null) {
            OutlinedButton(
                onClick = onSecondaryClick,
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(secondaryLabel)
            }
        }
    }
}
