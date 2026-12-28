package ir.codeland.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ir.codeland.app.auth.GoogleAuthManager
import ir.codeland.app.billing.BillingManager
import ir.codeland.app.model.Level
import ir.codeland.app.model.Region
import ir.codeland.app.ui3d.FilamentArchipelagoScene
import ir.codeland.app.viewmodel.CodeLandUiState
import ir.codeland.app.viewmodel.CodeLandViewModel

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: CodeLandViewModel = viewModel()
            val state by vm.uiState.collectAsState()

            val colorScheme = if (state.isDarkTheme) {
                darkColorScheme(
                    primary = Color(0xFF3B82F6),
                    background = Color(0xFF020617),
                    surface = Color(0xFF0F172A)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF2563EB),
                    background = Color(0xFFF8FAFC),
                    surface = Color(0xFFFFFFFF)
                )
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = colorScheme) {
                    CodeLandRoot(state = state, vm = vm)
                }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        androidx.lifecycle.ViewModelProvider(this)
            .get(CodeLandViewModel::class.java)
            .refreshSessionIfNeeded()
    }
}

@Composable
private fun CodeLandRoot(
    state: CodeLandUiState,
    vm: CodeLandViewModel
) {
    when {
        !state.isSessionInitialized -> AuthenticationLoadingScreen()

        !state.hasValidSession || state.accountEmail.isNullOrBlank() ->
            CodeLandAuthenticationScreen(state, vm)

        else -> CodeLandAppScaffold(state, vm)
    }
}

@Composable
private fun AuthenticationLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator()
            Text("در حال بررسی حساب کاربری...")
        }
    }
}

