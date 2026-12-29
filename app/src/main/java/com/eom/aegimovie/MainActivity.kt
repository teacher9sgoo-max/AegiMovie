// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.eom.aegimovie.ui.ByEom
import com.eom.aegimovie.ui.CameraScreen
import com.eom.aegimovie.ui.FolderScreen
import com.eom.aegimovie.ui.HomeScreen
import com.eom.aegimovie.ui.PlayerScreen
import com.eom.aegimovie.ui.Palette
import com.eom.aegimovie.ui.ProcessingOverlay
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val permissions: Array<String> = buildList {
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.READ_MEDIA_VIDEO)
        else add(Manifest.permission.READ_EXTERNAL_STORAGE)
    }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var cameraGranted by remember { mutableStateOf(hasCamera()) }
            var asked by remember { mutableStateOf(false) }
            val permLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                asked = true
                cameraGranted = hasCamera()
                vm.reloadAfterPermission()
            }
            val deleteLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { r -> vm.onDeleteResult(r.resultCode == Activity.RESULT_OK) }

            LaunchedEffect(Unit) {
                if (permissions.any { !granted(it) }) permLauncher.launch(permissions)
            }
            LaunchedEffect(vm.deleteRequest) {
                vm.deleteRequest?.let { deleteLauncher.launch(IntentSenderRequest.Builder(it).build()) }
            }
            LaunchedEffect(vm.phase) {
                if (vm.phase != Phase.Idle) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            LaunchedEffect(vm.toast) {
                if (vm.toast != null) { delay(2800); vm.toast = null }
            }
            BackHandler(enabled = vm.screen != Screen.Home) { vm.back() }

            Box(Modifier.fillMaxSize().background(Palette.Ink)) {
                when (val s = vm.screen) {
                    Screen.Home -> HomeScreen(vm)
                    is Screen.Folder -> FolderScreen(vm, s.name)
                    is Screen.Player -> PlayerScreen(vm, s.folder, s.startIndex)
                    is Screen.Camera ->
                        if (cameraGranted) CameraScreen(vm, s.folder)
                        else PermissionScreen(asked) { permLauncher.launch(permissions) }
                }
                AppOverlays(vm)
            }
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun hasCamera() = granted(Manifest.permission.CAMERA)
}

/** 모든 화면 공통: 알림 문구, 처리 중 표시, 저장 실패 안내 */
@Composable
private fun AppOverlays(vm: MainViewModel) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = vm.toast != null, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 110.dp, start = 20.dp, end = 20.dp),
        ) {
            Text(
                vm.toast ?: "", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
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
private fun PermissionScreen(asked: Boolean, onAsk: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Ink).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("카메라 권한이 필요해요", color = Palette.Cream, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text(
            "장면을 찍으려면 카메라 권한을 허용해 주세요." +
                if (asked) "\n\n거절했다면 설정 > 애플리케이션 > 애기무비 > 권한에서 켜 주세요." else "",
            color = Palette.Cream.copy(alpha = 0.8f), fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onAsk,
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Coral),
            shape = RoundedCornerShape(50),
        ) { Text("권한 허용하기", fontSize = 16.sp) }
        Spacer(Modifier.height(40.dp))
        ByEom()
    }
}
