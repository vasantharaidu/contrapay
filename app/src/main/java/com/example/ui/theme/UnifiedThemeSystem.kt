package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AppLanguage
import com.example.data.CopyPersona

enum class ContraLayoutMode(val id: String, val displayName: String, val summary: String) {
    BENTO_GRID("bento_grid", "Bento Grid", "Balanced cards with 2-column receivables/payables tiles"),
    CHART_DASHBOARD("chart_dashboard", "Chart Dashboard", "Inline cashflow bar chart and visual spend ratio"),
    COLLAPSING_HERO("collapsing_hero", "Collapsing Hero", "Editorial full-width net worth banner over sheet"),
    COMPACT_LEDGER("compact_ledger", "Compact Ledger", "High-density crisp accounting rows & summary bar"),
    SWIPE_DECK_RADIAL("swipe_deck_radial", "Swipe Deck Radial", "Horizontal wallet deck with contra progress ring");

    companion object {
        fun fromIdOrNull(id: String?): ContraLayoutMode? = entries.firstOrNull { it.id == id }
    }
}

enum class ContraTypographyStyle(val id: String, val displayName: String) {
    GEOMETRIC_SANS("geometric_sans", "Geometric Sans"),
    EDITORIAL_SERIF("editorial_serif", "Editorial Serif"),
    CONDENSED_UPPERCASE("condensed_uppercase", "Condensed Uppercase"),
    MONOSPACE_TERMINAL("monospace_terminal", "Monospace Terminal"),
    ROUNDED_PLAYFUL("rounded_playful", "Rounded Playful");

    companion object {
        fun fromIdOrNull(id: String?): ContraTypographyStyle? = entries.firstOrNull { it.id == id }
    }
}

enum class ContraThemePack(
    val id: String,
    val displayName: String,
    val tagline: String,
    val defaultLayout: ContraLayoutMode,
    val defaultTypography: ContraTypographyStyle,
    val isDarkTheme: Boolean
) {
    LIQUID_GLASS(
        "liquid_glass", "Liquid Glass",
        "Frosted translucent surfaces, 1dp specular borders, 22dp radius",
        ContraLayoutMode.BENTO_GRID, ContraTypographyStyle.GEOMETRIC_SANS, false
    ),
    CLEAN_LIGHT_BENTO(
        "clean_light_bento", "Clean Light Bento",
        "Crisp white cards, 1dp slate borders, 18dp radius",
        ContraLayoutMode.BENTO_GRID, ContraTypographyStyle.GEOMETRIC_SANS, false
    ),
    NEO_BANK_DARK(
        "neo_bank_dark", "Neo Bank Dark",
        "Deep navy (#0B1120), cyan & amber accents, Chart Dashboard",
        ContraLayoutMode.CHART_DASHBOARD, ContraTypographyStyle.GEOMETRIC_SANS, true
    ),
    VIBRANT_GRADIENT(
        "vibrant_gradient", "Vibrant Gradient",
        "Violet-rose-amber mesh backdrop, 24dp glass cards",
        ContraLayoutMode.BENTO_GRID, ContraTypographyStyle.ROUNDED_PLAYFUL, false
    ),
    SWISS_EDITORIAL(
        "swiss_editorial", "Swiss Editorial",
        "Warm paper (#FAF8F5), 1dp ink borders, sharp 4dp corners",
        ContraLayoutMode.COMPACT_LEDGER, ContraTypographyStyle.EDITORIAL_SERIF, false
    ),
    SOFT_PASTEL(
        "soft_pastel", "Soft Pastel",
        "Lavender & cream surfaces, 26dp pill cards",
        ContraLayoutMode.BENTO_GRID, ContraTypographyStyle.ROUNDED_PLAYFUL, false
    ),
    NEO_BRUTALIST(
        "neo_brutalist", "Neo Brutalist",
        "Cream (#FFFBEB), hard 2.5dp black borders, 8dp corners",
        ContraLayoutMode.COMPACT_LEDGER, ContraTypographyStyle.CONDENSED_UPPERCASE, false
    ),
    CYBERPUNK_NEON(
        "cyberpunk_neon", "Cyberpunk Neon",
        "Pitch-dark (#090A10), neon teal/magenta 1dp borders",
        ContraLayoutMode.CHART_DASHBOARD, ContraTypographyStyle.MONOSPACE_TERMINAL, true
    ),
    ORGANIC_SAGE(
        "organic_sage", "Organic Sage",
        "Natural sage & linen surfaces, 22dp soft cards",
        ContraLayoutMode.BENTO_GRID, ContraTypographyStyle.EDITORIAL_SERIF, false
    ),
    LUXURY_OBSIDIAN(
        "luxury_obsidian", "Luxury Obsidian",
        "Deepest black (#070708), metallic gold (#D4AF37) hairlines",
        ContraLayoutMode.COLLAPSING_HERO, ContraTypographyStyle.EDITORIAL_SERIF, true
    );

    companion object {
        fun fromId(id: String?): ContraThemePack =
            entries.firstOrNull { it.id == id } ?: LIQUID_GLASS
    }
}

