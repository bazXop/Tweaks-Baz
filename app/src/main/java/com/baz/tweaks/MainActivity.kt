package com.baz.tweaks

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private var refreshTrigger by mutableIntStateOf(0)

    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            refreshTrigger++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(shizukuListener)

        setContent {
            AuthGate(
                refreshTrigger = refreshTrigger,
                onManualRefresh = { refreshTrigger++ }
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
    }
}

@Composable
fun AuthGate(refreshTrigger: Int, onManualRefresh: () -> Unit) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    var currentUser by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }

    if (currentUser == null) {
        LoginScreen(
            onLoginSuccess = { user -> currentUser = user }
        )
    } else {
        TweaksBazApp(
            user = currentUser!!,
            refreshTrigger = refreshTrigger,
            onManualRefresh = onManualRefresh,
            onLogout = {
                auth.signOut()
                try {
                    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                    GoogleSignIn.getClient(context, gso).signOut()
                } catch (_: Exception) {}
                currentUser = null
            }
        )
    }
}

@Composable
fun LoginScreen(onLoginSuccess: (FirebaseUser) -> Unit) {
    val context = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val webClientId = remember {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId) else ""
    }

    val googleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account?.idToken
                if (idToken != null) {
                    val credential = GoogleAuthProvider.getCredential(idToken, null)
                    auth.signInWithCredential(credential)
                        .addOnCompleteListener { authTask ->
                            isLoading = false
                            if (authTask.isSuccessful && auth.currentUser != null) {
                                onLoginSuccess(auth.currentUser!!)
                            } else {
                                errorMsg = "Firebase Login Failed: ${authTask.exception?.message}"
                            }
                        }
                } else {
                    isLoading = false
                    errorMsg = "ID Token nahi mila. Firebase se google-services.json dobara download karein."
                }
            } catch (e: ApiException) {
                isLoading = false
                errorMsg = "Google Sign-In Error (Code ${e.statusCode}): ${e.message}"
            }
        } else {
            isLoading = false
            errorMsg = "Sign-In cancel kar diya gaya."
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF101318), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "TWEAKS BAZ",
                        color = Color.White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "Dual-Engine Root & Shizuku Performance Suite",
                        color = Color(0xFF00E5FF),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            if (webClientId.isBlank()) {
                                errorMsg = "default_web_client_id missing!"
                                return@Button
                            }
                            errorMsg = null
                            isLoading = true
                            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                .requestIdToken(webClientId)
                                .requestEmail()
                                .build()
                            val client = GoogleSignIn.getClient(context, gso)
                            googleLauncher.launch(client.signInIntent)
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            Text(
                                text = "CONTINUE WITH GOOGLE",
                                color = Color.Black,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            color = Color(0xFFFF1744),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TweaksBazApp(
    user: FirebaseUser,
    refreshTrigger: Int,
    onManualRefresh: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var engineMode by remember { mutableStateOf(EngineMode.NONE) }
    var telemetry by remember { mutableStateOf(ShellManager.getTelemetry(context)) }
    var consoleLog by remember { mutableStateOf("Welcome ${user.displayName ?: user.email ?: "User"}! Tweaks Baz v8.0 Ready.") }
    var isBusy by remember { mutableStateOf(false) }

    var proStatus by remember { mutableStateOf(ProStatus()) }
    val isAdmin = remember(user.email) { ProManager.isAdmin(user) }
    var showRedeemDialog by remember { mutableStateOf(false) }
    var showAdminDialog by remember { mutableStateOf(false) }

    // 3-Line Menu & Dialog States
    var showMenu by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showExpiryDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    var isHudRunning by remember { mutableStateOf(FloatingHudService.isRunning) }
    var isHudHidden by remember { mutableStateOf(FloatingHudService.isHidden) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    var activeProfile by remember { mutableStateOf<String?>(null) }
    var activeAnimScale by remember { mutableStateOf<String?>(null) }
    var activeResScale by remember { mutableStateOf<Int?>(null) }
    var activeGovernor by remember { mutableStateOf<String?>(null) }
    var activeThermalDisabled by remember { mutableStateOf<Boolean?>(null) }
    var activeSwappiness by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(user.uid) {
        val reg = ProManager.observeProStatus(user) { status ->
            proStatus = status
        }
        onDispose { reg.remove() }
    }

    LaunchedEffect(refreshTrigger) {
        engineMode = withContext(Dispatchers.IO) { ShellManager.detectMode() }
        installedApps = withContext(Dispatchers.IO) { GameHelper.getInstalledUserApps(context) }
        isHudRunning = FloatingHudService.isRunning
        isHudHidden = FloatingHudService.isHidden
    }

    LaunchedEffect(Unit) {
        while (true) {
            telemetry = ShellManager.getTelemetry(context)
            isHudRunning = FloatingHudService.isRunning
            isHudHidden = FloatingHudService.isHidden
            delay(1500)
        }
    }

    fun handleHudHideShow() {
        if (!proStatus.isPro) {
            showRedeemDialog = true
            return
        }
        if (!Settings.canDrawOverlays(context)) {
            consoleLog = "Overlay permission required! Settings khul rahi hai..."
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
            return
        }

        if (!isHudRunning) {
            val intent = Intent(context, FloatingHudService::class.java).apply {
                action = FloatingHudService.ACTION_SHOW
            }
            context.startForegroundService(intent)
            isHudRunning = true
            isHudHidden = false
            consoleLog = "FPS Meter: SHOWN"
        } else {
            val nextHidden = !isHudHidden
            val intent = Intent(context, FloatingHudService::class.java).apply {
                action = if (nextHidden) FloatingHudService.ACTION_HIDE else FloatingHudService.ACTION_SHOW
            }
            context.startService(intent)
            isHudHidden = nextHidden
            consoleLog = if (nextHidden) "FPS Meter: HIDDEN" else "FPS Meter: SHOWN"
        }
    }

    fun runTask(label: String, onDone: () -> Unit = {}, task: () -> String) {
        if (isBusy) return
        isBusy = true
        consoleLog = "Running: $label..."
        scope.launch {
            val result = withContext(Dispatchers.IO) { task() }
            consoleLog = "[$label]\n$result"
            onDone()
            isBusy = false
        }
    }

    val bgBlack = Color(0xFF000000)
    val cardDark = Color(0xFF101318)
    val neonCyan = Color(0xFF00E5FF)
    val neonGreen = Color(0xFF00E676)
    val neonAmber = Color(0xFFFFAB00)
    val neonRed = Color(0xFFFF1744)

    if (showRedeemDialog) {
        RedeemKeyDialog(
            user = user,
            onDismiss = { showRedeemDialog = false },
            onSuccess = { msg ->
                consoleLog = msg
                showRedeemDialog = false
            }
        )
    }

    if (showAdminDialog) {
        AdminKeyDialog(
            onDismiss = { showAdminDialog = false }
        )
    }

    if (showProfileDialog) {
        ProfileDialog(
            user = user,
            proStatus = proStatus,
            onLogout = {
                showProfileDialog = false
                onLogout()
            },
            onDismiss = { showProfileDialog = false }
        )
    }

    if (showExpiryDialog) {
        KeyExpiryDialog(
            proStatus = proStatus,
            onOpenRedeem = {
                showExpiryDialog = false
                showRedeemDialog = true
            },
            onDismiss = { showExpiryDialog = false }
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            onDismiss = { showAboutDialog = false }
        )
    }

    Scaffold(
        containerColor = bgBlack,
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0D12))
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NavTabButton("HOME", selectedTab == 0, neonCyan, Modifier.weight(1f)) { selectedTab = 0 }
                NavTabButton("GAMES", selectedTab == 1, neonAmber, Modifier.weight(1f)) { selectedTab = 1 }
                NavTabButton("TWEAKS", selectedTab == 2, neonGreen, Modifier.weight(1f)) { selectedTab = 2 }
                NavTabButton(
                    if (proStatus.isPro) "ROOT" else "🔒 ROOT",
                    selectedTab == 3,
                    neonRed,
                    Modifier.weight(1f)
                ) { selectedTab = 3 }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .background(cardDark, RoundedCornerShape(10.dp))
                                .border(1.dp, neonCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                .clickable { showMenu = true }
                        ) {
                            Text(
                                text = "☰",
                                color = neonCyan,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            modifier = Modifier
                                .background(Color(0xFF101318))
                                .border(1.dp, neonCyan.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        ) {
                            DropdownMenuItem(
                                text = { Text("👤  Profile", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    showMenu = false
                                    showProfileDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🔑  Key Expiry Date", color = neonAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    showMenu = false
                                    showExpiryDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("ℹ️  About", color = neonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    showMenu = false
                                    showAboutDialog = true
                                }
                            )
                            HorizontalDivider(color = Color.DarkGray)
                            DropdownMenuItem(
                                text = { Text("🚪  Logout", color = neonRed, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    showMenu = false
                                    onLogout()
                                }
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "TWEAKS BAZ",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            text = user.email ?: "Signed In",
                            color = Color.Gray,
                            fontSize = 11.sp
                        )
                    }
                }

                OutlinedButton(
                    onClick = onManualRefresh,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("REFRESH", color = neonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            when (selectedTab) {
                0 -> DashboardTab(
                    engineMode = engineMode,
                    telemetry = telemetry,
                    proStatus = proStatus,
                    isAdmin = isAdmin,
                    isHudVisible = isHudRunning && !isHudHidden,
                    activeProfile = activeProfile,
                    onOpenRedeem = { showRedeemDialog = true },
                    onOpenAdmin = { showAdminDialog = true },
                    onToggleHudHideShow = { handleHudHideShow() },
                    cardDark = cardDark,
                    neonCyan = neonCyan,
                    neonGreen = neonGreen,
                    neonAmber = neonAmber,
                    neonRed = neonRed,
                    isBusy = isBusy,
                    onProfileClick = { profile ->
                        if (profile == "ULTRA" && !proStatus.isPro) {
                            showRedeemDialog = true
                            return@DashboardTab
                        }
                        runTask(
                            label = "Profile: $profile",
                            onDone = {
                                activeProfile = profile
                                when (profile) {
                                    "BALANCED" -> {
                                        activeAnimScale = "1.0"
                                        activeResScale = 100
                                        if (engineMode == EngineMode.ROOT) activeGovernor = "schedutil"
                                    }
                                    "GAMING" -> activeAnimScale = "0.5"
                                    "ULTRA" -> {
                                        activeAnimScale = "0.0"
                                        if (engineMode == EngineMode.ROOT) activeGovernor = "performance"
                                    }
                                }
                            }
                        ) { ShellManager.applyProfile(engineMode, profile) }
                    }
                )
                1 -> GamesTab(
                    apps = installedApps,
                    cardDark = cardDark,
                    neonAmber = neonAmber,
                    neonCyan = neonCyan,
                    neonGreen = neonGreen,
                    isBusy = isBusy,
                    onApplyProfile = { app, profile ->
                        runTask("${app.name}: $profile") {
                            GameHelper.applyAppProfile(context, engineMode, app.packageName, profile)
                        }
                    },
                    onBoostAndLaunch = { app ->
                        if (isBusy) return@GamesTab
                        isBusy = true
                        consoleLog = "Launching ${app.name} with saved profile..."
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { GameHelper.boostGame(context, engineMode, app.packageName) }
                            consoleLog = res
                            isBusy = false
                            val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                            if (launchIntent != null) {
                                context.startActivity(launchIntent)
                            }
                        }
                    }
                )
                2 -> TweaksTab(
                    isPro = proStatus.isPro,
                    activeAnimScale = activeAnimScale,
                    activeResScale = activeResScale,
                    cardDark = cardDark,
                    neonCyan = neonCyan,
                    neonGreen = neonGreen,
                    neonAmber = neonAmber,
                    neonRed = neonRed,
                    isBusy = isBusy,
                    onOpenRedeem = { showRedeemDialog = true },
                    onAnimScale = { scale ->
                        runTask("Anim Scale $scale", onDone = { activeAnimScale = scale }) {
                            ShellManager.applyAnimationScale(engineMode, scale)
                        }
                    },
                    onResScale = { pct ->
                        runTask("Resolution $pct%", onDone = { activeResScale = pct }) {
                            ShellManager.applyResolutionScale(engineMode, pct)
                        }
                    },
                    onCleanRam = {
                        runTask("RAM & Cache Clean") { ShellManager.cleanRamAndCache(engineMode) }
                    },
                    onCompilePkg = { pkg ->
                        runTask("Game Lag Fix: $pkg") { ShellManager.compilePackageSpeed(engineMode, pkg) }
                    },
                    onTouchBoost = { en ->
                        runTask(if (en) "Touch Boost ON" else "Touch Normal") { LagFixManager.applyTouchBoost(engineMode, en) }
                    },
                    onPingBoost = { en ->
                        runTask(if (en) "Ping Stabilizer ON" else "Network Normal") { LagFixManager.applyPingStabilizer(engineMode, en) }
                    },
                    onGraphicsBoost = { en ->
                        runTask(if (en) "Graphics Boost ON" else "Graphics Normal") { LagFixManager.applyGraphicsTweak(engineMode, en) }
                    },
                    onOemPause = { pause ->
                        runTask(if (pause) "OEM Limiters Paused" else "OEM Restored") { LagFixManager.applyOemLimiterPause(engineMode, pause) }
                    },
                    onSystemFpsUnlock = { en ->
                        runTask(if (en) "System 120Hz FPS Unlock" else "Normal Refresh Rate") { LagFixManager.applySystemFpsCapUnlock(engineMode, en) }
                    },
                    onBgmiSav120 = { en ->
                        runTask(if (en) "BGMI 120 FPS (Active.sav)" else "Restore Active.sav") { LagFixManager.applyBgmiActiveSav120Fps(engineMode, en) }
                    }
                )
                3 -> RootKernelTab(
                    isPro = proStatus.isPro,
                    isRoot = engineMode == EngineMode.ROOT,
                    activeGovernor = activeGovernor,
                    activeThermalDisabled = activeThermalDisabled,
                    activeSwappiness = activeSwappiness,
                    cardDark = cardDark,
                    neonCyan = neonCyan,
                    neonGreen = neonGreen,
                    neonAmber = neonAmber,
                    neonRed = neonRed,
                    isBusy = isBusy,
                    onOpenRedeem = { showRedeemDialog = true },
                    onGovernor = { gov ->
                        runTask("CPU Speed: $gov", onDone = { activeGovernor = gov }) {
                            LagFixManager.applyRealCpuLock(engineMode, gov)
                        }
                    },
                    onThermal = { disable ->
                        val lbl = if (disable) "Heating Limit OFF" else "Heating Limit ON"
                        runTask(lbl, onDone = { activeThermalDisabled = disable }) {
                            ShellManager.setThermalControl(engineMode, disable)
                        }
                    },
                    onSwappiness = { sw ->
                        runTask("RAM Mode: $sw", onDone = { activeSwappiness = sw }) {
                            ShellManager.setSwappiness(engineMode, sw)
                        }
                    },
                    onDropCache = {
                        runTask("Clear RAM Cache") { ShellManager.dropKernelCaches(engineMode) }
                    },
                    onGpuLock = { max ->
                        runTask(if (max) "GPU Max Speed ON" else "GPU Normal") { LagFixManager.applyGpuMaxSpeed(engineMode, max) }
                    },
                    onStorageBoost = { boost ->
                        runTask(if (boost) "Storage Boost ON" else "Storage Normal") { LagFixManager.applyStorageBoost(engineMode, boost) }
                    },
                    onBgmiInGame120 = { en ->
                        runTask(if (en) "BGMI 120 FPS In-Game ON" else "Restore Stock Model") { LagFixManager.applyBgmiInGame120Fps(engineMode, en) }
                    },
                    onBgmiSpoof = { en ->
                        runTask(if (en) "BGMI 120 FPS Spoof ON" else "Restore Device Model") { LagFixManager.applyBgmiDeviceSpoof(engineMode, en) }
                    },
                    onKernelReset = {
                        runTask(
                            label = "Reset All to Normal",
                            onDone = {
                                activeGovernor = "schedutil"
                                activeThermalDisabled = false
                                activeSwappiness = 60
                            }
                        ) {
                            LagFixManager.applyGpuMaxSpeed(engineMode, false)
                            LagFixManager.applyStorageBoost(engineMode, false)
                            ShellManager.resetKernelStock(engineMode)
                        }
                    }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardDark, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("LIVE ENGINE LOG", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF06080A), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = consoleLog,
                        color = neonGreen,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
fun ProfileDialog(
    user: FirebaseUser,
    proStatus: ProStatus,
    onLogout: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101318),
        title = {
            Text("👤 USER PROFILE", color = Color(0xFF00E5FF), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF06080A), RoundedCornerShape(10.dp))
                        .border(1.dp, Color.DarkGray, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpecRow("Name", user.displayName ?: "Tweaks Baz User")
                        SpecRow("Email", user.email ?: "N/A")
                        SpecRow("Plan", if (proStatus.isPro) "PRO" else "FREE")
                        SpecRow("Status", proStatus.planLabel)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1744))
            ) {
                Text("LOGOUT", color = Color.White, fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = Color.Gray)
            }
        }
    )
}

@Composable
fun KeyExpiryDialog(
    proStatus: ProStatus,
    onOpenRedeem: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101318),
        title = {
            Text("🔑 KEY EXPIRY DATE", color = Color(0xFFFFAB00), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF06080A), RoundedCornerShape(10.dp))
                        .border(
                            1.dp,
                            if (proStatus.isPro) Color(0xFF00E676) else Color(0xFFFFAB00),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpecRow("Current Plan", if (proStatus.isPro) "PRO ACTIVE" else "FREE PLAN")
                        SpecRow("Active Key", proStatus.redeemedKey)
                        SpecRow("Expiry Date", proStatus.expiryText)
                    }
                }
                if (!proStatus.isPro) {
                    Button(
                        onClick = onOpenRedeem,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFAB00)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("REDEEM / BUY PRO KEY", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = Color.Gray)
            }
        }
    )
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copiedMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101318),
        title = {
            Text("ℹ️ ABOUT APP", color = Color(0xFF00E5FF), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF06080A), RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpecRow("App Name", "Tweaks Baz")
                        SpecRow("Version", "v8.0 Pro")
                        SpecRow("Developer", "BAZ OP")
                        SpecRow("Contact Service", "rexop220@gmail.com")
                    }
                }
                Text(
                    text = "Tweaks Baz is a Dual-Engine (Root & Shizuku) Android performance and gaming optimization app developed by BAZ OP.",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:rexop220@gmail.com"))
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                clipboard.setText(AnnotatedString("rexop220@gmail.com"))
                                copiedMsg = "Email copied: rexop220@gmail.com"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("EMAIL US", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString("rexop220@gmail.com"))
                            copiedMsg = "Email copied!"
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("COPY EMAIL", color = Color(0xFF00E676), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (copiedMsg != null) {
                    Text(copiedMsg!!, color = Color(0xFF00E676), fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = Color.Gray)
            }
        }
    )
}

