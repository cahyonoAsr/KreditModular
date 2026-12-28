package com.bukukredit.bukukredit.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.bukukredit.bukukredit.data.firebase.AuthManager
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.ui.theme.BindScrollPerformanceGate
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-memory self-registration draft passed from the pre-login registration form into the
 * workspace right after the user verifies their Google account.
 */
data class PendingSuperUserRegistration(
    val fullName: String,
    val googleEmail: String,
    val whatsappNumber: String,
    val storeName: String,
    val businessType: String,
    val businessLocation: String,
    val fullAddress: String,
    val passwordPlain: String,
    val additionalNotes: String
)

/**
 * Process-scoped in-memory holder so the pre-login Super User registration draft survives
 * Activity recreation when Google OAuth runs via Chrome Custom Tabs without persisting secrets to disk.
 */
object PendingRegistrationSessionHolder {
    @Volatile
    var draft: PendingSuperUserRegistration? = null
}

internal val SUPER_USER_BUSINESS_TYPES = listOf(
    "Kredit Barang",
    "Elektronik & HP",
    "Kendaraan",
    "Furniture / Mebel",
    "Pinjaman / Koperasi",
    "Lainnya"
)

internal object AuthWarmPalette {
    val bgLightOuter = Color(0xFFD6EAE0)
    val bgLightMid = Color(0xFFE7F5EE)
    val bgLightCenter = Color(0xFFF6FBF8)
    val bgDarkOuter = Color(0xFF06130F)
    val bgDarkMid = Color(0xFF0A211A)
    val bgDarkCenter = Color(0xFF0E2C22)
    val emeraldPrimary = Color(0xFF2E8555)
    val emeraldGradientStart = Color(0xFF4B8E5C)
    val emeraldGradientEnd = Color(0xFF2F635B)
    val sageTealButton = Color(0xFF2E6B62)
    val lightCardSurface = Color(0xFFF6FBF8)
    val darkCardSurface = Color(0xFF10241D)
    val lightSageTint = Color(0xFFDDF1E6)
    val darkSageTint = Color(0xFF18362B)
    val lightChipSelected = Color(0xFFE0F2E8)
    val darkChipSelected = Color(0xFF1F3D31)
    val lightTextPrimary = Color(0xFF0E1F18)
    val lightTextSecondary = Color(0xFF456356)
    val darkTextPrimary = Color(0xFFF3FAF6)
    val darkTextSecondary = Color(0xFFB3CEC1)
    val fieldBorderLight = Color(0xFF6B8F7E)
    val fieldBorderDark = Color(0xFF47695B)
}

