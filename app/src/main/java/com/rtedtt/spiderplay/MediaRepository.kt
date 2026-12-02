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

    // 1. جلب الفيديوهات من ذاكرة الهاتف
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
        val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
        val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
        val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
        val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
        val folderCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val titleVal = if (titleCol >= 0) cursor.getString(titleCol) else null
            val nameVal = if (nameCol >= 0) cursor.getString(nameCol) else null
            val rawTitle = titleVal?.takeIf { it.isNotBlank() } ?: nameVal ?: "فيديو"
            val folder = (if (folderCol >= 0) cursor.getString(folderCol) else null) ?: "عام"
            val duration = if (durCol >= 0) cursor.getLong(durCol) else 0L
            val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
            val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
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

    // 2. جلب الصوتيات والموسيقى من ذاكرة الهاتف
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
        val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
        val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
        val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
        val folderCol = cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
        val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val title = (if (titleCol >= 0) cursor.getString(titleCol) else null) ?: "مقطع صوتي"
            val artistRaw = if (artistCol >= 0) cursor.getString(artistCol) else null
            val artist = if (artistRaw.isNullOrBlank() || artistRaw == "<unknown>") "فنان غير معروف" else artistRaw
            val albumId = if (albumCol >= 0) cursor.getLong(albumCol) else 0L
            val folder = (if (folderCol >= 0) cursor.getString(folderCol) else null) ?: "موسيقى"
            val duration = if (durCol >= 0) cursor.getLong(durCol) else 0L
            val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
            val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L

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