@Composable
fun RedeemKeyDialog(
    user: FirebaseUser,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit
) {
    val context = LocalContext.current
    var keyInput by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val buyUrl = "https://t.me/baz_apk_dev?text=Hi%2C%20mujhe%20Tweaks%20Baz%20Pro%20Key%20chahiye."

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        containerColor = Color(0xFF101318),
        title = {
            Text("UNLOCK TWEAKS BAZ PRO", color = Color(0xFFFFAB00), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF06080A), RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("PRO PLANS (UPI ACCEPTED)", color = Color(0xFF00E5FF), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        Text("• 30 Days Pro : ₹49", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("• Lifetime Pro : ₹149", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Button(
                    onClick = {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(buyUrl))
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            errorMsg = "Link open nahi ho paya."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("BUY PRO KEY (TELEGRAM)", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    text = "Key milne ke baad neeche paste karein:",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it.uppercase() },
                    singleLine = true,
                    placeholder = { Text("BAZ-XXXX-XXXX", color = Color.Gray, fontSize = 12.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFFAB00),
                        unfocusedBorderColor = Color.DarkGray
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(errorMsg!!, color = Color(0xFFFF1744), fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isLoading = true
                    errorMsg = null
                    ProManager.redeemKey(user, keyInput) { ok, msg ->
                        isLoading = false
                        if (ok) onSuccess(msg) else errorMsg = msg
                    }
                },
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFAB00))
            ) {
                Text(if (isLoading) "CHECKING..." else "ACTIVATE", color = Color.Black, fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text("CANCEL", color = Color.Gray)
            }
        }
    )
}

@Composable
fun AdminKeyDialog(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var generatedKey by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf("Nayi Pro Key generate karne ke liye duration chuno:") }
    var isLoading by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        containerColor = Color(0xFF101318),
        title = {
            Text("ADMIN KEY GENERATOR", color = Color(0xFF00E5FF), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(statusText, color = Color.LightGray, fontSize = 12.sp)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            isLoading = true
                            ProManager.generateKey(30L) { ok, res ->
                                isLoading = false
                                if (ok) {
                                    generatedKey = res
                                    statusText = "30 Days Pro Key ban gayi hai:"
                                } else {
                                    statusText = res
                                }
                            }
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("30 DAYS", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Button(
                        onClick = {
                            isLoading = true
                            ProManager.generateKey(0L) { ok, res ->
                                isLoading = false
                                if (ok) {
                                    generatedKey = res
                                    statusText = "Lifetime Pro Key ban gayi hai:"
                                } else {
                                    statusText = res
                                }
                            }
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("LIFETIME", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                if (generatedKey != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF06080A), RoundedCornerShape(10.dp))
                            .border(1.dp, Color(0xFFFFAB00), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = generatedKey!!,
                            color = Color(0xFFFFAB00),
                            fontSize = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(generatedKey!!))
                            statusText = "Copied! Ab user ko send kar sakte ho."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFAB00)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("COPY KEY", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = Color.Gray)
            }
        }
    )
}

@Composable
fun GamesTab(
    apps: List<InstalledAppItem>,
    cardDark: Color,
    neonAmber: Color,
    neonCyan: Color,
    neonGreen: Color,
    isBusy: Boolean,
    onApplyProfile: (InstalledAppItem, String) -> Unit,
    onBoostAndLaunch: (InstalledAppItem) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var savedProfiles by remember { mutableStateOf(GameHelper.getAllSavedProfiles(context)) }
    val filtered = remember(apps, searchQuery) {
        if (searchQuery.isBlank()) apps
        else apps.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        singleLine = true,
        label = { Text("Search Game or App...", fontSize = 12.sp) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = neonAmber,
            unfocusedBorderColor = Color.DarkGray
        ),
        modifier = Modifier.fillMaxWidth()
    )

    if (filtered.isEmpty()) {
        Text("Koi app nahi mila.", color = Color.Gray, fontSize = 12.sp)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            filtered.take(25).forEach { app ->
                val currentProf = savedProfiles[app.packageName] ?: "STOCK"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cardDark, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(app.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(app.packageName, color = Color.Gray, fontSize = 10.sp)
                        }
                        Button(
                            onClick = { onBoostAndLaunch(app) },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = neonAmber),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("LAUNCH", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ActionChip("STOCK", Color.LightGray, !isBusy, currentProf == "STOCK", Modifier.weight(1f)) {
                            savedProfiles = savedProfiles + (app.packageName to "STOCK")
                            onApplyProfile(app, "STOCK")
                        }
                        ActionChip("BALANCED", neonCyan, !isBusy, currentProf == "BALANCED", Modifier.weight(1f)) {
                            savedProfiles = savedProfiles + (app.packageName to "BALANCED")
                            onApplyProfile(app, "BALANCED")
                        }
                        ActionChip("MAX FPS", neonGreen, !isBusy, currentProf == "MAX_FPS", Modifier.weight(1f)) {
                            savedProfiles = savedProfiles + (app.packageName to "MAX_FPS")
                            onApplyProfile(app, "MAX_FPS")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DashboardTab(
    engineMode: EngineMode,
    telemetry: SystemTelemetry,
    proStatus: ProStatus,
    isAdmin: Boolean,
    isHudVisible: Boolean,
    activeProfile: String?,
    onOpenRedeem: () -> Unit,
    onOpenAdmin: () -> Unit,
    onToggleHudHideShow: () -> Unit,
    cardDark: Color,
    neonCyan: Color,
    neonGreen: Color,
    neonAmber: Color,
    neonRed: Color,
    isBusy: Boolean,
    onProfileClick: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardDark, RoundedCornerShape(14.dp))
            .border(1.dp, if (proStatus.isPro) neonAmber else Color.DarkGray, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (proStatus.isPro) "★ ${proStatus.planLabel}" else proStatus.planLabel,
                color = if (proStatus.isPro) neonAmber else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = if (proStatus.isPro) "All Pro features unlocked" else "Unlock FPS Meter, ULTRA & Root",
                color = Color.Gray,
                fontSize = 10.sp
            )
        }
        if (isAdmin) {
            Button(
                onClick = onOpenAdmin,
                colors = ButtonDefaults.buttonColors(containerColor = neonCyan),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("GEN KEY", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            }
        } else if (!proStatus.isPro) {
            Button(
                onClick = onOpenRedeem,
                colors = ButtonDefaults.buttonColors(containerColor = neonAmber),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("REDEEM KEY", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }

    val (statusText, statusColor) = when (engineMode) {
        EngineMode.ROOT -> "ROOT ENGINE ACTIVE" to neonGreen
        EngineMode.SHIZUKU -> "SHIZUKU ENGINE ACTIVE" to neonCyan
        EngineMode.SHIZUKU_NO_PERM -> "SHIZUKU: PERMISSION NEEDED" to neonAmber
        EngineMode.NONE -> "NO ROOT / SHIZUKU DETECTED" to neonRed
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardDark, RoundedCornerShape(14.dp))
            .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(10.dp).background(statusColor, RoundedCornerShape(50)))
                Spacer(modifier = Modifier.width(10.dp))
                Text(statusText, color = statusColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            if (engineMode == EngineMode.SHIZUKU_NO_PERM) {
                Button(
                    onClick = { try { Shizuku.requestPermission(1001) } catch (_: Exception) {} },
                    colors = ButtonDefaults.buttonColors(containerColor = neonAmber),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("GRANT SHIZUKU PERMISSION", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardDark, RoundedCornerShape(14.dp))
            .border(1.dp, if (isHudVisible) neonGreen.copy(alpha = 0.7f) else Color.DarkGray, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (proStatus.isPro) "FPS Meter" else "🔒 FPS Meter (PRO)",
                color = if (isHudVisible) neonGreen else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isHudVisible) "Currently Visible on Screen" else "Currently Hidden",
                color = Color.Gray,
                fontSize = 11.sp
            )
        }
        Button(
            onClick = onToggleHudHideShow,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (!proStatus.isPro) neonAmber else if (isHudVisible) neonAmber else neonCyan
            ),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = if (!proStatus.isPro) "UNLOCK" else if (isHudVisible) "HIDE" else "SHOW",
                color = Color.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard(
            title = "BATTERY TEMP",
            value = "${telemetry.batteryTempC}°C",
            subValue = "Charge: ${telemetry.batteryPercent}%",
            accent = if (telemetry.batteryTempC >= 42f) neonRed else neonGreen,
            cardColor = cardDark,
            modifier = Modifier.weight(1f)
        )
        val ramPct = if (telemetry.ramTotalMb > 0) (telemetry.ramUsedMb * 100 / telemetry.ramTotalMb).toInt() else 0
        StatCard(
            title = "RAM USAGE",
            value = "$ramPct%",
            subValue = "${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MB",
            accent = neonCyan,
            cardColor = cardDark,
            modifier = Modifier.weight(1f)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardDark, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("QUICK PERFORMANCE PROFILES", color = neonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("BALANCED", Color.LightGray, !isBusy, activeProfile == "BALANCED", Modifier.weight(1f)) { onProfileClick("BALANCED") }
            ActionChip("GAMING", neonCyan, !isBusy, activeProfile == "GAMING", Modifier.weight(1f)) { onProfileClick("GAMING") }
            ActionChip(if (proStatus.isPro) "ULTRA" else "🔒 ULTRA", neonGreen, !isBusy, activeProfile == "ULTRA", Modifier.weight(1f)) { onProfileClick("ULTRA") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardDark, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text("DEVICE HARDWARE", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        SpecRow("Device", telemetry.deviceModel)
        SpecRow("Chipset", telemetry.hardware)
        SpecRow("OS", telemetry.androidVersion)
        SpecRow("Kernel", telemetry.kernelVersion)
    }
}

@Composable
fun RootKernelTab(
    isPro: Boolean,
    isRoot: Boolean,
    activeGovernor: String?,
    activeThermalDisabled: Boolean?,
    activeSwappiness: Int?,
    cardDark: Color,
    neonCyan: Color,
    neonGreen: Color,
    neonAmber: Color,
    neonRed: Color,
    isBusy: Boolean,
    onOpenRedeem: () -> Unit,
    onGovernor: (String) -> Unit,
    onThermal: (Boolean) -> Unit,
    onSwappiness: (Int) -> Unit,
    onDropCache: () -> Unit,
    onGpuLock: (Boolean) -> Unit,
    onStorageBoost: (Boolean) -> Unit,
    onBgmiInGame120: (Boolean) -> Unit,
    onBgmiSpoof: (Boolean) -> Unit,
    onKernelReset: () -> Unit
) {
    if (!isPro) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardDark, RoundedCornerShape(16.dp))
                .border(1.dp, neonAmber, RoundedCornerShape(16.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("🔒 PRO FEATURE LOCKED", color = neonAmber, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                text = "Root Kernel Tweaks (CPU, GPU Lock, Heating Limit, Storage Boost) sirf PRO users ke liye hain.",
                color = Color.LightGray,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onOpenRedeem,
                colors = ButtonDefaults.buttonColors(containerColor = neonAmber),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("REDEEM / BUY PRO KEY", color = Color.Black, fontWeight = FontWeight.ExtraBold)
            }
        }
        return
    }

    if (!isRoot) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(neonRed.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                .border(1.dp, neonRed, RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Text(
                text = "ROOT ACCESS REQUIRED: Kernel tweaks sirf KernelSU / Magisk root mode mein kaam karte hain.",
                color = neonRed,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    var gpuMax by remember { mutableStateOf<Boolean?>(null) }
    var storageBoost by remember { mutableStateOf<Boolean?>(null) }
    val enabled = isRoot && !isBusy


    var bgmiSpoofOn by remember { mutableStateOf<Boolean?>(null) }

    TweakCard("BGMI 120 FPS SPOOFER (SAFE • ROOT)", "Device ko ROG Phone 8 spoof karke BGMI mein Ultra Extreme (120 FPS) unlock karo.", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("UNLOCK 120", neonGreen, enabled, bgmiSpoofOn == true, Modifier.weight(1f)) { bgmiSpoofOn = true; onBgmiSpoof(true) }
            ActionChip("STOCK MODEL", Color.LightGray, enabled, bgmiSpoofOn == false, Modifier.weight(1f)) { bgmiSpoofOn = false; onBgmiSpoof(false) }
        }
    }

    var bgmi120On by remember { mutableStateOf<Boolean?>(null) }

    TweakCard("BGMI 120 FPS IN-GAME UNLOCKER (ROOT)", "Ultra Extreme (120 FPS) in-game settings mein unlock karo (Apply ke baad 1 baar Reboot karein).", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("UNLOCK 120", neonGreen, enabled, bgmi120On == true, Modifier.weight(1f)) { bgmi120On = true; onBgmiInGame120(true) }
            ActionChip("STOCK MODEL", Color.LightGray, enabled, bgmi120On == false, Modifier.weight(1f)) { bgmi120On = false; onBgmiInGame120(false) }
        }
    }

    TweakCard("CPU SPEED MODE", "Processor ki speed aur battery control karo.", cardDark, neonRed) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("NORMAL", neonCyan, enabled, activeGovernor == "schedutil", Modifier.weight(1f)) { onGovernor("schedutil") }
            ActionChip("MAX SPEED", neonRed, enabled, activeGovernor == "performance", Modifier.weight(1f)) { onGovernor("performance") }
            ActionChip("BATTERY", neonGreen, enabled, activeGovernor == "powersave", Modifier.weight(1f)) { onGovernor("powersave") }
        }
    }

    TweakCard("GPU MAX SPEED LOCK", "Close-range fights mein FPS stable rakhne ke liye GPU lock karo.", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("MAX GPU", neonRed, enabled, gpuMax == true, Modifier.weight(1f)) { gpuMax = true; onGpuLock(true) }
            ActionChip("NORMAL", neonGreen, enabled, gpuMax == false, Modifier.weight(1f)) { gpuMax = false; onGpuLock(false) }
        }
    }

    TweakCard("HEATING LIMIT (LAG FIX)", "Garam hone par jo FPS drop hota hai use roko. Gaming ke baad ON kar dein.", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("OFF (NO LAG)", neonRed, enabled, activeThermalDisabled == true, Modifier.weight(1f)) { onThermal(true) }
            ActionChip("ON (SAFE)", neonGreen, enabled, activeThermalDisabled == false, Modifier.weight(1f)) { onThermal(false) }
        }
    }

    TweakCard("STORAGE & TEXTURE BOOST", "Map aur enemy textures fast load karne ke liye I/O speed badhao.", cardDark, neonCyan) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("FAST LOAD", neonGreen, enabled, storageBoost == true, Modifier.weight(1f)) { storageBoost = true; onStorageBoost(true) }
            ActionChip("NORMAL", Color.LightGray, enabled, storageBoost == false, Modifier.weight(1f)) { storageBoost = false; onStorageBoost(false) }
        }
    }

    TweakCard("RAM PERFORMANCE MODE", "Gaming ke liye Fast Game ya zyada apps ke liye Multi-App chuno.", cardDark, neonCyan) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("FAST GAME", neonGreen, enabled, activeSwappiness == 10, Modifier.weight(1f)) { onSwappiness(10) }
            ActionChip("NORMAL", Color.LightGray, enabled, activeSwappiness == 60, Modifier.weight(1f)) { onSwappiness(60) }
            ActionChip("MULTI-APP", neonCyan, enabled, activeSwappiness == 100, Modifier.weight(1f)) { onSwappiness(100) }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onDropCache,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = neonCyan),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("CLEAR RAM CACHE NOW", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
        }
    }

    Button(
        onClick = { gpuMax = false; storageBoost = false; onKernelReset() },
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = neonRed),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("RESET ALL TO NORMAL", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
    }
}

@Composable
fun TweaksTab(
    isPro: Boolean,
    activeAnimScale: String?,
    activeResScale: Int?,
    cardDark: Color,
    neonCyan: Color,
    neonGreen: Color,
    neonAmber: Color,
    neonRed: Color,
    isBusy: Boolean,
    onOpenRedeem: () -> Unit,
    onAnimScale: (String) -> Unit,
    onResScale: (Int) -> Unit,
    onCleanRam: () -> Unit,
    onCompilePkg: (String) -> Unit,
    onTouchBoost: (Boolean) -> Unit,
    onPingBoost: (Boolean) -> Unit,
    onGraphicsBoost: (Boolean) -> Unit,
    onOemPause: (Boolean) -> Unit,
    onSystemFpsUnlock: (Boolean) -> Unit,
    onBgmiSav120: (Boolean) -> Unit
) {
    var targetPkg by remember { mutableStateOf("com.pubg.imobile") }
    var touchOn by remember { mutableStateOf<Boolean?>(null) }
    var pingOn by remember { mutableStateOf<Boolean?>(null) }
    var gfxOn by remember { mutableStateOf<Boolean?>(null) }
    var oemPaused by remember { mutableStateOf<Boolean?>(null) }


    var bgmiSavOn by remember { mutableStateOf<Boolean?>(null) }

    TweakCard(if (isPro) "BGMI 120 FPS UNLOCKER (ACTIVE.SAV)" else "🔒 BGMI 120 FPS UNLOCKER (PRO)", "Root & Shizuku dono par Active.sav patch karke 120 FPS unlock karo.", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(if (isPro) "UNLOCK 120" else "🔒 UNLOCK", neonAmber, !isBusy, bgmiSavOn == true, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { bgmiSavOn = true; onBgmiSav120(true) }
            }
            ActionChip("RESTORE", Color.LightGray, !isBusy, bgmiSavOn == false, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { bgmiSavOn = false; onBgmiSav120(false) }
            }
        }
    }

    var sysFpsOn by remember { mutableStateOf<Boolean?>(null) }

    TweakCard(if (isPro) "SYSTEM 120Hz FPS CAP UNLOCKER" else "🔒 SYSTEM 120Hz FPS UNLOCKER (PRO)", "60Hz system lock hata kar 120Hz aur BGMI system FPS cap unlock karo (0% ban risk).", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(if (isPro) "UNLOCK 120Hz" else "🔒 UNLOCK", neonAmber, !isBusy, sysFpsOn == true, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { sysFpsOn = true; onSystemFpsUnlock(true) }
            }
            ActionChip("NORMAL", Color.LightGray, !isBusy, sysFpsOn == false, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { sysFpsOn = false; onSystemFpsUnlock(false) }
            }
        }
    }

    TweakCard("TOUCH & AIM BOOST (FREE)", "Fast touch response aur aim sensitivity boost karo.", cardDark, neonGreen) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("BOOST ON", neonGreen, !isBusy, touchOn == true, Modifier.weight(1f)) { touchOn = true; onTouchBoost(true) }
            ActionChip("NORMAL", Color.LightGray, !isBusy, touchOn == false, Modifier.weight(1f)) { touchOn = false; onTouchBoost(false) }
        }
    }

    TweakCard("NETWORK & PING STABILIZER (FREE)", "Gaming DNS (1.1.1.1) aur Wi-Fi stability boost karo.", cardDark, neonCyan) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("STABILIZE", neonCyan, !isBusy, pingOn == true, Modifier.weight(1f)) { pingOn = true; onPingBoost(true) }
            ActionChip("NORMAL", Color.LightGray, !isBusy, pingOn == false, Modifier.weight(1f)) { pingOn = false; onPingBoost(false) }
        }
    }

    TweakCard(if (isPro) "GRAPHICS RENDERER BOOST" else "🔒 GRAPHICS RENDERER (PRO)", "HW Overlays off aur SkiaGL se smooth frame pacing pao.", cardDark, neonAmber) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(if (isPro) "BOOST ON" else "🔒 UNLOCK", neonAmber, !isBusy, gfxOn == true, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { gfxOn = true; onGraphicsBoost(true) }
            }
            ActionChip("NORMAL", Color.LightGray, !isBusy, gfxOn == false, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { gfxOn = false; onGraphicsBoost(false) }
            }
        }
    }

    TweakCard(if (isPro) "OEM FPS LIMITER PAUSE" else "🔒 OEM FPS LIMITER (PRO)", "Background FPS limiters (COSA, Athena, Joyose) ko pause karo.", cardDark, neonRed) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(if (isPro) "PAUSE LIMIT" else "🔒 UNLOCK", neonRed, !isBusy, oemPaused == true, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { oemPaused = true; onOemPause(true) }
            }
            ActionChip("RESTORE", neonGreen, !isBusy, oemPaused == false, Modifier.weight(1f)) {
                if (!isPro) onOpenRedeem() else { oemPaused = false; onOemPause(false) }
            }
        }
    }

    TweakCard("PHONE SPEED (ANIMATION)", "System transitions ko fast aur snappy banao.", cardDark, neonCyan) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("1.0x", Color.LightGray, !isBusy, activeAnimScale == "1.0", Modifier.weight(1f)) { onAnimScale("1.0") }
            ActionChip("0.5x", neonCyan, !isBusy, activeAnimScale == "0.5", Modifier.weight(1f)) { onAnimScale("0.5") }
            ActionChip("0.0x", neonGreen, !isBusy, activeAnimScale == "0.0", Modifier.weight(1f)) { onAnimScale("0.0") }
        }
    }

    TweakCard("SCREEN QUALITY (FPS BOOST)", "GPU load kam karke stable FPS pao. Kabhi bhi Stock reset karo.", cardDark, neonCyan) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("75% FPS", neonGreen, !isBusy, activeResScale == 75, Modifier.weight(1f)) { onResScale(75) }
            ActionChip("85% BAL", neonCyan, !isBusy, activeResScale == 85, Modifier.weight(1f)) { onResScale(85) }
            ActionChip("100%", neonRed, !isBusy, activeResScale == 100, Modifier.weight(1f)) { onResScale(100) }
        }
    }

    TweakCard("CLEAN BACKGROUND APPS", "Background apps stop aur system junk cache clear karo.", cardDark, neonGreen) {
        Button(
            onClick = onCleanRam,
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = neonGreen),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("CLEAN RAM & CACHE NOW", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
        }
    }

    TweakCard("GAME LAG FIXER", "Target app/game ko native speed mode mein compile karo (lag fix).", cardDark, neonCyan) {
        OutlinedTextField(
            value = targetPkg,
            onValueChange = { targetPkg = it },
            singleLine = true,
            label = { Text("Package Name", fontSize = 11.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = neonCyan,
                unfocusedBorderColor = Color.DarkGray
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onCompilePkg(targetPkg) },
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = neonCyan),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("FIX GAME LAG NOW", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
        }
    }
}

