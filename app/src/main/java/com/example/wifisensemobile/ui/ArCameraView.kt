package com.example.wifisensemobile.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.wifisensemobile.positioning.ArFrame
import com.example.wifisensemobile.positioning.ArTracking
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * A small camera preview that also runs the ARCore session and reports the phone's pose ~10 times a second.
 * Camera frames only go to the screen texture: they are never stored or sent anywhere.
 * Needs the CAMERA permission to be granted before it is composed.
 */
@Composable
fun ArCameraView(onFrame: (ArFrame) -> Unit, onError: (String) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val frameCb by rememberUpdatedState(onFrame)
    val errorCb by rememberUpdatedState(onError)
    val host = remember { ArHost(ctx, { frameCb(it) }, { errorCb(it) }) }
    AndroidView(factory = { host.view }, modifier = modifier)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) { Lifecycle.Event.ON_RESUME -> host.resume(); Lifecycle.Event.ON_PAUSE -> host.pause(); else -> {} }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); host.close() }
    }
}

private tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

private class ArHost(
    private val ctx: Context,
    private val onFrame: (ArFrame) -> Unit,
    private val onError: (String) -> Unit
) : GLSurfaceView.Renderer {
    val view = GLSurfaceView(ctx).apply {
        preserveEGLContextOnPause = true
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(this@ArHost)
        renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }
    private val main = Handler(Looper.getMainLooper())
    private var session: Session? = null
    private var installRequested = false
    private var textureId = 0
    private var textureSet = false
    private var program = 0
    @Volatile private var viewportChanged = true
    private var w = 0
    private var h = 0
    private var lastPostMs = 0L
    private var lastTracking: ArTracking? = null

    private val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val uv = FloatArray(8)
    private val quadBuf = floatBuf(quad)
    private val uvBuf = floatBuf(uv)

    private fun floatBuf(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    fun resume() {
        if (session == null) {
            try {
                val act = ctx.activity() ?: return fail("No activity for ARCore install.")
                if (ArCoreApk.getInstance().requestInstall(act, !installRequested) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installRequested = true   // Play Services for AR is being installed; onResume runs again after
                    return
                }
                session = Session(ctx).also { s ->
                    s.configure(Config(s).apply {
                        planeFindingMode = Config.PlaneFindingMode.DISABLED       // pose only: saves battery
                        lightEstimationMode = Config.LightEstimationMode.DISABLED
                        updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    })
                }
                textureSet = false
                viewportChanged = true
            } catch (e: Exception) {
                return fail("AR could not start: ${e.javaClass.simpleName}. Use Steps mode.")
            }
        }
        try { session?.resume() } catch (e: Exception) { session?.close(); session = null; return fail("Camera not available for AR (is another app using it?).") }
        view.onResume()
    }

    fun pause() { view.onPause(); session?.pause() }

    /** Pausing the view first waits for the GL thread to stop drawing, so it never touches a closed session. */
    fun close() { view.onPause(); session?.close(); session = null }

    private fun fail(msg: String) { main.post { onError(msg) } }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        textureId = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        program = link(VERTEX, FRAGMENT)
        textureSet = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        w = width; h = height
        viewportChanged = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val s = session ?: return
        if (!textureSet) { s.setCameraTextureName(textureId); textureSet = true }
        if (viewportChanged) { s.setDisplayGeometry(view.display?.rotation ?: 0, w, h); viewportChanged = false }
        val frame = try { s.update() } catch (e: Exception) { return }
        if (frame.timestamp != 0L) {
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, uv)
            uvBuf.position(0); uvBuf.put(uv); uvBuf.position(0)
            drawBackground()
        }
        val cam = frame.camera
        val tracking = when (cam.trackingState) {
            TrackingState.TRACKING -> ArTracking.TRACKING
            TrackingState.PAUSED -> when (cam.trackingFailureReason) {
                TrackingFailureReason.INSUFFICIENT_LIGHT -> ArTracking.LOST_LIGHT
                TrackingFailureReason.EXCESSIVE_MOTION -> ArTracking.LOST_MOTION
                TrackingFailureReason.INSUFFICIENT_FEATURES -> ArTracking.LOST_FEATURES
                else -> ArTracking.LOST
            }
            else -> ArTracking.LOST
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastPostMs < POST_EVERY_MS && tracking == lastTracking) return
        lastPostMs = now; lastTracking = tracking
        val pose = cam.pose
        val f = ArFrame(now, pose.tx().toDouble(), pose.ty().toDouble(), pose.tz().toDouble(), tracking)
        main.post { onFrame(f) }
    }

    private fun drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "sTexture"), 0)
        val pos = GLES20.glGetAttribLocation(program, "a_Position")
        val tex = GLES20.glGetAttribLocation(program, "a_TexCoord")
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, quadBuf)
        GLES20.glVertexAttribPointer(tex, 2, GLES20.GL_FLOAT, false, 0, uvBuf)
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glEnableVertexAttribArray(tex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(pos)
        GLES20.glDisableVertexAttribArray(tex)
        GLES20.glDepthMask(true)
    }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, compile(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(it, compile(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(it)
        }
    }

    private companion object {
        const val POST_EVERY_MS = 100L
        const val VERTEX = "attribute vec4 a_Position; attribute vec2 a_TexCoord; varying vec2 v_TexCoord;\n" +
            "void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; }"
        const val FRAGMENT = "#extension GL_OES_EGL_image_external : require\nprecision mediump float;\n" +
            "varying vec2 v_TexCoord; uniform samplerExternalOES sTexture;\n" +
            "void main() { gl_FragColor = texture2D(sTexture, v_TexCoord); }"
    }
}
