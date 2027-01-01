package com.vincitikus.brekitt.data.drivers

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import com.vincitikus.brekitt.data.util.AppLog
import java.io.File

/** The graphics chip of a device, by the name it gives itself. */
data class GpuChip(val name: String) {
    /** 830 for an Adreno 830, null for every other make. */
    val adreno: Int? = Regex("Adreno\\D*(\\d{3})(?!\\d)").find(name)?.groupValues?.get(1)?.toInt()

    /** 8 for the Adreno 800s. The drivers are made for whole families. */
    val family: Int? get() = adreno?.div(100)

    /** The name without what only lawyers read: "Adreno (TM) 830" is an Adreno 830. */
    val label: String get() = name.replace("(TM)", "").replace(Regex("\\s+"), " ").trim()

    /** Whether there are drivers to choose from: 64-bit Adreno chips from the 600s on. */
    fun takesDrivers(abis: List<String> = Build.SUPPORTED_64_BIT_ABIS?.toList().orEmpty()): Boolean = family in Families && "arm64-v8a" in abis

    companion object {
        val Families = 6..8

        /** Asks the graphics driver for the chip's name, and the system's own files when it does not say. */
        fun ofDevice(): GpuChip? =
            (runCatching(::renderer).onFailure { AppLog.warn("Drivers", "The graphics chip could not be asked", it) }.getOrNull()
                ?: runCatching { File("/sys/class/kgsl/kgsl-3d0/gpu_model").readText().trim() }.getOrNull())
                ?.takeIf { it.isNotBlank() }?.let(::GpuChip)

        private fun renderer(): String? {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            // The app's own drawing uses the same display, so it is not shut down afterwards.
            if (!EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)) return null
            val configs = arrayOfNulls<EGLConfig>(1)
            val wanted = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
            if (!EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, IntArray(1), 0)) return null
            val config = configs[0] ?: return null
            val drawing = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            val surface = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            try {
                return if (EGL14.eglMakeCurrent(display, surface, surface, drawing)) GLES20.glGetString(GLES20.GL_RENDERER) else null
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, drawing)
                EGL14.eglReleaseThread()
            }
        }
    }
}