@Composable
fun TweakCard(title: String, desc: String, cardColor: Color, accent: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardColor, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(desc, color = Color.Gray, fontSize = 11.sp)
        content()
    }
}

@Composable
fun ActionChip(
    text: String,
    color: Color,
    enabled: Boolean,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val alpha = if (enabled) 1f else 0.35f
    val bgColor = if (selected) color.copy(alpha = 0.95f * alpha) else color.copy(alpha = 0.12f * alpha)
    val borderColor = if (selected) color.copy(alpha = alpha) else color.copy(alpha = 0.55f * alpha)
    val txtColor = if (selected) {
        if (color == Color(0xFFFF1744)) Color.White else Color.Black
    } else {
        color.copy(alpha = alpha)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(bgColor, RoundedCornerShape(10.dp))
            .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp)
    ) {
        Text(
            text = if (selected) "✓ $text" else text,
            color = txtColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
fun NavTabButton(label: String, selected: Boolean, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(if (selected) accent.copy(alpha = 0.2f) else Color.Transparent, RoundedCornerShape(10.dp))
            .border(1.dp, if (selected) accent else Color.DarkGray, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp)
    ) {
        Text(label, color = if (selected) accent else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun StatCard(title: String, value: String, subValue: String, accent: Color, cardColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.background(cardColor, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(subValue, color = Color.LightGray, fontSize = 11.sp)
    }
}

@Composable
fun SpecRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.Gray, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
