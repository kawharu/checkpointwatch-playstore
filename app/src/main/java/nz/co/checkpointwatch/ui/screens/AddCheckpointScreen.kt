package nz.co.checkpointwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import nz.co.checkpointwatch.data.models.CheckpointType
import nz.co.checkpointwatch.ui.theme.*
import nz.co.checkpointwatch.viewmodel.CheckpointViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCheckpointScreen(
    viewModel: CheckpointViewModel,
    latitude: Double,
    longitude: Double,
    onBack: () -> Unit,
    onPickLocation: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    var gateError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(latitude, longitude) {
        viewModel.startAddingCheckpoint(latitude, longitude)
    }

    fun submit() {
        gateError = null
        scope.launch {
            viewModel.saveCheckpoint { success, reason ->
                if (success) {
                    onBack()
                } else {
                    gateError = reason ?: "Submission failed"
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Report Checkpoint", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.cancelAdding()
                        onBack()
                    }) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { submit() }
                    ) {
                        Icon(Icons.Default.Check, "Save", tint = AccentGreen)
                        Spacer(Modifier.width(4.dp))
                        Text("Save", color = AccentGreen)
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
        val state = uiState.addState ?: return@Scaffold

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Integrity gate error banner (shown when submission is blocked)
            gateError?.let { err ->
                Surface(
                    color = PoliceRed.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Report,
                            contentDescription = null,
                            tint = PoliceRed
                        )
                        Text(
                            err,
                            color = PoliceRed,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            // Location preview
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Location", fontWeight = FontWeight.SemiBold, color = TextSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        String.format("Lat: %.5f, Lng: %.5f", state.latitude, state.longitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    
                    // Show reverse geocoded address if available
                    if (state.address.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.address,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    // Tap to open the manual location picker
                    Text(
                        "Click here to select location on map",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentCyan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onPickLocation() }
                            .padding(vertical = 6.dp)
                    )
                }
            }

            // Checkpoint type selection
            Text("Checkpoint Type", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CheckpointType.entries.forEach { type ->
                    val isSelected = state.selectedType == type
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.updateAddType(type) }
                            .then(
                                if (isSelected) Modifier.border(
                                    2.dp, when (type) {
                                        CheckpointType.POLICE -> PoliceRed
                                        CheckpointType.HAZARD -> HazardYellow
                                        CheckpointType.RADAR -> RadarAmber
                                        CheckpointType.NZTA -> NZTAGreen
                                    },
                                    RoundedCornerShape(12.dp)
                                ) else Modifier
                            ),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) DarkSurface else DarkSurfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(type.emoji, fontSize = 28.sp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    type.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (isSelected) {
                                Icon(
                                    Icons.Default.Check,
                                    "Selected",
                                    tint = AccentGreen,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Description
            Text("Notes (optional)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            OutlinedTextField(
                value = state.description,
                onValueChange = { viewModel.updateAddDescription(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp),
                placeholder = { Text("e.g. Police checkpoint near gas station", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = TextSecondary,
                    cursorColor = AccentCyan
                ),
                shape = RoundedCornerShape(12.dp),
                maxLines = 3
            )

            Spacer(Modifier.height(80.dp))
        }
    }
}