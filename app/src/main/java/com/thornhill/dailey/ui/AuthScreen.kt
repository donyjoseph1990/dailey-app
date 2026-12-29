package com.thornhill.dailey.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun AuthScreen(
    loading: Boolean,
    errorMsg: String?,
    infoMsg: String?,
    suggestRegister: Boolean,
    shakeTick: Int,
    autoSignInTick: Int,
    onClearMessages: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var isCreate by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { entered = true }
    LaunchedEffect(autoSignInTick) {
        if (autoSignInTick > 0) isCreate = false
    }

    val shakeX = remember { Animatable(0f) }
    LaunchedEffect(shakeTick) {
        if (shakeTick > 0) {
            shakeX.snapTo(0f)
            shakeX.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 420
                    -18f at 60
                    18f at 130
                    -12f at 200
                    12f at 270
                    -5f at 340
                    0f at 420
                }
            )
        }
    }

    val inf = rememberInfiniteTransition(label = "auth_anim")
    val ringAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(6500, easing = LinearEasing), RepeatMode.Restart),
        label = "ring_angle"
    )
    val floatY by inf.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logo_float"
    )
    val barPulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "bars"
    )
    val shimmer by inf.animateFloat(
        initialValue = -160f,
        targetValue = 420f,
        animationSpec = infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "shimmer"
    )
    val orbDrift by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "orb"
    )

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF42A5F5).copy(alpha = 0.75f),
            Color(0xFF26C6DA).copy(alpha = 0.45f),
            Color(0xFF7E57C2).copy(alpha = 0.75f)
        ),
        start = Offset(shimmer, 0f),
        end = Offset(shimmer + 320f, 360f)
    )

    val titleBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF90CAF9), Color(0xFFFFFFFF), Color(0xFF80DEEA), Color(0xFF90CAF9)),
        start = Offset(shimmer, 0f),
        end = Offset(shimmer + 220f, 40f)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1020))
    ) {
        // Ambient animated background orbs
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dx = sin(orbDrift) * size.width * 0.08f
            val dy = cos(orbDrift) * size.height * 0.06f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x442196F3), Color.Transparent),
                    center = Offset(size.width * 0.22f + dx, size.height * 0.18f + dy),
                    radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f,
                center = Offset(size.width * 0.22f + dx, size.height * 0.18f + dy)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x3826C6DA), Color.Transparent),
                    center = Offset(size.width * 0.85f - dx, size.height * 0.80f - dy),
                    radius = size.width * 0.8f
                ),
                radius = size.width * 0.8f,
                center = Offset(size.width * 0.85f - dx, size.height * 0.80f - dy)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Animated Dailey Logo
            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(tween(500)) + slideInVertically(
                    spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow)
                ) { -it / 2 }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .graphicsLayer { translationY = floatY },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            rotate(degrees = ringAngle) {
                                drawCircle(
                                    brush = Brush.sweepGradient(
                                        listOf(
                                            Color(0xFF42A5F5),
                                            Color(0xFF26C6DA),
                                            Color(0xFF7E57C2),
                                            Color(0xFF42A5F5)
                                        )
                                    ),
                                    radius = r - 4.dp.toPx(),
                                    style = Stroke(width = 3.5.dp.toPx())
                                )
                            }
                            drawCircle(
                                brush = Brush.linearGradient(
                                    listOf(Color(0xFF17223D), Color(0xFF0F172A))
                                ),
                                radius = r - 10.dp.toPx()
                            )
                            // Rising pulse bars representing Dailey cashflow
                            val barW = 7.dp.toPx()
                            val gap = 6.dp.toPx()
                            val baseY = size.height * 0.68f
                            val cx = size.width / 2f
                            val heights = listOf(
                                18f + sin(barPulse) * 6f,
                                28f + sin(barPulse + 1.1f) * 7f,
                                22f + sin(barPulse + 2.2f) * 6f
                            )
                            val colors = listOf(Color(0xFF42A5F5), Color(0xFF26C6DA), Color(0xFF66BB6A))
                            for (i in 0..2) {
                                val h = heights[i].dp.toPx()
                                val x = cx - (barW * 1.5f + gap) + i * (barW + gap)
                                drawRoundRect(
                                    color = colors[i],
                                    topLeft = Offset(x, baseY - h),
                                    size = Size(barW, h),
                                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Dailey",
                        style = TextStyle(
                            brush = titleBrush,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Track income, spending & accounts effortlessly",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9FB0CC)
                    )
                }
            }

            Spacer(Modifier.height(26.dp))

            // Animated Login Box
            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(tween(600, delayMillis = 120)) + slideInVertically(
                    spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow)
                ) { it / 2 }
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(shakeX.value.roundToInt(), 0) }
                        .animateContentSize(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.5.dp, borderBrush),
                    colors = CardDefaults.cardColors(containerColor = Color(0xE6141C30))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Animated pill switcher
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0D1424))
                                .padding(4.dp)
                        ) {
                            listOf(false to "Sign In", true to "Create Account").forEach { (flag, label) ->
                                val active = isCreate == flag
                                val bg by animateColorAsState(
                                    targetValue = if (active) Color(0xFF2196F3) else Color.Transparent,
                                    animationSpec = tween(220),
                                    label = "tab_bg"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(bg)
                                        .clickable {
                                            if (isCreate != flag) {
                                                onClearMessages()
                                                isCreate = flag
                                            }
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) Color.White else Color(0xFF8FA3C2),
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = isCreate,
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInHorizontally { if (targetState) it / 5 else -it / 5 }) togetherWith
                                    (fadeOut(tween(150)) + slideOutHorizontally { if (targetState) -it / 5 else it / 5 })
                            },
                            label = "auth_heading"
                        ) { creating ->
                            Text(
                                text = if (creating) "Create your Dailey account" else "Welcome back",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF42A5F5),
                                unfocusedBorderColor = Color(0xFF2D3C5C),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedLabelColor = Color(0xFF90CAF9),
                                unfocusedLabelColor = Color(0xFF8FA3C2)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (min 6 chars)") },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                TextButton(onClick = { showPass = !showPass }) {
                                    Text(if (showPass) "Hide" else "Show", color = Color(0xFF90CAF9))
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF42A5F5),
                                unfocusedBorderColor = Color(0xFF2D3C5C),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedLabelColor = Color(0xFF90CAF9),
                                unfocusedLabelColor = Color(0xFF8FA3C2)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (!infoMsg.isNullOrBlank()) {
                            Surface(
                                color = Color(0xFF1B3A4B),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF26C6DA)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = infoMsg,
                                    color = Color(0xFFB2EBF2),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (!errorMsg.isNullOrBlank()) {
                            Surface(
                                color = Color(0xFF3E1E28),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFEF5350)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMsg,
                                    color = Color(0xFFFFCDD2),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (isCreate) onSignUp(email, password) else onSignIn(email, password)
                            },
                            enabled = !loading && email.contains("@") && password.length >= 6,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2196F3)),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            if (loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Text(
                                    text = if (isCreate) "Create Account & Continue" else "Sign In",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        if (suggestRegister && !isCreate) {
                            FilledTonalButton(
                                onClick = {
                                    onClearMessages()
                                    isCreate = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = Color(0xFF26C6DA).copy(alpha = 0.22f),
                                    contentColor = Color(0xFF80DEEA)
                                ),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("Create Account Below", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Offline-first · Multi-currency · Cloud Sync",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF6B7F9F)
            )
        }
    }
}
