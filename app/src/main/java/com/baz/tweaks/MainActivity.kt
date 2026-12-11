package com.baz.tweaks

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            TweaksBazDashboard(refreshTrigger = refreshTrigger, onManualRefresh = { refreshTrigger++ })
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
    }
}

@Composable
fun TweaksBazDashboard(refreshTrigger: Int, onManualRefresh: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var engineMode by remember { mutableStateOf(EngineMode.NONE) }
    var telemetry by remember { mutableStateOf(ShellManager.getTelemetry(context)) }
    var consoleOutput by remember { mutableStateOf("Tap 'Test Engine' to verify shell connection...") }
    var isTesting by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTrigger) {
        engineMode = withContext(Dispatchers.IO) { ShellManager.detectMode() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            telemetry = ShellManager.getTelemetry(context)
            delay(2000)
        }
    }

    val bgBlack = Color(0xFF000000)
    val cardDark = Color(0xFF101318)
    val neonCyan = Color(0xFF00E5FF)
    val neonGreen = Color(0xFF00E676)
    val neonAmber = Color(0xFFFFAB00)
    val neonRed = Color(0xFFFF1744)

    val (statusText, statusColor) = when (engineMode) {
        EngineMode.ROOT -> "ROOT ENGINE ACTIVE" to neonGreen
        EngineMode.SHIZUKU -> "SHIZUKU ENGINE ACTIVE" to neonCyan
        EngineMode.SHIZUKU_NO_PERM -> "SHIZUKU: PERMISSION NEEDED" to neonAmber
        EngineMode.NONE -> "NO ROOT / SHIZUKU DETECTED" to neonRed
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bgBlack
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .statusBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "TWEAKS BAZ",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "Dual-Engine Performance Suite • v1.0",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
                OutlinedButton(
                    onClick = onManualRefresh,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("REFRESH", color = neonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardDark, RoundedCornerShape(14.dp))
                    .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(statusColor, RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }

                    if (engineMode == EngineMode.SHIZUKU_NO_PERM) {
                        Button(
                            onClick = {
                                try {
                                    Shizuku.requestPermission(1001)
                                } catch (_: Exception) {}
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = neonAmber),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("GRANT SHIZUKU PERMISSION", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    title = "BATTERY TEMP",
                    value = "${telemetry.batteryTempC}°C",
                    subValue = "Charge: ${telemetry.batteryPercent}%",
                    accent = if (telemetry.batteryTempC >= 42f) neonRed else neonGreen,
                    cardColor = cardDark,
                    modifier = Modifier.weight(1f)
                )

                val ramPct = if (telemetry.ramTotalMb > 0) {
                    (telemetry.ramUsedMb * 100 / telemetry.ramTotalMb).toInt()
                } else 0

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
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("DEVICE HARDWARE", color = neonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                SpecRow("Device", telemetry.deviceModel)
                SpecRow("Chipset", telemetry.hardware)
                SpecRow("OS", telemetry.androidVersion)
                SpecRow("Kernel", telemetry.kernelVersion)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardDark, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ENGINE CONSOLE", color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = {
                            isTesting = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    ShellManager.runDiagnostic(engineMode)
                                }
                                consoleOutput = res
                                isTesting = false
                            }
                        },
                        enabled = !isTesting,
                        colors = ButtonDefaults.buttonColors(containerColor = neonCyan),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isTesting) "TESTING..." else "TEST ENGINE",
                            color = Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF06080A), RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = consoleOutput,
                        color = neonGreen,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
fun StatCard(
    title: String,
    value: String,
    subValue: String,
    accent: Color,
    cardColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(cardColor, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(value, color = accent, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text(subValue, color = Color.LightGray, fontSize = 11.sp)
    }
}

@Composable
fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.Gray, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