@Composable
fun AuthScreen(
    onBeforeGoogleSignIn: suspend () -> Unit = {},
    onContinueAsMasterSuperUser: (() -> Unit)? = null,
    onPendingRegistrationPrepared: (PendingSuperUserRegistration) -> Unit = {},
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleScope = LocalLifecycleOwner.current.lifecycleScope
    val credentialManager by remember(context) {
        lazy(LazyThreadSafetyMode.NONE) { CredentialManager.create(context) }
    }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showSignUpCard by remember { mutableStateOf(false) }
    var showRegistrationForm by remember { mutableStateOf(false) }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f || isSystemInDarkTheme()
    val textPrimary = if (isDark) AuthWarmPalette.darkTextPrimary else AuthWarmPalette.lightTextPrimary
    val textSecondary = if (isDark) AuthWarmPalette.darkTextSecondary else AuthWarmPalette.lightTextSecondary
    val cardSurface = if (isDark) AuthWarmPalette.darkCardSurface.copy(alpha = 0.88f) else AuthWarmPalette.lightCardSurface.copy(alpha = 0.86f)
    val cardBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.78f)
    val sagePillBg = if (isDark) AuthWarmPalette.darkSageTint else AuthWarmPalette.lightSageTint
    val accentGreen = if (isDark) Color(0xFF6EC07A) else AuthWarmPalette.emeraldPrimary

    LaunchedEffect(Unit) {
        AuthManager.consumePendingWebAuthResult(
            scope = lifecycleScope,
            onAuthSuccess = {
                isLoading = false
                showRegistrationForm = false
                onAuthSuccess()
            },
            onAuthError = { msg ->
                isLoading = false
                errorMessage = msg
            }
        )
    }

    fun launchGoogleSignInFlow(
        pendingReg: PendingSuperUserRegistration? = null,
        preferBrowserOAuth: Boolean = false
    ) {
        errorMessage = null
        isLoading = true
        if (pendingReg != null) {
            PendingRegistrationSessionHolder.draft = pendingReg
            onPendingRegistrationPrepared(pendingReg)
        } else {
            PendingRegistrationSessionHolder.draft = null
        }
        lifecycleScope.launch {
            onBeforeGoogleSignIn()
            if (preferBrowserOAuth) {
                AuthManager.onGoogleWebSignInClicked(
                    context = context,
                    scope = lifecycleScope,
                    loginHintEmail = pendingReg?.googleEmail,
                    isRegistrationFlow = pendingReg != null,
                    onAuthSuccess = {
                        isLoading = false
                        showRegistrationForm = false
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        isLoading = false
                        errorMessage = msg
                    },
                    onAuthCancelled = {
                        isLoading = false
                    }
                )
            } else {
                AuthManager.onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    scope = lifecycleScope,
                    loginHintEmail = pendingReg?.googleEmail,
                    isRegistrationFlow = pendingReg != null,
                    onAuthSuccess = {
                        isLoading = false
                        showRegistrationForm = false
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        isLoading = false
                        errorMessage = msg
                    },
                    onAuthCancelled = {
                        isLoading = false
                    }
                )
            }
        }
    }

    AnimatedContent(
        targetState = showRegistrationForm,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { it / 5 } +
                    fadeIn(tween(300))) togetherWith
                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 6 } +
                        fadeOut(tween(220)))
            } else {
                (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { -it / 5 } +
                    fadeIn(tween(300))) togetherWith
                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 6 } +
                        fadeOut(tween(220)))
            }
        },
        label = "auth_mode_transition"
    ) { isRegistrationVisible ->
        if (isRegistrationVisible) {
            SuperUserPreLoginRegistrationScreen(
                isLoading = isLoading,
                errorMessage = errorMessage,
                isDark = isDark,
                onBack = {
                    if (!isLoading) {
                        errorMessage = null
                        showRegistrationForm = false
                    }
                },
                onSubmit = { draft ->
                    launchGoogleSignInFlow(pendingReg = draft, preferBrowserOAuth = false)
                },
                onSubmitViaBrowser = { draft ->
                    launchGoogleSignInFlow(pendingReg = draft, preferBrowserOAuth = true)
                }
            )
            return@AnimatedContent
        }

        // Prevent accidental app exit while initial Google Sign-In is in progress or while Sign Up card is expanded
        BackHandler(enabled = isLoading || showSignUpCard) {
            if (!isLoading && showSignUpCard) {
                showSignUpCard = false
            }
        }

        val scrollState = rememberScrollState()
        BindScrollPerformanceGate(scrollState)

        // Smooth staggered entrance choreography
        val emblemScale = remember { Animatable(0.76f) }
        val emblemAlpha = remember { Animatable(0f) }
        val headlineProgress = remember { Animatable(0f) }
        val buttonProgress = remember { Animatable(0f) }
        val footerProgress = remember { Animatable(0f) }
        val entranceEasing = remember { CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f) }

        LaunchedEffect(Unit) {
            launch {
                emblemAlpha.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
            }
            launch {
                emblemScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                )
            }
            launch {
                delay(90L)
                headlineProgress.animateTo(1f, tween(durationMillis = 420, easing = entranceEasing))
            }
            launch {
                delay(170L)
                buttonProgress.animateTo(1f, tween(durationMillis = 440, easing = entranceEasing))
            }
            launch {
                delay(240L)
                footerProgress.animateTo(1f, tween(durationMillis = 380, easing = entranceEasing))
            }
        }

        val emblemPulseTransition = rememberInfiniteTransition(label = "auth_emblem_pulse")
        val emblemBreathe by emblemPulseTransition.animateFloat(
            initialValue = 0.985f,
            targetValue = 1.028f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "auth_emblem_breathe"
        )
        val haloWave by emblemPulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "auth_emblem_halo_wave"
        )

        val googleButtonInteraction = remember { MutableInteractionSource() }
        val isGoogleButtonPressed by googleButtonInteraction.collectIsPressedAsState()
        val googleButtonScale by animateFloatAsState(
            targetValue = if (isGoogleButtonPressed) 0.972f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "google_button_press_scale"
        )
        val slideOffsetPx = with(LocalDensity.current) { 20.dp.toPx() }

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                AuthAuroraLedgerBackdrop(
                    isDark = isDark,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .verticalScroll(
                            state = scrollState,
                            flingBehavior = rememberSmoothVerticalFlingBehavior()
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 26.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Rounded-square emerald app emblem with soft luminous halo & spring entrance
                        Box(
                            modifier = Modifier
                                .size(156.dp)
                                .graphicsLayer {
                                    val s = emblemScale.value * emblemBreathe
                                    scaleX = s
                                    scaleY = s
                                    alpha = emblemAlpha.value
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val baseRadius = size.minDimension * 0.36f
                                val maxRadius = size.minDimension * 0.50f
                                val ringRadius = baseRadius + (maxRadius - baseRadius) * haloWave
                                val ringAlpha = (1f - haloWave) * (if (isDark) 0.34f else 0.28f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF34D399).copy(alpha = if (isDark) 0.28f else 0.22f),
                                            Color(0xFFF59E0B).copy(alpha = if (isDark) 0.12f else 0.10f),
                                            Color.Transparent
                                        )
                                    ),
                                    radius = size.minDimension * 0.48f
                                )
                                drawCircle(
                                    color = (if (isDark) Color(0xFF6EE7B7) else Color(0xFF2E8555)).copy(alpha = ringAlpha),
                                    radius = ringRadius,
                                    style = Stroke(width = 1.6.dp.toPx())
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(116.dp)
                                    .shadow(
                                        elevation = 20.dp,
                                        shape = RoundedCornerShape(30.dp),
                                        ambientColor = Color(0xFF0D5C46).copy(alpha = 0.50f),
                                        spotColor = Color(0xFF10B981).copy(alpha = 0.45f)
                                    )
                                    .clip(RoundedCornerShape(30.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                AuthWarmPalette.emeraldGradientStart,
                                                AuthWarmPalette.emeraldGradientEnd
                                            )
                                        )
                                    )
                                    .border(
                                        width = 1.2.dp,
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.45f),
                                                Color.White.copy(alpha = 0.08f)
                                            )
                                        ),
                                        shape = RoundedCornerShape(30.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                LedgerCrestArt(modifier = Modifier.size(74.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.graphicsLayer {
                                alpha = headlineProgress.value
                                translationY = (1f - headlineProgress.value) * slideOffsetPx
                            }
                        ) {
                            Text(
                                text = "Welcome back",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = textPrimary,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "Sign in to continue",
                                style = MaterialTheme.typography.bodyLarge,
                                color = textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(28.dp))

                        if (!errorMessage.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = errorMessage!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }

                        // Primary emerald Google Sign-In button with tactile spring scale & soft glow
                        Button(
                            onClick = { launchGoogleSignInFlow(pendingReg = null) },
                            enabled = !isLoading,
                            interactionSource = googleButtonInteraction,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = Color.White.copy(alpha = if (isDark) 0.22f else 0.35f)
                            ),
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 8.dp,
                                pressedElevation = 2.dp
                            ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AuthWarmPalette.emeraldPrimary,
                                contentColor = Color.White,
                                disabledContainerColor = AuthWarmPalette.emeraldPrimary.copy(alpha = 0.65f),
                                disabledContentColor = Color.White.copy(alpha = 0.85f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .graphicsLayer {
                                    alpha = buttonProgress.value
                                    translationY = (1f - buttonProgress.value) * slideOffsetPx
                                    scaleX = googleButtonScale
                                    scaleY = googleButtonScale
                                }
                                .testTag("google_sign_in_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Menghubungkan akun...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium
                                )
                            } else {
                                GoogleGLogoBadge(modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Masuk dengan Google",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // "Don't have an account? Sign up" toggle link with 48.dp touch target
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.graphicsLayer {
                                alpha = footerProgress.value
                                translationY = (1f - footerProgress.value) * (slideOffsetPx * 0.7f)
                            }
                        ) {
                            Text(
                                text = "Don't have an account?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = textSecondary
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !isLoading) {
                                        showSignUpCard = !showSignUpCard
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .testTag("auth_toggle_signup_link")
                            ) {
                                Text(
                                    text = "Sign up",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accentGreen
                                )
                            }
                        }

                        // Expandable "Otomatis Aktif 7 Hari — Pendaftaran Super User" frosted card
                        AnimatedVisibility(
                            visible = showSignUpCard,
                            enter = fadeIn(tween(260)) + expandVertically(tween(300, easing = FastOutSlowInEasing)),
                            exit = fadeOut(tween(200)) + shrinkVertically(tween(240, easing = FastOutSlowInEasing))
                        ) {
                    Surface(
                        color = cardSurface,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.2.dp, cardBorder),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .testTag("auth_signup_7day_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = sagePillBg,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Otomatis Aktif ${StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS} Hari",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textPrimary
                                    )
                                }
                            }

                            Text(
                                text = "Daftar mandiri sebagai Super User dan langsung dapatkan masa aktif ${StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS} hari setelah verifikasi akun Google.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = textSecondary,
                                textAlign = TextAlign.Center
                            )

                            Button(
                                onClick = {
                                    errorMessage = null
                                    showRegistrationForm = true
                                },
                                enabled = !isLoading,
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AuthWarmPalette.sageTealButton,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("auth_open_super_user_registration_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AdminPanelSettings,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Pendaftaran Super User",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Surface Browser Google OAuth & local offline Master fallback if Credential Manager hit an error
                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { launchGoogleSignInFlow(pendingReg = null, preferBrowserOAuth = true) },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, accentGreen.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("google_browser_sign_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = accentGreen,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Masuk via Browser Google",
                            style = MaterialTheme.typography.labelLarge,
                            color = accentGreen
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank() && onContinueAsMasterSuperUser != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            errorMessage = null
                            lifecycleScope.launch {
                                onBeforeGoogleSignIn()
                                onContinueAsMasterSuperUser()
                            }
                        },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, accentGreen.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("master_super_user_direct_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            tint = accentGreen,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Masuk Super User Utama Offline",
                            style = MaterialTheme.typography.labelLarge,
                            color = accentGreen
                        )
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
private fun SuperUserPreLoginRegistrationScreen(
    isLoading: Boolean,
    errorMessage: String?,
    isDark: Boolean,
    onBack: () -> Unit,
    onSubmit: (PendingSuperUserRegistration) -> Unit,
    onSubmitViaBrowser: (PendingSuperUserRegistration) -> Unit = onSubmit
) {
    var fullName by remember { mutableStateOf("") }
    var googleEmail by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    var storeName by remember { mutableStateOf("") }
    var businessType by remember { mutableStateOf(SUPER_USER_BUSINESS_TYPES.first()) }
    var businessLocation by remember { mutableStateOf("") }
    var fullAddress by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var additionalNotes by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    // Intercept system back gesture so registration returns to login card instead of exiting the app
    BackHandler(enabled = true) {
        if (!isLoading) {
            onBack()
        }
    }

    val scrollState = rememberScrollState()
    BindScrollPerformanceGate(scrollState)

    val pageBg = if (isDark) AuthWarmPalette.bgDarkOuter else Color(0xFFF5FAF7)
    val textPrimary = if (isDark) AuthWarmPalette.darkTextPrimary else AuthWarmPalette.lightTextPrimary
    val textSecondary = if (isDark) AuthWarmPalette.darkTextSecondary else AuthWarmPalette.lightTextSecondary
    val sectionColor = if (isDark) Color(0xFF6EC07A) else AuthWarmPalette.emeraldPrimary
    val bannerBg = if (isDark) AuthWarmPalette.darkSageTint else Color(0xFFEAF1E7)
    val fieldShape = RoundedCornerShape(16.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = sectionColor,
        unfocusedBorderColor = if (isDark) AuthWarmPalette.fieldBorderDark else AuthWarmPalette.fieldBorderLight,
        focusedLabelColor = sectionColor,
        unfocusedLabelColor = textSecondary,
        focusedTextColor = textPrimary,
        unfocusedTextColor = textPrimary,
        focusedLeadingIconColor = sectionColor,
        unfocusedLeadingIconColor = textSecondary,
        focusedTrailingIconColor = textSecondary,
        unfocusedTrailingIconColor = textSecondary
    )

    Scaffold(
        containerColor = pageBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Compact clean top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                IconButton(onClick = onBack, enabled = !isLoading) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali",
                        tint = textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Pendaftaran Super User",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(
                        state = scrollState,
                        flingBehavior = rememberSmoothVerticalFlingBehavior()
                    )
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top sage info banner matching Screenshot 3
                Surface(
                    color = bannerBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = sectionColor,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                        Text(
                            text = "Setelah menekan Daftar, pilih akun Google Anda untuk verifikasi. Akun Super User langsung aktif otomatis selama ${StaffAuthConstants.AUTO_TRIAL_SUPER_USER_DAYS} hari.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = textPrimary
                        )
                    }
                }

                // Section 1: Identitas & Kontak
                Text(
                    text = "Identitas & Kontak",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = sectionColor,
                    modifier = Modifier.padding(top = 4.dp)
                )

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it.take(80); localError = null },
                    label = { Text("Nama Lengkap *") },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_fullname_input")
                )

                OutlinedTextField(
                    value = googleEmail,
                    onValueChange = { googleEmail = it.trim().take(120); localError = null },
                    label = { Text("Email Google *") },
                    leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                    supportingText = {
                        Text(
                            text = "Gunakan email Google yang akan dipakai saat login",
                            color = textSecondary
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_email_input")
                )

                OutlinedTextField(
                    value = whatsapp,
                    onValueChange = { whatsapp = it.take(25); localError = null },
                    label = { Text("Nomor WhatsApp (WA) *") },
                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_wa_input")
                )

                // Section 2: Informasi Usaha
                Text(
                    text = "Informasi Usaha",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = sectionColor,
                    modifier = Modifier.padding(top = 6.dp)
                )

                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it.take(80); localError = null },
                    label = { Text("Nama Usaha / Toko *") },
                    leadingIcon = { Icon(Icons.Rounded.Storefront, contentDescription = null) },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_store_input")
                )

                Text(
                    text = "Bidang / Jenis Usaha",
                    style = MaterialTheme.typography.labelLarge,
                    color = textSecondary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SUPER_USER_BUSINESS_TYPES.forEach { preset ->
                        val selected = businessType.equals(preset, ignoreCase = true)
                        Surface(
                            color = if (selected) {
                                if (isDark) AuthWarmPalette.darkChipSelected else AuthWarmPalette.lightChipSelected
                            } else {
                                Color.Transparent
                            },
                            border = if (selected) null else BorderStroke(
                                1.dp,
                                if (isDark) AuthWarmPalette.fieldBorderDark else AuthWarmPalette.fieldBorderLight
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    businessType = preset
                                    localError = null
                                }
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = textPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = businessType,
                    onValueChange = { businessType = it.take(60); localError = null },
                    label = { Text("Jenis Usaha") },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_business_type_input")
                )

                OutlinedTextField(
                    value = businessLocation,
                    onValueChange = { businessLocation = it.take(80); localError = null },
                    label = { Text("Lokasi Usaha (Kota / Area) *") },
                    leadingIcon = { Icon(Icons.Rounded.LocationOn, contentDescription = null) },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_location_input")
                )

                OutlinedTextField(
                    value = fullAddress,
                    onValueChange = { fullAddress = it.take(180); localError = null },
                    label = { Text("Alamat Lengkap *") },
                    leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    minLines = 2,
                    maxLines = 3,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_address_input")
                )

                // Section 3: Keamanan Akun Super User
                Text(
                    text = "Keamanan Akun Super User",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = sectionColor,
                    modifier = Modifier.padding(top = 6.dp)
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; localError = null },
                    label = { Text("Sandi Super User *") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "Sembunyikan sandi" else "Tampilkan sandi"
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_password_input")
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; localError = null },
                    label = { Text("Konfirmasi Sandi *") },
                    leadingIcon = { Icon(Icons.Rounded.VerifiedUser, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                            Icon(
                                imageVector = if (showConfirmPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showConfirmPassword) "Sembunyikan sandi" else "Tampilkan sandi"
                            )
                        }
                    },
                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_confirm_password_input")
                )

                OutlinedTextField(
                    value = additionalNotes,
                    onValueChange = { additionalNotes = it.take(140) },
                    label = { Text("Catatan Tambahan (Opsional)") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Notes, contentDescription = null) },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pre_reg_notes_input")
                )

                val displayError = localError ?: errorMessage
                if (!displayError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                text = displayError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                fun validateAndBuildDraft(): PendingSuperUserRegistration? {
                    val cleanName = fullName.trim()
                    val cleanEmail = googleEmail.trim().lowercase()
                    val cleanWa = whatsapp.trim()
                    val cleanStore = storeName.trim()
                    val cleanLoc = businessLocation.trim()
                    val cleanAddr = fullAddress.trim()
                    when {
                        cleanName.isEmpty() -> localError = "Nama lengkap wajib diisi."
                        !cleanEmail.contains("@") || cleanEmail.length < 5 ->
                            localError = "Email Google wajib diisi dengan format yang valid."
                        StaffAuthConstants.isMasterGoogleAccount(cleanEmail) ->
                            localError = "Email ini adalah akun Super User Utama — silakan langsung Masuk dengan Google."
                        cleanWa.filter(Char::isDigit).length < 8 ->
                            localError = "Nomor WhatsApp aktif wajib diisi (minimal 8 digit)."
                        cleanStore.isEmpty() -> localError = "Nama usaha / toko wajib diisi."
                        cleanLoc.isEmpty() -> localError = "Lokasi usaha (Kota / Area) wajib diisi."
                        cleanAddr.isEmpty() -> localError = "Alamat lengkap wajib diisi."
                        password.length < 6 -> localError = "Sandi Super User minimal 6 karakter."
                        password != confirmPassword -> localError = "Konfirmasi sandi tidak cocok."
                        else -> {
                            localError = null
                            return PendingSuperUserRegistration(
                                fullName = cleanName,
                                googleEmail = cleanEmail,
                                whatsappNumber = cleanWa,
                                storeName = cleanStore,
                                businessType = businessType.trim().ifBlank { "Kredit Barang" },
                                businessLocation = cleanLoc,
                                fullAddress = cleanAddr,
                                passwordPlain = password,
                                additionalNotes = additionalNotes.trim()
                            )
                        }
                    }
                    return null
                }

                Button(
                    enabled = !isLoading,
                    onClick = {
                        validateAndBuildDraft()?.let(onSubmit)
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuthWarmPalette.emeraldPrimary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("pre_reg_submit_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Memverifikasi Akun Google...")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Daftar & Verifikasi Google",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    OutlinedButton(
                        enabled = !isLoading,
                        onClick = {
                            validateAndBuildDraft()?.let(onSubmitViaBrowser)
                        },
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, sectionColor.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("pre_reg_submit_browser_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = sectionColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Verifikasi via Browser Google",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = sectionColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

/**
 * Crisp 4-color Google "G" emblem inside a white circular badge matching the reference screenshot.
 */
@Composable
private fun GoogleGLogoBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val strokeW = size.minDimension * 0.22f
            val inset = strokeW * 0.65f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            // Red top-left arc
            drawArc(
                color = Color(0xFFEA4335),
                startAngle = -145f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Butt)
            )
            // Yellow left-bottom arc
            drawArc(
                color = Color(0xFFFBBC05),
                startAngle = 135f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Butt)
            )
            // Green bottom arc
            drawArc(
                color = Color(0xFF34A853),
                startAngle = 40f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Butt)
            )
            // Blue right arc + crossbar
            drawArc(
                color = Color(0xFF4285F4),
                startAngle = -12f,
                sweepAngle = 56f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Butt)
            )
            drawLine(
                color = Color(0xFF4285F4),
                start = Offset(size.width * 0.50f, size.height * 0.50f),
                end = Offset(size.width - inset * 0.55f, size.height * 0.50f),
                strokeWidth = strokeW,
                cap = StrokeCap.Butt
            )
        }
    }
}

