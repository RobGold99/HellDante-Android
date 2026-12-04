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
    val bitrateKbps: Int = 0,
    val sampleRate: Int = 0,
    val bitDepth: Int = 0,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val search: String = fold("$title $artist $album $genre $albumArtist")
    fun artists(split: Boolean): List<String> = if (split) splitNames(artist) else listOf(artist)

    /** File format label taken from the extension, e.g. FLAC, MP3, M4A. */
    val format: String get() = fileName.substringAfterLast('.', "").uppercase().ifBlank { "AUDIO" }
    val lossless: Boolean get() = format in LOSSLESS_FORMATS
    val quality: Quality get() = when {
        lossless && (sampleRate > 48000 || bitDepth > 16) -> Quality.HiRes
        lossless -> Quality.Lossless
        bitrateKbps >= 256 -> Quality.High
        bitrateKbps > 0 -> Quality.Standard
        else -> Quality.Unknown
    }

    /** "FLAC · 24-bit · 96 kHz" or "MP3 · 320 kbps". */
    fun qualityLine(): String {
        val parts = ArrayList<String>(3)
        parts.add(format)
        if (lossless) {
            if (bitDepth > 0) parts.add("$bitDepth-bit")
            if (sampleRate > 0) parts.add(fmtKhz(sampleRate) + " kHz")
        } else if (bitrateKbps > 0) parts.add("$bitrateKbps kbps")
        return parts.joinToString(" · ")
    }

    /** Artist or album could not be identified from the tags. */
    val untagged: Boolean get() = artist == UNKNOWN_ARTIST || album == UNKNOWN_ALBUM

    /** Which common tags are empty, for the song info sheet. */
    val missingTags: List<String> get() {
        val out = ArrayList<String>(4)
        if (artist == UNKNOWN_ARTIST) out.add("artist")
        if (album == UNKNOWN_ALBUM) out.add("album")
        if (genre.isBlank()) out.add("genre")
        if (year == 0) out.add("year")
        return out
    }
}

const val UNKNOWN_ARTIST = "Unknown artist"
const val UNKNOWN_ALBUM = "Unknown album"
private val LOSSLESS_FORMATS = setOf("FLAC", "ALAC", "WAV", "AIF", "AIFF", "APE", "WV", "DSF", "DFF")

enum class Quality { Unknown, Standard, High, Lossless, HiRes }

fun fmtKhz(hz: Int): String = "%.1f".format(hz / 1000f).removeSuffix(".0")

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
