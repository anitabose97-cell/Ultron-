package com.ultron.assistant.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultron.assistant.network.NetworkTier
import com.ultron.assistant.network.UltronConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class CoreState { IDLE, LISTENING, THINKING, SPEAKING }
data class HudMessage(val sender: String, val text: String, val badge: String)

private val VoidBlack = Color(0xFF050609)
private val HudGlass = Color(0xCC0C1017)
private val HudBorder = Color(0x26FFFFFF)
private val OrbCyan = Color(0xFF38BDF8)
private val OrbNeural = Color(0xFF818CF8)
private val OrbThink = Color(0xFFEF4444)
private val InkPrimary = Color(0xFFF8FAFC)
private val InkSecondary = Color(0xFF94A3B8)

private data class StarParticle(
    val nx: Float,
    val ny: Float,
    val r: Float,
    val spd: Float,
    val ph: Float,
    val violet: Boolean
)

@Composable
fun HeavyBackgroundCanvas(
    amplitude: Float,
    state: CoreState,
    particleCount: Int = 80
) {
    val particles = remember(particleCount) {
        val rng = Random(2026)
        List(particleCount) {
            StarParticle(
                nx = rng.nextFloat(),
                ny = rng.nextFloat(),
                r = 1.3f + rng.nextFloat() * 2.4f,
                spd = 0.4f + rng.nextFloat() * 1.1f,
                ph = rng.nextFloat() * 6.283185f,
                violet = rng.nextFloat() > 0.65f
            )
        }
    }
    val w1 = remember { Path() }
    val w2 = remember { Path() }
    val inf = rememberInfiniteTransition(label = "bg")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            tween(
                durationMillis = if (state == CoreState.THINKING) 2800 else 6400,
                easing = LinearEasing
            )
        ),
        label = "bg_phase"
    )
    val amp = amplitude.coerceIn(0f, 1f)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.36f
        val dx = sin(phase) * w * 0.14f
        val dy = cos(phase * 0.85f) * h * 0.08f
        val glow = if (state == CoreState.THINKING) OrbThink else OrbCyan

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.18f + amp * 0.15f), Color.Transparent),
                center = Offset(cx + dx, cy + dy),
                radius = minOf(w, h) * (0.75f + amp * 0.15f)
            ),
            radius = minOf(w, h) * (0.75f + amp * 0.15f),
            center = Offset(cx + dx, cy + dy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(OrbNeural.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w * 0.2f - dx * 0.5f, h * 0.76f),
                radius = minOf(w, h) * 0.58f
            ),
            radius = minOf(w, h) * 0.58f,
            center = Offset(w * 0.2f - dx * 0.5f, h * 0.76f)
        )

        w1.reset()
        w2.reset()
        val baseAmp = 14f + amp * 44f + if (state == CoreState.LISTENING) 14f else 0f
        for (i in 0..48) {
            val t = i / 48f
            val x = t * w
            val y1 = cy + sin(t * 12.566f + phase * 2f) * baseAmp
            val y2 = cy + cos(t * 18.849f - phase * 1.5f) * (baseAmp * 0.55f)
            if (i == 0) {
                w1.moveTo(x, y1)
                w2.moveTo(x, y2)
            } else {
                w1.lineTo(x, y1)
                w2.lineTo(x, y2)
            }
        }
        drawPath(w1, glow.copy(alpha = 0.25f), style = Stroke(2.2f))
        drawPath(w2, OrbNeural.copy(alpha = 0.18f), style = Stroke(1.6f))

        for (p in particles) {
            val px = ((p.nx + sin(phase * p.spd + p.ph) * 0.04f) * w).coerceIn(0f, w)
            val py = ((p.ny + cos(phase * p.spd + p.ph) * 0.04f) * h).coerceIn(0f, h)
            val a = (0.16f + ((sin(phase * 2f + p.ph) + 1f) * 0.5f) * 0.34f + amp * 0.25f)
                .coerceIn(0.1f, 0.88f)
            drawCircle(
                color = (if (p.violet) OrbNeural else OrbCyan).copy(alpha = a),
                radius = p.r + amp * 2f,
                center = Offset(px, py)
            )
        }
    }
}

