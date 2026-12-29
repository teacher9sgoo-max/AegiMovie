// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie.ui

import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.eom.aegimovie.CameraController
import com.eom.aegimovie.MainViewModel
import com.eom.aegimovie.Phase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val HOLD_MS = 650

@Composable
fun CameraScreen(vm: MainViewModel, folder: String) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    // 카메라 화면에 들어올 때마다 새 미리보기를 만들어 연결한다
    val previewView = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE // 둥근 모서리 자르기 가능
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    var showSettings by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.bindCamera(owner, previewView) }
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    val topInset = with(density) { insets.getTop(this).toDp().value }
    val bottomInset = with(density) { insets.getBottom(this).toDp().value }

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Ink)) {
        val lay = ScreenLayout.compute(maxWidth.value, maxHeight.value, topInset, bottomInset)
        val left = with(density) { insets.getLeft(this, dir).toDp() }

        // ---------- 미리보기 (촬영될 9:16 화면 그대로) ----------
        val shape = if (lay.rounded) RoundedCornerShape(20.dp) else RoundedCornerShape(0.dp)
        Box(
            Modifier
                .offset(lay.previewLeft.dp, lay.previewTop.dp)
                .size(lay.previewW.dp, lay.previewH.dp)
                .clip(shape)
                .background(Color.Black)
        ) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            // 위쪽 그라데이션 + 상단 바
            Box(
                Modifier.fillMaxWidth().height(110.dp)
                    .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
            )
            TopBar(
                vm = vm, folder = folder,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = (maxOf(topInset - lay.previewTop, 0f) + 10f).dp, start = 14.dp + left, end = 14.dp),
            )

            // 간결 모드(S23 3버튼 내비 등)에서는 안내문을 미리보기 위쪽 작은 띠로 올린다
            if (lay.compact) {
                Text(
                    hintFor(vm.phase), color = Color.White, fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = (maxOf(topInset - lay.previewTop, 0f) + 48f).dp)
                        .background(Palette.Glass, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }

            // 날짜가 새겨질 자리 미리 보기 (실제 영상에는 촬영 날짜가 같은 위치에 들어감)
            if (vm.stampDate) DateChip(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp))

            AnimatedVisibility(
                visible = vm.phase == Phase.Paused,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(
                    "일시정지 · 이어 찍을 준비됐어요",
                    color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(Palette.Glass, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }

            // 카메라 화면이 안 나올 때: 이유 + 다시 연결 / 후면으로 바꾸기
            vm.cameraError?.let {
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(it, color = Color.White, textAlign = TextAlign.Center, lineHeight = 21.sp)
                    Spacer(Modifier.height(16.dp))
                    Row {
                        PillButton("다시 연결") { vm.bindCamera(owner, previewView) }
                        if (vm.camChoice != CameraController.Choice.BACK) {
                            Spacer(Modifier.width(10.dp))
                            PillButton("후면으로 바꾸기") { vm.setCam(CameraController.Choice.BACK, owner, previewView) }
                        }
                    }
                }
            }
            if (vm.mode == null && vm.cameraError == null) {
                Text("카메라 연결 중…", color = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center))
            }
        }

        // ---------- 하단 조작부 ----------
        Controls(
            vm = vm,
            lay = lay,
            onList = { vm.back() },
            onSettings = { showSettings = true },
            modifier = Modifier
                .offset(y = lay.controlsTop.dp)
                .fillMaxWidth()
                .height(lay.controlsH.dp),
        )

        if (showSettings) SettingsPanel(vm, onClose = { showSettings = false }) { c -> vm.setCam(c, owner, previewView) }
    }
}

