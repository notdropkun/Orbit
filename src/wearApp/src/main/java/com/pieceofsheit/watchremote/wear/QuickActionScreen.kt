package com.pieceofsheit.watchremote.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text

/**
 * Minimal round-screen status for a tile quick action.
 */
@Composable
fun QuickActionScreen(
    message: String,
    showOpenOrbit: Boolean,
    onOpenOrbit: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OrbitColor.Background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 40.dp),
        ) {
            OrbitRing()
            Text(
                text = "ORBIT",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = OrbitColor.Text,
            )
            Text(
                text = message,
                fontSize = 12.sp,
                color = OrbitColor.Muted,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            if (showOpenOrbit) {
                OrbitActionChip(
                    label = "Open Orbit",
                    selected = true,
                    accent = OrbitColor.Windows,
                    onClick = onOpenOrbit,
                    modifier = Modifier.fillMaxWidth(0.76f),
                )
            }
        }
    }
}