@Composable
internal fun LedgerCrestArt(modifier: Modifier = Modifier) {
    val ivory = Color(0xFFFDFBF7)
    val mint = Color(0xFFD6F0E4)
    val gold = Color(0xFFF59E0B)
    val emerald = Color(0xFF0D5C46)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Book card
        drawRoundRect(
            color = ivory,
            topLeft = Offset(w * 0.14f, h * 0.1f),
            size = Size(w * 0.66f, h * 0.78f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
        // Book spine
        drawRoundRect(
            color = mint,
            topLeft = Offset(w * 0.14f, h * 0.1f),
            size = Size(w * 0.14f, h * 0.78f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        // Ledger lines
        drawRoundRect(
            color = emerald,
            topLeft = Offset(w * 0.35f, h * 0.27f),
            size = Size(w * 0.34f, h * 0.06f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = emerald,
            topLeft = Offset(w * 0.35f, h * 0.41f),
            size = Size(w * 0.26f, h * 0.06f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = emerald,
            topLeft = Offset(w * 0.35f, h * 0.55f),
            size = Size(w * 0.18f, h * 0.06f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        // Gold seal
        drawCircle(
            color = gold,
            radius = w * 0.19f,
            center = Offset(w * 0.72f, h * 0.72f)
        )
        // Checkmark stroke
        drawLine(
            color = ivory,
            start = Offset(w * 0.64f, h * 0.72f),
            end = Offset(w * 0.70f, h * 0.78f),
            strokeWidth = w * 0.045f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = ivory,
            start = Offset(w * 0.70f, h * 0.78f),
            end = Offset(w * 0.80f, h * 0.66f),
            strokeWidth = w * 0.045f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Rich, luminous emerald-teal & warm gold atmospheric Canvas backdrop for AuthScreen.
 * Fills top and bottom areas with silky drifting aurora waves, bokeh glow orbs, and subtle
 * ledger arc geometry while keeping crisp text legibility across the center card area.
 */
@Composable
private fun AuthAuroraLedgerBackdrop(
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "auth_aurora_backdrop")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auth_aurora_phase"
    )

    val emeraldGlow = if (isDark) Color(0xFF10B981) else Color(0xFF2E8555)
    val mintGlow = if (isDark) Color(0xFF34D399) else Color(0xFF52B788)
    val goldGlow = if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
    val tealGlow = if (isDark) Color(0xFF14B8A6) else Color(0xFF2D6A4F)

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val baseBrush = Brush.verticalGradient(
                colors = if (isDark) {
                    listOf(
                        AuthWarmPalette.bgDarkOuter,
                        AuthWarmPalette.bgDarkCenter,
                        AuthWarmPalette.bgDarkMid,
                        AuthWarmPalette.bgDarkOuter
                    )
                } else {
                    listOf(
                        AuthWarmPalette.bgLightOuter,
                        AuthWarmPalette.bgLightCenter,
                        AuthWarmPalette.bgLightMid,
                        AuthWarmPalette.bgLightOuter
                    )
                }
            )
            val orb1Radius = (w * 0.72f).coerceAtLeast(1f)
            val orb2Radius = (w * 0.52f).coerceAtLeast(1f)
            val orb3Radius = (w * 0.76f).coerceAtLeast(1f)
            val orb4Radius = (w * 0.56f).coerceAtLeast(1f)
            val orb1Brush = Brush.radialGradient(
                colors = listOf(
                    emeraldGlow.copy(alpha = if (isDark) 0.34f else 0.24f),
                    mintGlow.copy(alpha = if (isDark) 0.14f else 0.10f),
                    Color.Transparent
                ),
                center = Offset.Zero,
                radius = orb1Radius
            )
            val orb2Brush = Brush.radialGradient(
                colors = listOf(
                    goldGlow.copy(alpha = if (isDark) 0.20f else 0.16f),
                    Color.Transparent
                ),
                center = Offset.Zero,
                radius = orb2Radius
            )
            val orb3Brush = Brush.radialGradient(
                colors = listOf(
                    tealGlow.copy(alpha = if (isDark) 0.34f else 0.24f),
                    emeraldGlow.copy(alpha = if (isDark) 0.14f else 0.09f),
                    Color.Transparent
                ),
                center = Offset.Zero,
                radius = orb3Radius
            )
            val orb4Brush = Brush.radialGradient(
                colors = listOf(
                    goldGlow.copy(alpha = if (isDark) 0.16f else 0.14f),
                    mintGlow.copy(alpha = if (isDark) 0.12f else 0.08f),
                    Color.Transparent
                ),
                center = Offset.Zero,
                radius = orb4Radius
            )
            val topWaveBrush = Brush.verticalGradient(
                colors = listOf(
                    mintGlow.copy(alpha = if (isDark) 0.14f else 0.16f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = (h * 0.30f).coerceAtLeast(1f)
            )
            val bottomWaveBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    emeraldGlow.copy(alpha = if (isDark) 0.16f else 0.18f)
                ),
                startY = h * 0.72f,
                endY = h.coerceAtLeast(1f)
            )
            val topWavePath = Path()
            val bottomWavePath = Path()
            val stroke12 = Stroke(width = 1.2.dp.toPx())
            val stroke10 = Stroke(width = 1.dp.toPx())
            val arcMintColor = mintGlow.copy(alpha = if (isDark) 0.11f else 0.14f)
            val arcGoldColor = goldGlow.copy(alpha = if (isDark) 0.09f else 0.12f)
            val dotMintColor = mintGlow.copy(alpha = if (isDark) 0.28f else 0.34f)
            val dotGoldColor = goldGlow.copy(alpha = if (isDark) 0.28f else 0.34f)
            val bokehFx = floatArrayOf(0.16f, 0.78f, 0.86f, 0.14f, 0.82f, 0.48f)
            val bokehFy = floatArrayOf(0.16f, 0.12f, 0.26f, 0.78f, 0.85f, 0.90f)
            val bokehR = floatArrayOf(
                5.dp.toPx(), 4.dp.toPx(), 3.dp.toPx(),
                4.dp.toPx(), 5.5.dp.toPx(), 3.5.dp.toPx()
            )
            val bobAmp = 8.dp.toPx()

            onDrawBehind {
                val p = phase
                val driftX = cos(p) * w * 0.045f
                val driftY = sin(p) * h * 0.028f
                val driftAltX = sin(p * 0.7f + 1.1f) * w * 0.055f
                val driftAltY = cos(p * 0.8f + 0.5f) * h * 0.024f

                drawRect(brush = baseBrush)

                val cx1 = w * 0.26f + driftX
                val cy1 = h * 0.13f + driftY
                drawContext.transform.translate(cx1, cy1)
                drawCircle(brush = orb1Brush, radius = orb1Radius, center = Offset.Zero)
                drawContext.transform.translate(-cx1, -cy1)

                val cx2 = w * 0.84f - driftAltX
                val cy2 = h * 0.18f - driftAltY
                drawContext.transform.translate(cx2, cy2)
                drawCircle(brush = orb2Brush, radius = orb2Radius, center = Offset.Zero)
                drawContext.transform.translate(-cx2, -cy2)

                val cx3 = w * 0.74f - driftX
                val cy3 = h * 0.88f - driftY
                drawContext.transform.translate(cx3, cy3)
                drawCircle(brush = orb3Brush, radius = orb3Radius, center = Offset.Zero)
                drawContext.transform.translate(-cx3, -cy3)

                val cx4 = w * 0.18f + driftAltX
                val cy4 = h * 0.84f + driftAltY
                drawContext.transform.translate(cx4, cy4)
                drawCircle(brush = orb4Brush, radius = orb4Radius, center = Offset.Zero)
                drawContext.transform.translate(-cx4, -cy4)

                topWavePath.reset()
                topWavePath.moveTo(0f, h * 0.22f)
                topWavePath.cubicTo(
                    w * 0.30f, h * 0.11f + driftY * 1.4f,
                    w * 0.68f, h * 0.29f - driftAltY * 1.2f,
                    w, h * 0.16f
                )
                topWavePath.lineTo(w, 0f)
                topWavePath.lineTo(0f, 0f)
                topWavePath.close()
                drawPath(path = topWavePath, brush = topWaveBrush)

                bottomWavePath.reset()
                bottomWavePath.moveTo(0f, h * 0.83f)
                bottomWavePath.cubicTo(
                    w * 0.32f, h * 0.73f - driftY * 1.3f,
                    w * 0.72f, h * 0.90f + driftAltY * 1.2f,
                    w, h * 0.78f
                )
                bottomWavePath.lineTo(w, h)
                bottomWavePath.lineTo(0f, h)
                bottomWavePath.close()
                drawPath(path = bottomWavePath, brush = bottomWaveBrush)

                drawCircle(
                    color = arcMintColor,
                    radius = w * 0.62f,
                    center = Offset(w * 0.50f + driftX * 0.4f, -h * 0.04f),
                    style = stroke12
                )
                drawCircle(
                    color = arcGoldColor,
                    radius = w * 0.46f,
                    center = Offset(w * 0.50f - driftAltX * 0.4f, -h * 0.02f),
                    style = stroke10
                )
                drawCircle(
                    color = arcMintColor,
                    radius = w * 0.64f,
                    center = Offset(w * 0.50f - driftX * 0.4f, h * 1.04f),
                    style = stroke12
                )

                for (index in bokehFx.indices) {
                    val bobY = sin(p + index * 1.15f) * bobAmp
                    drawCircle(
                        color = if (index % 2 == 0) dotMintColor else dotGoldColor,
                        radius = bokehR[index],
                        center = Offset(w * bokehFx[index], h * bokehFy[index] + bobY)
                    )
                }
            }
        }
    )
}