@Composable
private fun TopBar(vm: MainViewModel, folder: String, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(Palette.Glass)
                .clickable(enabled = vm.phase == Phase.Idle) { vm.back() },
            contentAlignment = Alignment.Center,
        ) { BackIcon(Modifier.size(16.dp), Color.White) }
        Spacer(Modifier.width(8.dp))
        Text(folder, color = Palette.Cream, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        Text(
            vm.mode?.label ?: "준비 중", color = Color.White, fontSize = 12.sp,
            modifier = Modifier.background(Palette.Glass, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 4.dp),
        )
        Spacer(Modifier.weight(1f))
        if (vm.phase == Phase.Recording || vm.phase == Phase.Paused || vm.phase == Phase.Finishing) {
            Timer(vm.durationNanos, recording = vm.phase == Phase.Recording)
        }
    }
}

@Composable
private fun Timer(nanos: Long, recording: Boolean) {
    val sec = nanos / 1_000_000_000L
    val blink = rememberInfiniteTransition(label = "blink")
    val a by blink.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Row(
        Modifier.background(Palette.Glass, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(if (recording) Palette.Coral.copy(alpha = a) else Color(0xFFBDBDBD), CircleShape))
        Spacer(Modifier.width(6.dp))
        Text("%02d:%02d".format(sec / 60, sec % 60), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DateChip(modifier: Modifier) {
    val today = remember { SimpleDateFormat("yyyy. M. d.", Locale.KOREA).format(Date()) }
    Text(
        today, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.background(Color(0x59000000), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun hintFor(phase: Phase) = when (phase) {
    Phase.Idle -> "눌러서 촬영 시작"
    Phase.Recording -> "눌러서 일시정지 · 길게 눌러 완료"
    Phase.Paused -> "눌러서 이어 찍기 · 길게 눌러 완료"
    Phase.Finishing -> "마무리하는 중…"
    Phase.Processing -> "이어 붙이는 중…"
}

@Composable
private fun Controls(vm: MainViewModel, lay: ScreenLayout, onList: () -> Unit, onSettings: () -> Unit, modifier: Modifier) {
    val side = if (lay.compact) 46f else 52f
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(6.dp))
        if (!lay.compact) {
            Text(hintFor(vm.phase), color = Palette.Cream.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(4.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SideButton(side, "장면 목록", enabled = vm.phase == Phase.Idle, onClick = onList) {
                // 목록 아이콘 (세 줄)
                Canvas(Modifier.size(18.dp)) {
                    for (i in 0..2) drawRoundRect(Palette.Cream, Offset(0f, size.height * (0.12f + i * 0.33f)),
                        Size(size.width, size.height * 0.12f), CornerRadius(4f))
                }
            }
            RecordButton(vm, lay.buttonSize)
            SideButton(side, "카메라 설정", enabled = vm.phase == Phase.Idle, onClick = onSettings) {
                GearIcon(Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        ByEom()
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun SideButton(sizeDp: Float, label: String, enabled: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape)
            .semantics { contentDescription = label }
            .background(Color(0xFF26262B))
            .border(1.dp, Color(0x33FFFFFF), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.alpha(if (enabled) 1f else 0.35f)) { icon() } }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    Text(
        text, color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.Cream).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/** 카메라 설정: 카메라 선택, 날짜 새기기, 소리 녹음 */
@Composable
private fun SettingsPanel(vm: MainViewModel, onClose: () -> Unit, onCam: (CameraController.Choice) -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Palette.Card, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} // 패널 안 터치는 닫히지 않게
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(20.dp),
        ) {
            Text("카메라 설정", color = Palette.Cream, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Text("카메라", color = Palette.Sub, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CameraController.Choice.entries.forEach { c ->
                    val on = vm.camChoice == c
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) Palette.Coral else Color(0xFF2A2A30))
                            .clickable { onCam(c) },
                        contentAlignment = Alignment.Center,
                    ) { Text(c.label, color = if (on) Palette.Ink else Palette.Cream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (vm.camChoice == CameraController.Choice.DUAL) "앞뒤 동시: 후면 전체 + 전면 작은 창. 지원하지 않는 폰은 후면으로 자동 전환돼요."
                else "앞뒤 동시를 고르면 우리 모습도 작은 창으로 함께 찍혀요.",
                color = Palette.Sub.copy(alpha = 0.7f), fontSize = 12.sp, lineHeight = 17.sp,
            )
            Spacer(Modifier.height(18.dp))
            ToggleRow("촬영 날짜 새기기", "장면 왼쪽 아래에 날짜가 들어가요", vm.stampDate) { vm.toggleStampDate() }
            Spacer(Modifier.height(12.dp))
            ToggleRow("소리 녹음", "끄면 소리 없이 찍혀요", vm.recordSound) { vm.toggleSound() }
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Coral).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Text("완료", color = Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(6.dp))
            ByEom(Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Cream, fontSize = 15.sp)
            Text(sub, color = Palette.Sub.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        Switch(
            checked = on, onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Coral, checkedThumbColor = Color.White),
        )
    }
}

@Composable
private fun RecordButton(vm: MainViewModel, sizeDp: Float) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val hold = remember { Animatable(0f) }
    val phase = vm.phase
    val busy = phase == Phase.Finishing || phase == Phase.Processing

    Box(
        Modifier
            .size(sizeDp.dp)
            .semantics { contentDescription = "촬영 버튼" } // 접근성·자동 테스트용 이름
            .pointerInput(phase) {
                if (busy) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    var longFired = false
                    var job: Job? = null
                    if (phase == Phase.Recording || phase == Phase.Paused) {
                        job = scope.launch {
                            hold.snapTo(0f)
                            hold.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                            longFired = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.onLongPress()
                        }
                    }
                    val up = waitForUpOrCancellation()
                    job?.cancel()
                    scope.launch { hold.snapTo(0f) }
                    if (up != null && !longFired) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.onTap()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            drawCircle(Color.White.copy(alpha = if (busy) 0.4f else 1f), radius = size.minDimension / 2 - stroke / 2, style = Stroke(stroke))
            if (hold.value > 0f) {
                drawArc(
                    Palette.Coral, -90f, 360f * hold.value, false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke * 1.6f, cap = StrokeCap.Round),
                )
            }
            val c = Offset(size.width / 2, size.height / 2)
            when (phase) {
                Phase.Recording -> {
                    // 빨간 원 + 일시정지 막대
                    drawCircle(Palette.Coral, radius = size.minDimension * 0.36f, center = c)
                    val bw = size.width * 0.07f
                    val bh = size.height * 0.24f
                    val gap = size.width * 0.06f
                    drawRoundRect(Color.White, Offset(c.x - gap - bw, c.y - bh / 2), Size(bw, bh), CornerRadius(bw / 2))
                    drawRoundRect(Color.White, Offset(c.x + gap, c.y - bh / 2), Size(bw, bh), CornerRadius(bw / 2))
                }
                Phase.Paused -> {
                    // 빨간 원 + 이어 찍기(점)
                    drawCircle(Palette.Coral, radius = size.minDimension * 0.36f, center = c)
                    drawCircle(Color.White, radius = size.minDimension * 0.09f, center = c)
                }
                else -> drawCircle(
                    Palette.Coral.copy(alpha = if (busy) 0.4f else 1f),
                    radius = size.minDimension * 0.36f, center = c,
                )
            }
        }
    }
}

@Composable
fun ProcessingOverlay(label: String, progress: Int) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC000000)).pointerInput(Unit) { /* 터치 막기 */ },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(32.dp).background(Color(0xFF1C1C20), RoundedCornerShape(24.dp)).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = Palette.Coral, trackColor = Color(0x33FFFFFF))
            Spacer(Modifier.height(18.dp))
            Text(label.ifEmpty { "준비 중" }, color = Palette.Cream, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (progress in 1..99) {
                Spacer(Modifier.height(6.dp))
                Text("$progress%", color = Palette.Cream.copy(alpha = 0.7f), fontSize = 14.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text("앱을 닫지 말아 주세요", color = Palette.Cream.copy(alpha = 0.55f), fontSize = 12.sp)
        }
    }
}
