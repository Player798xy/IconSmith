package com.iconsmith.studio.engine

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser as ComposePathParser
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser as AndroidPathParser
import java.util.concurrent.ConcurrentHashMap

enum class GlyphCategory(val label: String) {
    ALL("All"),
    MEDIA("Media"),
    SOCIAL("Social"),
    WORK("Work"),
    TOOLS("Tools"),
    LIFE("Life"),
}

data class BuiltinGlyph(
    val id: String,
    val label: String,
    val category: GlyphCategory,
    val pathData: String,
)

/**
 * Curated set of 48 clean 24x24 geometric symbols organized by category that users can substitute
 * for noisy game or illustrative icons before applying Classic, Dot Matrix, or Glyph Line rendering.
 */
object StudioGlyphLibrary {

    const val PREFIX_BUILTIN = "builtin:"
    const val PREFIX_FILE = "file:"

    val ALL: List<BuiltinGlyph> = listOf(
        // Media (9)
        BuiltinGlyph(
            id = "camera",
            label = "Camera",
            category = GlyphCategory.MEDIA,
            pathData = "M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8.2c-1.77 0-3.2 1.43-3.2 3.2s1.43 3.2 3.2 3.2 3.2-1.43 3.2-3.2-1.43-3.2-3.2-3.2z",
        ),
        BuiltinGlyph(
            id = "music",
            label = "Music",
            category = GlyphCategory.MEDIA,
            pathData = "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z",
        ),
        BuiltinGlyph(
            id = "video",
            label = "Video",
            category = GlyphCategory.MEDIA,
            pathData = "M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z",
        ),
        BuiltinGlyph(
            id = "gallery",
            label = "Photos",
            category = GlyphCategory.MEDIA,
            pathData = "M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z",
        ),
        BuiltinGlyph(
            id = "headphones",
            label = "Audio",
            category = GlyphCategory.MEDIA,
            pathData = "M12 3c-4.97 0-9 4.03-9 9v7c0 1.1.9 2 2 2h4v-8H5v-1c0-3.87 3.13-7 7-7s7 3.13 7 7v1h-4v8h4c1.1 0 2-.9 2-2v-7c0-4.97-4.03-9-9-9z",
        ),
        BuiltinGlyph(
            id = "mic",
            label = "Mic",
            category = GlyphCategory.MEDIA,
            pathData = "M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72h-1.7z",
        ),
        BuiltinGlyph(
            id = "tv",
            label = "TV",
            category = GlyphCategory.MEDIA,
            pathData = "M21 3H3c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h5v2h8v-2h5c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 14H3V5h18v12z",
        ),
        BuiltinGlyph(
            id = "play",
            label = "Play",
            category = GlyphCategory.MEDIA,
            pathData = "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 14.5v-9l6 4.5-6 4.5z",
        ),
        BuiltinGlyph(
            id = "book",
            label = "Books",
            category = GlyphCategory.MEDIA,
            pathData = "M18 2H6c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM6 4h5v8l-2.5-1.5L6 12V4z",
        ),

        // Social (7)
        BuiltinGlyph(
            id = "chat",
            label = "Chat",
            category = GlyphCategory.SOCIAL,
            pathData = "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2z",
        ),
        BuiltinGlyph(
            id = "mail",
            label = "Mail",
            category = GlyphCategory.SOCIAL,
            pathData = "M20 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 4l-8 5-8-5V6l8 5 8-5v2z",
        ),
        BuiltinGlyph(
            id = "phone",
            label = "Phone",
            category = GlyphCategory.SOCIAL,
            pathData = "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
        ),
        BuiltinGlyph(
            id = "contacts",
            label = "People",
            category = GlyphCategory.SOCIAL,
            pathData = "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z",
        ),
        BuiltinGlyph(
            id = "forum",
            label = "Forum",
            category = GlyphCategory.SOCIAL,
            pathData = "M21 6h-2v9H6v2c0 .55.45 1 1 1h11l4 4V7c0-.55-.45-1-1-1zm-4 6V3c0-.55-.45-1-1-1H3c-.55 0-1 .45-1 1v14l4-4h10c.55 0 1-.45 1-1z",
        ),
        BuiltinGlyph(
            id = "news",
            label = "News",
            category = GlyphCategory.SOCIAL,
            pathData = "M20 3H4v10c0 2.21 1.79 4 4 4h6c2.21 0 4-1.79 4-4v-3h2c1.11 0 2-.89 2-2V5c0-1.11-.89-2-2-2zm0 5h-2V5h2v3zM4 19h16v2H4v-2z",
        ),
        BuiltinGlyph(
            id = "share",
            label = "Share",
            category = GlyphCategory.SOCIAL,
            pathData = "M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92c0-1.61-1.31-2.92-2.92-2.92z",
        ),

        // Work (9)
        BuiltinGlyph(
            id = "browser",
            label = "Web",
            category = GlyphCategory.WORK,
            pathData = "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-.49-7-3.85-7-7.93 0-.62.08-1.21.21-1.79L9 15v1c0 1.1.9 2 2 2v1.93zm6.9-2.54c-.26-.81-1-1.39-1.9-1.39h-1v-3c0-.55-.45-1-1-1H8v-2h2c.55 0 1-.45 1-1V7h2c1.1 0 2-.9 2-2v-.41c2.93 1.19 5 4.06 5 7.41 0 2.08-.8 3.97-2.1 5.39z",
        ),
        BuiltinGlyph(
            id = "calendar",
            label = "Calendar",
            category = GlyphCategory.WORK,
            pathData = "M19 3h-1V1h-2v2H8V1H6v2H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 16H5V8h14v11z",
        ),
        BuiltinGlyph(
            id = "folder",
            label = "Files",
            category = GlyphCategory.WORK,
            pathData = "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z",
        ),
        BuiltinGlyph(
            id = "terminal",
            label = "Code",
            category = GlyphCategory.WORK,
            pathData = "M20 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zM7.5 17l-1.4-1.4L9.7 12 6.1 8.4 7.5 7l5 5-5 5zm9.5 0h-6v-2h6v2z",
        ),
        BuiltinGlyph(
            id = "notes",
            label = "Notes",
            category = GlyphCategory.WORK,
            pathData = "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z",
        ),
        BuiltinGlyph(
            id = "docs",
            label = "Docs",
            category = GlyphCategory.WORK,
            pathData = "M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6zm2 16H8v-2h8v2zm0-4H8v-2h8v2zm-3-5V3.5L18.5 9H13z",
        ),
        BuiltinGlyph(
            id = "work",
            label = "Work",
            category = GlyphCategory.WORK,
            pathData = "M20 6h-4V4c0-1.11-.89-2-2-2h-4c-1.11 0-2 .89-2 2v2H4c-1.11 0-1.99.89-1.99 2L2 19c0 1.11.89 2 2 2h16c1.11 0 2-.89 2-2V8c0-1.11-.89-2-2-2zm-6 0h-4V4h4v2z",
        ),
        BuiltinGlyph(
            id = "cloud",
            label = "Cloud",
            category = GlyphCategory.WORK,
            pathData = "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96z",
        ),
        BuiltinGlyph(
            id = "translate",
            label = "Translate",
            category = GlyphCategory.WORK,
            pathData = "M12.87 15.07l-2.54-2.51.03-.03c1.74-1.94 2.98-4.17 3.71-6.53H17V4h-7V2H8v2H1v2h11.17C11.5 7.92 10.44 9.75 9 11.35 8.07 10.32 7.3 9.19 6.69 8h-2c.73 1.63 1.73 3.17 2.98 4.56l-5.09 5.02L4 19l5-5 3.11 3.11.76-2.04zM18.5 10h-2L12 22h2l1.12-3h4.75L21 22h2l-4.5-12zm-2.62 7l1.62-4.33L19.12 17h-3.24z",
        ),

        // Tools (12)
        BuiltinGlyph(
            id = "clock",
            label = "Clock",
            category = GlyphCategory.TOOLS,
            pathData = "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67V7z",
        ),
        BuiltinGlyph(
            id = "alarm",
            label = "Alarm",
            category = GlyphCategory.TOOLS,
            pathData = "M22 5.72l-4.6-3.86-1.29 1.53 4.6 3.86L22 5.72zM7.88 3.39L6.6 1.86 2 5.71l1.29 1.53 4.59-3.85zM12.5 8H11v6l4.75 2.85.75-1.23-4-2.37V8zM12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9 9-4.03 9-9-4.03-9-9-9zm0 16c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z",
        ),
        BuiltinGlyph(
            id = "calculator",
            label = "Calc",
            category = GlyphCategory.TOOLS,
            pathData = "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-6 14h-2v-2h2v2zm0-4h-2v-2h2v2zm4 4h-2v-6h2v6zm0-8h-2V7h2v2zm-4 0h-2V7h2v2zm-4 8H7v-2h2v2zm0-4H7v-2h2v2zm0-4H7V7h2v2z",
        ),
        BuiltinGlyph(
            id = "settings",
            label = "Settings",
            category = GlyphCategory.TOOLS,
            pathData = "M19.14 12.94c.04-.31.06-.63.06-.94 0-.31-.02-.63-.06-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.04.31-.06.63-.06.94s.02.63.06.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z",
        ),
        BuiltinGlyph(
            id = "search",
            label = "Search",
            category = GlyphCategory.TOOLS,
            pathData = "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
        ),
        BuiltinGlyph(
            id = "lock",
            label = "Lock",
            category = GlyphCategory.TOOLS,
            pathData = "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z",
        ),
        BuiltinGlyph(
            id = "shield",
            label = "VPN",
            category = GlyphCategory.TOOLS,
            pathData = "M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm0 10.99h7c-.53 4.12-3.28 7.79-7 8.94V12H5V6.3l7-3.11v8.8z",
        ),
        BuiltinGlyph(
            id = "wrench",
            label = "Tools",
            category = GlyphCategory.TOOLS,
            pathData = "M22.7 19l-9.1-9.1c.9-2.3.4-5-1.5-6.9-2-2-5-2.4-7.4-1.3L9 6 6 9 1.6 4.7C.4 7.1.9 10.1 2.9 12.1c1.9 1.9 4.6 2.4 6.9 1.5l9.1 9.1c.4.4 1 .4 1.4 0l2.3-2.3c.5-.4.5-1.1.1-1.4z",
        ),
        BuiltinGlyph(
            id = "compass",
            label = "Compass",
            category = GlyphCategory.TOOLS,
            pathData = "M12 10.9c-.61 0-1.1.49-1.1 1.1s.49 1.1 1.1 1.1c.61 0 1.1-.49 1.1-1.1s-.49-1.1-1.1-1.1zM12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm2.19 12.19L6 18l3.81-8.19L18 6l-3.81 8.19z",
        ),
        BuiltinGlyph(
            id = "flashlight",
            label = "Torch",
            category = GlyphCategory.TOOLS,
            pathData = "M6 2h12v3H6V2zm0 5l2 3v12h8V10l2-3H6zm6 8.5c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
        ),
        BuiltinGlyph(
            id = "qr",
            label = "Scan",
            category = GlyphCategory.TOOLS,
            pathData = "M3 11h8V3H3v8zm2-6h4v4H5V5zM3 21h8v-8H3v8zm2-6h4v4H5v-4zm8-12v8h8V3h-8zm6 6h-4V5h4v4zm-6 4h2v2h-2v-2zm2 2h2v2h-2v-2zm-2 2h2v2h-2v-2zm4 0h2v2h-2v-2zm2-4h2v2h-2v-2zm0 4h2v4h-2v-4zm-2-2h2v2h-2v-2zm-2 4h2v2h-2v-2z",
        ),
        BuiltinGlyph(
            id = "download",
            label = "Save",
            category = GlyphCategory.TOOLS,
            pathData = "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z",
        ),

        // Life (11)
        BuiltinGlyph(
            id = "game",
            label = "Game",
            category = GlyphCategory.LIFE,
            pathData = "M21 6H3c-1.1 0-2 .9-2 2v8c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2zm-10 7H8v3H6v-3H3v-2h3V8h2v3h3v2zm4.5 2c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5zm4-3c-.83 0-1.5-.67-1.5-1.5S18.67 9 19.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
        ),
        BuiltinGlyph(
            id = "wallet",
            label = "Wallet",
            category = GlyphCategory.LIFE,
            pathData = "M21 18v1c0 1.1-.9 2-2 2H5c-1.11 0-2-.9-2-2V5c0-1.1.89-2 2-2h14c1.1 0 2 .9 2 2v1h-9c-1.11 0-2 .9-2 2v8c0 1.1.89 2 2 2h9zm-9-2h10V8H12v8zm4-2.5c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
        ),
        BuiltinGlyph(
            id = "map",
            label = "Map",
            category = GlyphCategory.LIFE,
            pathData = "M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5S10.62 6.5 12 6.5s2.5 1.12 2.5 2.5S13.38 11.5 12 11.5z",
        ),
        BuiltinGlyph(
            id = "star",
            label = "Star",
            category = GlyphCategory.LIFE,
            pathData = "M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z",
        ),
        BuiltinGlyph(
            id = "bolt",
            label = "Bolt",
            category = GlyphCategory.LIFE,
            pathData = "M7 2v11h3v9l7-12h-4l4-8z",
        ),
        BuiltinGlyph(
            id = "cart",
            label = "Shop",
            category = GlyphCategory.LIFE,
            pathData = "M7 18c-1.1 0-1.99.9-1.99 2S5.9 22 7 22s2-.9 2-2-.9-2-2-2zM1 2v2h2l3.6 7.59-1.35 2.45c-.16.28-.25.61-.25.96 0 1.1.9 2 2 2h12v-2H7.42c-.14 0-.25-.11-.25-.25l.03-.12.9-1.63h7.45c.75 0 1.41-.41 1.75-1.03l3.58-6.49c.08-.14.12-.31.12-.48 0-.55-.45-1-1-1H5.21l-.94-2H1zm16 16c-1.1 0-1.99.9-1.99 2s.89 2 1.99 2 2-.9 2-2-.9-2-2-2z",
        ),
        BuiltinGlyph(
            id = "bank",
            label = "Bank",
            category = GlyphCategory.LIFE,
            pathData = "M4 10h3v7H4v-7zm6.5 0h3v7h-3v-7zM2 19h20v3H2v-3zm15-9h3v7h-3v-7zm-5-9L2 6v2h20V6l-10-5z",
        ),
        BuiltinGlyph(
            id = "heart",
            label = "Health",
            category = GlyphCategory.LIFE,
            pathData = "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z",
        ),
        BuiltinGlyph(
            id = "fitness",
            label = "Fitness",
            category = GlyphCategory.LIFE,
            pathData = "M20.57 14.86L22 13.43 20.57 12 17 15.57 8.43 7 12 3.43 10.57 2 9.14 3.43 7.71 2 5.57 4.14 4.14 2.71 2.71 4.14l1.43 1.43L2 7.71l1.43 1.43L2 10.57 3.43 12 7 8.43 15.57 17 12 20.57 13.43 22l1.43-1.43L16.29 22l2.14-2.14 1.43 1.43 1.43-1.43-1.43-1.43L22 16.29l-1.43-1.43z",
        ),
        BuiltinGlyph(
            id = "weather",
            label = "Weather",
            category = GlyphCategory.LIFE,
            pathData = "M6.76 4.84l-1.8-1.79-1.41 1.41 1.79 1.79 1.42-1.41zM4 10.5H1v2h3v-2zm9-9.95h-2V3.5h2V.55zm7.45 3.91l-1.41-1.41-1.79 1.79 1.41 1.41 1.79-1.79zm-3.21 13.7l1.79 1.8 1.41-1.41-1.8-1.79-1.4 1.4zM20 10.5v2h3v-2h-3zm-8-5c-3.31 0-6 2.69-6 6s2.69 6 6 6 6-2.69 6-6-2.69-6-6-6zm-1 16.95h2V19.5h-2v2.95zm-7.45-3.91l1.41 1.41 1.79-1.8-1.41-1.41-1.79 1.8z",
        ),
        BuiltinGlyph(
            id = "home",
            label = "Home",
            category = GlyphCategory.LIFE,
            pathData = "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8h5z",
        ),
    )

