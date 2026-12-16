package com.ansheats.core.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ansheats.core.R

val AnshCrimson = Color(0xFFD92B3A)
val AnshCrimsonDark = Color(0xFFB71C2B)
val AnshCrimsonContainer = Color(0xFFFFDAD9)
val AnshOnCrimsonContainer = Color(0xFF410006)
val AnshSaffron = Color(0xFFF59E0B)
val AnshSaffronContainer = Color(0xFFFFEBC2)
val AnshEmerald = Color(0xFF0F766E)
val AnshEmeraldContainer = Color(0xFFCCFBF1)
val AnshRoyalIndigo = Color(0xFF3730A3)
val AnshRoyalIndigoContainer = Color(0xFFE0E7FF)
val AnshCreamBg = Color(0xFFFFFBF8)
val AnshWarmSurface = Color(0xFFF9F2EE)
val AnshEspresso = Color(0xFF1E1416)
val AnshMutedText = Color(0xFF6B5B5E)
val AnshLeafletBlue = Color(0xFF1976D2)

enum class AppBrandVariant {
    CUSTOMER, PARTNER, DELIVERY, ADMIN
}

private val CustomerLightScheme = lightColorScheme(
    primary = AnshCrimson,
    onPrimary = Color.White,
    primaryContainer = AnshCrimsonContainer,
    onPrimaryContainer = AnshOnCrimsonContainer,
    secondary = AnshSaffron,
    onSecondary = AnshEspresso,
    secondaryContainer = AnshSaffronContainer,
    onSecondaryContainer = AnshEspresso,
    tertiary = AnshEmerald,
    onTertiary = Color.White,
    background = AnshCreamBg,
    onBackground = AnshEspresso,
    surface = Color.White,
    onSurface = AnshEspresso,
    surfaceVariant = AnshWarmSurface,
    onSurfaceVariant = AnshMutedText,
    outline = Color(0xFFE2D5D3)
)

private val PartnerLightScheme = CustomerLightScheme.copy(
    primary = Color(0xFFC2410C),
    primaryContainer = Color(0xFFFFEDD5),
    onPrimaryContainer = Color(0xFF431407)
)

private val DeliveryLightScheme = CustomerLightScheme.copy(
    primary = AnshEmerald,
    primaryContainer = AnshEmeraldContainer,
    onPrimaryContainer = Color(0xFF042F2E)
)

private val AdminLightScheme = CustomerLightScheme.copy(
    primary = AnshRoyalIndigo,
    primaryContainer = AnshRoyalIndigoContainer,
    onPrimaryContainer = Color(0xFF1E1B4B)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFF6B76),
    onPrimary = Color(0xFF410006),
    primaryContainer = Color(0xFF930016),
    onPrimaryContainer = AnshCrimsonContainer,
    secondary = AnshSaffron,
    onSecondary = Color(0xFF281800),
    background = Color(0xFF140E0F),
    onBackground = Color(0xFFF6ECEC),
    surface = Color(0xFF1D1517),
    onSurface = Color(0xFFF6ECEC),
    surfaceVariant = Color(0xFF2A1F22),
    onSurfaceVariant = Color(0xFFD5C3C5)
)

val DisplayFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val BodyFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val MonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val AnshEatsTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = BodyFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = BodyFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = BodyFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = BodyFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = BodyFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp
    )
)

val AnshEatsShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun AnshEatsTheme(
    variant: AppBrandVariant = AppBrandVariant.CUSTOMER,
    darkTheme: Boolean = false,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkScheme
        else -> when (variant) {
            AppBrandVariant.CUSTOMER -> CustomerLightScheme
            AppBrandVariant.PARTNER -> PartnerLightScheme
            AppBrandVariant.DELIVERY -> DeliveryLightScheme
            AppBrandVariant.ADMIN -> AdminLightScheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AnshEatsTypography,
        shapes = AnshEatsShapes,
        content = content
    )
}
