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
import kotlinx.coroutines.launch
import java.io.File

enum class Phase { Idle, Recording, Paused, Finishing, Processing }

/** 화면: 폴더 목록 → 폴더 → 카메라 */
sealed interface Screen {
    data object Home : Screen
    data class Folder(val name: String) : Screen
    data class Camera(val folder: String) : Screen
    data class Player(val folder: String, val startIndex: Int) : Screen
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val camera = CameraController(app)
    val repo = MovieRepository(app)

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set
    var folders by mutableStateOf<List<MovieRepository.FolderInfo>>(emptyList())
        private set
    var scenes by mutableStateOf<List<MovieRepository.SceneView>>(emptyList())
        private set
    var movieUri by mutableStateOf<Uri?>(null)
        private set

    var phase by mutableStateOf(Phase.Idle)
        private set
    var mode by mutableStateOf<CameraController.Mode?>(null)
        private set
    var cameraError by mutableStateOf<String?>(null)
        private set
    var durationNanos by mutableStateOf(0L)
        private set
    var stepLabel by mutableStateOf("")
        private set
    var stepProgress by mutableStateOf(0)
        private set
    var toast by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
        private set
    var deleteRequest by mutableStateOf<IntentSender?>(null)

    // 설정 (카메라 화면 톱니바퀴)
    var camChoice by mutableStateOf(repo.camChoice)
        private set
    var stampDate by mutableStateOf(repo.stampDate)
        private set
    var recordSound by mutableStateOf(repo.recordSound)
        private set

    private var failedRaw: File? = null

    init {
        viewModelScope.launch {
            refreshFolders()
            processPending()
        }
    }

    // ---------------- 화면 이동 ----------------
    fun openFolder(name: String) { screen = Screen.Folder(name); refreshFolder(name) }
    fun openCamera(folder: String) { cameraError = null; mode = null; screen = Screen.Camera(folder) }
    fun openPlayer(folder: String, index: Int) { if (movieUri != null) screen = Screen.Player(folder, index) }

    /** 뒤로 가기. 처리 중에는 막는다. true = 앱 안에서 처리함 */
    fun back(): Boolean {
        if (phase == Phase.Processing || phase == Phase.Finishing) return true
        return when (val s = screen) {
            is Screen.Camera -> {
                if (phase == Phase.Recording || phase == Phase.Paused) { toast = "길게 눌러 촬영을 마무리해 주세요"; true }
                else { camera.unbind(); openFolder(s.folder); true }
            }
            is Screen.Player -> { openFolder(s.folder); true }
            is Screen.Folder -> { screen = Screen.Home; viewModelScope.launch { refreshFolders() }; true }
            Screen.Home -> false
        }
    }

    suspend fun refreshFolders() { folders = repo.folders() }

    /** 권한을 받은 뒤 갤러리를 다시 읽는다 (재설치 후 예전 폴더가 보이도록) */
    fun reloadAfterPermission() {
        viewModelScope.launch { refreshFolders(); currentFolder()?.let { refreshFolder(it) } }
    }

    fun refreshFolder(name: String) {
        viewModelScope.launch {
            val (uri, list) = repo.sceneViews(name)
            movieUri = uri
            scenes = list
        }
    }

    fun createFolder(raw: String): Boolean {
        val name = repo.createFolder(raw) ?: return false
        viewModelScope.launch { refreshFolders() }
        openFolder(name)
        return true
    }

    fun removeEmptyFolder(name: String) {
        repo.forgetEmptyFolder(name)
        viewModelScope.launch { refreshFolders() }
        screen = Screen.Home
    }

    // ---------------- 설정 ----------------
    fun setCam(c: CameraController.Choice, owner: LifecycleOwner, pv: PreviewView) {
        if (phase != Phase.Idle) { toast = "촬영 중에는 바꿀 수 없어요"; return }
        camChoice = c; repo.camChoice = c
        bindCamera(owner, pv)
    }
    fun toggleStampDate() { stampDate = !stampDate; repo.stampDate = stampDate }
    fun toggleSound() {
        if (phase != Phase.Idle) { toast = "촬영 중에는 바꿀 수 없어요"; return }
        recordSound = !recordSound; repo.recordSound = recordSound
    }