@Composable
private fun CodeLandAuthenticationScreen(
    state: CodeLandUiState,
    vm: CodeLandViewModel
) {
    val canLinkGuest = state.hasValidSession &&
        state.accountEmail.isNullOrBlank() &&
        !state.requiresSignIn

    var isRegistering by remember(state.hasValidSession, state.requiresSignIn) {
        mutableStateOf(canLinkGuest && !state.requiresSignIn)
    }

    var displayName by remember { mutableStateOf(state.displayName) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val googleAuthManager = remember(context) { GoogleAuthManager(context) }
    val coroutineScope = rememberCoroutineScope()
    var isGoogleSignInInProgress by remember { mutableStateOf(false) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFA78BFA),
            onPrimary = Color.White,
            background = Color(0xFF090B24),
            surface = Color(0xFF171B3D),
            onSurface = Color.White,
            surfaceVariant = Color(0xFF282D52),
            onSurfaceVariant = Color(0xFFB7BBD4)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF090B24),
                            Color(0xFF211044),
                            Color(0xFF101A3A)
                        )
                    )
                )
        ) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 65.dp, y = (-55).dp)
                    .size(210.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF8B5CF6).copy(alpha = 0.13f))
            )

            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-65).dp, y = 55.dp)
                    .size(190.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF38BDF8).copy(alpha = 0.10f))
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(20.dp))

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF8B5CF6).copy(alpha = 0.18f),
                    modifier = Modifier.size(76.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        Color(0xFFA78BFA).copy(alpha = 0.45f)
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("🚀", fontSize = 39.sp)
                    }
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    "CODELAND",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 3.sp,
                    color = Color.White
                )

                Text(
                    "سرزمین کد",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFC4B5FD)
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    "یادگیری برنامه‌نویسی، ماجراجویی توست",
                    fontSize = 13.sp,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(26.dp))

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .border(
                            1.dp,
                            Color(0xFF8B5CF6).copy(alpha = 0.35f),
                            RoundedCornerShape(26.dp)
                        ),
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF171B3D)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(15.dp)
                    ) {
                        Text(
                            when {
                                state.requiresSignIn -> "خوش برگشتی!"
                                canLinkGuest && isRegistering -> "حساب خودت را بساز"
                                isRegistering -> "به خانواده CodeLand بپیوند"
                                else -> "ورود به حساب کاربری"
                            },
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )

                        Text(
                            when {
                                state.requiresSignIn ->
                                    "برای ادامه، وارد حساب شخصی خودت شو."
                                canLinkGuest && isRegistering ->
                                    "پیشرفت فعلی تو حفظ می‌شود."
                                isRegistering ->
                                    "حساب بساز و ماجراجویی یادگیری را شروع کن."
                                else ->
                                    "برای ادامه یادگیری وارد حساب خودت شو."
                            },
                            fontSize = 12.sp,
                            color = Color(0xFFB7BBD4)
                        )

                        if (!state.requiresSignIn && !canLinkGuest) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = !isRegistering,
                                    onClick = {
                                        isRegistering = false
                                        localError = null
                                        vm.clearAccountMessage()
                                    },
                                    label = {
                                        Text(
                                            "ورود",
                                            modifier = Modifier.fillMaxWidth(),
                                            textAlign = TextAlign.Center
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                FilterChip(
                                    selected = isRegistering,
                                    onClick = {
                                        isRegistering = true
                                        localError = null
                                        vm.clearAccountMessage()
                                    },
                                    label = {
                                        Text(
                                            "ثبت‌نام",
                                            modifier = Modifier.fillMaxWidth(),
                                            textAlign = TextAlign.Center
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (canLinkGuest && isRegistering) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("✓", color = Color(0xFF34D399), fontSize = 19.sp)
                                    Spacer(Modifier.width(9.dp))
                                    Text(
                                        "پیشرفت حساب مهمان با ساخت حساب شخصی حفظ می‌شود.",
                                        fontSize = 11.sp,
                                        color = Color(0xFFD1FAE5)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val hostActivity = activity
                                if (hostActivity == null) {
                                    localError = "امکان باز کردن ورود Google وجود ندارد."
                                } else if (
                                    !isGoogleSignInInProgress &&
                                    !state.isAccountActionInProgress
                                ) {
                                    coroutineScope.launch {
                                        isGoogleSignInInProgress = true
                                        localError = null
                                        vm.clearAccountMessage()

                                        try {
                                            val result = googleAuthManager.signIn(
                                                activity = hostActivity,
                                                webClientId = context.getString(
                                                    R.string.google_web_client_id
                                                )
                                            )
                                            email = result.email
                                            vm.authenticateWithGoogle(result.idToken, result.email)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            localError = error.message
                                                ?.takeIf { it.isNotBlank() }
                                                ?: "ورود با Google ناموفق بود."
                                        } finally {
                                            isGoogleSignInInProgress = false
                                        }
                                    }
                                }
                            },
                            enabled = !isGoogleSignInInProgress &&
                                !state.isAccountActionInProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF202124)
                            )
                        ) {
                            if (isGoogleSignInInProgress) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF4285F4)
                                )
                            } else {
                                Text(
                                    if (canLinkGuest) {
                                        "ادامه با Google و حفظ پیشرفت"
                                    } else {
                                        "ورود با Google"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        if (state.isGoogleLinkPending) {
                            Text(
                                "برای اتصال حساب Google، رمز عبور حساب CodeLand با همین ایمیل را وارد کن و دکمه ورود را بزن.",
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp
                            )
                        }

                        if (isRegistering && !canLinkGuest && !state.requiresSignIn) {
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = {
                                    displayName = it
                                    localError = null
                                    vm.clearAccountMessage()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("نام نمایشی") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp)
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = {
                                Log.d("CodeLandLogin", "Email input changed; length=${it.length}")
                                email = it
                                localError = null
                                vm.clearAccountMessage()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("آدرس ایمیل") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email
                            ),
                            shape = RoundedCornerShape(14.dp)
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                localError = null
                                vm.clearAccountMessage()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text(
                                    if (isRegistering) "رمز عبور (حداقل ۶ کاراکتر)"
                                    else "رمز عبور"
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = {
                                    showPassword = !showPassword
                                }) {
                                    Icon(
                                        if (showPassword) Icons.Default.VisibilityOff
                                        else Icons.Default.Visibility,
                                        contentDescription = "نمایش رمز عبور"
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password
                            ),
                            shape = RoundedCornerShape(14.dp)
                        )

                        if (isRegistering) {
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    localError = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("تکرار رمز عبور") },
                                singleLine = true,
                                visualTransformation = if (showConfirmPassword) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(onClick = {
                                        showConfirmPassword = !showConfirmPassword
                                    }) {
                                        Icon(
                                            if (showConfirmPassword) Icons.Default.VisibilityOff
                                            else Icons.Default.Visibility,
                                            contentDescription = "نمایش تکرار رمز عبور"
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }

                        localError?.let {
                            Text(
                                it,
                                color = Color(0xFFFCA5A5),
                                fontSize = 12.sp
                            )
                        }

                        state.accountMessage?.let {
                            Text(
                                it,
                                color = if (state.accountMessageIsError) {
                                    Color(0xFFFCA5A5)
                                } else {
                                    Color(0xFF6EE7B7)
                                },
                                fontSize = 12.sp
                            )
                        }

                        Button(
                            onClick = {
                                Log.d("CodeLandLogin", "Purple button tapped; emailLength=${email.length}, registering=$isRegistering")
                                localError = when {
                                    email.isBlank() ->
                                        "آدرس ایمیل را وارد کن"
                                    password.isBlank() ->
                                        "رمز عبور را وارد کن"
                                    isRegistering && password.length < 6 ->
                                        "رمز عبور باید حداقل ۶ کاراکتر باشد"
                                    isRegistering && password != confirmPassword ->
                                        "تکرار رمز عبور مطابقت ندارد"
                                    isRegistering && !canLinkGuest && displayName.isBlank() ->
                                        "نام نمایشی را وارد کن"
                                    else -> null
                                }

                                if (localError == null) {
                                    if (!isRegistering) {
                                        vm.login(email, password)
                                    } else if (canLinkGuest) {
                                        vm.linkGuestAccount(email, password)
                                    } else {
                                        vm.registerAccount(
                                            displayName,
                                            email,
                                            password
                                        )
                                    }
                                }
                            },
                            enabled = !state.isAccountActionInProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF7C3AED),
                                contentColor = Color.White
                            )
                        ) {
                            if (state.isAccountActionInProgress) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(21.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Text(
                                    when {
                                        !isRegistering -> "ورود به CodeLand"
                                        canLinkGuest -> "ساخت حساب و حفظ پیشرفت"
                                        else -> "ایجاد حساب کاربری"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        if (canLinkGuest && !state.requiresSignIn) {
                            TextButton(
                                onClick = {
                                    isRegistering = !isRegistering
                                    localError = null
                                    vm.clearAccountMessage()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (isRegistering) "قبلاً حساب داری؟ ورود"
                                    else "حساب شخصی بساز و پیشرفتت را حفظ کن"
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF252D52)
                        ) {
                            Text(
                                state.backendStatus,
                                modifier = Modifier.padding(11.dp).fillMaxWidth(),
                                fontSize = 10.sp,
                                color = Color(0xFFCBD5E1),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                Text(
                    "LEARN  •  CODE  •  LEVEL UP",
                    fontSize = 10.sp,
                    color = Color(0xFF9CA3AF),
                    letterSpacing = 1.5.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun CodeLandAppScaffold(state: CodeLandUiState, vm: CodeLandViewModel) {
    val levelRank = (state.xp / 100) + 1
    val pageTitle = when (state.selectedTab) {
        1 -> "چالش‌های روزانه"
        2 -> "افتخارات تو"
        3 -> "پروفایل من"
        else -> "نقشه ماجراجویی"
    }

    val pageBackground = if (state.isDarkTheme) {
        Color(0xFF090B24)
    } else {
        Color(0xFFF7F5FF)
    }

    val navigationBackground = if (state.isDarkTheme) {
        Color(0xFF11142F)
    } else {
        Color.White
    }

    Scaffold(
        containerColor = pageBackground,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFF24134D),
                                Color(0xFF352064),
                                Color(0xFF172B55)
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(15.dp),
                    color = Color.White.copy(alpha = 0.13f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("🚀", fontSize = 24.sp)
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "CODELAND",
                        color = Color(0xFFC4B5FD),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        pageTitle,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "سطح $levelRank • سرزمین یادگیری",
                        color = Color(0xFFD8D4F0),
                        fontSize = 10.sp
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        Color(0xFFFBBF24).copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = 11.dp,
                            vertical = 9.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("⚡", fontSize = 15.sp)
                        Text(
                            "${state.xp} XP",
                            color = Color(0xFFFFD978),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = navigationBackground,
                tonalElevation = 12.dp
            ) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = if (state.isDarkTheme) {
                        Color(0xFFD8B4FE)
                    } else {
                        Color(0xFF6D28D9)
                    },
                    indicatorColor = Color(0xFF7C3AED),
                    unselectedIconColor = if (state.isDarkTheme) {
                        Color(0xFF9CA3AF)
                    } else {
                        Color(0xFF77738A)
                    },
                    unselectedTextColor = if (state.isDarkTheme) {
                        Color(0xFF9CA3AF)
                    } else {
                        Color(0xFF77738A)
                    }
                )

                NavigationBarItem(
                    selected = state.selectedTab == 0,
                    onClick = { vm.selectTab(0) },
                    icon = {
                        Icon(Icons.Default.Explore, contentDescription = null)
                    },
                    label = { Text("نقشه", fontSize = 10.sp) },
                    colors = colors
                )

                NavigationBarItem(
                    selected = state.selectedTab == 1,
                    onClick = { vm.selectTab(1) },
                    icon = {
                        Icon(
                            Icons.Default.LocalFireDepartment,
                            contentDescription = null
                        )
                    },
                    label = { Text("روزانه", fontSize = 10.sp) },
                    colors = colors
                )

                NavigationBarItem(
                    selected = state.selectedTab == 2,
                    onClick = { vm.selectTab(2) },
                    icon = {
                        Icon(Icons.Default.EmojiEvents, contentDescription = null)
                    },
                    label = { Text("افتخارات", fontSize = 10.sp) },
                    colors = colors
                )

                NavigationBarItem(
                    selected = state.selectedTab == 3,
                    onClick = { vm.selectTab(3) },
                    icon = {
                        Icon(Icons.Default.Person, contentDescription = null)
                    },
                    label = { Text("پروفایل", fontSize = 10.sp) },
                    colors = colors
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(pageBackground)
        ) {
            when (state.selectedTab) {
                0 -> Map3DScreen(state = state, vm = vm)
                1 -> DailyHubScreen(state = state, vm = vm)
                2 -> AwardsScreen(state = state)
                3 -> ProfileScreen(state = state, vm = vm)
            }

            state.activeLevel?.let { lvl ->
                val region = state.regions.firstOrNull {
                    it.id == lvl.regionId
                }

                LessonAndQuizDialog(
                    region = region,
                    level = lvl,
                    alreadyCompleted = lvl.id in state.completedLevelIds,
                    onDismiss = { vm.closeLevel() },
                    onLevelCompleted = { answers, usedHint, onResult ->
                        vm.completeLevel(lvl, answers, usedHint, onResult)
                    }
                )
            }
        }
    }
}

@Composable
fun Map3DScreen(state: CodeLandUiState, vm: CodeLandViewModel) {
    val context = LocalContext.current
    val activity = context as? Activity
    var cameraResetCounter by remember { mutableIntStateOf(0) }

    val selectedRegion = state.regions.firstOrNull {
        it.id == state.selectedRegionId
    } ?: state.regions.firstOrNull()

    val totalLevels = state.regions.sumOf { it.levels.size }.coerceAtLeast(1)
    val completed = state.completedLevelIds.size
    val progress = (completed.toFloat() / totalLevels).coerceIn(0f, 1f)

    val pageBg = if (state.isDarkTheme) Color(0xFF090B24) else Color(0xFFF6F4FF)
    val panelBg = if (state.isDarkTheme) Color(0xFF171B3D) else Color.White
    val primaryText = if (state.isDarkTheme) Color.White else Color(0xFF211944)
    val secondaryText = if (state.isDarkTheme) Color(0xFFB7BBD4) else Color(0xFF77718D)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "دنیای برنامه‌نویسی تو",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryText
                    )
                    Text(
                        "جزیره بعدی را انتخاب کن و مهارتت را ارتقا بده.",
                        fontSize = 11.sp,
                        color = secondaryText
                    )
                }

                Surface(
                    shape = RoundedCornerShape(15.dp),
                    color = Color(0xFF7C3AED).copy(alpha = 0.14f)
                ) {
                    Text(
                        "🏆 سطح ${(state.xp / 100) + 1}",
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = Color(0xFFC4B5FD)
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = panelBg
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "مسیر یادگیری",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = primaryText
                        )
                        Text(
                            "$completed از $totalLevels مرحله",
                            fontSize = 11.sp,
                            color = secondaryText
                        )
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .clip(CircleShape),
                        color = Color(0xFF8B5CF6),
                        trackColor = Color(0xFF8B5CF6).copy(alpha = 0.17f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${(progress * 100).toInt()}٪ تکمیل شده",
                            fontSize = 11.sp,
                            color = Color(0xFFA78BFA),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "⚡ ${state.xp} XP",
                            fontSize = 11.sp,
                            color = Color(0xFFF59E0B),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF171044),
                                Color(0xFF252064),
                                Color(0xFF103B65)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        Color(0xFF8B5CF6).copy(alpha = 0.35f),
                        RoundedCornerShape(25.dp)
                    )
            ) {
                if (state.regions.isNotEmpty()) {
                    FilamentArchipelagoScene(
                        regions = state.regions,
                        selectedRegionId = state.selectedRegionId,
                        cameraResetTrigger = cameraResetCounter,
                        onIslandTapped = { id -> vm.selectRegion(id) }
                    )
                } else {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xDD151432)
                        ) {
                            Text(
                                "🌌 نقشه سه‌بعدی",
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FilledTonalButton(
                            onClick = { cameraResetCounter++ },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "بازنشانی دوربین",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("نمای کل", fontSize = 10.sp)
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xDD151432)
                    ) {
                        Text(
                            "👆 جزیره‌ها را لمس کن و به ماجراجویی برو",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            color = Color.White,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Text(
                "🏝️ جزیره‌های یادگیری",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryText
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(state.regions) { region ->
                    val selected = region.id == state.selectedRegionId
                    val accent = parseHexColor(region.accentHex)
                    val locked = false

                    Surface(
                        modifier = Modifier.clickable {
                            vm.selectRegion(region.id)
                        },
                        shape = RoundedCornerShape(15.dp),
                        color = if (selected) accent else panelBg,
                        border = if (selected) null else androidx.compose.foundation.BorderStroke(
                            1.dp,
                            accent.copy(alpha = 0.35f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = 13.dp,
                                vertical = 11.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                if (locked) "🔒" else "🏝️",
                                fontSize = 19.sp
                            )
                            Text(
                                region.titleFa,
                                color = if (selected) Color.White else primaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            Text(
                                "${region.levels.size} مرحله",
                                color = if (selected) Color.White.copy(alpha = 0.8f) else secondaryText,
                                fontSize = 9.sp
                            )
                        }
                    }
                }
            }

            if (selectedRegion != null) {
                val accent = parseHexColor(selectedRegion.accentHex)
                val isLocked = false

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = panelBg
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(43.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (isLocked) "🔒" else "🌟",
                                    fontSize = 22.sp
                                )
                            }

                            Spacer(Modifier.width(11.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    selectedRegion.titleFa,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryText
                                )
                                Text(
                                    selectedRegion.titleEn,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = secondaryText
                                )
                            }

                            if (isLocked) {
                                Text(
                                    "PREMIUM",
                                    fontSize = 9.sp,
                                    color = Color(0xFFFBBF24),
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else {
                                Text(
                                    "✓ قابل دسترس",
                                    fontSize = 10.sp,
                                    color = Color(0xFF10B981),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Text(
                            selectedRegion.descriptionFa,
                            fontSize = 12.sp,
                            lineHeight = 20.sp,
                            color = secondaryText
                        )

                        if (selectedRegion.levels.isEmpty()) {
                            Surface(
                                color = accent.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    "🚧 مراحل این جزیره در به‌روزرسانی بعدی منتشر می‌شوند.",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    fontSize = 12.sp,
                                    color = primaryText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            Text(
                                "مراحل این جزیره",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = primaryText
                            )

                            selectedRegion.levels.forEach { level ->
                                val isCompleted = level.id in state.completedLevelIds

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            vm.openLevel(level)
                                        },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isCompleted) {
                                            Color(0xFF10B981).copy(alpha = 0.09f)
                                        } else {
                                            if (state.isDarkTheme) {
                                                Color(0xFF222747)
                                            } else {
                                                Color(0xFFF3F0FF)
                                            }
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(39.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (isCompleted) Color(0xFF059669)
                                                    else accent
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                if (isCompleted) "✓" else "${level.orderIndex}",
                                                color = Color.White,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                level.titleFa,
                                                color = primaryText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "${level.estimatedMinutes} دقیقه • ${level.questions.size} سؤال",
                                                color = secondaryText,
                                                fontSize = 10.sp
                                            )
                                        }

                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                "+${level.xpReward} XP",
                                                fontSize = 10.sp,
                                                color = Color(0xFFF59E0B),
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                if (isCompleted) "تکمیل‌شده" else "شروع درس ←",
                                                fontSize = 9.sp,
                                                color = if (isCompleted) {
                                                    Color(0xFF10B981)
                                                } else {
                                                    secondaryText
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyHubScreen(state: CodeLandUiState, vm: CodeLandViewModel) {
    val context = LocalContext.current
    val isDark = state.isDarkTheme
    val primaryText = if (isDark) Color.White else Color(0xFF211944)
    val secondaryText = if (isDark) Color(0xFFB7BBD4) else Color(0xFF77718D)
    val panelBg = if (isDark) Color(0xFF171B3D) else Color.White

    val dueReviewQuestions = state.reviewItems
        .filter { it.dueAtMillis <= System.currentTimeMillis() }
        .mapNotNull { review ->
            val level = state.regions.asSequence()
                .flatMap { it.levels.asSequence() }
                .firstOrNull { it.id == review.levelId }
            val question = level?.questions?.firstOrNull {
                it.id == review.questionId
            }
            if (level != null && question != null) level to question else null
        }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color(0xFF090B24) else Color(0xFFF6F4FF)),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF7C3AED), Color(0xFF4338CA), Color(0xFF1D4ED8))
                            )
                        )
                        .padding(19.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("🔥  DAILY QUEST", color = Color(0xFFE9D5FF),
                        fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp)
                    Text("چالش امروزت آماده است!", color = Color.White,
                        fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "هر روز یک قدم جلوتر برو، تمرین کن و XP بیشتری بگیر.",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        lineHeight = 20.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.15f)
                        ) {
                            Text(
                                "⚡ ${state.xp} XP",
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            "${state.solvedChallengeIds.size} چالش تکمیل‌شده",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🧠 مرور هوشمند",
                    color = primaryText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "${dueReviewQuestions.size} سؤال آماده مرور",
                    color = secondaryText,
                    fontSize = 11.sp
                )
            }
        }

        if (dueReviewQuestions.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = panelBg)
                ) {
                    Text(
                        text = if (state.reviewItems.isEmpty()) {
                            "هنوز سؤالی برای مرور ثبت نشده است. پاسخ‌های نادرست آزمون‌ها اینجا ذخیره می‌شوند."
                        } else {
                            "مرورهای امروز انجام شده‌اند. ${state.reviewItems.size} سؤال برای روزهای آینده برنامه‌ریزی شده است."
                        },
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        textAlign = TextAlign.Center,
                        color = secondaryText,
                        fontSize = 12.sp,
                        lineHeight = 20.sp
                    )
                }
            }
        }

        items(
            dueReviewQuestions,
            key = { pair -> "${pair.first.id}_${pair.second.id}" }
        ) { pair ->
            val level = pair.first
            val question = pair.second

            var selectedReviewOption by remember(level.id, question.id) {
                mutableStateOf<Int?>(null)
            }
            var isSavingReview by remember(level.id, question.id) {
                mutableStateOf(false)
            }

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = panelBg)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Text(
                        "درس: ${level.titleFa}",
                        color = Color(0xFFA78BFA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        question.questionFa,
                        color = primaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 23.sp
                    )

                    question.optionsFa.forEachIndexed { index, option ->
                        val isChosen = selectedReviewOption == index
                        val isCorrect = index == question.correctIndex

                        val optionColor = when {
                            selectedReviewOption == null ->
                                if (isDark) Color(0xFF414568) else Color(0xFFE2DDF2)
                            isCorrect -> Color(0xFF10B981)
                            isChosen -> Color(0xFFEF4444)
                            else -> if (isDark) Color(0xFF414568) else Color(0xFFE2DDF2)
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.5.dp,
                                    optionColor,
                                    RoundedCornerShape(13.dp)
                                )
                                .clickable(enabled = selectedReviewOption == null) {
                                    selectedReviewOption = index
                                },
                            shape = RoundedCornerShape(13.dp),
                            color = when {
                                selectedReviewOption != null && isCorrect ->
                                    Color(0xFF10B981).copy(alpha = 0.12f)
                                isChosen ->
                                    Color(0xFFEF4444).copy(alpha = 0.10f)
                                else -> Color.Transparent
                            }
                        ) {
                            Text(
                                option,
                                modifier = Modifier.padding(12.dp),
                                color = primaryText,
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (selectedReviewOption != null) {
                        val answeredCorrectly =
                            selectedReviewOption == question.correctIndex

                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = if (answeredCorrectly) {
                                Color(0xFF10B981).copy(alpha = 0.12f)
                            } else {
                                Color(0xFFF59E0B).copy(alpha = 0.12f)
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    if (answeredCorrectly) {
                                        "آفرین! پاسخ درست بود 🎉"
                                    } else {
                                        "پاسخ درست را بررسی کن 💡"
                                    },
                                    color = if (answeredCorrectly) {
                                        Color(0xFF10B981)
                                    } else {
                                        Color(0xFFF59E0B)
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    question.explanationFa,
                                    color = primaryText,
                                    fontSize = 11.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }

                        Button(
                            onClick = {
                                isSavingReview = true
                                vm.recordReviewAnswer(
                                    level.id,
                                    question.id,
                                    answeredCorrectly
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isSavingReview
                        ) {
                            Text(
                                if (isSavingReview) "در حال ثبت..."
                                else "ثبت پاسخ و ادامه"
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🎯 مأموریت‌های روزانه",
                    color = primaryText, fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold)
                Text("${state.dailyChallenges.size} مأموریت",
                    color = secondaryText, fontSize = 11.sp)
            }
        }

        if (state.dailyChallenges.isEmpty()) {
            item {
                Card(shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = panelBg)) {
                    Text(
                        "در حال دریافت چالش‌های جدید...",
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        textAlign = TextAlign.Center,
                        color = secondaryText
                    )
                }
            }
        }

        items(state.dailyChallenges, key = { it.id }) { ch ->
            val alreadySolved = ch.id in state.solvedChallengeIds
            var selectedIdx by remember(alreadySolved) {
                mutableStateOf(if (alreadySolved) ch.correctIndex else null)
            }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = panelBg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = Color(0xFF8B5CF6).copy(alpha = 0.14f)
                        ) {
                            Text(
                                ch.regionId,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                fontSize = 10.sp,
                                color = Color(0xFFA78BFA),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            if (alreadySolved) "✓ تکمیل شد" else "+${ch.xpBonus} XP",
                            color = if (alreadySolved) Color(0xFF10B981) else Color(0xFFF59E0B),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Text(
                        ch.questionFa,
                        color = primaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 23.sp
                    )

                    CodeBlockBox(language = ch.codeLanguage, code = ch.codeSnippet)

                    Text("یک گزینه را انتخاب کن:",
                        color = secondaryText, fontSize = 11.sp)

                    ch.optionsFa.forEachIndexed { idx, opt ->
                        val isChosen = selectedIdx == idx
                        val isRight = idx == ch.correctIndex
                        val borderColor = when {
                            selectedIdx == null -> if (isDark) Color(0xFF414568) else Color(0xFFE2DDF2)
                            isRight -> Color(0xFF10B981)
                            isChosen -> Color(0xFFEF4444)
                            else -> if (isDark) Color(0xFF414568) else Color(0xFFE2DDF2)
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.5.dp, borderColor, RoundedCornerShape(13.dp))
                                .clickable(enabled = selectedIdx == null) {
                                    selectedIdx = idx
                                    if (idx == ch.correctIndex) {
                                        vm.solveDailyChallenge(ch.id, ch.xpBonus)
                                    } else {
                                        vm.playTone(false)
                                    }
                                },
                            shape = RoundedCornerShape(13.dp),
                            color = when {
                                selectedIdx != null && isRight ->
                                    Color(0xFF10B981).copy(alpha = 0.12f)
                                isChosen && !isRight ->
                                    Color(0xFFEF4444).copy(alpha = 0.10f)
                                else -> Color.Transparent
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Text(
                                    when {
                                        selectedIdx != null && isRight -> "✓"
                                        isChosen -> "×"
                                        else -> "${idx + 1}"
                                    },
                                    color = borderColor,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(opt, color = primaryText, fontSize = 12.sp)
                            }
                        }
                    }

                    if (selectedIdx != null) {
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = if (selectedIdx == ch.correctIndex)
                                Color(0xFF10B981).copy(alpha = 0.12f)
                            else Color(0xFFF59E0B).copy(alpha = 0.12f)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    if (selectedIdx == ch.correctIndex) "آفرین! پاسخ درست بود 🎉"
                                    else "پاسخ درست را بررسی کن 💡",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedIdx == ch.correctIndex)
                                        Color(0xFF10B981) else Color(0xFFF59E0B)
                                )
                                Text(ch.explanationFa, color = primaryText,
                                    fontSize = 11.sp, lineHeight = 19.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("💡 نکات طلایی برنامه‌نویسی",
                color = primaryText, fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold)
        }

        if (state.dailyTips.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = panelBg)) {
                    Text("نکته‌های آموزشی به‌زودی نمایش داده می‌شوند.",
                        modifier = Modifier.padding(18.dp), color = secondaryText)
                }
            }
        }

        items(state.dailyTips, key = { it.id }) { tip ->
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = panelBg)
            ) {
                Column(
                    modifier = Modifier.padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF59E0B).copy(alpha = 0.14f)
                        ) {
                            Text("💡", modifier = Modifier.padding(9.dp), fontSize = 19.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(tip.titleFa, fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp, color = primaryText)
                    }
                    Text(tip.tipFa, fontSize = 12.sp,
                        lineHeight = 21.sp, color = secondaryText)
                    CodeBlockBox(language = tip.codeLanguage, code = tip.codeSnippet)
                    OutlinedButton(
                        onClick = { copyToClipboard(context, tip.shareCaptionFa) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("کپی کپشن")
                    }
                }
            }
        }
    }
}

@Composable
fun AwardsScreen(state: CodeLandUiState) {
    val totalLevels = state.regions.sumOf { it.levels.size }.coerceAtLeast(1)
    val totalXp = state.regions.sumOf { r -> r.levels.sumOf { it.xpReward } }.coerceAtLeast(1)
    val progress = (state.xp.toFloat() / totalXp.toFloat()).coerceIn(0f, 1f)
    val completedCount = state.completedLevelIds.size
    val isDark = state.isDarkTheme
    val primaryText = if (isDark) Color.White else Color(0xFF211944)
    val secondaryText = if (isDark) Color(0xFFB7BBD4) else Color(0xFF77718D)
    val panelBg = if (isDark) Color(0xFF171B3D) else Color.White

    val badges = listOf(
        Triple("🚀", "اولین قدم", completedCount > 0),
        Triple("⚡", "شکارچی XP", state.xp >= 100),
        Triple("🔥", "چالش‌گر روز", state.solvedChallengeIds.isNotEmpty()),
        Triple("👑", "کاشف حرفه‌ای", state.isPremiumUnlocked)
    )

    val unlockedCount = badges.count { it.third }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color(0xFF090B24) else Color(0xFFF6F4FF)),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF312E81), Color(0xFF6D28D9), Color(0xFF9333EA))
                            )
                        )
                        .padding(19.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("🏆  YOUR ACHIEVEMENTS",
                        color = Color(0xFFE9D5FF), fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                    Text("مسیر پیشرفت تو", color = Color.White,
                        fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "هر درس کامل‌شده، یک قدم به حرفه‌ای شدن نزدیک‌ترت می‌کند.",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp, lineHeight = 20.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("${state.xp}", color = Color(0xFFFFD978),
                                fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("امتیاز کل XP", color = Color.White.copy(alpha = 0.8f),
                                fontSize = 10.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${(state.xp / 100) + 1}", color = Color.White,
                                fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("سطح فعلی", color = Color.White.copy(alpha = 0.8f),
                                fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = panelBg)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("📚 پیشرفت یادگیری", color = primaryText,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("${(progress * 100).toInt()}٪", color = Color(0xFFA78BFA),
                            fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                        color = Color(0xFF8B5CF6),
                        trackColor = Color(0xFF8B5CF6).copy(alpha = 0.16f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("$completedCount از $totalLevels مرحله",
                            color = secondaryText, fontSize = 11.sp)
                        Text("${state.solvedChallengeIds.size} چالش",
                            color = secondaryText, fontSize = 11.sp)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🎖️ نشان‌های افتخار", color = primaryText,
                    fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                Text("$unlockedCount از ${badges.size} باز شده",
                    color = secondaryText, fontSize = 11.sp)
            }
        }

        items(badges, key = { it.second }) { (icon, title, unlocked) ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (unlocked)
                        Color(0xFFF59E0B).copy(alpha = if (isDark) 0.13f else 0.10f)
                    else panelBg
                ),
                border = if (unlocked) androidx.compose.foundation.BorderStroke(
                    1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f)
                ) else null
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(15.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (unlocked) Color(0xFFF59E0B).copy(alpha = 0.18f)
                        else if (isDark) Color(0xFF282D52) else Color(0xFFF0EDF8)
                    ) {
                        Text(
                            if (unlocked) icon else "🔒",
                            modifier = Modifier.padding(12.dp),
                            fontSize = 23.sp
                        )
                    }
                    Column(modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, color = primaryText,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            when (title) {
                                "اولین قدم" -> "اولین درس خود را کامل کن"
                                "شکارچی XP" -> "۱۰۰ امتیاز XP جمع‌آوری کن"
                                "چالش‌گر روز" -> "یک چالش روزانه را حل کن"
                                else -> "دسترسی به محتوای ویژه را باز کن"
                            },
                            color = secondaryText, fontSize = 10.sp
                        )
                    }
                    Text(
                        if (unlocked) "باز شده ✓" else "قفل",
                        color = if (unlocked) Color(0xFF10B981) else secondaryText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF8B5CF6).copy(alpha = 0.10f)
            ) {
                Text(
                    "✨ به یادگیری ادامه بده؛ نشان‌های جدید در انتظار تو هستند.",
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    color = primaryText,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun ProfileScreen(state: CodeLandUiState, vm: CodeLandViewModel) {
    var selectedSection by remember { mutableStateOf("profile") }

    val primaryText = if (state.isDarkTheme) Color.White else Color(0xFF211944)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (state.isDarkTheme) Color(0xFF090B24) else Color(0xFFF6F4FF)
            )
            .padding(horizontal = 15.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF312E81), Color(0xFF7C3AED))
                        )
                    )
                    .padding(15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.size(45.dp),
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.15f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("👨‍🚀", fontSize = 25.sp)
                    }
                }

                Spacer(Modifier.width(11.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        state.displayName.ifBlank { "کدنویس ماجراجو" },
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        state.accountEmail ?: "حساب کاربری CodeLand",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 10.sp
                    )
                }

                Text(
                    "سطح ${(state.xp / 100) + 1}",
                    color = Color(0xFFFFD978),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedSection == "profile",
                    onClick = { selectedSection = "profile" },
                    label = { Text("پروفایل", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Person, contentDescription = null)
                    }
                )
            }
            item {
                FilterChip(
                    selected = selectedSection == "account",
                    onClick = { selectedSection = "account" },
                    label = { Text("حساب", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.AccountCircle, contentDescription = null)
                    }
                )
            }
            item {
                FilterChip(
                    selected = selectedSection == "settings",
                    onClick = { selectedSection = "settings" },
                    label = { Text("تنظیمات", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Settings, contentDescription = null)
                    }
                )
            }
            item {
                FilterChip(
                    selected = selectedSection == "store",
                    onClick = { selectedSection = "store" },
                    label = { Text("فروشگاه", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Star, contentDescription = null)
                    }
                )
            }
            item {
                FilterChip(
                    selected = selectedSection == "about",
                    onClick = { selectedSection = "about" },
                    label = { Text("درباره", fontSize = 11.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Info, contentDescription = null)
                    }
                )
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (selectedSection) {
                "profile" -> UserProfileSection(state)
                "account" -> ProfileAccountSection(state, vm)
                "settings" -> ProfileSettingsSection(state, vm)
                "store" -> ProfileStoreSection(state, vm)
                "about" -> ProfileAboutSection(state)
            }
        }
    }
}

@Composable
private fun UserProfileSection(state: CodeLandUiState) {
    val totalLevels = state.regions.sumOf { it.levels.size }.coerceAtLeast(1)
    val completedCount = state.completedLevelIds.size
    val progress = (completedCount.toFloat() / totalLevels).coerceIn(0f, 1f)
    val levelRank = (state.xp / 100) + 1
    val isDark = state.isDarkTheme

    val panelBg = if (isDark) Color(0xFF171B3D) else Color.White
    val primaryText = if (isDark) Color.White else Color(0xFF211944)
    val secondaryText = if (isDark) Color(0xFFB7BBD4) else Color(0xFF77718D)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF312E81),
                                Color(0xFF6D28D9),
                                Color(0xFF4338CA)
                            )
                        )
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(62.dp),
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.16f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("🚀", fontSize = 34.sp)
                        }
                    }

                    Spacer(Modifier.width(13.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            state.displayName.ifBlank { "کدنویس ماجراجو" },
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        Text(
                            "سطح یادگیری $levelRank",
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 12.sp
                        )
                        Text(
                            if (state.accountEmail.isNullOrBlank()) {
                                "حساب مهمان"
                            } else {
                                state.accountEmail.orEmpty()
                            },
                            color = Color(0xFFD8B4FE),
                            fontSize = 10.sp
                        )
                    }
                }

                Divider(color = Color.White.copy(alpha = 0.18f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "⚡ ${state.xp} XP",
                        color = Color(0xFFFFD978),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                    Text(
                        "🔥 ${state.streakDays} روز متوالی",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Text(
            "آمار یادگیری",
            color = primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            listOf(
                Triple("⚡", "${state.xp}", "امتیاز XP"),
                Triple("🔥", "${state.streakDays}", "روز متوالی"),
                Triple("❤️", if (state.unlimitedHearts) "∞" else "${state.hearts}", "قلب‌ها")
            ).forEach { (icon, value, label) ->
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(17.dp),
                    colors = CardDefaults.cardColors(containerColor = panelBg)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp, horizontal = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(icon, fontSize = 21.sp)
                        Text(
                            value,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = primaryText
                        )
                        Text(
                            label,
                            fontSize = 9.sp,
                            color = secondaryText
                        )
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(19.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "🎯 پیشرفت یادگیری",
                        color = primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        "${(progress * 100).toInt()}٪",
                        color = Color(0xFFA78BFA),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(CircleShape),
                    color = Color(0xFF8B5CF6),
                    trackColor = Color(0xFF8B5CF6).copy(alpha = 0.15f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "$completedCount از $totalLevels مرحله تکمیل شده",
                        color = secondaryText,
                        fontSize = 10.sp
                    )
                    Text(
                        "سطح $levelRank",
                        color = secondaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(19.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (state.isPremiumUnlocked) {
                    Color(0xFF10B981).copy(alpha = 0.10f)
                } else {
                    panelBg
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("👑", fontSize = 24.sp)
                    Column {
                        Text(
                            when {
                                state.isPro -> "اشتراک حرفه‌ای فعال"
                                state.isPremiumUnlocked -> "بسته پریمیوم فعال"
                                else -> "عضویت رایگان"
                            },
                            color = primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                        Text(
                            when {
                                state.isPro -> "دسترسی حرفه‌ای از سرور تأیید شده است."
                                state.isPremiumUnlocked -> "جزایر ویژه برای این حساب فعال هستند."
                                else -> "برای باز کردن محتوای ویژه آماده شو."
                            },
                            color = secondaryText,
                            fontSize = 10.sp
                        )
                    }
                }

                if (state.isAdFree) {
                    Text(
                        "✓ تبلیغات برای این حساب غیرفعال است.",
                        fontSize = 10.sp,
                        color = Color(0xFF10B981)
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(17.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🌟", fontSize = 23.sp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "به مسیر یادگیری ادامه بده!",
                        color = primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        "هر تمرین تو را به هدف نزدیک‌تر می‌کند.",
                        color = secondaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ProfileAccountSection(
    state: CodeLandUiState,
    vm: CodeLandViewModel
) {
    val isPersonalAccount = !state.accountEmail.isNullOrBlank()
    val canLinkGuest = state.hasValidSession &&
        !isPersonalAccount &&
        !state.requiresSignIn

    var showLogin by remember { mutableStateOf(!canLinkGuest) }
    var showRegistration by remember { mutableStateOf(false) }
    var displayName by remember { mutableStateOf(state.displayName) }
    var email by remember { mutableStateOf(state.accountEmail.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val googleAuthManager = remember(context) { GoogleAuthManager(context) }
    val coroutineScope = rememberCoroutineScope()
    var isGoogleLinkInProgress by remember { mutableStateOf(false) }

    LaunchedEffect(canLinkGuest, state.requiresSignIn) {
        if (state.requiresSignIn) {
            showLogin = true
        } else if (canLinkGuest) {
            showLogin = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "وضعیت حساب کاربری",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )

                val accountStatus = when {
                    isPersonalAccount -> "حساب شخصی متصل است"
                    state.requiresSignIn -> "برای ادامه باید وارد حساب شوی"
                    state.hasValidSession -> "در حال استفاده از حساب مهمان"
                    else -> "نشست آنلاین هنوز برقرار نشده است"
                }

                Text(
                    accountStatus,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                if (isPersonalAccount) {
                    Text(
                        state.accountEmail.orEmpty(),
                        fontSize = 13.sp
                    )
                }

                Text(
                    state.backendStatus,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.accountMessage?.let { message ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Text(
                    text = message,
                    modifier = Modifier.padding(14.dp),
                    color = if (state.accountMessageIsError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    fontSize = 13.sp
                )
            }
        }

        if (isPersonalAccount) {
            Text(
                "حساب شخصی تو به این دستگاه متصل است.",
                fontSize = 13.sp
            )

            if (state.googleLinked) {
                Text(
                    "حساب Google به این حساب متصل است.",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            } else {
                Button(
                    onClick = {
                        val hostActivity = activity
                        if (hostActivity == null) {
                            localError = "امکان باز کردن ورود Google وجود ندارد."
                        } else if (
                            !isGoogleLinkInProgress &&
                            !state.isAccountActionInProgress
                        ) {
                            coroutineScope.launch {
                                isGoogleLinkInProgress = true
                                localError = null
                                vm.clearAccountMessage()

                                try {
                                    val result = googleAuthManager.signIn(
                                        activity = hostActivity,
                                        webClientId = context.getString(
                                            R.string.google_web_client_id
                                        )
                                    )
                                    vm.linkGoogleToCurrentAccount(
                                        idToken = result.idToken,
                                        googleEmail = result.email
                                    )
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    localError = error.message
                                        ?.takeIf { it.isNotBlank() }
                                        ?: "اتصال حساب Google ناموفق بود."
                                } finally {
                                    isGoogleLinkInProgress = false
                                }
                            }
                        }
                    },
                    enabled = !isGoogleLinkInProgress &&
                        !state.isAccountActionInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isGoogleLinkInProgress ||
                        state.isAccountActionInProgress
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("اتصال حساب Google")
                    }
                }
            }

            localError?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp
                )
            }

            Button(
                onClick = { vm.logout() },
                enabled = !state.isAccountActionInProgress,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isAccountActionInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("خروج از حساب")
                }
            }
        } else if (canLinkGuest && !showLogin) {
            Text(
                "با ساخت حساب، همین حساب مهمان به حساب شخصی تبدیل می‌شود. " +
                    "شناسه کاربر و پیشرفت ثبت‌شده آن در سرور حفظ خواهد شد.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    localError = null
                    vm.clearAccountMessage()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("ایمیل") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email
                )
            )

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    localError = null
                    vm.clearAccountMessage()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("رمز عبور (حداقل ۶ کاراکتر)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password
                )
            )

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    localError = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("تکرار رمز عبور") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password
                )
            )

            localError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }

            Button(
                onClick = {
                    when {
                        password.length < 6 ->
                            localError = "رمز عبور باید حداقل ۶ کاراکتر باشد"
                        password != confirmPassword ->
                            localError = "تکرار رمز عبور مطابقت ندارد"
                        email.isBlank() ->
                            localError = "ایمیل را وارد کن"
                        else -> {
                            localError = null
                            vm.linkGuestAccount(email, password)
                        }
                    }
                },
                enabled = !state.isAccountActionInProgress,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isAccountActionInProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("ساخت حساب و حفظ پیشرفت")
                }
            }

            TextButton(
                onClick = {
                    showLogin = true
                    localError = null
                    vm.clearAccountMessage()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("قبلاً حساب ساخته‌ام؛ ورود")
            }
        } else {
            if (state.requiresSignIn) {
                Text(
                    "این دستگاه قبلاً به یک حساب شخصی متصل شده است. " +
                        "برای ادامه، با ایمیل و رمز عبور همان حساب وارد شو.",
                    fontSize = 13.sp
                )
            } else if (!state.hasValidSession) {
                Text(
                    "برای استفاده از حساب شخصی، وارد شو یا حساب جدید بساز. " +
                        "پیشرفت محلی این دستگاه هنگام ثبت‌نام حفظ می‌شود.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (showRegistration && !state.requiresSignIn && !canLinkGuest) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = {
                        displayName = it
                        localError = null
                        vm.clearAccountMessage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("نام نمایشی") },
                    singleLine = true
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        localError = null
                        vm.clearAccountMessage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("ایمیل") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email
                    )
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        localError = null
                        vm.clearAccountMessage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("رمز عبور (حداقل ۶ کاراکتر)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    )
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        localError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("تکرار رمز عبور") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    )
                )

                localError?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = {
                        when {
                            displayName.isBlank() ->
                                localError = "نام نمایشی را وارد کن"
                            email.isBlank() ->
                                localError = "ایمیل را وارد کن"
                            password.length < 6 ->
                                localError = "رمز عبور باید حداقل ۶ کاراکتر باشد"
                            password != confirmPassword ->
                                localError = "تکرار رمز عبور مطابقت ندارد"
                            else -> {
                                localError = null
                                vm.registerAccount(displayName, email, password)
                            }
                        }
                    },
                    enabled = !state.isAccountActionInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isAccountActionInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("ثبت‌نام و ساخت حساب")
                    }
                }

                TextButton(
                    onClick = {
                        showRegistration = false
                        password = ""
                        confirmPassword = ""
                        localError = null
                        vm.clearAccountMessage()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("قبلاً حساب ساخته‌ام؛ ورود")
                }
            } else {
                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        localError = null
                        vm.clearAccountMessage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("ایمیل") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email
                    )
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        localError = null
                        vm.clearAccountMessage()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("رمز عبور") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    )
                )

                localError?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = {
                        if (email.isBlank() || password.isBlank()) {
                            localError = "ایمیل و رمز عبور را وارد کن"
                        } else {
                            localError = null
                            vm.login(email, password)
                        }
                    },
                    enabled = !state.isAccountActionInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isAccountActionInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("ورود به حساب کاربری")
                    }
                }

                if (canLinkGuest) {
                    TextButton(
                        onClick = {
                            showLogin = false
                            showRegistration = false
                            password = ""
                            confirmPassword = ""
                            localError = null
                            vm.clearAccountMessage()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("ساخت حساب با حفظ حساب مهمان")
                    }
                } else if (!state.requiresSignIn) {
                    TextButton(
                        onClick = {
                            showRegistration = true
                            localError = null
                            vm.clearAccountMessage()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("حساب نداری؟ ثبت‌نام کن")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSettingsSection(state: CodeLandUiState, vm: CodeLandViewModel) {
    var showResetDialog by remember { mutableStateOf(false) }
    val isDark = state.isDarkTheme
    val primaryText = if (isDark) Color.White else Color(0xFF211944)
    val secondaryText = if (isDark) Color(0xFFB7BBD4) else Color(0xFF77718D)
    val panelBg = if (isDark) Color(0xFF171B3D) else Color.White

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "تنظیمات برنامه",
            color = primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 17.sp
        )

        Text(
            "CodeLand را مطابق سلیقه خودت تنظیم کن.",
            color = secondaryText,
            fontSize = 11.sp
        )

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF8B5CF6).copy(alpha = 0.15f)
                    ) {
                        Text("🎨", modifier = Modifier.padding(9.dp), fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("ظاهر برنامه", color = primaryText,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("انتخاب حالت نمایش", color = secondaryText, fontSize = 10.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("حالت تاریک", color = primaryText,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(
                            if (isDark) "ظاهر تیره فعال است" else "ظاهر روشن فعال است",
                            color = secondaryText, fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = state.isDarkTheme,
                        onCheckedChange = { vm.toggleTheme() }
                    )
                }

                HorizontalDivider(color = secondaryText.copy(alpha = 0.18f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("افکت‌های صوتی", color = primaryText,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(
                            if (state.soundEnabled) "صداهای برنامه فعال هستند"
                            else "صداهای برنامه غیرفعال هستند",
                            color = secondaryText, fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = state.soundEnabled,
                        onCheckedChange = { vm.toggleSound() }
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.15f)
                    ) {
                        Text("💾", modifier = Modifier.padding(9.dp), fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("اطلاعات یادگیری", color = primaryText,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("مدیریت پیشرفت ذخیره‌شده روی دستگاه",
                            color = secondaryText, fontSize = 10.sp)
                    }
                }

                Text(
                    "بازنشانی فقط امتیازها و درس‌های تکمیل‌شده محلی این حساب را پاک می‌کند. " +
                        "اطلاعات حساب و خریدهای تأییدشده سرور حذف نمی‌شوند.",
                    color = secondaryText,
                    fontSize = 11.sp,
                    lineHeight = 19.sp
                )

                OutlinedButton(
                    onClick = { showResetDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFFEF4444)
                    )
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null)
                    Spacer(Modifier.width(7.dp))
                    Text("بازنشانی پیشرفت محلی")
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF8B5CF6).copy(alpha = 0.10f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🔒", fontSize = 19.sp)
                Spacer(Modifier.width(9.dp))
                Text(
                    "تنظیمات این صفحه روی حساب و تجربه همین دستگاه اعمال می‌شوند.",
                    color = primaryText,
                    fontSize = 10.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = {
                Text("بازنشانی پیشرفت محلی؟", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "امتیازها و درس‌های تکمیل‌شده ذخیره‌شده روی این دستگاه پاک می‌شوند. " +
                        "اطلاعات حساب و خریدهای سرور حذف نمی‌شوند."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetProgress()
                    showResetDialog = false
                }) {
                    Text("بازنشانی", color = Color(0xFFEF4444))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("انصراف")
                }
            }
        )
    }
}

@Composable
private fun ProfileStoreSection(state: CodeLandUiState, vm: CodeLandViewModel) {
    val isDark = state.isDarkTheme
    val primaryText = if (isDark) Color.White else Color(0xFF211944)
    val secondaryText = if (isDark) Color(0xFFB7BBD4) else Color(0xFF77718D)
    val panelBg = if (isDark) Color(0xFF171B3D) else Color.White

    val regions = listOf(
        "جزیره HTML",
        "دشت CSS",
        "کوه‌های JavaScript",
        "جنگل React",
        "دره Kotlin و Android",
        "بندر Git و ابزارها"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(shape = RoundedCornerShape(24.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(panelBg)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("🎓", fontSize = 42.sp)
                Text(
                    "تمام مسیرهای یادگیری رایگان هستند",
                    color = primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 19.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    "به تمام جزیره‌ها، درس‌ها و تمرین‌های CodeLand دسترسی داشته باش.",
                    color = secondaryText,
                    fontSize = 12.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.12f)
                ) {
                    Text(
                        "✓ بدون نیاز به پرداخت یا اشتراک",
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp),
                        color = Color(0xFF10B981),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Text(
            "جزیره‌های آموزشی",
            color = primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 17.sp
        )

        regions.forEach { region ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = panelBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🏝️", fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        region,
                        modifier = Modifier.weight(1f),
                        color = primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        "رایگان",
                        color = Color(0xFF10B981),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileAboutSection(state: CodeLandUiState) {
    val isDark = state.isDarkTheme
    val primaryText = if (isDark) Color.White else Color(0xFF211944)
    val secondaryText = if (isDark) Color(0xFFB7BBD4) else Color(0xFF77718D)
    val panelBg = if (isDark) Color(0xFF171B3D) else Color.White

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF312E81), Color(0xFF7C3AED))
                        )
                    )
                    .padding(19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("🚀", fontSize = 39.sp)
                Text(
                    "CODELAND",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 3.sp,
                    fontSize = 22.sp
                )
                Text(
                    "سرزمین یادگیری برنامه‌نویسی",
                    color = Color(0xFFE9D5FF),
                    fontSize = 12.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Text(
                        "نسخه 2.0.0-filament",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            "وضعیت سرویس‌ها",
            color = primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp
        )

        Card(
            shape = RoundedCornerShape(19.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = (if (state.isBackendOnline) Color(0xFF10B981)
                            else Color(0xFFF59E0B)).copy(alpha = 0.14f)
                        ) {
                            Box(
                                modifier = Modifier.size(37.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Cloud,
                                    contentDescription = null,
                                    tint = if (state.isBackendOnline) {
                                        Color(0xFF10B981)
                                    } else {
                                        Color(0xFFF59E0B)
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                "اتصال به سرور",
                                color = primaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                if (state.isBackendOnline) "اتصال برقرار است"
                                else "اتصال تأیید نشده است",
                                color = secondaryText,
                                fontSize = 10.sp
                            )
                        }
                    }

                    Text(
                        if (state.isBackendOnline) "متصل ✓" else "آفلاین",
                        color = if (state.isBackendOnline) Color(0xFF10B981)
                        else Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }

                HorizontalDivider(color = secondaryText.copy(alpha = 0.18f))

                Text(
                    "جزئیات آخرین وضعیت",
                    color = primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                Text(
                    state.backendStatus,
                    color = secondaryText,
                    fontSize = 11.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Text(
            "مشخصات برنامه",
            color = primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp
        )

        Card(
            shape = RoundedCornerShape(19.dp),
            colors = CardDefaults.cardColors(containerColor = panelBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                listOf(
                    "📱" to ("نام برنامه" to "CodeLand — سرزمین کد"),
                    "📦" to ("شناسه برنامه" to "ir.codeland.app"),
                    "🎮" to ("موتور سه‌بعدی" to "Filament / SceneView"),
                    "🎨" to ("رابط کاربری" to "Jetpack Compose"),
                    "🔐" to ("مدیریت حساب" to "احراز هویت سرور")
                ).forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.first, fontSize = 18.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            item.second.first,
                            color = secondaryText,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            item.second.second,
                            color = primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }
                    if (index < 4) {
                        HorizontalDivider(color = secondaryText.copy(alpha = 0.12f))
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF8B5CF6).copy(alpha = 0.10f)
        ) {
            Text(
                "💜 با CodeLand یاد بگیر، تمرین کن و مهارت‌های برنامه‌نویسی خودت را ارتقا بده.",
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                color = primaryText,
                textAlign = TextAlign.Center,
                fontSize = 11.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonAndQuizDialog(
    region: Region?,
    level: Level,
    alreadyCompleted: Boolean,
    onDismiss: () -> Unit,
    onLevelCompleted: (answers: List<Int>, usedHint: Boolean, onResult: (ir.codeland.app.viewmodel.LevelCompletionOutcome) -> Unit) -> Unit
) {
    var quizStarted by remember { mutableStateOf(false) }
    var qIndex by remember { mutableIntStateOf(0) }
    var selectedOption by remember { mutableStateOf<Int?>(null) }
    var showHint by remember { mutableStateOf(false) }
    var hasUsedHint by remember { mutableStateOf(false) }
    var correctCount by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submissionError by remember { mutableStateOf<String?>(null) }
    var completionOutcome by remember { mutableStateOf<ir.codeland.app.viewmodel.LevelCompletionOutcome?>(null) }
    val selectedAnswers = remember { mutableStateListOf<Int>() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(level.lesson.titleFa, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "بستن")
                        }
                    }
                )
            }
        ) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!quizStarted) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = "خلاصه: ${level.lesson.summaryFa}",
                            modifier = Modifier.padding(12.dp),
                            fontSize = 13.sp
                        )
                    }
                    Text(level.lesson.bodyFa, fontSize = 14.sp, lineHeight = 24.sp)
                    CodeBlockBox(language = level.lesson.codeLanguage, code = level.lesson.codeSnippet)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "💡 نکته کلیدی: ${level.lesson.keyTakeawayFa}",
                            modifier = Modifier.padding(12.dp),
                            fontSize = 13.sp
                        )
                    }
                    Button(
                        onClick = { quizStarted = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("شروع آزمون (${level.questions.size} سوال)")
                    }
                } else if (!finished) {
                    val q = level.questions[qIndex]
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("سوال ${qIndex + 1} از ${level.questions.size}", fontSize = 12.sp)
                        TextButton(onClick = {
                            showHint = !showHint
                            hasUsedHint = true
                        }) {
                            Text("💡 راهنما", fontSize = 12.sp)
                        }
                    }
                    if (showHint) {
                        Text(q.hintFa, fontSize = 12.sp, color = Color(0xFFF59E0B))
                    }
                    Text(q.questionFa, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    submissionError?.let { message ->
                        Text(message, color = Color(0xFFEF4444), fontSize = 12.sp)
                    }

                    q.optionsFa.forEachIndexed { idx, opt ->
                        val isChosen = selectedOption == idx
                        val isRight = idx == q.correctIndex
                        val borderColor = when {
                            selectedOption == null -> MaterialTheme.colorScheme.outlineVariant
                            isRight -> Color(0xFF10B981)
                            isChosen -> Color(0xFFEF4444)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.5.dp, borderColor, RoundedCornerShape(14.dp))
                                .clickable(enabled = selectedOption == null) {
                                    selectedOption = idx
                                    selectedAnswers.add(idx)
                                    if (idx == q.correctIndex) correctCount++
                                },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(opt, modifier = Modifier.padding(12.dp), fontSize = 13.sp)
                        }
                    }

                    if (selectedOption != null) {
                        Text(q.explanationFa, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Button(
                            onClick = {
                                submissionError = null
                                if (qIndex + 1 < level.questions.size) {
                                    qIndex++
                                    selectedOption = null
                                    showHint = false
                                } else {
                                    isSubmitting = true
                                    onLevelCompleted(selectedAnswers.toList(), hasUsedHint) { result ->
                                        isSubmitting = false
                                        if (result.passed) {
                                            completionOutcome = result
                                            finished = true
                                        } else {
                                            submissionError = result.message ?: "آزمون را دوباره بررسی کن."
                                            qIndex = 0
                                            selectedOption = null
                                            selectedAnswers.clear()
                                            correctCount = 0
                                            showHint = false
                                            hasUsedHint = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isSubmitting
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(if (qIndex + 1 < level.questions.size) "سوال بعدی" else "ثبت نتیجه آزمون")
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("🎉", fontSize = 48.sp)
                        Text("مرحله با موفقیت تکمیل شد!", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text("پاسخ‌های صحیح: $correctCount از ${level.questions.size}")
                        Text(
                            text = when {
                                alreadyCompleted -> "این مرحله قبلاً تکمیل شده است."
                                completionOutcome?.savedOffline == true -> "+${completionOutcome?.xpEarned ?: level.xpReward} XP روی دستگاه ذخیره شد."
                                else -> "+${completionOutcome?.xpEarned ?: 0} XP در سرور ثبت شد."
                            },
                            color = Color(0xFFF59E0B),
                            fontWeight = FontWeight.Bold
                        )
                        if (completionOutcome?.savedOffline == true) {
                            Text(
                                "اتصال سرور در دسترس نبود؛ پیشرفت فعلاً فقط روی این دستگاه ذخیره شده است.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        Button(onClick = onDismiss) {
                            Text("بازگشت به نقشه ۳بعدی")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CodeBlockBox(language: String, code: String) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF020617)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0F172A))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(language.uppercase(), color = Color(0xFF94A3B8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                Text(
                    text = "کپی کد",
                    color = Color(0xFF38BDF8),
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { copyToClipboard(context, code) }
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = code,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                    color = Color(0xFF6EE7B7),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
            }
        }
    }
}

private fun parseHexColor(hex: String): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF3B82F6))
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("CodeLand", text))
    Toast.makeText(context, "در حافظه کپی شد", Toast.LENGTH_SHORT).show()
}
