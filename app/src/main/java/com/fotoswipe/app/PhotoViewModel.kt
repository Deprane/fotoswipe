package com.fotoswipe.app

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    object Screenshots : Filter("Capturas")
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

data class Summary(val categories: List<Group>, val months: List<Group>, val folders: List<Group>)

enum class Screen { Home, Swipe, Trash }

private val MESES = listOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC")

fun monthLabel(key: Int): String {
    val year = key / 12
    val month = key % 12
    return "${MESES[month]} '${(year % 100).toString().padStart(2, '0')}"
}

private const val MIN_DATE = 946_684_800_000L // 1 ene 2000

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
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
        val cal = Calendar.getInstance()
        val maxDate = System.currentTimeMillis() + 24L * 3600 * 1000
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
            val modCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val durCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val isVideo = c.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                // Algunas fotos traen fechas basura (p. ej. 2044): se descartan las imposibles
                val date = listOf(c.getLong(takenCol), c.getLong(addedCol) * 1000, c.getLong(modCol) * 1000)
                    .firstOrNull { it in MIN_DATE..maxDate } ?: c.getLong(addedCol) * 1000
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

    /** Todas las agrupaciones calculadas en una sola pasada sobre la galería. */
    val summary: Summary by derivedStateOf { computeSummary() }

    var homeTab by mutableIntStateOf(0)

    private fun isPending(p: Photo) = p.id !in keptIds && p.id !in trashIds

    private class Acc { var total = 0; var pending = 0; var bytes = 0L }

    private fun computeSummary(): Summary {
        val cats = Array(4) { Acc() } // aleatorio, fotos, videos, capturas
        val months = HashMap<Int, Acc>()
        val folders = HashMap<String, Acc>()
        val kept = keptIds
        val trashed = trashIds
        for (p in allMedia) {
            val isPend = p.id !in kept && p.id !in trashed
            fun Acc.add() { total++; if (isPend) { pending++; bytes += p.size } }
            cats[0].add()
            if (p.isVideo) cats[2].add() else cats[1].add()
            if (p.isScreenshot) cats[3].add()
            months.getOrPut(p.monthKey) { Acc() }.add()
            folders.getOrPut(p.bucket) { Acc() }.add()
        }
        fun Acc.toGroup(f: Filter) = Group(f, total, pending, bytes)
        val catFilters = listOf(Filter.Random, Filter.Photos, Filter.Videos, Filter.Screenshots)
        return Summary(
            categories = catFilters.mapIndexed { i, f -> cats[i].toGroup(f) },
            months = months.entries.sortedByDescending { it.key }.map { it.value.toGroup(Filter.Month(it.key)) },
            folders = folders.entries.sortedByDescending { it.value.total }.map { it.value.toGroup(Filter.Folder(it.key)) },
        )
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

    private var saveJob: Job? = null

    private fun setKept(ids: Set<Long>) { keptIds = ids; scheduleSave() }
    private fun setTrash(ids: Set<Long>) { trashIds = ids; scheduleSave() }

    /** Guarda en segundo plano, como mucho una vez por segundo. */
    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1000)
            saveNow()
        }
    }

    fun saveNow() {
        val kept = keptIds
        val trashed = trashIds
        prefs.edit()
            .putStringSet(KEY_KEPT, kept.mapTo(HashSet()) { it.toString() })
            .putStringSet(KEY_TRASH, trashed.mapTo(HashSet()) { it.toString() })
            .apply()
    }

    override fun onCleared() { saveNow() }

    private fun readIds(key: String): Set<Long> =
        prefs.getStringSet(key, emptySet()).orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() }

    companion object {
        private const val KEY_KEPT = "kept"
        private const val KEY_TRASH = "trash"
    }
}
