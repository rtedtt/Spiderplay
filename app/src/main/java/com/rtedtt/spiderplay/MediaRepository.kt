package com.rtedtt.spiderplay

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class MediaItemModel(
    val id: Long,
    val uri: Uri,
    val title: String,
    val subtitle: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val folderName: String,
    val isVideo: Boolean,
    val albumArtUri: Uri?,
    val dateAdded: Long
)

suspend fun loadDeviceMedia(context: Context): List<MediaItemModel> = withContext(Dispatchers.IO) {
    val result = mutableListOf<MediaItemModel>()
    val resolver = context.contentResolver

    // 1. جلب الفيديوهات
    val videoProjection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.TITLE,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.DATE_ADDED
    )
    resolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        videoProjection,
        null,
        null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
        val folderCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val rawTitle = cursor.getString(titleCol) ?: cursor.getString(nameCol) ?: "فيديو"
            val folder = cursor.getString(folderCol) ?: "عام"
            val duration = cursor.getLong(durCol)
            val size = cursor.getLong(sizeCol)
            val dateAdded = cursor.getLong(dateCol)
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

            result.add(
                MediaItemModel(
                    id = id,
                    uri = uri,
                    title = rawTitle,
                    subtitle = "$folder • ${formatSize(size)}",
                    durationMs = duration,
                    sizeBytes = size,
                    folderName = folder,
                    isVideo = true,
                    albumArtUri = uri,
                    dateAdded = dateAdded
                )
            )
        }
    }

    // 2. جلب الصوتيات والموسيقى
    val audioProjection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.SIZE,
        MediaStore.Audio.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Audio.Media.DATE_ADDED
    )
    resolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        audioProjection,
        "${MediaStore.Audio.Media.DURATION} > 4000",
        null,
        "${MediaStore.Audio.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
        val folderCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
        val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val title = cursor.getString(titleCol) ?: "مقطع صوتي"
            val artistRaw = cursor.getString(artistCol)
            val artist = if (artistRaw.isNullOrBlank() || artistRaw == "<unknown>") "فنان غير معروف" else artistRaw
            val albumId = cursor.getLong(albumCol)
            val folder = cursor.getString(folderCol) ?: "موسيقى"
            val duration = cursor.getLong(durCol)
            val size = cursor.getLong(sizeCol)
            val dateAdded = cursor.getLong(dateCol)

            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            val artUri = ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                albumId
            )

            result.add(
                MediaItemModel(
                    id = id,
                    uri = uri,
                    title = title,
                    subtitle = artist,
                    durationMs = duration,
                    sizeBytes = size,
                    folderName = folder,
                    isVideo = false,
                    albumArtUri = artUri,
                    dateAdded = dateAdded
                )
            )
        }
    }

    result.sortedByDescending { it.dateAdded }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) {
        String.format(Locale.US, "%.1f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