    // ---------------- 카메라 ----------------
    fun bindCamera(owner: LifecycleOwner, previewView: PreviewView) {
        viewModelScope.launch {
            cameraError = null
            mode = null
            try {
                val r = camera.bind(owner, previewView, camChoice)
                mode = r.mode
                if (r.fellBack) toast = "이 폰은 앞뒤 동시 촬영 화면이 안 나와서 후면으로 바꿨어요"
            } catch (e: Exception) {
                cameraError = "카메라 화면이 나오지 않아요.\n다른 앱이 카메라를 쓰고 있다면 닫고 다시 시도해 주세요."
            }
        }
    }

    fun onTap() {
        when (phase) {
            Phase.Idle -> start()
            Phase.Recording -> { camera.pause(); phase = Phase.Paused }
            Phase.Paused -> { camera.resume(); phase = Phase.Recording }
            else -> Unit
        }
    }

    fun onLongPress() {
        if (phase == Phase.Recording || phase == Phase.Paused) { phase = Phase.Finishing; camera.stop() }
    }

    private fun start() {
        val folder = (screen as? Screen.Camera)?.folder ?: return
        if (mode == null) { toast = if (cameraError != null) "카메라 연결부터 다시 해 주세요" else "카메라 준비 중이에요"; return }
        val ctx = getApplication<Application>()
        val audio = recordSound && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val file = repo.newRawFile(folder)
        durationNanos = 0
        val ok = camera.start(file, audio, object : CameraController.Listener {
            override fun onDurationChanged(nanos: Long) { durationNanos = nanos }
            override fun onFinalized(file: File, error: String?) { onRecorded(file, error) }
        })
        if (ok) phase = Phase.Recording else { repo.discard(file); toast = "촬영을 시작할 수 없어요" }
    }

    private fun onRecorded(file: File, err: String?) {
        if (!file.exists() || file.length() == 0L) {
            repo.discard(file)
            phase = Phase.Idle
            toast = err?.let { "촬영된 장면이 없어요 ($it)" } ?: "촬영된 장면이 없어요"
            return
        }
        processPending()
    }

    // ---------------- 저장·합치기 ----------------
    private fun processPending() {
        val list = repo.pendingRaws()
        if (list.isEmpty()) { phase = Phase.Idle; return }
        phase = Phase.Processing
        error = null
        viewModelScope.launch {
            for (p in list) {
                try {
                    val req = repo.process(p) { label, prog -> stepLabel = label; stepProgress = prog }
                    if (req != null) deleteRequest = req
                    toast = "전체 영상 뒤에 장면을 붙였어요"
                } catch (e: Exception) {
                    failedRaw = p.raw
                    error = "장면을 저장하지 못했어요.\n원본은 앱 안에 안전하게 보관 중이에요. (${e.message ?: e.javaClass.simpleName})"
                    break
                }
            }
            phase = Phase.Idle
            refreshFolders()
            currentFolder()?.let { refreshFolder(it) }
        }
    }

    private fun currentFolder(): String? = when (val s = screen) {
        is Screen.Folder -> s.name
        is Screen.Camera -> s.folder
        is Screen.Player -> s.folder
        Screen.Home -> null
    }

    fun retry() { error = null; processPending() }

    fun discardFailed() {
        failedRaw?.let { repo.discard(it) }
        failedRaw = null
        error = null
        processPending()
    }

    /** 장면 지우기 → 그 장면을 뺀 전체 영상을 다시 저장 */
    fun deleteScene(folder: String, index: Int) {
        if (phase != Phase.Idle) return
        phase = Phase.Processing
        viewModelScope.launch {
            try {
                val req = repo.deleteScene(folder, index) { l, p -> stepLabel = l; stepProgress = p }
                if (req != null) deleteRequest = req
                toast = "장면을 지웠어요"
            } catch (e: Exception) {
                toast = "장면을 지우지 못했어요 (${e.message ?: e.javaClass.simpleName})"
            }
            phase = Phase.Idle
            refreshFolders()
            refreshFolder(folder)
        }
    }

    fun onDeleteResult(approved: Boolean) {
        deleteRequest = null
        if (!approved) toast = "예전 영상 파일이 남아 있어요. 갤러리에서 직접 지워도 돼요"
        viewModelScope.launch { refreshFolders() }
        currentFolder()?.let { refreshFolder(it) }
    }

    override fun onCleared() { camera.unbind() }
}
