package com.metroplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metroplayer.R

/** Прощальный экран: показывается один раз при первом запуске этой версии. */
@Composable
fun FarewellScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val soft = Color(0xFFD6EAF8)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2479B8), Color(0xFF14568A))))
            // нажатия не должны проходить на экран под нами
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.farewell_bin),
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.padding(top = 24.dp).fillMaxWidth(0.85f).align(Alignment.CenterHorizontally)
            )
            MText("Goodbye,\nMetro Player", 44, Modifier.padding(top = 12.dp), FontWeight.SemiBold, Color.White, lh = 1.15f)
            MText(
                "This is the final update. There will be no more updates.",
                19, Modifier.padding(top = 16.dp), color = Color.White
            )
            MText(
                "Thank you to all listeners for sticking with the player, and to our tester meoww (aka vanilla) for every build checked.",
                17, Modifier.padding(top = 12.dp), color = soft
            )
            MText("Sorry, and thank you for listening ♥", 19, Modifier.padding(top = 16.dp), FontWeight.SemiBold, Color.White)
            MText("— corei5", 16, Modifier.padding(top = 6.dp), color = soft)
            Box(
                Modifier
                    .padding(top = 24.dp)
                    .fillMaxWidth()
                    .metroPress(onClick = onClose)
                    .background(Color(0xFFE6F4FD))
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                MText("continue", 19, weight = FontWeight.SemiBold, color = Color(0xFF14568A))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
