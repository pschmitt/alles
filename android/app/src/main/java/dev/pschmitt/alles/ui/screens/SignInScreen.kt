package dev.pschmitt.alles.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.BuildConfig
import dev.pschmitt.alles.ui.components.pressable
import dev.pschmitt.alles.ui.theme.Alles

@Composable
fun SignInScreen(error: String?, onSignIn: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(72.dp))
        Mark()
        Spacer(Modifier.height(48.dp))
        Text(
            "alles.",
            style =
                MaterialTheme.typography.displayLarge.copy(fontSize = 88.sp, lineHeight = 80.sp),
            color = Alles.Text,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "Your home, your tasks and Hermes. One place, works offline.",
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
            color = Alles.TextSoft,
            modifier = Modifier.width(300.dp),
        )
        Spacer(Modifier.weight(1f))
        if (error != null) {
            Text(error, color = Alles.Coral, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
        }
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(Alles.Lime)
                    .pressable(onClick = onSignIn, label = "Sign in"),
        ) {
            Text(
                "Sign in with Authelia",
                color = Alles.Ink,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp),
            )
            Spacer(Modifier.width(10.dp))
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Alles.Ink,
            )
        }
        Text(
            BuildConfig.DEFAULT_SERVER_URL.removePrefix("https://") + " · two-factor required",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = Alles.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 28.dp),
        )
    }
}

/** The four-shape mark, popping in one after another. */
@Composable
private fun Mark() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val shapes: List<Pair<Shape, androidx.compose.ui.graphics.Color>> =
        listOf(
            RoundedCornerShape(32.dp, 32.dp, 8.dp, 32.dp) to Alles.Lime,
            CircleShape to Alles.Coral,
            CircleShape to Alles.Sky,
            RoundedCornerShape(8.dp, 32.dp, 32.dp, 32.dp) to Alles.Sun,
        )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shapes.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { col, (shape, color) ->
                    val index = row * 2 + col
                    val scale by
                        animateFloatAsState(
                            if (shown) 1f else 0f,
                            spring(
                                dampingRatio = 0.45f,
                                stiffness = Spring.StiffnessLow - index * 20f,
                            ),
                            label = "mark$index",
                        )
                    Box(Modifier.size(95.dp).scale(scale).clip(shape).background(color))
                }
            }
        }
    }
}
