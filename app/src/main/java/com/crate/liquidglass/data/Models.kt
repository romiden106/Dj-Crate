package com.crate.liquidglass.data

enum class TargetDevice(val label: String) {
    WINDOWS("Windows"),
    MAC("Mac"),
    BOTH("Both")
}

enum class BeamAction(val label: String) {
    SCAN_FAST("Fast Recognize"),
    SCAN_DEEP("Deep Scan"),
    ARCHIVE_REEL("Archive Reel MP4"),
    INBOX_ONLY("Send to Inbox")
}

enum class DownloadFormat(val label: String, val ext: String, val desc: String) {
    MP3_320("MP3 320k", "mp3", "High Quality DJ MP3 (320 kbps)"),
    M4A_BEST("M4A (AAC)", "m4a", "Native High-Bitrate M4A"),
    FLAC("FLAC", "flac", "Lossless FLAC Container"),
    WAV("WAV", "wav", "Uncompressed PCM WAV (CDJ Ready)"),
    OPUS("OPUS", "opus", "Ultra-Efficient Best Opus"),
    MP4_VIDEO("MP4 Video", "mp4", "Full HD Reel / Video Archive")
}

data class HostDevice(
    val id: String,          // "windows" or "mac"
    val name: String,
    val baseUrl: String,     // e.g. http://192.168.1.15:9740
    val isOnline: Boolean = false
)

data class QueuedBeam(
    val id: Long = 0,
    val url: String,
    val note: String = "",
    val target: String = "BOTH",     // WINDOWS, MAC, BOTH
    val action: String = "SCAN_FAST",
    val status: String = "pending",  // pending, sent, failed
    val createdAt: Long = System.currentTimeMillis()
)

data class PhoneIdea(
    val id: Long = 0,
    val syncUid: String,
    val title: String,
    val artist: String = "",
    val mashupWith: String = "",
    val sourceUrl: String = "",
    val folderName: String = "",
    val notes: String = "",
    val isFav: Boolean = false,
    val isLiked: Boolean = false,
    val createdAt: String = ""
)

data class LocalDownload(
    val id: Long = 0,
    val title: String,
    val url: String,
    val format: String,
    val filePath: String = "",
    val status: String = "downloading", // downloading, completed, failed
    val progress: Int = 0,
    val errorMsg: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
