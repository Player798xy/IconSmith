package com.iconsmith.studio.engine

/**
 * Centralized raster sampling, complexity classification, and theme palette constants
 * shared across extraction, mask filtering, and style renderers.
 */
internal object ExtractionTuning {
    const val SAMPLE_SIZE = 512
    const val SCENE_EDGE_SIZE = 256
    const val OUTPUT_SIZE = 512

    const val COMPLEXITY_SAMPLE_GRID = 50
    const val COMPLEXITY_GRADIENT_STEP = 10
    const val COMPLEXITY_GRADIENT_RATIO = 0.30f
    const val COMPLEXITY_COLOR_BUCKET_THRESHOLD = 34
    const val QUADRATIC_UPPER_GRAY = 248
    const val QUADRATIC_UPPER_SQ = QUADRATIC_UPPER_GRAY * QUADRATIC_UPPER_GRAY // 61504

    const val COLOR_DARK_BG = 0xFF1B1B1D.toInt()
    const val COLOR_DARK_BORDER = 0xFF2D2E33.toInt()
    const val COLOR_DARK_GLYPH = 0xFFF2F0F4.toInt()

    const val COLOR_LIGHT_BG = 0xFFF0F0F3.toInt()
    const val COLOR_LIGHT_BORDER = 0xFFD8D9DF.toInt()
    const val COLOR_LIGHT_GLYPH = 0xFF151619.toInt()

    const val COLOR_ACCENT_RED = 0xFFD71921.toInt()
}
