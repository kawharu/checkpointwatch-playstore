package nz.co.checkpointwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import nz.co.checkpointwatch.telemetry.TelemetryReporter
import nz.co.checkpointwatch.viewmodel.ApiLedgerEntry
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel
import nz.co.checkpointwatch.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    viewModel: CheckpointViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsState()

    val isSignedIn = uiState.isSignedIn
    val integrityScore = uiState.integrityScore
    val isIntegrityLoading = uiState.isIntegrityLoading
    val history = uiState.integrityHistory
    val historyTotal = uiState.integrityHistoryTotal
    val historyPage = uiState.integrityHistoryPage
    val isHistoryLoading = uiState.isHistoryLoading

    // State for account management
    var username by remember { mutableStateOf("") }
    var usernameSignIn by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var successMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    // Get current device ID for display
    val deviceId = remember {
        try {
            TelemetryReporter.getDeviceId(context)
        } catch (e: Exception) {
            "Unknown"
        }
    }

    // Load integrity profile + first history page on first composition.
    LaunchedEffect(Unit) {
        viewModel.refreshIntegrity()
        viewModel.loadIntegrityHistory(page = 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Text(
            "Account",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Spacer(Modifier.height(8.dp))

        // Account Status Card
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isSignedIn) "Signed In" else "Signed Out",
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSignedIn) AccentGreen else PoliceRed
                    )

                    if (isSignedIn) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Signed In",
                            tint = AccentGreen
                        )
                    } else {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "Signed Out",
                            tint = PoliceRed
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    if (isSignedIn) "Your profile is linked to ${uiState.username ?: "your account"}"
                    else "Profile linked to device only",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Integrity Score Card
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Integrity Score",
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )

                    if (isIntegrityLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        val scoreColor = when {
                            integrityScore >= 4.0 -> AccentGreen
                            integrityScore >= 3.0 -> AccentCyan
                            integrityScore >= 2.0 -> RadarAmber
                            else -> PoliceRed
                        }

                        Text(
                            "%.1f/5.0".format(integrityScore),
                            fontWeight = FontWeight.Bold,
                            color = scoreColor
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    getIntegrityDescription(integrityScore),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Current Device ID
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Current Device",
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    deviceId,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(DarkBackground)
                        .padding(8.dp)
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    if (!isSignedIn)
                        "Reports made from this device are tied to this device ID. Register a username to keep your integrity score across devices."
                    else
                        "Your account is linked to your username and will transfer to new devices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        if (!isSignedIn) {
            // Sign Up Section
            Text(
                "Create Account",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = TextSecondary,
                            cursorColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = TextSecondary
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = TextSecondary,
                            cursorColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirm Password") },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = TextSecondary
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = TextSecondary,
                            cursorColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )

                    Spacer(Modifier.height(16.dp))

                    if (errorMessage.isNotEmpty()) {
                        Text(
                            errorMessage,
                            color = PoliceRed,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(8.dp))
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                if (username.isBlank()) {
                                    errorMessage = "Username cannot be empty"
                                    return@launch
                                }

                                if (password.length < 6) {
                                    errorMessage = "Password must be at least 6 characters"
                                    return@launch
                                }

                                if (password != confirmPassword) {
                                    errorMessage = "Passwords do not match"
                                    return@launch
                                }

                                isLoading = true
                                errorMessage = ""
                                successMessage = ""

                                viewModel.registerAccount(username, password) { err ->
                                    isLoading = false
                                    if (err == null) {
                                        successMessage = "Account created — your integrity score is now 3.0"
                                        username = ""
                                        password = ""
                                        confirmPassword = ""
                                    } else {
                                        errorMessage = err
                                    }
                                }
                            }
                        },
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentGreen,
                            contentColor = NZBlack
                        )
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Create Account")
                        }
                    }
                }
            }

            // Sign In Section
            Text(
                "Or Sign In",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = usernameSignIn,
                        onValueChange = { usernameSignIn = it },
                        label = { Text("Username") },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = TextSecondary,
                            cursorColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = TextSecondary
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = TextSecondary,
                            cursorColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(8.dp)
                    )

                    Spacer(Modifier.height(16.dp))

                    if (errorMessage.isNotEmpty()) {
                        Text(
                            errorMessage,
                            color = PoliceRed,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(8.dp))
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                if (usernameSignIn.isBlank()) {
                                    errorMessage = "Username cannot be empty"
                                    return@launch
                                }

                                if (password.isBlank()) {
                                    errorMessage = "Password cannot be empty"
                                    return@launch
                                }

                                isLoading = true
                                errorMessage = ""
                                successMessage = ""

                                viewModel.login(usernameSignIn, password) { err ->
                                    isLoading = false
                                    if (err == null) {
                                        successMessage = "Signed in as $usernameSignIn"
                                        usernameSignIn = ""
                                        password = ""
                                    } else {
                                        errorMessage = err
                                    }
                                }
                            }
                        },
                        enabled = !isLoading,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = NZBlack
                        )
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Sign In")
                        }
                    }
                }
            }
        } else {
            // Signed In Actions
            Text(
                "Account Options",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = AccentCyan
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                uiState.username ?: "Account",
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                "Signed in",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Button(
                        onClick = {
                            viewModel.logout()
                            successMessage = "Signed out"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PoliceRed,
                            contentColor = TextPrimary
                        )
                    ) {
                        Text("Sign Out")
                    }
                }
            }
        }

        if (successMessage.isNotEmpty()) {
            Text(
                successMessage,
                color = AccentGreen,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Integrity History
        Text(
            "Integrity History",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )

        if (history.isEmpty() && !isHistoryLoading) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
            ) {
                Text(
                    "No integrity transactions yet. Submit checkpoints to build your score.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            // History list — each entry shows the integrity transaction delta.
            history.forEach { entry ->
                HistoryItemCard(entry)
            }

            // Pagination controls
            val totalPages = if (historyTotal > 0) ((historyTotal + 19) / 20) else 1
            if (totalPages > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { viewModel.loadIntegrityHistory(page = historyPage - 1) },
                        enabled = historyPage > 1 && !isHistoryLoading
                    ) {
                        Text("Previous")
                    }

                    Spacer(Modifier.width(16.dp))

                    Text(
                        "$historyPage / $totalPages",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Spacer(Modifier.width(16.dp))

                    TextButton(
                        onClick = { viewModel.loadIntegrityHistory(page = historyPage + 1) },
                        enabled = historyPage < totalPages && !isHistoryLoading
                    ) {
                        Text("Next")
                    }
                }
            }

            if (isHistoryLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryItemCard(entry: ApiLedgerEntry) {
    val delta = entry.delta
    val isPositive = delta > 0
    val deltaColor = if (isPositive) AccentGreen else PoliceRed
    val deltaText = if (isPositive) "+%.1f".format(delta) else "%.1f".format(delta)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.reason.ifBlank { "Integrity update" },
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    formatTimestamp(entry.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            Text(
                deltaText,
                fontWeight = FontWeight.Bold,
                color = deltaColor
            )
        }
    }
}

private fun formatTimestamp(epochMillis: Long): String {
    if (epochMillis <= 0) return ""
    return try {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(epochMillis))
    } catch (e: Exception) {
        ""
    }
}

fun getIntegrityDescription(score: Double): String {
    return when {
        score >= 4.5 -> "Excellent — highly trusted contributor"
        score >= 4.0 -> "Very good — trusted contributor"
        score >= 3.0 -> "Good — reliable contributor"
        score >= 2.0 -> "Moderate — building trust"
        score >= 1.0 -> "Low — submissions may be restricted"
        else -> "Very low — submissions are blocked"
    }
}
