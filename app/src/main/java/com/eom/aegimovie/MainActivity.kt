// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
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
import com.eom.aegimovie.ui.Palette
import com.eom.aegimovie.ui.RecordScreen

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

        val previewView = PreviewView(this).apply {
            // TextureView 방식이어야 둥근 모서리로 잘라 보여줄 수 있다
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }

        setContent {
            var cameraGranted by remember { mutableStateOf(hasCamera()) }
            var asked by remember { mutableStateOf(false) }
            val permLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { result ->
                asked = true
                cameraGranted = result[Manifest.permission.CAMERA] == true || hasCamera()
                vm.refreshMovie()
            }
            val deleteLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { r -> vm.onDeleteResult(r.resultCode == Activity.RESULT_OK) }

            LaunchedEffect(Unit) {
                if (permissions.any { !granted(it) }) permLauncher.launch(permissions)
            }
            LaunchedEffect(cameraGranted) {
                if (cameraGranted) vm.bindCamera(this@MainActivity, previewView)
            }
            LaunchedEffect(vm.deleteRequest) {
                vm.deleteRequest?.let { deleteLauncher.launch(IntentSenderRequest.Builder(it).build()) }
            }
            // 촬영·처리 중에는 화면이 꺼지지 않게
            LaunchedEffect(vm.phase) {
                if (vm.phase != Phase.Idle) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            if (cameraGranted) {
                RecordScreen(vm, previewView, onOpenMovie = ::openMovie)
            } else {
                PermissionScreen(asked) { permLauncher.launch(permissions) }
            }
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun hasCamera() = granted(Manifest.permission.CAMERA)

    private fun openMovie() {
        val uri = vm.movieUri ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/mp4")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure { vm.toast = "영상을 열 앱이 없어요" }
    }
}

@Composable
private fun PermissionScreen(asked: Boolean, onAsk: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Ink).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("애기무비", color = Palette.Cream, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text(
            "아기의 하루하루를 한 편의 영상으로 이어 붙여요.\n촬영하려면 카메라 권한이 필요해요." +
                if (asked) "\n\n권한을 거절했다면 설정 > 애플리케이션 > 애기무비 > 권한에서 켜 주세요." else "",
            color = Palette.Cream.copy(alpha = 0.8f), fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onAsk,
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Coral),
            shape = RoundedCornerShape(50),
        ) { Text("권한 허용하기", fontSize = 16.sp) }
        Spacer(Modifier.height(40.dp))
        Text("by eom", color = Palette.Cream.copy(alpha = 0.45f), fontSize = 11.sp, letterSpacing = 1.sp)
    }
}
