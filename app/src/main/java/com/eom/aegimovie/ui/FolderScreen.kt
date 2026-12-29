// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eom.aegimovie.MainViewModel
import com.eom.aegimovie.MovieRepository
import com.eom.aegimovie.Phase

/** 폴더 화면: 전체 영상 하나 + 그 안의 장면 목록 + 촬영하기 */
@Composable
fun FolderScreen(vm: MainViewModel, folder: String) {
    var toDelete by remember { mutableStateOf<MovieRepository.SceneView?>(null) }
    val scenes = vm.scenes
    val movie = vm.movieUri
    val totalMs = scenes.sumOf { it.durUs } / 1000

    Column(Modifier.fillMaxSize().background(Palette.Ink).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { vm.back() }, contentAlignment = Alignment.Center) {
                BackIcon(Modifier.size(20.dp))
            }
            Text(folder, color = Palette.Cream, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 전체 영상 카드
            item {
                Row(
                    Modifier.fillMaxWidth().background(Palette.Coral.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                        .border(1.dp, Palette.Coral.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .clickable(enabled = movie != null) { vm.openPlayer(folder, 0) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FrameThumb(movie, 0L, Modifier.size(width = 72.dp, height = 96.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("전체 영상", color = Palette.Cream, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (movie == null) "장면을 찍으면 이 영상 하나에 계속 이어 붙여져요"
                            else "장면 ${scenes.size}개 · ${formatDuration(totalMs)}\n갤러리에는 이 파일 하나만 있어요",
                            color = Palette.Sub, fontSize = 13.sp, lineHeight = 18.sp,
                        )
                        if (movie != null) {
                            Spacer(Modifier.height(8.dp))
                            Text("▶ 처음부터 보기", color = Palette.Coral, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (scenes.isNotEmpty()) item {
                Text("장면별로 보기", color = Palette.Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
            }
            items(scenes, key = { "${it.index}-${it.stamp}-${it.startUs}" }) { sc ->
                Row(
                    Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp))
                        .clickable { vm.openPlayer(folder, sc.index) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FrameThumb(movie, sc.startUs, Modifier.size(width = 42.dp, height = 56.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("#${sc.index + 1}  ${formatStampDate(sc.stamp).ifEmpty { "이전 영상" }}",
                            color = Palette.Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOf(formatStampTime(sc.stamp), formatDuration(sc.durUs / 1000), "${formatDuration(sc.startUs / 1000)}부터")
                                .filter { it.isNotEmpty() }.joinToString(" · "),
                            color = Palette.Sub, fontSize = 12.sp,
                        )
                    }
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = vm.phase == Phase.Idle) { toDelete = sc },
                        contentAlignment = Alignment.Center) { TrashIcon(Modifier.size(18.dp)) }
                }
            }
            if (scenes.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("아직 장면이 없어요", color = Palette.Cream, fontSize = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("아래 ‘촬영하기’로 첫 장면을 찍어 보세요.", color = Palette.Sub, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    Text("이 폴더 지우기", color = Palette.Sub.copy(alpha = 0.6f), fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.removeEmptyFolder(folder) }.padding(8.dp))
                }
            }
        }

        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().height(58.dp)
                .background(Palette.Coral, RoundedCornerShape(18.dp))
                .clickable(enabled = vm.phase == Phase.Idle) { vm.openCamera(folder) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(14.dp).background(Color.White, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text("촬영하기", color = Palette.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        ByEom(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
    }

    toDelete?.let { sc ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = Palette.Card,
            title = { Text("장면 #${sc.index + 1}을 지울까요?", color = Palette.Cream) },
            text = { Text("전체 영상에서 이 부분(${formatDuration(sc.durUs / 1000)})만 빼고 다시 저장해요. 지운 장면은 되돌릴 수 없어요.", color = Palette.Sub) },
            confirmButton = { TextButton(onClick = { vm.deleteScene(folder, sc.index); toDelete = null }) { Text("지우기", color = Palette.Coral) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("취소", color = Palette.Sub) } },
        )
    }
}
