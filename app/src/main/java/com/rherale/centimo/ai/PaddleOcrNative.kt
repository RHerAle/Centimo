package com.rherale.centimo.ai

/**
 * Puente JNI hacia los kernels C++ (-O3 ARM64 NEON) de preprocesado BGR NCHW y BFS DBNet
 * compilados dentro de `libcentimo_native.so`. Si la librería no está disponible (p. ej. tests JVM),
 * `PaddleOcrEngine` usa automáticamente la implementación Kotlin equivalente.
 */
object PaddleOcrNative {
    val isAvailable: Boolean
        get() = LlamaCppNative.isAvailable

    @JvmStatic
    external fun nativePixelsToBgrNchw(
        pixels: IntArray,
        width: Int,
        height: Int,
        meanB: Float,
        meanG: Float,
        meanR: Float,
        invStdB: Float,
        invStdG: Float,
        invStdR: Float,
        outTensor: FloatArray
    )

    @JvmStatic
    external fun nativeExtractDbBoxes(
        probMap: FloatArray,
        mapW: Int,
        mapH: Int,
        origW: Int,
        origH: Int,
        binThresh: Float,
        boxThresh: Float,
        unclipRatio: Float
    ): FloatArray
}