@Immutable
data class ContraSurfaceTokens(
    val backgroundGradient: List<Color>,
    val cardSurface: Color,
    val cardBorder: Color,
    val borderWidth: Dp,
    val cornerRadius: Dp,
    val receivableAccent: Color,
    val receivableContainer: Color,
    val owedAccent: Color,
    val owedContainer: Color,
    val contraAccent: Color,
    val contraContainer: Color,
    val awaitingAccent: Color,
    val awaitingContainer: Color
)

@Immutable
data class ActiveThemeConfig(
    val themePack: ContraThemePack = ContraThemePack.LIQUID_GLASS,
    val layoutOverride: ContraLayoutMode? = null,
    val typographyOverride: ContraTypographyStyle? = null,
    val hapticsEnabled: Boolean = true,
    val language: AppLanguage = AppLanguage.EN,
    val copyPersona: CopyPersona = CopyPersona.FRIENDLY
) {
    val effectiveLayout: ContraLayoutMode get() = layoutOverride ?: themePack.defaultLayout
    val effectiveTypography: ContraTypographyStyle get() = typographyOverride ?: themePack.defaultTypography
}

val LocalContraThemeConfig = staticCompositionLocalOf { ActiveThemeConfig() }
val LocalContraSurfaceTokens = staticCompositionLocalOf { resolveSurfaceTokens(ContraThemePack.LIQUID_GLASS) }

private val PlusJakartaFont = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
private val PlayfairFont = FontFamily(Font(R.font.playfair_display, FontWeight.Normal))
private val OswaldFont = FontFamily(Font(R.font.oswald, FontWeight.Normal))
private val JetBrainsMonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
private val FredokaFont = FontFamily(Font(R.font.fredoka, FontWeight.Normal))
private val InterFont = FontFamily(Font(R.font.inter, FontWeight.Normal))

