package com.fotoswipe.app

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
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

data class Photo(
    val id: Long,
    val uri: Uri,
    val size: Long,
    val dateTaken: Long,
    val name: String,
)

object PhotoRepository {
    fun load(context: Context): List<Photo> {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DISPLAY_NAME,
        )
        val result = mutableListOf<Photo>()
        context.contentResolver.query(
            collection, projection, null, null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                result += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    size = c.getLong(sizeCol),
                    dateTaken = taken,
                    name = c.getString(nameCol) ?: "",
                )
            }
        }
        return result
    }
}

class PhotoViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("fotoswipe", Context.MODE_PRIVATE)

    /** Fotos pendientes de revisar; la primera es la carta de arriba. */
    val queue = mutableStateListOf<Photo>()

    /** Fotos deslizadas a la izquierda, esperando confirmación para borrarse. */
    val trash = mutableStateListOf<Photo>()

    private val history = ArrayDeque<Pair<Photo, Boolean>>() // (foto, ¿fue a la papelera?)

    var loading by mutableStateOf(true); private set
    var canUndo by mutableStateOf(false); private set
    var freedBytes by mutableLongStateOf(prefs.getLong("freed", 0L)); private set

    val trashBytes: Long get() = trash.sumOf { it.size }

    fun load() {
        viewModelScope.launch {
            loading = true
            val all = withContext(Dispatchers.IO) { PhotoRepository.load(getApplication()) }
            val kept = getIds(KEY_KEPT)
            val trashed = getIds(KEY_TRASH)
            queue.clear()
            queue.addAll(all.filter { it.id !in kept && it.id !in trashed })
            trash.clear()
            trash.addAll(all.filter { it.id in trashed })
            history.clear()
            canUndo = false
            loading = false
        }
    }

    /** delete = true → izquierda (papelera); false → derecha (conservar). */
    fun swipe(delete: Boolean) {
        if (queue.isEmpty()) return
        val photo = queue.removeAt(0)
        if (delete) {
            trash.add(photo)
            editIds(KEY_TRASH) { it += photo.id }
        } else {
            editIds(KEY_KEPT) { it += photo.id }
        }
        history.addLast(photo to delete)
        canUndo = true
    }

    fun undo() {
        val (photo, deleted) = history.removeLastOrNull() ?: return
        if (deleted) {
            trash.remove(photo)
            editIds(KEY_TRASH) { it -= photo.id }
        } else {
            editIds(KEY_KEPT) { it -= photo.id }
        }
        queue.add(0, photo)
        canUndo = history.isNotEmpty()
    }

    /** Rescata una foto de la papelera: se marca como conservada. */
    fun restore(photo: Photo) {
        trash.remove(photo)
        editIds(KEY_TRASH) { it -= photo.id }
        editIds(KEY_KEPT) { it += photo.id }
        history.removeAll { it.first.id == photo.id }
        canUndo = history.isNotEmpty()
    }

    /** Llamado cuando el sistema confirmó el borrado. */
    fun onDeleted() {
        freedBytes += trashBytes
        prefs.edit().putLong("freed", freedBytes).apply()
        val ids = trash.map { it.id }.toSet()
        history.removeAll { it.first.id in ids }
        canUndo = history.isNotEmpty()
        trash.clear()
        prefs.edit().remove(KEY_TRASH).apply()
    }

    /** Vuelve a mostrar las fotos que ya habías conservado. */
    fun resetKept() {
        prefs.edit().remove(KEY_KEPT).apply()
        load()
    }

    private fun getIds(key: String): Set<Long> =
        prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    private fun editIds(key: String, block: (MutableSet<Long>) -> Unit) {
        val set = getIds(key).toMutableSet()
        block(set)
        prefs.edit().putStringSet(key, set.map { it.toString() }.toSet()).apply()
    }

    companion object {
        private const val KEY_KEPT = "kept"
        private const val KEY_TRASH = "trash"
    }
}
