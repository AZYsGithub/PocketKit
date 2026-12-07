package com.pocketkeyboard.video

/** One selectable PC display stream setting (the PC scales to [height], keeping the aspect ratio). */
class DisplayPreset(
    val id: String,
    val label: String,
    val height: Int,
    val fps: Int,
    val mbps: Int,
    val experimental: Boolean = false
) {
    /** Compact label for chips on the Touch page. */
    val shortLabel: String get() = if (experimental) "$id*" else id
}

object DisplayPresets {
    const val CUSTOM_ID = "custom"
    const val DEFAULT_ID = "1080p60"

    val all: List<DisplayPreset> = listOf(
        DisplayPreset("480p30", "480p · 30 fps (low)", 480, 30, 4),
        DisplayPreset("720p30", "720p · 30 fps", 720, 30, 8),
        DisplayPreset("720p60", "720p · 60 fps", 720, 60, 12),
        DisplayPreset("1080p30", "1080p · 30 fps", 1080, 30, 12),
        DisplayPreset("1080p60", "1080p · 60 fps", 1080, 60, 20),
        DisplayPreset("1440p60", "1440p · 60 fps (high)", 1440, 60, 35),
        // height 0 = the PC's own resolution: no scaling, and the GPU zero-copy encoder path when available
        DisplayPreset("native60", "Native · 60 fps (lowest latency)", 0, 60, 25),
        DisplayPreset("720p120", "720p · 120 fps (experimental)", 720, 120, 25, experimental = true),
        DisplayPreset("1080p120", "1080p · 120 fps (experimental)", 1080, 120, 40, experimental = true)
    )

    val customHeights: List<Int> = listOf(480, 720, 900, 1080, 1440, 2160)
    val customFps: List<Int> = listOf(30, 45, 60, 90, 120)

    fun byId(id: String): DisplayPreset? = all.firstOrNull { it.id == id }
}

/** The saved display setting: a preset id, or "custom" with its own height / fps / bitrate. */
data class DisplayQuality(
    val presetId: String = DisplayPresets.DEFAULT_ID,
    val customHeight: Int = 1080,
    val customFps: Int = 60,
    val customMbps: Int = 20
) {
    private val preset: DisplayPreset? get() = DisplayPresets.byId(presetId)

    val isCustom: Boolean get() = preset == null
    val height: Int get() = preset?.height ?: customHeight
    val fps: Int get() = preset?.fps ?: customFps
    val mbps: Int get() = preset?.mbps ?: customMbps
    val experimental: Boolean get() = preset?.experimental ?: (fps > 60)
    val summary: String get() = (if (height == 0) "Native" else "${height}p") + " · $fps fps · $mbps Mbps"
}
