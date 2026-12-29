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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eom.aegimovie.MainViewModel
import com.eom.aegimovie.MovieRepository

/** 시작 화면: 폴더 목록 */
@Composable
fun HomeScreen(vm: MainViewModel) {
    var showNew by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Palette.Ink).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 8.dp)) {
            Text("애기무비", color = Palette.Cream, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("폴더마다 장면을 모아 한 편의 영상으로", color = Palette.Sub, fontSize = 14.sp)
        }

        if (vm.folders.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("아직 폴더가 없어요", color = Palette.Cream, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "‘새 폴더’를 만들고 장면을 찍으면\n장면은 따로따로, 전체 영상은 하나로 저장돼요.",
                    color = Palette.Sub, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp,
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(vm.folders, key = { it.name }) { f -> FolderCard(f) { vm.openFolder(f.name) } }
            }
        }

        Box(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().height(54.dp)
                .background(Palette.Coral, RoundedCornerShape(16.dp))
                .clickable { showNew = true },
            contentAlignment = Alignment.Center,
        ) { Text("+ 새 폴더", color = Palette.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        ByEom(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp))
    }

    if (showNew) NewFolderDialog(onDismiss = { showNew = false }) { name ->
        if (vm.createFolder(name)) showNew = false
    }
}

@Composable
private fun FolderCard(f: MovieRepository.FolderInfo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(18.dp))
            .border(1.dp, Palette.Line, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FrameThumb(f.movieUri, 0L, Modifier.size(width = 58.dp, height = 78.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, color = Palette.Cream, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                if (f.sceneCount == 0) "아직 장면 없음" else "장면 ${f.sceneCount}개 · 총 ${formatDuration(f.totalMs)}",
                color = Palette.Sub, fontSize = 13.sp,
            )
            if (f.lastStamp.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text("마지막 촬영 ${formatStampDate(f.lastStamp)}", color = Palette.Sub.copy(alpha = 0.55f), fontSize = 12.sp)
            }
        }
        Text("›", color = Palette.Sub, fontSize = 26.sp)
    }
}

@Composable
private fun NewFolderDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Card,
        title = { Text("새 폴더", color = Palette.Cream) },
        text = {
            Column {
                Text("갤러리 ‘애기무비’ 안에 이 이름으로 폴더가 생겨요.", color = Palette.Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(30) }, singleLine = true,
                    placeholder = { Text("예: 우리 아기 성장기") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Palette.Cream, unfocusedTextColor = Palette.Cream,
                        focusedBorderColor = Palette.Coral, cursorColor = Palette.Coral,
                    ),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(text) }, enabled = text.isNotBlank()) { Text("만들기", color = Palette.Coral) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소", color = Palette.Sub) } },
    )
}
