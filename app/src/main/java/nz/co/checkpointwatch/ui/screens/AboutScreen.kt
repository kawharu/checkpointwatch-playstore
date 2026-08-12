package nz.co.checkpointwatch.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import nz.co.checkpointwatch.network.ApiClient
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun AboutScreen(viewModel: CheckpointViewModel) {
    val scope = rememberCoroutineScope()

    val scrollState = rememberScrollState()

    var debugInfo by remember { mutableStateOf<ApiClient.DebugResponse?>(null) }
    var healthOk by remember { mutableStateOf<Boolean?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var lastRefreshed by remember { mutableStateOf<Long?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val timeFormat = remember { SimpleDateFormat("h:mm:ss a", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }

    fun refresh() {
        scope.launch {
            isLoading = true
            errorMessage = null
            try {
                healthOk = ApiClient.healthCheck()
                debugInfo = ApiClient.getDebugInfo()
                lastRefreshed = System.currentTimeMillis()
            } catch (e: Exception) {
                errorMessage = e.message ?: "Unknown error"
                healthOk = false
                debugInfo = null
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── App credits ─────────────────────────────────────────────
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Checkpoint Watch NZ",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = AccentCyan
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "App developed and published by Sevenko Apps.",
                    color = TextPrimary,
                    fontSize = 14.sp
                )
                Text(
                    "Copyright 2026. All rights reserved.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Real-time police checkpoint alerts for New Zealand.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        }

        // ── Server connection ───────────────────────────────────────
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Server Connection",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Status", color = TextSecondary)
                    when (healthOk) {
                        true -> Surface(
                            color = AccentGreen.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                "Connected",
                                color = AccentGreen,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        false -> Surface(
                            color = PoliceRed.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                "Disconnected",
                                color = PoliceRed,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        else -> Text("Checking...", color = TextSecondary, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Server Online", color = TextSecondary)
                    Text(
                        if (debugInfo?.serverOnline == true) "Yes" else "No",
                        color = if (debugInfo?.serverOnline == true) AccentGreen else PoliceRed,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Active Checkpoints", color = TextSecondary)
                    Text(
                        debugInfo?.checkpointCount?.toString() ?: "—",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Last Sync", color = TextSecondary)
                    Text(
                        debugInfo?.lastApiSuccessTime?.let { formatTime(it, timeFormat, dateFormat) } ?: "Never",
                        color = if (debugInfo?.lastApiSuccessTime != null) AccentGreen else TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Last Request", color = TextSecondary)
                    Text(
                        debugInfo?.lastApiRequestHandlerTime?.let { formatTime(it, timeFormat, dateFormat) } ?: "Never",
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }

                if (debugInfo?.lastApiError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Last Error: ${debugInfo!!.lastApiError}",
                        color = PoliceRed,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                if (errorMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        errorMessage!!,
                        color = PoliceRed,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // ── Refresh ─────────────────────────────────────────────────
        Button(
            onClick = {
                refresh()
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = NZBlack),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Refresh, "Refresh", modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Refresh Status", fontWeight = FontWeight.Bold)
        }

        if (isLoading && debugInfo == null) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AccentCyan)
            }
        }

        if (lastRefreshed != null) {
            Text(
                "Last refreshed: ${timeFormat.format(Date(lastRefreshed!!))}",
                color = TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}

private fun formatTime(epochMs: Long, timeFormat: SimpleDateFormat, dateFormat: SimpleDateFormat): String {
    val date = Date(epochMs)
    return "${dateFormat.format(date)} ${timeFormat.format(date)}"
}