package com.fotoswipe.app

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

data class Photo(
    val id: Long,
    val uri: Uri,
    val size: Long,
    val dateTaken: Long,
    val name: String,
    val bucket: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val mime: String,
    val isScreenshot: Boolean,
    val monthKey: Int, // año * 12 + mes
)

/** Una categoría que se puede revisar deslizando. */
sealed class Filter(val title: String) {
    object Random : Filter("Aleatorio")
    object Photos : Filter("Fotos")
    object Videos : Filter("Videos")
    object Screenshots : Filter("Capturas de pantalla")
    data class Month(val key: Int) : Filter(monthLabel(key))
    data class Folder(val name: String) : Filter(name)

    fun matches(p: Photo): Boolean = when (this) {
        Random -> true
        Photos -> !p.isVideo
        Videos -> p.isVideo
        Screenshots -> p.isScreenshot
        is Month -> p.monthKey == key
        is Folder -> p.bucket == name
    }
}

data class Group(
    val filter: Filter,
    val total: Int,
    val pending: Int,
    val pendingBytes: Long,
)

enum class Screen { Home, Swipe, Trash }

private val MESES = listOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC")

fun monthLabel(key: Int): String {
    val year = key / 12
    val month = key % 12
    return "${MESES[month]} '${(year % 100).toString().padStart(2, '0')}"
}

object MediaRepository {
    fun load(context: Context): List<Photo> {
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val imagesUri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val videosUri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
        val cal = Calendar.getInstance()
        val result = mutableListOf<Photo>()
        context.contentResolver.query(
            files, projection, selection, null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val typeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val durCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val isVideo = c.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val date = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                val bucket = c.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Sin carpeta"
                val path = c.getString(pathCol).orEmpty()
                val name = c.getString(nameCol).orEmpty()
                val isScreenshot = !isVideo && listOf(bucket, path, name).any {
                    it.contains("screenshot", ignoreCase = true) || it.contains("captura", ignoreCase = true)
                }
                cal.timeInMillis = date
                result += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(if (isVideo) videosUri else imagesUri, id),
                    size = c.getLong(sizeCol),
                    dateTaken = date,
                    name = name,
                    bucket = bucket,
                    isVideo = isVideo,
                    durationMs = if (c.isNull(durCol)) 0L else c.getLong(durCol),
                    mime = c.getString(mimeCol) ?: if (isVideo) "video/*" else "image/*",
                    isScreenshot = isScreenshot,
                    monthKey = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH),
                )
            }
        }
        return result
    }
}

class PhotoViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("fotoswipe", Context.MODE_PRIVATE)

    var allMedia by mutableStateOf<List<Photo>>(emptyList()); private set
    private var keptIds by mutableStateOf(readIds(KEY_KEPT))
    private var trashIds by mutableStateOf(readIds(KEY_TRASH))

    var loading by mutableStateOf(true); private set
    var screen by mutableStateOf(Screen.Home)
    var trashReturn = Screen.Home
    var filter by mutableStateOf<Filter>(Filter.Random); private set

    /** Cola de la categoría abierta; la primera es la carta de arriba. */
    val queue = mutableStateListOf<Photo>()
    private val history = ArrayDeque<Pair<Photo, Boolean>>() // (foto, ¿fue a la papelera?)
    var canUndo by mutableStateOf(false); private set
    var freedBytes by mutableLongStateOf(prefs.getLong("freed", 0L)); private set

    val trash: List<Photo> by derivedStateOf { allMedia.filter { it.id in trashIds } }
    val trashBytes: Long by derivedStateOf { trash.sumOf { it.size } }

    val categories: List<Group> by derivedStateOf {
        listOf(Filter.Random, Filter.Photos, Filter.Videos, Filter.Screenshots)
            .map { f -> groupOf(f, allMedia.filter { f.matches(it) }) }
    }
    val months: List<Group> by derivedStateOf {
        allMedia.groupBy { it.monthKey }.toSortedMap(compareByDescending { it })
            .map { (k, list) -> groupOf(Filter.Month(k), list) }
    }
    val folders: List<Group> by derivedStateOf {
        allMedia.groupBy { it.bucket }
            .map { (name, list) -> groupOf(Filter.Folder(name), list) }
            .sortedByDescending { it.total }
    }

    private fun isPending(p: Photo) = p.id !in keptIds && p.id !in trashIds

    private fun groupOf(f: Filter, list: List<Photo>): Group {
        val pending = list.filter(::isPending)
        return Group(f, list.size, pending.size, pending.sumOf { it.size })
    }

    fun load() {
        viewModelScope.launch {
            loading = allMedia.isEmpty()
            allMedia = withContext(Dispatchers.IO) { MediaRepository.load(getApplication()) }
            loading = false
            if (screen == Screen.Swipe) rebuildQueue()
        }
    }

    fun open(f: Filter) {
        filter = f
        rebuildQueue()
        screen = Screen.Swipe
    }

    private fun rebuildQueue() {
        val items = allMedia.filter { filter.matches(it) && isPending(it) }
        queue.clear()
        queue.addAll(if (filter == Filter.Random) items.shuffled() else items)
        history.clear()
        canUndo = false
    }

    fun openTrash(from: Screen) {
        trashReturn = from
        screen = Screen.Trash
    }

    /** delete = true → izquierda (papelera); false → derecha (conservar). */
    fun swipe(delete: Boolean) {
        if (queue.isEmpty()) return
        val photo = queue.removeAt(0)
        if (delete) setTrash(trashIds + photo.id) else setKept(keptIds + photo.id)
        history.addLast(photo to delete)
        canUndo = true
    }

    fun undo() {
        val (photo, deleted) = history.removeLastOrNull() ?: return
        if (deleted) setTrash(trashIds - photo.id) else setKept(keptIds - photo.id)
        queue.add(0, photo)
        canUndo = history.isNotEmpty()
    }

    /** Rescata una foto de la papelera: se marca como conservada. */
    fun restore(photo: Photo) {
        setTrash(trashIds - photo.id)
        setKept(keptIds + photo.id)
        history.removeAll { it.first.id == photo.id }
        canUndo = history.isNotEmpty()
    }

    /** Llamado cuando el sistema confirmó el borrado. */
    fun onDeleted() {
        freedBytes += trashBytes
        prefs.edit().putLong("freed", freedBytes).apply()
        val ids = trashIds
        allMedia = allMedia.filter { it.id !in ids }
        queue.removeAll { it.id in ids }
        history.removeAll { it.first.id in ids }
        canUndo = history.isNotEmpty()
        setTrash(emptySet())
    }

    /** Vuelve a mostrar las fotos conservadas de la categoría abierta. */
    fun resetCurrent() {
        val ids = allMedia.filter { filter.matches(it) }.map { it.id }.toSet()
        setKept(keptIds - ids)
        rebuildQueue()
    }

    private fun setKept(ids: Set<Long>) { keptIds = ids; writeIds(KEY_KEPT, ids) }
    private fun setTrash(ids: Set<Long>) { trashIds = ids; writeIds(KEY_TRASH, ids) }

    private fun readIds(key: String): Set<Long> =
        prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    private fun writeIds(key: String, ids: Set<Long>) {
        prefs.edit().putStringSet(key, ids.map { it.toString() }.toSet()).apply()
    }

    companion object {
        private const val KEY_KEPT = "kept"
        private const val KEY_TRASH = "trash"
    }
}
