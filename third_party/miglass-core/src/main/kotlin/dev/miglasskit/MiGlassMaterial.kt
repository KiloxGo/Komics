package dev.miglasskit

/** Native same-window material. Blur radii are in physical pixels. */
sealed interface MiGlassMaterial {
    /** Native blur control with no glass optics. */
    data object Blur : MiGlassMaterial

    data class Glass(
        val smallBlurPx: Int = 110,
        val largeBlurPx: Int = 110,
        val ior: Float = 4f,
        val saturation: Float = 1.4f,
        val brightness: Float = -0.02f,
        val darkening: Float = 0.30f,
    ) : MiGlassMaterial {
        init {
            require(smallBlurPx in 0..400 && largeBlurPx in smallBlurPx..400)
            require(ior in 1f..4f)
            require(saturation in 0f..2f)
            require(brightness in -0.2f..0.2f)
            require(darkening in 0f..1f)
        }
    }

    companion object {
        val Reference = Glass()
        val Soft = Reference.copy(saturation = 1f, brightness = 0.04f, darkening = 0.15f)
    }
}
