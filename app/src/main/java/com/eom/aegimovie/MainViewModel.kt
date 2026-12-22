// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.Manifest
import android.app.Application
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Phase { Idle, Recording, Paused, Finishing, Processing }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val camera = CameraController(app)
    private val repo = MovieRepository(app)

    var phase by mutableStateOf(Phase.Idle); private set
    var mode by mutableStateOf<CameraController.Mode?>(null); private set
    var durationNanos by mutableStateOf(0L); private set
    var stepLabel by mutableStateOf(""); private set
    var stepProgress by mutableStateOf(0); private set
    var toast by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null); private set
    var deleteRequest by mutableStateOf<IntentSender?>(null)
    var movieUri by mutableStateOf<Uri?>(null); private set
    var cameraError by mutableStateOf<String?>(null); private set

    private var failedRaw: File? = null

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { repo.tidyQuietly() }
                movieUri = runCatching { repo.latestUri() }.getOrNull()
            }
            processPending()
        }
    }

    fun refreshMovie() {
        viewModelScope.launch(Dispatchers.IO) { movieUri = runCatching { repo.latestUri() }.getOrNull() }
    }

    fun bindCamera(owner: LifecycleOwner, previewView: PreviewView) {
        viewModelScope.launch {
            try {
                cameraError = null
                mode = camera.bind(owner, previewView)
            } catch (e: Exception) {
                cameraError = "카메라를 열 수 없어요. 다른 앱이 카메라를 쓰고 있는지 확인해 주세요."
            }
        }
    }

    // ---------- 버튼: 짧게 = 시작/일시정지/이어찍기, 길게 = 마무리 ----------

    fun onTap() {
        when (phase) {
            Phase.Idle -> start()
            Phase.Recording -> { camera.pause(); phase = Phase.Paused }
            Phase.Paused -> { camera.resume(); phase = Phase.Recording }
            else -> Unit
        }
    }

    fun onLongPress() {
        when (phase) {
            Phase.Recording, Phase.Paused -> { phase = Phase.Finishing; camera.stop() }
            Phase.Idle -> toast = "먼저 버튼을 눌러 촬영을 시작해 주세요"
            else -> Unit
        }
    }

    private fun start() {
        if (mode == null) { toast = "카메라 준비 중이에요"; return }
        val ctx = getApplication<Application>()
        val audio = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val file = repo.newRawFile()
        durationNanos = 0
        val ok = camera.start(file, audio, object : CameraController.Listener {
            override fun onDurationChanged(nanos: Long) { durationNanos = nanos }
            override fun onFinalized(file: File, error: String?) { onRecorded(file, error) }
        })
        if (ok) phase = Phase.Recording else toast = "촬영을 시작할 수 없어요"
    }

    private fun onRecorded(file: File, err: String?) {
        if (!file.exists() || file.length() == 0L) {
            file.delete()
            phase = Phase.Idle
            toast = err?.let { "촬영된 장면이 없어요 ($it)" } ?: "촬영된 장면이 없어요"
            return
        }
        processPending()
    }

    // ---------- 이어 붙이기 ----------

    private fun processPending() {
        val raws = repo.pendingRaws()
        if (raws.isEmpty()) { phase = Phase.Idle; return }
        phase = Phase.Processing
        error = null
        viewModelScope.launch {
            for (raw in raws) {
                try {
                    val r = repo.process(raw) { label, p -> stepLabel = label; stepProgress = p }
                    movieUri = r.savedUri.takeIf { it != Uri.EMPTY } ?: movieUri
                    if (r.deleteRequest != null) deleteRequest = r.deleteRequest
                    toast = "‘애기무비’ 폴더에 저장했어요"
                } catch (e: Exception) {
                    failedRaw = raw
                    error = "장면을 붙이지 못했어요.\n원본은 안전하게 보관 중이에요. (${e.message ?: e.javaClass.simpleName})"
                    phase = Phase.Idle
                    return@launch
                }
            }
            phase = Phase.Idle
        }
    }

    fun retry() { error = null; processPending() }

    fun discardFailed() {
        failedRaw?.let { repo.discard(it) }
        failedRaw = null
        error = null
        processPending()
    }

    fun onDeleteResult(approved: Boolean) {
        deleteRequest = null
        toast = if (approved) "예전 파일을 정리했어요 · 영상은 하나만 남아요"
        else "예전 파일이 남아 있어요. 갤러리에서 직접 지워도 돼요"
    }

    override fun onCleared() {
        camera.unbind()
    }
}
