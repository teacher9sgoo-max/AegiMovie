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
import kotlinx.coroutines.guava.await
import java.io.File

/** 카메라 연결과 녹화(시작·일시정지·이어찍기·마무리)를 담당한다. */
class CameraController(private val context: Context) {

    enum class Mode { DUAL, BACK_ONLY }

    interface Listener {
        fun onDurationChanged(nanos: Long)
        fun onFinalized(file: File, error: String?)
    }

    var mode: Mode = Mode.BACK_ONLY
        private set

    private var provider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    /** 카메라를 화면 수명주기에 연결한다. 앞뒤 동시 촬영이 되면 DUAL, 아니면 후면만. */
    suspend fun bind(owner: LifecycleOwner, previewView: PreviewView): Mode {
        val p = ProcessCameraProvider.getInstance(context).await()
        provider = p
        p.unbindAll()

        val pair = findFrontBackPair(p)
        if (pair != null) {
            try {
                bindDual(p, owner, previewView, pair.first, pair.second)
                mode = Mode.DUAL
                return mode
            } catch (e: Exception) {
                // 목록상 지원해도 실제 조합이 거부되는 기기가 있다 → 후면만으로 되돌린다
                Log.w(TAG, "동시 촬영 연결 실패, 후면만 사용", e)
                p.unbindAll()
            }
        }
        bindBackOnly(p, owner, previewView)
        mode = Mode.BACK_ONLY
        return mode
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

    private fun bindBackOnly(p: ProcessCameraProvider, owner: LifecycleOwner, previewView: PreviewView) {
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)))
            .build()
        val vc = VideoCapture.withOutput(recorder)
        p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview16x9(previewView), vc)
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
    }

    private companion object { const val TAG = "CameraController" }
}
