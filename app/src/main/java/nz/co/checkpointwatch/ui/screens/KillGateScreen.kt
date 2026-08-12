package nz.co.checkpointwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nz.co.checkpointwatch.ui.theme.DarkSurface
import nz.co.checkpointwatch.ui.theme.PoliceRed
import nz.co.checkpointwatch.ui.theme.TextPrimary
import nz.co.checkpointwatch.ui.theme.TextSecondary

/**
 * Full-screen gate shown when the publisher has disabled the app via the
 * remote kill switch. Blocks the entire UI and shows a clear message.
 */
@Composable
fun KillGateScreen(
    message: String = "Your app has been disabled by the publisher."
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkSurface),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Block,
                contentDescription = null,
                tint = PoliceRed,
                modifier = Modifier.size(64.dp)
            )

            Spacer(Modifier.height(24.dp))

            Text(
                "App Disabled",
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(12.dp))

            Text(
                message.ifBlank { "Your app has been disabled by the publisher." },
                color = TextSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}