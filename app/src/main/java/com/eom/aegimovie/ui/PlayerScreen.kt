// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie.ui

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.eom.aegimovie.MainViewModel
import kotlinx.coroutines.delay

/** 앱 안 플레이어: 전체 영상 하나를 장면별로 골라 본다 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: MainViewModel, folder: String, startIndex: Int) {
    val ctx = LocalContext.current
    val uri: Uri = vm.movieUri ?: return  // 영상이 없으면 openPlayer가 이 화면을 열지 않는다
    val scenes = vm.scenes
    var current by remember { mutableIntStateOf(startIndex.coerceIn(0, maxOf(scenes.lastIndex, 0))) }
    val listState = rememberLazyListState()

    val player = remember(uri) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            scenes.getOrNull(startIndex)?.let { seekTo(it.startUs / 1000) }
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    // 재생 위치에 맞춰 지금 장면 표시
    LaunchedEffect(player, scenes) {
        while (true) {
            val posUs = player.currentPosition * 1000
            val idx = scenes.indexOfLast { it.startUs <= posUs + 50_000 }.coerceAtLeast(0)
            if (idx != current) { current = idx; if (scenes.isNotEmpty()) listState.animateScrollToItem(idx) }
            delay(250)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { vm.back() }, contentAlignment = Alignment.Center) {
                BackIcon(Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(folder, color = Palette.Cream, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                scenes.getOrNull(current)?.let { sc ->
                    Text("장면 ${sc.index + 1}/${scenes.size} · ${formatStampDate(sc.stamp).ifEmpty { "이전 영상" }}",
                        color = Palette.Sub, fontSize = 12.sp)
                }
            }
        }

        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = player
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowNextButton(false); setShowPreviousButton(false)
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        // 장면 고르기
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(scenes, key = { "${it.index}-${it.startUs}" }) { sc ->
                val on = sc.index == current
                Column(
                    Modifier.width(64.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (on) 2.dp else 0.dp, if (on) Palette.Coral else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { player.seekTo(sc.startUs / 1000); player.play(); current = sc.index },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FrameThumb(uri, sc.startUs, Modifier.fillMaxWidth().aspectRatio(9f / 16f))
                    Text("#${sc.index + 1}", color = if (on) Palette.Coral else Palette.Cream, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        ByEom(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
    }
}
