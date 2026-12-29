// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.CompositionSettings
import androidx.camera.core.ConcurrentCamera.SingleCameraConfig
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.io.File

/** 카메라 연결과 녹화(시작·일시정지·이어찍기·마무리)를 담당한다. */
class CameraController(private val context: Context) {

    /** 사용자가 설정에서 고르는 카메라 */
    enum class Choice(val label: String) { BACK("후면"), FRONT("전면"), DUAL("앞뒤 동시") }

    /** 실제로 연결된 카메라 */
    enum class Mode(val label: String) { DUAL("앞뒤 동시"), BACK_ONLY("후면"), FRONT_ONLY("전면") }

    /** bind 결과: 연결된 카메라와, 동시 촬영을 원했지만 안 돼서 후면으로 바꿨는지 */
    data class BindResult(val mode: Mode, val fellBack: Boolean)

    interface Listener {
        fun onDurationChanged(nanos: Long)
        fun onFinalized(file: File, error: String?)
    }

    var mode: Mode = Mode.BACK_ONLY
        private set

    private var provider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    /**
     * 카메라를 화면 수명주기에 연결한다.
     * 미리보기가 실제로 나오는지(STREAMING) 5초까지 확인한다. 앞뒤 동시 촬영은 기기가 지원한다고 해도
     * 화면이 검게 나오는 경우가 있어, 그러면 자동으로 후면만으로 바꾼다.
     */
    suspend fun bind(owner: LifecycleOwner, previewView: PreviewView, choice: Choice): BindResult {
        val p = ProcessCameraProvider.getInstance(context).await()
        provider = p
        p.unbindAll()
        videoCapture = null

        if (choice == Choice.DUAL) {
            val pair = findFrontBackPair(p)
            if (pair != null) {
                try {
                    bindDual(p, owner, previewView, pair.first, pair.second)
                    if (waitStreaming(previewView)) { mode = Mode.DUAL; return BindResult(mode, false) }
                    Log.w(TAG, "동시 촬영 미리보기가 나오지 않음 → 후면만 사용")
                } catch (e: Exception) {
                    Log.w(TAG, "동시 촬영 연결 실패 → 후면만 사용", e)
                }
                p.unbindAll()
            }
            bindSingle(p, owner, previewView, CameraSelector.DEFAULT_BACK_CAMERA)
            if (!waitStreaming(previewView)) error("카메라 화면이 나오지 않아요")
            mode = Mode.BACK_ONLY
            return BindResult(mode, true)
        }

        val front = choice == Choice.FRONT
        bindSingle(p, owner, previewView, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA)
        if (!waitStreaming(previewView)) error("카메라 화면이 나오지 않아요")
        mode = if (front) Mode.FRONT_ONLY else Mode.BACK_ONLY
        return BindResult(mode, false)
    }

    /** 미리보기가 실제로 흘러나올 때까지 기다린다 (메인 스레드) */
    private suspend fun waitStreaming(pv: PreviewView, timeoutMs: Long = 5000): Boolean {
        if (pv.previewStreamState.value == PreviewView.StreamState.STREAMING) return true
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val obs = object : Observer<PreviewView.StreamState> {
                    override fun onChanged(value: PreviewView.StreamState) {
                        if (value == PreviewView.StreamState.STREAMING) {
                            pv.previewStreamState.removeObserver(this)
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                }
                pv.previewStreamState.observeForever(obs)
                cont.invokeOnCancellation { pv.post { pv.previewStreamState.removeObserver(obs) } }
            }
        } != null
    }

    private fun findFrontBackPair(p: ProcessCameraProvider): Pair<CameraSelector, CameraSelector>? {
        val combos = try { p.availableConcurrentCameraInfos } catch (e: Exception) { emptyList() }
        for (infos in combos) {
            val back = infos.firstOrNull { it.lensFacing == CameraSelector.LENS_FACING_BACK }
            val front = infos.firstOrNull { it.lensFacing == CameraSelector.LENS_FACING_FRONT }
            if (back != null && front != null) return back.cameraSelector to front.cameraSelector
        }
        return null
    }

    private fun preview16x9(previewView: PreviewView): Preview =
        Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                    .build()
            )
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

    private fun bindDual(
        p: ProcessCameraProvider,
        owner: LifecycleOwner,
        previewView: PreviewView,
        back: CameraSelector,
        front: CameraSelector,
    ) {
        // 동시 촬영은 대부분 기기에서 720p까지 보장 → HD로 찍고, 날짜 새길 때 1080x1920으로 맞춘다
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
        val vc = VideoCapture.withOutput(recorder)
        val group = UseCaseGroup.Builder()
            .addUseCase(preview16x9(previewView))
            .addUseCase(vc)
            .build()

        val primary = SingleCameraConfig(
            back, group,
            CompositionSettings.Builder()
                .setAlpha(1f).setOffset(0f, 0f).setScale(1f, 1f)
                .build(),
            owner,
        )
        val secondary = SingleCameraConfig(
            front, group,
            CompositionSettings.Builder()
                .setAlpha(1f)
                .setOffset(VideoSpec.PIP_OFFSET_X, VideoSpec.PIP_OFFSET_Y)
                .setScale(VideoSpec.PIP_SCALE, VideoSpec.PIP_SCALE)
                .build(),
            owner,
        )
        // 묶는 순서가 겹치는 순서: 뒤에 오는 전면 카메라가 위에 그려진다
        p.bindToLifecycle(listOf(primary, secondary))
        videoCapture = vc
    }

    private fun bindSingle(p: ProcessCameraProvider, owner: LifecycleOwner, previewView: PreviewView, selector: CameraSelector) {
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)))
            .build()
        val vc = VideoCapture.withOutput(recorder)
        p.bindToLifecycle(owner, selector, preview16x9(previewView), vc)
        videoCapture = vc
    }

    @SuppressLint("MissingPermission") // 호출 전에 카메라·마이크 권한을 확인한다
    fun start(output: File, withAudio: Boolean, listener: Listener): Boolean {
        val vc = videoCapture ?: return false
        if (recording != null) return false
        var pending = vc.output.prepareRecording(context, FileOutputOptions.Builder(output).build())
        if (withAudio) pending = pending.withAudioEnabled()
        recording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Status ->
                    listener.onDurationChanged(event.recordingStats.recordedDurationNanos)
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    val err = if (event.hasError() &&
                        event.error != VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE
                    ) "녹화 오류(${event.error})" else null
                    listener.onFinalized(output, err)
                }
                else -> Unit
            }
        }
        return true
    }

    fun pause() { recording?.pause() }
    fun resume() { recording?.resume() }
    fun stop() { recording?.stop() }
    val isRecordingActive: Boolean get() = recording != null

    fun unbind() {
        recording?.stop()
        provider?.unbindAll()
        videoCapture = null
    }

    private companion object { const val TAG = "CameraController" }
}
