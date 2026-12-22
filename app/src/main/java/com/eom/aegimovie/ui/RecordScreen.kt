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

object Palette {
    val Coral = Color(0xFFFF6B57)
    val Cream = Color(0xFFFFF3E6)
    val Ink = Color(0xFF0E0E10)
    val Glass = Color(0x66000000)
}

private const val HOLD_MS = 650

@Composable
fun RecordScreen(
    vm: MainViewModel,
    previewView: PreviewView,
    onOpenMovie: () -> Unit,
) {
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    val topInset = with(density) { insets.getTop(this).toDp().value }
    val bottomInset = with(density) { insets.getBottom(this).toDp().value }

    LaunchedEffect(vm.toast) {
        if (vm.toast != null) { delay(2600); vm.toast = null }
    }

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
                vm = vm,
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
            DateChip(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp))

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

            vm.cameraError?.let {
                Text(
                    it, color = Color.White, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }

        // ---------- 하단 조작부 ----------
        Controls(
            vm = vm,
            lay = lay,
            onOpenMovie = onOpenMovie,
            modifier = Modifier
                .offset(y = lay.controlsTop.dp)
                .fillMaxWidth()
                .height(lay.controlsH.dp),
        )

        // 알림 문구
        AnimatedVisibility(
            visible = vm.toast != null, enter = fadeIn(), exit = fadeOut(),
            // 미리보기 위쪽(상단 바·안내 띠 아래)에 띄워 날짜·작은 창을 가리지 않게
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (lay.previewTop + maxOf(topInset - lay.previewTop, 0f) + 84f).dp),
        ) {
            Text(
                vm.toast ?: "", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(Palette.Cream, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        if (vm.phase == Phase.Processing) ProcessingOverlay(vm.stepLabel, vm.stepProgress)

        vm.error?.let { msg ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text("저장하지 못했어요") },
                text = { Text(msg) },
                confirmButton = { TextButton(onClick = vm::retry) { Text("다시 시도") } },
                dismissButton = { TextButton(onClick = vm::discardFailed) { Text("이 장면 버리기") } },
            )
        }
    }
}

@Composable
private fun TopBar(vm: MainViewModel, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("애기무비", color = Palette.Cream, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        val modeText = when (vm.mode) {
            CameraController.Mode.DUAL -> "앞뒤 동시"
            CameraController.Mode.BACK_ONLY -> "후면만"
            null -> "준비 중"
        }
        Text(
            modeText, color = Color.White, fontSize = 12.sp,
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
private fun Controls(vm: MainViewModel, lay: ScreenLayout, onOpenMovie: () -> Unit, modifier: Modifier) {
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
            LibraryButton(side, enabled = vm.movieUri != null && vm.phase == Phase.Idle, onClick = onOpenMovie)
            RecordButton(vm, lay.buttonSize)
            Spacer(Modifier.size(side.dp))
        }
        Spacer(Modifier.weight(1f))
        Text("by eom", color = Palette.Cream.copy(alpha = 0.45f), fontSize = 11.sp, lineHeight = 12.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun LibraryButton(sizeDp: Float, enabled: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(sizeDp.dp).clip(CircleShape)
                .semantics { contentDescription = "영상 보기" }
                .background(Color(0xFF26262B))
                .border(1.dp, Color(0x33FFFFFF), CircleShape)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            // 재생 아이콘
            Canvas(Modifier.size(18.dp)) {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.2f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * 0.2f, size.height); close()
                }
                drawPath(path, if (enabled) Palette.Cream else Color(0x55FFFFFF))
            }
        }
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
private fun ProcessingOverlay(label: String, progress: Int) {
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
