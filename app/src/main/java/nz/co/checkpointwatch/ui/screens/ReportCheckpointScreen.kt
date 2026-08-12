package nz.co.checkpointwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Report
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import nz.co.checkpointwatch.data.models.Checkpoint
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Prefilled checkpoint report form. The checkpoint (type + location) and the
 * reporter (device/user) are locked; the user only supplies a reason and
 * optional notes. The report goes to the server for human review.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportCheckpointScreen(
    viewModel: CheckpointViewModel,
    checkpoint: Checkpoint,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val type = CheckpointType.fromNameOrDefault(checkpoint.type)

    var reason by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }

    // Preselected common reasons.
    val reasonOptions = listOf(
        "Checkpoint no longer active",
        "Wrong location",
        "Incorrect type",
        "Duplicate report",
        "Suspicious / false report",
        "Other"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Report Checkpoint", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { if (!isSubmitting) onBack() }) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkBackground,
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (submitted) {
                // Success state
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("✅", fontSize = 40.sp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Report Submitted",
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This checkpoint has been flagged for review. A moderator will decide whether it stays or is removed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onBack,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = NZBlack
                            )
                        ) {
                            Text("Done")
                        }
                    }
                }
                return@Column
            }

            // Locked checkpoint summary (prefilled)
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Checkpoint being reported",
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(type.emoji, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                type.label,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                "Reported ${timeFormat.format(Date(checkpoint.createdAt))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Lat: %.5f, Lng: %.5f".format(checkpoint.latitude, checkpoint.longitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    if (checkpoint.description.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            checkpoint.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Reason selection
            Text("Reason for report", fontWeight = FontWeight.SemiBold, color = TextPrimary)
            reasonOptions.forEach { option ->
                val selected = reason == option
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (selected) Modifier.background(
                            AccentCyan.copy(alpha = 0.12f),
                            RoundedCornerShape(12.dp)
                        ) else Modifier),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) AccentCyan.copy(alpha = 0.12f) else DarkSurfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { reason = option }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            option,
                            color = if (selected) AccentCyan else TextPrimary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Spacer(Modifier.weight(1f))
                        if (selected) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = AccentCyan
                            )
                        }
                    }
                }
            }

            // Notes
            Text("Additional notes (optional)", fontWeight = FontWeight.SemiBold, color = TextPrimary)
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                placeholder = { Text("Add any details that help the moderator decide...") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = TextSecondary,
                    cursorColor = AccentCyan
                ),
                shape = RoundedCornerShape(8.dp)
            )

            if (errorMessage.isNotEmpty()) {
                Text(
                    errorMessage,
                    color = PoliceRed,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    if (reason.isBlank()) {
                        errorMessage = "Please select a reason for the report"
                        return@Button
                    }
                    errorMessage = ""
                    isSubmitting = true
                    scope.launch {
                        viewModel.flagCheckpoint(checkpoint.id, reason, notes) { err ->
                            isSubmitting = false
                            if (err == null) {
                                submitted = true
                            } else {
                                errorMessage = err
                            }
                        }
                    }
                },
                enabled = !isSubmitting && reason.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PoliceRed,
                    contentColor = TextPrimary
                )
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = TextPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Submitting...")
                } else {
                    Icon(
                        Icons.Default.Report,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Submit Report")
                }
            }

            Text(
                "Reports are reviewed by a human moderator. Confirmed false reports reduce the submitter's integrity score.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}