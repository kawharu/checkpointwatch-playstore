package nz.co.checkpointwatch.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nz.co.checkpointwatch.ui.theme.*

/**
 * Driver-safety disclaimer shown once on COLD START only (app launched from
 * closed, not resumed from background). The user must tap "I Agree" before the
 * app is usable. It makes clear Checkpoint Watch is not for enabling impaired
 * driving and points to the NZ Alcohol Drug Helpline.
 */
@Composable
fun DriverSafetyDialog(onAgree: () -> Unit) {
    AlertDialog(
        onDismissRequest = { /* no dismiss — must acknowledge */ },
        containerColor = DarkSurface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                "Drive Safe",
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Driving impaired is dangerous and illegal.",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Text(
                    "Checkpoint Watch is not for enabling impaired driving. " +
                        "Please do not use this app to drive while under the " +
                        "influence of alcohol or drugs.",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Text(
                    "If you have a problem with alcohol or drugs, help is " +
                        "available — free, confidential, 24/7:",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Text(
                    "Alcohol Drug Helpline\n0800 787 797",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAgree,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = NZBlack
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("I Agree", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    )
}