fun resolveMaterialScheme(pack: ContraThemePack): ColorScheme = when (pack) {
    ContraThemePack.LIQUID_GLASS -> lightColorScheme(
        primary = Color(0xFF0A66C2), onPrimary = Color.White, primaryContainer = Color(0xFFD8E8FF),
        onPrimaryContainer = Color(0xFF062E59),
        secondary = Color(0xFF47607A), onSecondary = Color.White, secondaryContainer = Color(0xFFE0ECF8),
        tertiary = Color(0xFFB55D1B), onTertiary = Color.White,
        background = Color(0xFFEFF5FC), onBackground = Color(0xFF0B1F3A),
        surface = Color(0xFFF6FAFF), onSurface = Color(0xFF0B1F3A),
        surfaceVariant = Color(0xFFE3EEF9), onSurfaceVariant = Color(0xFF425973),
        surfaceContainerLow = Color(0xD6FFFFFF), surfaceContainerHigh = Color(0xEBEEF6FF)
    )
    ContraThemePack.CLEAN_LIGHT_BENTO -> lightColorScheme(
        primary = Color(0xFF18181B), onPrimary = Color.White, primaryContainer = Color(0xFFE4E4E7),
        onPrimaryContainer = Color(0xFF18181B),
        secondary = Color(0xFF0F766E), onSecondary = Color.White, secondaryContainer = Color(0xFFCCFBF1),
        tertiary = Color(0xFFC2410C), onTertiary = Color.White,
        background = Color(0xFFF8FAFC), onBackground = Color(0xFF0F172A),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0F172A),
        surfaceVariant = Color(0xFFF1F5F9), onSurfaceVariant = Color(0xFF475569),
        surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFF1F5F9)
    )
    ContraThemePack.NEO_BANK_DARK -> darkColorScheme(
        primary = Color(0xFF38BDF8), onPrimary = Color(0xFF003549), primaryContainer = Color(0xFF004D68),
        onPrimaryContainer = Color(0xFFC7EEFF),
        secondary = Color(0xFF34D399), onSecondary = Color(0xFF003826), secondaryContainer = Color(0xFF064E3B),
        tertiary = Color(0xFFFBBF24), onTertiary = Color(0xFF3E2600),
        background = Color(0xFF0B1120), onBackground = Color(0xFFF1F5F9),
        surface = Color(0xFF0F172A), onSurface = Color(0xFFF1F5F9),
        surfaceVariant = Color(0xFF1E293B), onSurfaceVariant = Color(0xFF94A3B8),
        surfaceContainerLow = Color(0xFF162033), surfaceContainerHigh = Color(0xFF1E293B)
    )
    ContraThemePack.VIBRANT_GRADIENT -> lightColorScheme(
        primary = Color(0xFF6D28D9), onPrimary = Color.White, primaryContainer = Color(0xFFEDE9FE),
        onPrimaryContainer = Color(0xFF3B0764),
        secondary = Color(0xFFDB2777), onSecondary = Color.White, secondaryContainer = Color(0xFFFCE7F3),
        tertiary = Color(0xFFEA580C), onTertiary = Color.White,
        background = Color(0xFFFDF2F8), onBackground = Color(0xFF2E1065),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1E1B4B),
        surfaceVariant = Color(0xFFF5F3FF), onSurfaceVariant = Color(0xFF5B4B8A),
        surfaceContainerLow = Color(0xEBFFFFFF), surfaceContainerHigh = Color(0xFFF5F3FF)
    )
    ContraThemePack.SWISS_EDITORIAL -> lightColorScheme(
        primary = Color(0xFFDC2626), onPrimary = Color.White, primaryContainer = Color(0xFFFEE2E2),
        onPrimaryContainer = Color(0xFF7F1D1D),
        secondary = Color(0xFF171717), onSecondary = Color.White, secondaryContainer = Color(0xFFE5E5E5),
        tertiary = Color(0xFF9A3412), onTertiary = Color.White,
        background = Color(0xFFFAF8F5), onBackground = Color(0xFF171717),
        surface = Color(0xFFFAF8F5), onSurface = Color(0xFF171717),
        surfaceVariant = Color(0xFFF0ECE4), onSurfaceVariant = Color(0xFF525252),
        surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFF3EFEA)
    )
    ContraThemePack.SOFT_PASTEL -> lightColorScheme(
        primary = Color(0xFF5B7CFA), onPrimary = Color.White, primaryContainer = Color(0xFFE0E7FF),
        onPrimaryContainer = Color(0xFF1E3A8A),
        secondary = Color(0xFF8B5CF6), onSecondary = Color.White, secondaryContainer = Color(0xFFEDE9FE),
        tertiary = Color(0xFFD97706), onTertiary = Color.White,
        background = Color(0xFFFDF8F6), onBackground = Color(0xFF2B2440),
        surface = Color(0xFFFFFBFA), onSurface = Color(0xFF2B2440),
        surfaceVariant = Color(0xFFF1EBF8), onSurfaceVariant = Color(0xFF5E5475),
        surfaceContainerLow = Color(0xFFF7F2F9), surfaceContainerHigh = Color(0xFFEEE8F6)
    )
    ContraThemePack.NEO_BRUTALIST -> lightColorScheme(
        primary = Color(0xFF000000), onPrimary = Color(0xFFFFE500), primaryContainer = Color(0xFFFFE500),
        onPrimaryContainer = Color(0xFF000000),
        secondary = Color(0xFF2563EB), onSecondary = Color.White, secondaryContainer = Color(0xFFDBEAFE),
        tertiary = Color(0xFFFF5E5B), onTertiary = Color.White,
        background = Color(0xFFFFFBEB), onBackground = Color(0xFF000000),
        surface = Color(0xFFFFFFFF), onSurface = Color(0xFF000000),
        surfaceVariant = Color(0xFFFEF3C7), onSurfaceVariant = Color(0xFF27272A),
        surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFEF3C7)
    )
    ContraThemePack.CYBERPUNK_NEON -> darkColorScheme(
        primary = Color(0xFF00F5D4), onPrimary = Color(0xFF00201C), primaryContainer = Color(0xFF003730),
        onPrimaryContainer = Color(0xFF7BFCE8),
        secondary = Color(0xFFFF2A85), onSecondary = Color.White, secondaryContainer = Color(0xFF4C0524),
        tertiary = Color(0xFFFEE440), onTertiary = Color(0xFF262000),
        background = Color(0xFF090A10), onBackground = Color(0xFFE6FFFA),
        surface = Color(0xFF0E101A), onSurface = Color(0xFFE6FFFA),
        surfaceVariant = Color(0xFF1B2033), onSurfaceVariant = Color(0xFF9FB3C8),
        surfaceContainerLow = Color(0xFF131624), surfaceContainerHigh = Color(0xFF1B2033)
    )
    ContraThemePack.ORGANIC_SAGE -> lightColorScheme(
        primary = Color(0xFF2D6A4F), onPrimary = Color.White, primaryContainer = Color(0xFFD8F3DC),
        onPrimaryContainer = Color(0xFF1B4332),
        secondary = Color(0xFF52796F), onSecondary = Color.White, secondaryContainer = Color(0xFFE2ECE9),
        tertiary = Color(0xFFBC6C25), onTertiary = Color.White,
        background = Color(0xFFF4F7F2), onBackground = Color(0xFF1B3022),
        surface = Color(0xFFFAFDF8), onSurface = Color(0xFF1B3022),
        surfaceVariant = Color(0xFFE6EFE2), onSurfaceVariant = Color(0xFF476050),
        surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFE9F0E6)
    )
    ContraThemePack.LUXURY_OBSIDIAN -> darkColorScheme(
        primary = Color(0xFFD4AF37), onPrimary = Color(0xFF1F1800), primaryContainer = Color(0xFF3D3000),
        onPrimaryContainer = Color(0xFFFFE699),
        secondary = Color(0xFFA8A29E), onSecondary = Color(0xFF1C1917), secondaryContainer = Color(0xFF292524),
        tertiary = Color(0xFFE07A5F), onTertiary = Color(0xFF2A0D06),
        background = Color(0xFF070708), onBackground = Color(0xFFF5F3EE),
        surface = Color(0xFF0E0E10), onSurface = Color(0xFFF5F3EE),
        surfaceVariant = Color(0xFF1C1C21), onSurfaceVariant = Color(0xFFB6B0A4),
        surfaceContainerLow = Color(0xFF141417), surfaceContainerHigh = Color(0xFF1C1C21)
    )
}

