package app.lumen.camera.storage

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.exifinterface.media.ExifInterface

/** One photo or video Lumen saved (DCIM/Lumen). */
data class MediaItem(
    val uri: Uri,
    val id: Long,
    val name: String,
    val isVideo: Boolean,
    val dateMs: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bytes: Long,
    val mime: String,
)

/** Reads, thumbnails and deletes the app's own captures through MediaStore. */
object MediaLibrary {
    private val FILES = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    fun list(context: Context): List<MediaItem> {
        val proj = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE,
        )
        val sel = "(${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?) AND " +
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(), MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(), "DCIM/Lumen%",
        )
        val out = mutableListOf<MediaItem>()
        try {
            context.contentResolver.query(FILES, proj, sel, args, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val video = c.getInt(2) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val taken = c.getLong(4)
                    out += MediaItem(
                        uri = ContentUris.withAppendedId(base, id), id = id, name = c.getString(1) ?: "",
                        isVideo = video, dateMs = if (taken > 0) taken else c.getLong(3) * 1000,
                        width = c.getInt(5), height = c.getInt(6), durationMs = c.getLong(7), bytes = c.getLong(8),
                        mime = c.getString(9) ?: if (video) "video/mp4" else "image/jpeg",
                    )
                }
            }
        } catch (_: Exception) {}
        return out
    }

    fun thumbnail(context: Context, item: MediaItem, px: Int = 384): Bitmap? = try {
        context.contentResolver.loadThumbnail(item.uri, Size(px, px), null)
    } catch (_: Exception) { null }

    /** Full image, decoded no larger than [maxSide] (EXIF rotation applied by ImageDecoder). */
    fun loadImage(context: Context, item: MediaItem, maxSide: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri)) { dec, info, _ ->
            val s = maxOf(info.size.width, info.size.height)
            if (s > maxSide) {
                val f = maxSide.toFloat() / s
                dec.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
            }
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (_: Exception) { null }

    /** Photo details for the info panel (label to value). */
    fun details(context: Context, item: MediaItem): List<Pair<String, String>> {
        val rows = mutableListOf<Pair<String, String>>()
        rows += "File" to item.name
        rows += "Date" to java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(item.dateMs))
        if (item.width > 0) rows += "Size" to "${item.width} × ${item.height} · %.1f MB".format(item.bytes / 1e6)
        if (item.isVideo) {
            rows += "Length" to "%d:%02d".format(item.durationMs / 60000, (item.durationMs / 1000) % 60)
            return rows
        }
        try {
            context.contentResolver.openInputStream(item.uri)?.use { input ->
                val e = ExifInterface(input)
                listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ")
                    .takeIf { it.isNotBlank() }?.let { rows += "Camera" to it }
                val parts = mutableListOf<String>()
                e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { parts += "ISO $it" }
                e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0 }?.let {
                    parts += if (it >= 1) "%.1f s".format(it) else "1/${(1 / it).toInt()}"
                }
                e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }?.let { parts += "ƒ%.1f".format(it) }
                e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { parts += "%.1f mm".format(it) }
                if (parts.isNotEmpty()) rows += "Exposure" to parts.joinToString(" · ")
                e.getAttribute(ExifInterface.TAG_SOFTWARE)?.let { rows += "Processing" to it }
            }
        } catch (_: Exception) {}
        return rows
    }

    /**
     * Deletes an item the app saved. Returns null when done, or an IntentSender the UI must
     * launch when Android wants the user to confirm (files from a previous install).
     */
    fun delete(context: Context, item: MediaItem): android.content.IntentSender? = try {
        context.contentResolver.delete(item.uri, null, null)
        null
    } catch (e: SecurityException) {
        if (android.os.Build.VERSION.SDK_INT >= 30) MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri)).intentSender
        else (e as? android.app.RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
    }
}
