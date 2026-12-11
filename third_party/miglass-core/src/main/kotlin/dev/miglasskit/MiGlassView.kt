package dev.miglasskit

import android.content.Context
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout

/** A same-window material under ordinary foreground children. Configure on the UI thread. */
class MiGlassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
    sealed interface Status {
        data object Plain : Status
        data object Pending : Status
        /** Native calls completed for the current carrier. */
        data object Applied : Status
        data class Unavailable(val reason: String) : Status
    }

    var material: MiGlassMaterial? = null
        set(value) {
            if (field == value) return
            field = value
            refresh()
            setStatus(Status.Pending)
        }

    var cornerRadiusDp: Float = 24f
        set(value) {
            require(value.isFinite() && value >= 0f)
            if (field == value) return
            field = value
            refresh()
        }

    var fallbackColor: Int = 0xFF20242C.toInt()
        set(value) {
            if (field == value) return
            field = value
            refresh()
        }

    var status: Status = Status.Plain
        private set
    var onStatusChanged: ((Status) -> Unit)? = null

    private var layer: View? = null
    private var configDirty = true
    private var appliedWidth = 0
    private var appliedHeight = 0
    private var pendingMaterial: MiGlassMaterial? = null
    private var observer: ViewTreeObserver? = null
    private var observesBlurSetting = false
    private var systemBlurDisabled = false
    private val preDraw = ViewTreeObserver.OnPreDrawListener(::render)
    private val blurObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!isAttachedToWindow) return
            val disabled = readSystemBlurDisabled()
            if (systemBlurDisabled == disabled) return
            systemBlurDisabled = disabled
            refresh()
        }
    }

    private fun refresh() {
        configDirty = true
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        observer = viewTreeObserver.also { it.addOnPreDrawListener(preDraw) }
        systemBlurDisabled = readSystemBlurDisabled()
        try {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(BACKGROUND_BLUR_SETTING),
                false,
                blurObserver,
            )
            observesBlurSetting = true
        } catch (_: SecurityException) {
            // Some ROMs do not expose this setting to third-party apps.
        }
        refresh()
    }

    override fun onDetachedFromWindow() {
        if (observesBlurSetting) {
            context.contentResolver.unregisterContentObserver(blurObserver)
            observesBlurSetting = false
        }
        observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDraw)
        observer = null
        layer?.let(::removeView)
        layer = null
        pendingMaterial = null
        setStatus(if (material == null) Status.Plain else Status.Pending)
        super.onDetachedFromWindow()
    }

    private fun render(): Boolean {
        if (!isAttachedToWindow || width == 0 || height == 0) return true
        val carrier = layer
        val geometryChanged = carrier != null && status == Status.Applied &&
            (carrier.width != appliedWidth || carrier.height != appliedHeight)
        if (carrier == null || carrier.parent !== this || configDirty ||
            geometryChanged
        ) {
            configDirty = false
            val selected = material
            val failure = selected?.let(::unavailableReason)
            pendingMaterial = selected.takeIf { failure == null }
            replaceLayer(plain = pendingMaterial == null)
            setStatus(
                when {
                    failure != null -> Status.Unavailable(failure)
                    selected != null -> Status.Pending
                    else -> Status.Plain
                },
            )
            // Wait for the fresh carrier to be laid out before accessing native geometry.
            return false
        }

        val selected = pendingMaterial ?: return true
        if (!carrier.isAttachedToWindow || carrier.width <= 0 || carrier.height <= 0) {
            // 画面静止时不会再有下一帧，主动再请求一次绘制，否则模糊永远不会应用。
            postInvalidateOnAnimation()
            return true
        }
        pendingMaterial = null
        val failure = NativeGlass.apply(carrier, selected)
        if (failure != null) {
            replaceLayer(plain = true)
            setStatus(Status.Unavailable(failure))
            return false
        }
        appliedWidth = carrier.width
        appliedHeight = carrier.height
        (carrier.background as? GradientDrawable)?.setColor(Color.TRANSPARENT)
        setStatus(Status.Applied)
        return true
    }

    private fun unavailableReason(selected: MiGlassMaterial): String? {
        if (!isHardwareAccelerated) return "Window is not hardware accelerated"
        if (systemBlurDisabled) return "System background blur is disabled"
        val missing = NativeGlass.missingMethods(selected)
        return if (missing.isEmpty()) null else "Unavailable methods: ${missing.joinToString()}"
    }

    private fun readSystemBlurDisabled(): Boolean = try {
        Settings.Secure.getInt(context.contentResolver, BACKGROUND_BLUR_SETTING, -1) == 0
    } catch (_: SecurityException) {
        false
    }

    private fun setStatus(value: Status) {
        if (status == value) return
        status = value
        onStatusChanged?.invoke(value)
    }

    private fun replaceLayer(plain: Boolean) {
        layer?.let(::removeView)
        val radius = cornerRadiusDp * resources.displayMetrics.density
        val carrier = View(context).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                cornerRadius = radius
                // 等待模糊生效期间也先显示底色，避免面板只剩文字。
                setColor(fallbackColor)
            }
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val bounded = minOf(radius, minOf(view.width, view.height) / 2f)
                    outline.setRoundRect(0, 0, view.width, view.height, bounded)
                }
            }
            clipToOutline = true
        }
        layer = carrier
        addView(carrier, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private companion object {
        const val BACKGROUND_BLUR_SETTING = "background_blur_enable"
    }
}
