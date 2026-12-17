package com.rehealth.genie.ui.garden

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14 as EGL
import android.opengl.EGLConfig
import android.opengl.EGLDisplay
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

internal enum class Headwear(val label: String) { NONE("嫩芽"), BLOOM("雏菊"), CROWN("星冠") }
internal enum class Eyewear(val label: String) { NONE("自然"), ROUND("圆框"), SHADE("墨镜") }
internal enum class Accessory(val label: String) { NONE("轻装"), SCARF("围巾"), SATCHEL("挎包") }

internal data class GardenPose(
    val night: Boolean,
    val hat: Headwear,
    val glasses: Eyewear,
    val accessory: Accessory,
    val mood: SpiritMood,
    val petals: Int,
    val panel: Boolean,
    val action: Int,
    val drinking: Boolean,
    val turn: Float,
    val dragging: Boolean,
)

@Composable
internal fun GardenSurface(pose: GardenPose, modifier: Modifier, fallback: @Composable () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    if (failed) {
        fallback()
    } else {
        AndroidView(
            factory = { SpiritView(it, pose) { failed = true } },
            modifier = modifier,
            update = { it.pose = pose },
        )
    }
}

/** TextureView keeps the transparent model between the painted garden and native controls. */
private class SpiritView(context: Context, initial: GardenPose, val failed: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    @Volatile var pose = initial
    @Volatile private var visible = false
    @Volatile private var dimensions = Pair(0, 0)
    private var session: RenderSession? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        dimensions = width to height
        session = RenderSession(surface).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        dimensions = width to height
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        // The render thread releases the texture after unbinding its EGL surface.
        session?.close()
        session = null
        return false
    }

    private inner class RenderSession(val texture: SurfaceTexture) : Runnable {
        private val thread = HandlerThread("GardenGL").apply { start() }
        private val handler = Handler(thread.looper)
        private var display = EGL.EGL_NO_DISPLAY
        private var surface = EGL.EGL_NO_SURFACE
        private var context = EGL.EGL_NO_CONTEXT
        private var renderer: SpiritRenderer? = null
        private var lastDraw: GardenPose? = null
        private var lastSize = 0 to 0
        private var wasAnimating = false
        @Volatile private var closed = false

        fun start() { handler.post(this) }

        override fun run() {
            if (closed) return
            val start = SystemClock.uptimeMillis()
            try {
                val size = dimensions
                val (width, height) = size
                val frame = pose
                val animate = ValueAnimator.areAnimatorsEnabled()
                val redraw = animate || wasAnimating || lastDraw != frame || size != lastSize
                if (visible && width > 0 && height > 0 && redraw) {
                    val scene = renderer ?: createRenderer().also { renderer = it }
                    scene.draw(frame, width, height, start, animate)
                    check(EGL.eglSwapBuffers(display, surface))
                    lastDraw = frame
                    lastSize = size
                    wasAnimating = animate
                }
                val interval = if (visible && animate) 33L else 100L
                handler.postDelayed(this, (interval - (SystemClock.uptimeMillis() - start)).coerceAtLeast(1L))
            } catch (e: RuntimeException) {
                if (!closed) {
                    Log.w("GardenGL", "3D unavailable, showing the illustrated companion", e)
                    this@SpiritView.post { if (!closed) failed() }
                }
            }
        }

        private fun createRenderer(): SpiritRenderer {
            display = EGL.eglGetDisplay(EGL.EGL_DEFAULT_DISPLAY)
            check(EGL.eglInitialize(display, null, 0, null, 0))
            val config = chooseConfig(display, 4) ?: checkNotNull(chooseConfig(display, 0))
            context = EGL.eglCreateContext(display, config, EGL.EGL_NO_CONTEXT,
                intArrayOf(EGL.EGL_CONTEXT_CLIENT_VERSION, 2, EGL.EGL_NONE), 0)
            surface = EGL.eglCreateWindowSurface(display, config, texture, intArrayOf(EGL.EGL_NONE), 0)
            check(EGL.eglMakeCurrent(display, surface, surface, context))
            return SpiritRenderer(resources)
        }

        fun close() {
            closed = true
            handler.removeCallbacks(this)
            handler.post {
                if (display != EGL.EGL_NO_DISPLAY) {
                    EGL.eglMakeCurrent(display, EGL.EGL_NO_SURFACE, EGL.EGL_NO_SURFACE, EGL.EGL_NO_CONTEXT)
                    if (surface != EGL.EGL_NO_SURFACE) EGL.eglDestroySurface(display, surface)
                    if (context != EGL.EGL_NO_CONTEXT) EGL.eglDestroyContext(display, context)
                    EGL.eglReleaseThread()
                    EGL.eglTerminate(display)
                }
                texture.release()
                thread.quitSafely()
            }
        }
    }
}

private fun chooseConfig(display: EGLDisplay, samples: Int): EGLConfig? {
    val attrs = intArrayOf(
        EGL.EGL_RENDERABLE_TYPE, EGL.EGL_OPENGL_ES2_BIT,
        EGL.EGL_SURFACE_TYPE, EGL.EGL_WINDOW_BIT,
        EGL.EGL_RED_SIZE, 8, EGL.EGL_GREEN_SIZE, 8, EGL.EGL_BLUE_SIZE, 8,
        EGL.EGL_ALPHA_SIZE, 8, EGL.EGL_DEPTH_SIZE, 16, EGL.EGL_SAMPLES, samples,
        EGL.EGL_NONE,
    )
    val configs = arrayOfNulls<EGLConfig>(1)
    val count = IntArray(1)
    return if (EGL.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0)) configs[0] else null
}