    private val BY_ID: Map<String, BuiltinGlyph> = ALL.associateBy { it.id }
    private val VECTOR_CACHE = ConcurrentHashMap<String, ImageVector>(64)

    fun findBuiltin(idOrPrefixed: String): BuiltinGlyph? {
        val rawId = idOrPrefixed.removePrefix(PREFIX_BUILTIN)
        return BY_ID[rawId]
    }

    fun byCategory(category: GlyphCategory): List<BuiltinGlyph> =
        if (category == GlyphCategory.ALL) ALL else ALL.filter { it.category == category }

    fun toImageVector(glyph: BuiltinGlyph): ImageVector =
        VECTOR_CACHE.getOrPut(glyph.id) {
            ImageVector.Builder(
                name = "Glyph.${glyph.id}",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                addPath(
                    pathData = ComposePathParser().parsePathString(glyph.pathData).toNodes(),
                    fill = SolidColor(androidx.compose.ui.graphics.Color.Black),
                )
            }.build()
        }

    fun renderBuiltinGlyphBitmap(idOrPrefixed: String, sizePx: Int = 256): Bitmap? {
        val glyph = findBuiltin(idOrPrefixed) ?: return null
        val path = try {
            AndroidPathParser.createPathFromPathData(glyph.pathData)
        } catch (_: Throwable) {
            return null
        }

        path.fillType = Path.FillType.WINDING
        val safeSize = sizePx.coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val maxDim = maxOf(bounds.width(), bounds.height(), 1f)
        val targetSpan = safeSize * 0.66f
        val scale = targetSpan / maxDim

        val matrix = Matrix().apply {
            postTranslate(-bounds.centerX(), -bounds.centerY())
            postScale(scale, scale)
            postTranslate(safeSize / 2f, safeSize / 2f)
        }
        path.transform(matrix)

        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, paint)
        return bmp
    }

    fun renderBuiltinGlyphDrawable(
        idOrPrefixed: String,
        resources: Resources,
        sizePx: Int = 256,
    ): Drawable? {
        val bmp = renderBuiltinGlyphBitmap(idOrPrefixed, sizePx) ?: return null
        return BitmapDrawable(resources, bmp)
    }
}