@Composable
fun NeuralOrbCanvas(
    state: CoreState,
    amplitude: Float,
    modifier: Modifier = Modifier.size(205.dp)
) {
    val transition = rememberInfiniteTransition(label = "neural_orb")
    val spinDeg by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    CoreState.THINKING -> 1500
                    CoreState.LISTENING -> 2600
                    else -> 5400
                },
                easing = LinearEasing
            )
        ),
        label = "orb_rotation"
    )
    val breath by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == CoreState.THINKING) 900 else 2000,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )

    val ringPath = remember { Path() }
    val amp = amplitude.coerceIn(0f, 1f)

    val coreColor = when (state) {
        CoreState.IDLE -> OrbCyan
        CoreState.LISTENING -> Color(0xFF22D3EE)
        CoreState.THINKING -> OrbThink
        CoreState.SPEAKING -> OrbNeural
    }

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.25f * breath
        val pulseRadius = baseRadius + (amp * 22.dp.toPx())

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreColor.copy(alpha = 0.34f),
                    OrbNeural.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = center,
                radius = pulseRadius + 38.dp.toPx()
            ),
            radius = pulseRadius + 38.dp.toPx(),
            center = center
        )

        ringPath.reset()
        val segments = 64
        val radSpin = Math.toRadians(spinDeg.toDouble()).toFloat()
        for (i in 0..segments) {
            val theta = (i.toFloat() / segments) * (2f * PI.toFloat())
            val ripple = sin(theta * 6f + radSpin * 2f) * (3.dp.toPx() + amp * 12.dp.toPx())
            val r = pulseRadius + 8.dp.toPx() + ripple
            val x = center.x + cos(theta) * r
            val y = center.y + sin(theta) * r
            if (i == 0) ringPath.moveTo(x, y) else ringPath.lineTo(x, y)
        }
        ringPath.close()
        drawPath(
            path = ringPath,
            color = coreColor.copy(alpha = 0.78f),
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.85f),
                    coreColor.copy(alpha = 0.75f),
                    VoidBlack.copy(alpha = 0.92f)
                ),
                center = Offset(center.x - baseRadius * 0.25f, center.y - baseRadius * 0.25f),
                radius = baseRadius * 1.15f
            ),
            radius = baseRadius,
            center = center
        )

        val orbitR = pulseRadius + 18.dp.toPx()
        drawArc(
            color = InkPrimary.copy(alpha = 0.45f),
            startAngle = spinDeg,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(center.x - orbitR, center.y - orbitR),
            size = Size(orbitR * 2f, orbitR * 2f),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun UltronNeuralOrbHud(
    state: CoreState,
    amplitude: Float,
    tier: NetworkTier,
    battery: Int,
    hasScreenContext: Boolean,
    wakeOn: Boolean,
    messages: List<HudMessage>,
    onMic: () -> Unit,
    onWake: () -> Unit,
    onSend: (String) -> Unit,
    onConfig: () -> Unit
) {
    var draft by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        HeavyBackgroundCanvas(amplitude = amplitude, state = state, particleCount = 80)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(HudGlass)
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (state == CoreState.THINKING) OrbThink else OrbCyan)
                    )
                    Column {
                        Text(
                            text = "ULTRON // NEURAL HUD",
                            color = InkPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${tier.name} · BAT $battery%${if (hasScreenContext) " · SCREEN" else ""}",
                            color = InkSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OrbActionPill(
                        label = if (wakeOn) "WAKE:ON" else "WAKE",
                        active = wakeOn,
                        onClick = onWake
                    )
                    OrbActionPill(
                        label = "KEYS",
                        active = false,
                        onClick = onConfig
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                NeuralOrbCanvas(state = state, amplitude = amplitude)
                Text(
                    text = state.name,
                    color = if (state == CoreState.THINKING) OrbThink else OrbCyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (hasScreenContext) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OrbActionPill(
                        label = "What's on screen?",
                        active = true,
                        onClick = { onSend("What is on my screen right now? Summarize concisely.") }
                    )
                    OrbActionPill(
                        label = "Explain context",
                        active = false,
                        onClick = { onSend("Explain the main content on my screen.") }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(HudGlass)
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages) { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${item.sender} · [${item.badge}]",
                            color = OrbCyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                        Text(
                            text = item.text,
                            color = InkPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(HudGlass)
                    .border(1.dp, HudBorder, RoundedCornerShape(18.dp))
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text("Ask Ultron or hold Home...", color = InkSecondary, fontSize = 12.sp)
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary,
                        focusedBorderColor = OrbCyan,
                        unfocusedBorderColor = HudBorder
                    )
                )
                Button(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSend(draft.trim())
                            draft = ""
                        } else {
                            onMic()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state == CoreState.LISTENING) OrbNeural else OrbCyan,
                        contentColor = VoidBlack
                    )
                ) {
                    Text(
                        text = when {
                            draft.isNotBlank() -> "SEND"
                            state == CoreState.LISTENING -> "STOP"
                            else -> "MIC"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun UltronConfigDialog(
    cfg: UltronConfig,
    onDismiss: () -> Unit,
    onSave: (UltronConfig) -> Unit
) {
    var nv by remember { mutableStateOf(cfg.nvidiaApiKey) }
    var orKey by remember { mutableStateOf(cfg.openRouterApiKey) }
    var ojUrl by remember { mutableStateOf(cfg.openJarvisServerUrl) }
    var visModel by remember { mutableStateOf(cfg.onlineVisionModel) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E131D),
        title = { Text("OpenUltron + Vision Keys", color = InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = orKey,
                    onValueChange = { orKey = it },
                    label = { Text("OpenRouter Key (sk-or-...)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = nv,
                    onValueChange = { nv = it },
                    label = { Text("NVIDIA Key (nvapi-...)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = visModel,
                    onValueChange = { visModel = it },
                    label = { Text("Online Vision Model") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = ojUrl,
                    onValueChange = { ojUrl = it },
                    label = { Text("Optional OpenJarvis URL") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        cfg.copy(
                            nvidiaApiKey = nv,
                            openRouterApiKey = orKey,
                            onlineVisionModel = visModel,
                            openJarvisServerUrl = ojUrl
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun OrbActionPill(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) OrbCyan.copy(alpha = 0.2f) else Color(0x14FFFFFF))
            .border(1.dp, if (active) OrbCyan else HudBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) OrbCyan else InkPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