fun resolveSurfaceTokens(pack: ContraThemePack): ContraSurfaceTokens = when (pack) {
    ContraThemePack.LIQUID_GLASS -> ContraSurfaceTokens(
        listOf(Color(0xFFDCEBFF), Color(0xFFF2F7FD), Color(0xFFE8F4FA)),
        Color(0xD4FFFFFF), Color(0xFFFFFFFF), 1.dp, 22.dp,
        Color(0xFF0D7A5F), Color(0xFFD6F5EC),
        Color(0xFFB55D1B), Color(0xFFFFE5D1),
        Color(0xFF0A66C2), Color(0xFFD8E8FF),
        Color(0xFF854D0E), Color(0xFFFEF3C7)
    )
    ContraThemePack.CLEAN_LIGHT_BENTO -> ContraSurfaceTokens(
        listOf(Color(0xFFF8FAFC), Color(0xFFF1F5F9)),
        Color(0xFFFFFFFF), Color(0xFFE2E8F0), 1.dp, 18.dp,
        Color(0xFF0F766E), Color(0xFFCCFBF1),
        Color(0xFFC2410C), Color(0xFFFFEDD5),
        Color(0xFF1D4ED8), Color(0xFFDBEAFE),
        Color(0xFFA16207), Color(0xFFFEF9C3)
    )
    ContraThemePack.NEO_BANK_DARK -> ContraSurfaceTokens(
        listOf(Color(0xFF0B1120), Color(0xFF111C33)),
        Color(0xFF162033), Color(0xFF28354D), 1.dp, 20.dp,
        Color(0xFF34D399), Color(0xFF064E3B),
        Color(0xFFFBBF24), Color(0xFF451A03),
        Color(0xFF38BDF8), Color(0xFF0C4A6E),
        Color(0xFFFDE047), Color(0xFF422006)
    )
    ContraThemePack.VIBRANT_GRADIENT -> ContraSurfaceTokens(
        listOf(Color(0xFFEDE9FE), Color(0xFFFCE7F3), Color(0xFFFFEDD5)),
        Color(0xE6FFFFFF), Color(0xFFDDD6FE), 1.dp, 24.dp,
        Color(0xFF059669), Color(0xFFD1FAE5),
        Color(0xFFEA580C), Color(0xFFFFEDD5),
        Color(0xFF6D28D9), Color(0xFFEDE9FE),
        Color(0xFFB45309), Color(0xFFFEF3C7)
    )
    ContraThemePack.SWISS_EDITORIAL -> ContraSurfaceTokens(
        listOf(Color(0xFFFAF8F5), Color(0xFFF5F1EA)),
        Color(0xFFFFFFFF), Color(0xFF262626), 1.dp, 4.dp,
        Color(0xFF15803D), Color(0xFFDCFCE7),
        Color(0xFFDC2626), Color(0xFFFEE2E2),
        Color(0xFF171717), Color(0xFFE5E5E5),
        Color(0xFF9A3412), Color(0xFFFFEDD5)
    )
    ContraThemePack.SOFT_PASTEL -> ContraSurfaceTokens(
        listOf(Color(0xFFFDF8F6), Color(0xFFF3E8FF)),
        Color(0xFFF9F5FF), Color(0xFFE2D9F3), 1.dp, 26.dp,
        Color(0xFF0D9488), Color(0xFFCCFBF1),
        Color(0xFFD97706), Color(0xFFFEF3C7),
        Color(0xFF5B7CFA), Color(0xFFE0E7FF),
        Color(0xFF9333EA), Color(0xFFF3E8FF)
    )
    ContraThemePack.NEO_BRUTALIST -> ContraSurfaceTokens(
        listOf(Color(0xFFFFFBEB), Color(0xFFFFFBEB)),
        Color(0xFFFFFFFF), Color(0xFF000000), 2.5.dp, 8.dp,
        Color(0xFF047857), Color(0xFFA7F3D0),
        Color(0xFFB91C1C), Color(0xFFFECACA),
        Color(0xFF000000), Color(0xFFFFE500),
        Color(0xFF1D4ED8), Color(0xFFBFDBFE)
    )
    ContraThemePack.CYBERPUNK_NEON -> ContraSurfaceTokens(
        listOf(Color(0xFF090A10), Color(0xFF160E2A)),
        Color(0xFF131624), Color(0x9900F5D4), 1.dp, 12.dp,
        Color(0xFF00F5D4), Color(0xFF003730),
        Color(0xFFFF2A85), Color(0xFF4C0524),
        Color(0xFFFEE440), Color(0xFF3F3700),
        Color(0xFFF472B6), Color(0xFF4A044E)
    )
    ContraThemePack.ORGANIC_SAGE -> ContraSurfaceTokens(
        listOf(Color(0xFFF4F7F2), Color(0xFFE9F0E6)),
        Color(0xFFFAFDF8), Color(0xFFCAD8C8), 1.dp, 22.dp,
        Color(0xFF2D6A4F), Color(0xFFD8F3DC),
        Color(0xFFBC6C25), Color(0xFFFAEDCD),
        Color(0xFF3A5A40), Color(0xFFE2ECE9),
        Color(0xFF9C6644), Color(0xFFEDE0D4)
    )
    ContraThemePack.LUXURY_OBSIDIAN -> ContraSurfaceTokens(
        listOf(Color(0xFF070708), Color(0xFF14120D)),
        Color(0xFF141417), Color(0x88D4AF37), 1.dp, 18.dp,
        Color(0xFFD4AF37), Color(0xFF3D3000),
        Color(0xFFE07A5F), Color(0xFF3E1910),
        Color(0xFFE5C76B), Color(0xFF2B2309),
        Color(0xFFFBBF24), Color(0xFF451A03)
    )
}

