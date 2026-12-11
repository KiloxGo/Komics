package dev.miglasskit

import android.util.Log
import android.view.View
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

internal object NativeGlass {
    private val intType = Int::class.javaPrimitiveType!!
    private val floatType = Float::class.javaPrimitiveType!!
    private val blurCalls = listOf(
        "setMiBackgroundBlurMode",
        "setMiViewBlurMode",
        "setMiBackgroundBlurRadius",
        "setMiViewMaterialType",
    )
    private val glassCalls = listOf("setMiGlassBlurRadius", "setMiGlass")
    private val signatures = mapOf(
        "setMiBackgroundBlurMode" to arrayOf(intType),
        "setMiViewBlurMode" to arrayOf(intType),
        "setMiBackgroundBlurRadius" to arrayOf(intType),
        "setMiViewMaterialType" to arrayOf(intType),
        "setMiGlassBlurRadius" to arrayOf(intType, intType),
        "setMiGlass" to arrayOf(FloatArray::class.java),
        "setMiGlassClip" to arrayOf(floatType, floatType, floatType, floatType),
        "setMiGlassSdfMaxSize" to arrayOf(floatType, floatType),
    )
    private val methods: Map<String, Method> by lazy {
        buildMap {
            for ((name, types) in signatures) {
                try {
                    put(name, View::class.java.getMethod(name, *types))
                } catch (_: NoSuchMethodException) {
                    Log.d(TAG, "$name absent or filtered")
                } catch (error: SecurityException) {
                    Log.d(TAG, "$name lookup denied", error)
                } catch (error: LinkageError) {
                    Log.d(TAG, "$name linkage failed", error)
                }
            }
        }
    }

    fun missingMethods(material: MiGlassMaterial): List<String> {
        val required = if (material is MiGlassMaterial.Glass) blurCalls + glassCalls else blurCalls
        return required.filterNot(methods::containsKey)
    }

    fun apply(layer: View, material: MiGlassMaterial): String? {
        var currentCall = ""
        fun call(name: String, vararg args: Any, acceptFalse: Boolean = false) {
            currentCall = name
            val result = methods.getValue(name).invoke(layer, *args)
            check(result != false || acceptFalse) { "returned false" }
        }

        try {
            call("setMiBackgroundBlurMode", 1)
            call("setMiViewBlurMode", 1)
            call("setMiBackgroundBlurRadius", 90)
            if (material is MiGlassMaterial.Glass) {
                val width = layer.width.toFloat()
                val height = layer.height.toFloat()
                if ("setMiGlassClip" in methods) call("setMiGlassClip", 0f, 0f, width, height)
                if ("setMiGlassSdfMaxSize" in methods) call("setMiGlassSdfMaxSize", width, height)
                call("setMiGlassBlurRadius", material.smallBlurPx, material.largeBlurPx)
                val parameters = notificationPreset.copyOf().apply {
                    this[5] = material.saturation
                    this[6] = material.brightness
                    this[7] = material.darkening
                    this[32] = material.ior
                }
                call("setMiGlass", parameters)
                call("setMiViewMaterialType", 1)
            } else {
                // The fresh View can already be in blur mode.
                call("setMiViewMaterialType", 0, acceptFalse = true)
            }
        } catch (error: InvocationTargetException) {
            return failed(currentCall, error.targetException)
        } catch (error: ReflectiveOperationException) {
            return failed(currentCall, error)
        } catch (error: RuntimeException) {
            return failed(currentCall, error)
        } catch (error: LinkageError) {
            return failed(currentCall, error)
        }
        layer.invalidate()
        Log.i(TAG, "Applied $material")
        return null
    }

    private fun failed(name: String, error: Throwable): String {
        Log.w(TAG, "$name failed", error)
        return "$name: ${error.message ?: error.javaClass.simpleName}"
    }

    private const val TAG = "MiGlassKit"

    // Stock notification test values from lyugo0306/hyperos4-glass-blur.
    // Source and MIT notice are recorded in research/UPSTREAM.md and NOTICE.
    private val notificationPreset = floatArrayOf(
        0.67f, 0.16f, 0.09f, 0f, 0.24f, 1.4f, -0.02f, 0.30f,
        0.6f, 1f, 0.03f, 1f, 1f, 1f, 0.10f, 0.2f,
        0.3f, 1f, 1f, 72f, 3.8f, 80f, 800f, 1.2f,
        1f, -0.4f, 0.6f, -0.8f, 1.4f, 0.7f, 0.8f, 1.15f,
        4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
    )
}
