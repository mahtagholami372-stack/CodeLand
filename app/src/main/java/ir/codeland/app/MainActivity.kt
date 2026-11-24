package ir.codeland.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.codeland.app.billing.BillingManager
import ir.codeland.app.model.Level
import ir.codeland.app.model.Region
import ir.codeland.app.ui3d.FilamentArchipelagoScene
import ir.codeland.app.viewmodel.CodeLandUiState
import ir.codeland.app.viewmodel.CodeLandViewModel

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
                    CodeLandAppScaffold(state = state, vm = vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeLandAppScaffold(state: CodeLandUiState, vm: CodeLandViewModel) {
    val levelRank = (state.xp / 100) + 1

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("سرزمین کد 3D", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text(
                            "سطح $levelRank • Filament 3D + DataStore",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "⚡ ${state.xp} XP",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            color = Color(0xFFF59E0B),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = state.selectedTab == 0,
                    onClick = { vm.selectTab(0) },
                    icon = { Icon(Icons.Default.Explore, contentDescription = null) },
                    label = { Text("نقشه ۳بعدی", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = state.selectedTab == 1,
                    onClick = { vm.selectTab(1) },
                    icon = { Icon(Icons.Default.LocalFireDepartment, contentDescription = null) },
                    label = { Text("هاب روزانه", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = state.selectedTab == 2,
                    onClick = { vm.selectTab(2) },
                    icon = { Icon(Icons.Default.EmojiEvents, contentDescription = null) },
                    label = { Text("افتخارات", fontSize = 11.sp) }
                )
                NavigationBarItem(
                    selected = state.selectedTab == 3,
                    onClick = { vm.selectTab(3) },
                    icon = { Icon(Icons.Default.Person, contentDescription = null) },
                    label = { Text("پروفایل", fontSize = 11.sp) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (state.selectedTab) {
                0 -> Map3DScreen(state = state, vm = vm)
                1 -> DailyHubScreen(state = state, vm = vm)
                2 -> AwardsScreen(state = state)
                3 -> ProfileScreen(state = state, vm = vm)
            }

            state.activeLevel?.let { lvl ->
                val region = state.regions.firstOrNull { it.id == lvl.regionId }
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
    val selectedRegion = state.regions.firstOrNull { it.id == state.selectedRegionId }
        ?: state.regions.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        // Upper Half: Google Filament / SceneView PBR 3D World
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f)
        ) {
            if (state.regions.isNotEmpty()) {
                FilamentArchipelagoScene(
                    regions = state.regions,
                    selectedRegionId = state.selectedRegionId,
                    cameraResetTrigger = cameraResetCounter,
                    onIslandTapped = { id -> vm.selectRegion(id) }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xCC0F172A)
                ) {
                    Text(
                        text = "👆 چرخش و زوم • کلیک روی جزیره ۳بعدی",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = Color.White,
                        fontSize = 11.sp
                    )
                }

                FilledTonalButton(
                    onClick = { cameraResetCounter++ },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("🎯 نمای کل", fontSize = 11.sp)
                }
            }

            LazyRow(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.regions) { region ->
                    val isSelected = region.id == state.selectedRegionId
                    val accent = parseHexColor(region.accentHex)
                    Surface(
                        modifier = Modifier.clickable { vm.selectRegion(region.id) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) accent else Color(0xDD0F172A)
                    ) {
                        Text(
                            text = "${if (region.isPremium && !state.isPremiumUnlocked) "🔒" else "🏝️"} ${region.titleFa}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Lower Half: Material 3 Sheet for Selected Island Levels
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.46f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            tonalElevation = 6.dp
        ) {
            if (selectedRegion != null) {
                val accent = parseHexColor(selectedRegion.accentHex)
                val isLocked = selectedRegion.isPremium && !state.isPremiumUnlocked

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(selectedRegion.titleFa, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                selectedRegion.titleEn,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = selectedRegion.descriptionFa,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    if (isLocked) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = Color(0xFF7C3AED).copy(alpha = 0.15f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("🔒 جزیره ویژه (Premium)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text(
                                            "بسته ${selectedRegion.requiredSku ?: BillingManager.PREMIUM_SKU} ${state.premiumPriceLabel?.let { "($it)" } ?: ""}",
                                            fontSize = 11.sp
                                        )
                                    }
                                    Button(onClick = {
                                        if (activity != null) {
                                            vm.purchasePremiumPack(activity)
                                        }
                                    }) {
                                        Text("خرید از Google Play", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    } else if (selectedRegion.levels.isEmpty()) {
                        item {
                            Card {
                                Text(
                                    text = "🚧 مراحل این جزیره در آپدیت بعدی منتشر می‌شوند",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    textAlign = TextAlign.Center,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        items(selectedRegion.levels) { level ->
                            val completed = level.id in state.completedLevelIds
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { vm.openLevel(level) },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (completed) Color(0xFF10B981) else accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (completed) "✓" else "${level.orderIndex}",
                                                color = Color.White,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(level.titleFa, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text(
                                                "${level.estimatedMinutes} دقیقه • ${level.questions.size} سوال",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        text = "+${level.xpReward} XP",
                                        color = Color(0xFFF59E0B),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp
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

@Composable
fun DailyHubScreen(state: CodeLandUiState, vm: CodeLandViewModel) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("🔥 چالش‌های روزانه", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        }
        items(state.dailyChallenges) { ch ->
            val alreadySolved = ch.id in state.solvedChallengeIds
            var selectedIdx by remember(alreadySolved) {
                mutableStateOf(if (alreadySolved) ch.correctIndex else null)
            }
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(ch.regionId, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (alreadySolved) "✓ حل شده (+${ch.xpBonus} XP)" else "+${ch.xpBonus} XP",
                            fontWeight = FontWeight.Bold,
                            color = if (alreadySolved) Color(0xFF10B981) else Color(0xFFF59E0B),
                            fontSize = 12.sp
                        )
                    }
                    Text(ch.questionFa, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    CodeBlockBox(language = ch.codeLanguage, code = ch.codeSnippet)

                    ch.optionsFa.forEachIndexed { idx, opt ->
                        val isChosen = selectedIdx == idx
                        val isRight = idx == ch.correctIndex
                        val borderColor = when {
                            selectedIdx == null -> MaterialTheme.colorScheme.outlineVariant
                            isRight -> Color(0xFF10B981)
                            isChosen -> Color(0xFFEF4444)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.5.dp, borderColor, RoundedCornerShape(12.dp))
                                .clickable(enabled = selectedIdx == null) {
                                    selectedIdx = idx
                                    if (idx == ch.correctIndex) {
                                        vm.solveDailyChallenge(ch.id, ch.xpBonus)
                                    } else {
                                        vm.playTone(false)
                                    }
                                },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(opt, modifier = Modifier.padding(10.dp), fontSize = 12.sp)
                        }
                    }

                    if (selectedIdx != null) {
                        Text(
                            text = ch.explanationFa,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            Text("💡 نکات طلایی روز", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        }
        items(state.dailyTips) { tip ->
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tip.titleFa, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(tip.tipFa, fontSize = 12.sp, lineHeight = 20.sp)
                    CodeBlockBox(language = tip.codeLanguage, code = tip.codeSnippet)
                    OutlinedButton(
                        onClick = { copyToClipboard(context, tip.shareCaptionFa) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("📋 کپی کپشن اینستاگرام", fontSize = 12.sp)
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1D4ED8)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("پیشرفت ذخیره‌شده در DataStore", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${state.xp} / $totalXp XP", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                        color = Color(0xFFFBBF24)
                    )
                    Text(
                        "${state.completedLevelIds.size} از $totalLevels مرحله تکمیل شده",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp
                    )
                }
            }
        }

        item {
            Text("🏅 نشان‌های دستاورد", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        }
        val badges = listOf(
            Triple("🚀", "اولین قدم", state.completedLevelIds.isNotEmpty()),
            Triple("⚡", "شکارچی XP (۱۰۰+)", state.xp >= 100),
            Triple("🔥", "چالش‌گر روز", state.solvedChallengeIds.isNotEmpty()),
            Triple("👑", "کاشف حرفه‌ای", state.isPremiumUnlocked)
        )
        items(badges) { (icon, title, unlocked) ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (unlocked) Color(0xFFF59E0B).copy(alpha = 0.14f)
                    else MaterialTheme.colorScheme.surface
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$icon  $title", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(if (unlocked) "✅ باز شده" else "🔒 قفل", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun ProfileScreen(state: CodeLandUiState, vm: CodeLandViewModel) {
    var selectedSection by remember { mutableStateOf("profile") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedSection == "profile",
                onClick = { selectedSection = "profile" },
                label = { Text("پروفایل", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) }
            )
            FilterChip(
                selected = selectedSection == "settings",
                onClick = { selectedSection = "settings" },
                label = { Text("تنظیمات", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) }
            )
            FilterChip(
                selected = selectedSection == "store",
                onClick = { selectedSection = "store" },
                label = { Text("فروشگاه", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) }
            )
            FilterChip(
                selected = selectedSection == "about",
                onClick = { selectedSection = "about" },
                label = { Text("درباره برنامه", fontSize = 12.sp) },
                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) }
            )
        }

        when (selectedSection) {
            "profile" -> UserProfileSection(state)
            "settings" -> ProfileSettingsSection(state, vm)
            "store" -> ProfileStoreSection(state, vm)
            "about" -> ProfileAboutSection(state)
        }
    }
}

@Composable
private fun UserProfileSection(state: CodeLandUiState) {
    val totalLevels = state.regions.sumOf { it.levels.size }.coerceAtLeast(1)
    val completedCount = state.completedLevelIds.size
    val progress = (completedCount.toFloat() / totalLevels.toFloat()).coerceIn(0f, 1f)
    val levelRank = (state.xp / 100) + 1

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(shape = RoundedCornerShape(20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text("👤", fontSize = 30.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = state.displayName.ifBlank { "کاربر مهمان" },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "سطح یادگیری $levelRank",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("کل امتیاز XP", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${state.xp}", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Color(0xFFF59E0B))
                }
            }
            Card(modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("روزهای متوالی", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${state.streakDays}", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Color(0xFFEF4444))
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("پیشرفت یادگیری", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("$completedCount از $totalLevels درس", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "${(progress * 100).toInt()}٪ تکمیل شده",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProfileSettingsSection(state: CodeLandUiState, vm: CodeLandViewModel) {
    var showResetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("تنظیمات نمایش و صدا", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("حالت تاریک", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = state.isDarkTheme, onCheckedChange = { vm.toggleTheme() })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("افکت‌های صوتی", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Switch(checked = state.soundEnabled, onCheckedChange = { vm.toggleSound() })
                }
            }
        }

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("مدیریت اطلاعات", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(
                    "این عملیات فقط پیشرفت ذخیره‌شده روی همین دستگاه را پاک می‌کند و اطلاعات سرور را تغییر نمی‌دهد.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { showResetDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444))
                ) {
                    Text("بازنشانی پیشرفت محلی")
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("بازنشانی پیشرفت محلی؟", fontWeight = FontWeight.Bold) },
            text = { Text("امتیازها و درس‌های تکمیل‌شده ذخیره‌شده روی این دستگاه پاک می‌شوند. اطلاعات حساب روی سرور حذف نمی‌شود.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetProgress()
                    showResetDialog = false
                }) {
                    Text("بازنشانی", color = Color(0xFFEF4444))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("انصراف") }
            }
        )
    }
}

@Composable
private fun ProfileStoreSection(state: CodeLandUiState, vm: CodeLandViewModel) {
    val activity = LocalContext.current as? Activity

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF7C3AED).copy(alpha = 0.12f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("فروشگاه و نسخه پریمیوم", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(
                    if (state.isPremiumUnlocked) "وضعیت اشتراک: فعال" else "وضعیت اشتراک: نسخه رایگان",
                    fontWeight = FontWeight.Bold,
                    color = if (state.isPremiumUnlocked) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "دسترسی به جزایر ویژه React و Kotlin & Android${state.premiumPriceLabel?.let { " • قیمت: $it" } ?: ""}",
                    fontSize = 12.sp,
                    lineHeight = 20.sp
                )
                state.billingStatusMessage?.let {
                    Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }
                Button(
                    onClick = { activity?.let { vm.purchasePremiumPack(it) } },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isPremiumUnlocked
                ) {
                    Text(if (state.isPremiumUnlocked) "پریمیوم فعال است" else "خرید بسته پریمیوم")
                }
                OutlinedButton(
                    onClick = { vm.restorePurchases() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("بازیابی خریدها")
                }
            }
        }
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("امکانات نسخه پریمیوم", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("• دسترسی به جزیره جنگل React", fontSize = 12.sp)
                Text("• دسترسی به دره Kotlin و Android", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ProfileAboutSection(state: CodeLandUiState) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("درباره برنامه و عیب‌یابی", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("وضعیت اتصال به سرور", fontSize = 12.sp)
                    Text(
                        if (state.isBackendOnline) "متصل" else "آفلاین",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isBackendOnline) Color(0xFF10B981) else Color(0xFFF59E0B)
                    )
                }
                Text(state.backendStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Divider()
                Text("آدرس API", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        "code-land-backend-83620849316.europe-west2.run.app",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("نسخه برنامه", fontSize = 12.sp)
                    Text("2.0.0-filament", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                Text("موتور سه‌بعدی: Filament / SceneView", fontSize = 12.sp)
            }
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