fun resolveTypography(style: ContraTypographyStyle): Typography {
    val (headFamily, bodyFamily, spacing) = when (style) {
        ContraTypographyStyle.GEOMETRIC_SANS -> Triple(PlusJakartaFont, InterFont, (-0.2).sp)
        ContraTypographyStyle.EDITORIAL_SERIF -> Triple(PlayfairFont, InterFont, 0.2.sp)
        ContraTypographyStyle.CONDENSED_UPPERCASE -> Triple(OswaldFont, InterFont, 0.9.sp)
        ContraTypographyStyle.MONOSPACE_TERMINAL -> Triple(JetBrainsMonoFont, JetBrainsMonoFont, 0.sp)
        ContraTypographyStyle.ROUNDED_PLAYFUL -> Triple(FredokaFont, PlusJakartaFont, 0.1.sp)
    }
    return Typography(
        displaySmall = TextStyle(fontFamily = headFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = spacing, fontFeatureSettings = "tnum"),
        headlineMedium = TextStyle(fontFamily = headFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = spacing, fontFeatureSettings = "tnum"),
        headlineSmall = TextStyle(fontFamily = headFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = spacing, fontFeatureSettings = "tnum"),
        titleLarge = TextStyle(fontFamily = headFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = spacing, fontFeatureSettings = "tnum"),
        titleMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp, fontFeatureSettings = "tnum"),
        titleSmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = 19.sp, fontFeatureSettings = "tnum"),
        bodyLarge = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp, fontFeatureSettings = "tnum"),
        bodyMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum"),
        bodySmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
        labelLarge = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = spacing, fontFeatureSettings = "tnum"),
        labelMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, letterSpacing = spacing, fontFeatureSettings = "tnum"),
        labelSmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp, letterSpacing = spacing, fontFeatureSettings = "tnum")
    )
}

@Composable
fun ContraPayAppTheme(
    config: ActiveThemeConfig = ActiveThemeConfig(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalContraThemeConfig provides config,
        LocalContraSurfaceTokens provides resolveSurfaceTokens(config.themePack)
    ) {
        MaterialTheme(
            colorScheme = resolveMaterialScheme(config.themePack),
            typography = resolveTypography(config.effectiveTypography),
            content = content
        )
    }
}
