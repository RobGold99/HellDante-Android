package com.helldante.app.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")
private val SPLIT = Regex("\\s*(?:;|\u0000| feat\\. | ft\\. | featuring )\\s*", RegexOption.IGNORE_CASE)

fun fold(s: String): String = MARKS.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), "")

fun splitNames(s: String): List<String> =
    s.split(SPLIT).map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(s) }

@Immutable
data class Song(
    val id: Long,
    val key: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val albumId: Long,
    val genre: String,
    val year: Int,
    val track: Int,
    val disc: Int,
    val durationMs: Long,
    val size: Long,
    val folder: String,
    val fileName: String,
    val addedSec: Long,
    val modifiedSec: Long,
    val mime: String,
    val composer: String = "",
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val search: String = fold("$title $artist $album $genre $albumArtist")
    fun artists(split: Boolean): List<String> = if (split) splitNames(artist) else listOf(artist)
}

enum class Kind { Album, Artist, Genre, Folder, Playlist }

@Immutable
data class Group(
    val kind: Kind,
    val key: String,
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val art: Song?,
    val totalMs: Long,
    val added: Long,
    val modified: Long,
    val system: Boolean = false,
)

@Immutable
data class Library(
    val albums: List<Group> = emptyList(),
    val artists: List<Group> = emptyList(),
    val genres: List<Group> = emptyList(),
    val folders: List<Group> = emptyList(),
)

data class SavedQueue(val keys: List<String>, val index: Int, val positionMs: Long)

enum class SongKey(val label: String) {
    Default("Default order"), Title("Title"), Artist("Artist"), Album("Album"), Track("Track number"),
    Added("Date added"), Modified("Date modified"), Year("Year"), Duration("Length"),
    Size("File size"), Plays("Play count"), LastPlayed("Last played"), Folder("Folder")
}

enum class GroupKey(val label: String) {
    Name("Name"), Count("Number of songs"), Length("Total length"),
    Added("Date added"), Modified("Date modified"), Plays("Play count")
}

data class SortSpec(val key: String, val asc: Boolean) {
    fun encode() = "$key:${if (asc) "asc" else "desc"}"
    companion object {
        fun decode(s: String?, fallback: SortSpec): SortSpec {
            val p = s?.split(":") ?: return fallback
            if (p.size != 2) return fallback
            return SortSpec(p[0], p[1] != "desc")
        }
    }
}
