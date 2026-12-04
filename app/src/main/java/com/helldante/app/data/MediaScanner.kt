package com.helldante.app.data

import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val ID3_GENRES =
    "Blues,Classic Rock,Country,Dance,Disco,Funk,Grunge,Hip-Hop,Jazz,Metal,New Age,Oldies,Other,Pop,R&B,Rap,Reggae,Rock," +
    "Techno,Industrial,Alternative,Ska,Death Metal,Pranks,Soundtrack,Euro-Techno,Ambient,Trip-Hop,Vocal,Jazz+Funk,Fusion," +
    "Trance,Classical,Instrumental,Acid,House,Game,Sound Clip,Gospel,Noise,Alt. Rock,Bass,Soul,Punk,Space,Meditative," +
    "Instrumental Pop,Instrumental Rock,Ethnic,Gothic,Darkwave,Techno-Industrial,Electronic,Pop-Folk,Eurodance,Dream," +
    "Southern Rock,Comedy,Cult,Gangsta,Top 40,Christian Rap,Pop/Funk,Jungle,Native American,Cabaret,New Wave,Psychedelic," +
    "Rave,Showtunes,Trailer,Lo-Fi,Tribal,Acid Punk,Acid Jazz,Polka,Retro,Musical,Rock & Roll,Hard Rock"
private val GENRES = ID3_GENRES.split(",")
private val NUMERIC = Regex("^\\(?(\\d{1,3})\\)?$")

/** Turns "(17)" / "17" style ID3v1 genre references into names. */
fun cleanGenre(raw: String?): String {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty() || s == "<unknown>") return ""
    val m = NUMERIC.matchEntire(s) ?: return s
    return GENRES.getOrNull(m.groupValues[1].toInt()) ?: ""
}

private fun Cursor.str(i: Int): String = if (i >= 0 && !isNull(i)) (getString(i) ?: "") else ""
private fun Cursor.lng(i: Int): Long = if (i >= 0 && !isNull(i)) getLong(i) else 0L

object MediaScanner {
    suspend fun scan(ctx: Context, minMs: Long, excluded: Set<String>): List<Song> = withContext(Dispatchers.IO) {
        val out = ArrayList<Song>(4096)
        val A = MediaStore.Audio.Media
        val uri = if (Build.VERSION.SDK_INT >= 29) A.getContentUri(MediaStore.VOLUME_EXTERNAL) else A.EXTERNAL_CONTENT_URI
        val cols = ArrayList<String>().apply {
            addAll(listOf(A._ID, A.TITLE, A.ARTIST, A.ALBUM, A.ALBUM_ID, A.DURATION, A.SIZE, A.DISPLAY_NAME,
                A.DATE_ADDED, A.DATE_MODIFIED, A.MIME_TYPE, A.YEAR, A.TRACK, A.COMPOSER))
            if (Build.VERSION.SDK_INT >= 29) add(A.RELATIVE_PATH) else @Suppress("DEPRECATION") add(A.DATA)
            if (Build.VERSION.SDK_INT >= 30) { add(A.GENRE); add(A.ALBUM_ARTIST) }
        }
        val sel = "${A.DURATION} >= ? AND ${A.IS_RINGTONE} = 0 AND ${A.IS_NOTIFICATION} = 0 AND ${A.IS_ALARM} = 0"
        val root = @Suppress("DEPRECATION") Environment.getExternalStorageDirectory().path
        ctx.contentResolver.query(uri, cols.toTypedArray(), sel, arrayOf(minMs.toString()), null)?.use { c ->
            fun ix(n: String) = c.getColumnIndex(n)
            val iId = ix(A._ID); val iTitle = ix(A.TITLE); val iArtist = ix(A.ARTIST); val iAlbum = ix(A.ALBUM)
            val iAlbumId = ix(A.ALBUM_ID); val iDur = ix(A.DURATION); val iSize = ix(A.SIZE); val iName = ix(A.DISPLAY_NAME)
            val iAdded = ix(A.DATE_ADDED); val iMod = ix(A.DATE_MODIFIED); val iMime = ix(A.MIME_TYPE); val iYear = ix(A.YEAR)
            val iTrack = ix(A.TRACK); val iComp = ix(A.COMPOSER)
            val iRel = if (Build.VERSION.SDK_INT >= 29) ix(A.RELATIVE_PATH) else -1
            @Suppress("DEPRECATION") val iData = if (Build.VERSION.SDK_INT < 29) ix(A.DATA) else -1
            val iGenre = if (Build.VERSION.SDK_INT >= 30) ix(A.GENRE) else -1
            val iAA = if (Build.VERSION.SDK_INT >= 30) ix(A.ALBUM_ARTIST) else -1
            while (c.moveToNext()) {
                val name = c.str(iName)
                val folder = if (iRel >= 0) c.str(iRel).trim('/') else
                    (File(c.str(iData)).parent ?: "").removePrefix(root).trim('/')
                if (excluded.any { folder == it || folder.startsWith("$it/") }) continue
                var title = c.str(iTitle).trim()
                var artist = c.str(iArtist).trim()
                val base = TagFix.clean(name.substringBeforeLast('.')).ifBlank { name.substringBeforeLast('.') }
                if (title.isEmpty() || title == "<unknown>") title = base
                if ((artist.isEmpty() || artist == "<unknown>")) {
                    val parts = base.split(" - ", limit = 2)
                    if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) { artist = parts[0].trim(); title = parts[1].trim() }
                    else artist = UNKNOWN_ARTIST
                }
                var album = c.str(iAlbum).trim()
                if (album.isEmpty() || album == "<unknown>") album = UNKNOWN_ALBUM
                val rawTrack = c.lng(iTrack).toInt()
                val aa = c.str(iAA).trim().let { if (it == "<unknown>") "" else it }
                out.add(Song(
                    id = c.lng(iId), key = "$folder/$name", title = title, artist = artist, album = album,
                    albumArtist = aa, albumId = c.lng(iAlbumId), genre = cleanGenre(c.str(iGenre)),
                    year = c.lng(iYear).toInt(), track = if (rawTrack >= 1000) rawTrack % 1000 else rawTrack,
                    disc = if (rawTrack >= 1000) rawTrack / 1000 else 0,
                    durationMs = c.lng(iDur), size = c.lng(iSize), folder = folder, fileName = name,
                    addedSec = c.lng(iAdded), modifiedSec = c.lng(iMod), mime = c.str(iMime),
                    composer = c.str(iComp).trim().let { if (it == "<unknown>") "" else it },
                ))
            }
        }
        out
    }
}

/** Cleans file names that are used as a fallback when a file has no usable tags. */
object TagFix {
    private val LEADING_NUM = Regex("^\\s*\\(?\\d{1,3}\\)?\\s*[-._)]\\s*")
    private val JUNK = Regex("\\s*[\\[(][^\\])]*(?:www\\.|\\.com|\\.net|\\.org|kbps|download)[^\\])]*[\\])]\\s*", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s{2,}")

    fun clean(base: String): String {
        var s = base.replace('_', ' ').trim()
        s = JUNK.replace(s, " ")
        s = LEADING_NUM.replace(s, "")
        return SPACES.replace(s, " ").trim()
    }
}

data class Extra(
    val genre: String = "", val albumArtist: String = "", val composer: String = "",
    val year: Int = 0, val disc: Int = 0, val track: Int = 0,
    val bitrate: Int = 0, val sampleRate: Int = 0, val bits: Int = 0,
)

object Tags {
    private fun num(s: String?): Int = s?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0

    /** Light read used by the background enricher. */
    fun read(ctx: Context, s: Song): Extra? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, s.uri)
            val sr = if (Build.VERSION.SDK_INT >= 31) r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0 else 0
            val bits = if (Build.VERSION.SDK_INT >= 31) r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 0 else 0
            val br = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L) / 1000L
            Extra(
                genre = cleanGenre(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)),
                albumArtist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim().orEmpty(),
                composer = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.trim().orEmpty(),
                year = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull() ?: 0,
                disc = num(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                track = num(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                bitrate = br.toInt(), sampleRate = sr, bits = bits,
            )
        } catch (e: Exception) { null } finally { try { r.release() } catch (_: Exception) {} }
    }

    /** Full read for the Song info sheet. */
    fun readFull(ctx: Context, s: Song): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, s.uri)
            fun m(k: Int) = r.extractMetadata(k)?.trim().orEmpty()
            val br = m(MediaMetadataRetriever.METADATA_KEY_BITRATE).toLongOrNull()
            if (br != null) out.add("Bitrate" to "${br / 1000} kbps")
            if (Build.VERSION.SDK_INT >= 31) {
                val sr = m(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE).toIntOrNull()
                if (sr != null) out.add("Sample rate" to "${"%.1f".format(sr / 1000f)} kHz")
                val bits = m(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE).toIntOrNull()
                if (bits != null && bits > 0) out.add("Bit depth" to "$bits-bit")
            }
            val mime = m(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            if (mime.isNotEmpty()) out.add("Format" to mime)
            val aa = m(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            if (aa.isNotEmpty()) out.add("Album artist" to aa)
            val comp = m(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
            if (comp.isNotEmpty()) out.add("Composer" to comp)
            val author = m(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
            if (author.isNotEmpty()) out.add("Author" to author)
            val date = m(MediaMetadataRetriever.METADATA_KEY_DATE)
            if (date.isNotEmpty()) out.add("Date" to date)
            val disc = m(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
            if (disc.isNotEmpty()) out.add("Disc" to disc)
            val trk = m(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            if (trk.isNotEmpty()) out.add("Track" to trk)
            val genre = cleanGenre(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE))
            if (genre.isNotEmpty()) out.add("Genre" to genre)
            out.add("Embedded artwork" to if (r.embeddedPicture != null) "Yes" else "No")
        } catch (_: Exception) {
        } finally { try { r.release() } catch (_: Exception) {} }
        return out
    }
}

class TagCache(private val file: File) {
    private class Entry(val mod: Long, val x: Extra)
    private val map = HashMap<String, Entry>()

    fun load() {
        try {
            if (!file.exists()) return
            val o = JSONObject(file.readText())
            o.keys().forEach { k ->
                val a = o.getJSONArray(k)
                if (a.length() < 10) return@forEach   // older cache format: re-read this file once
                map[k] = Entry(a.getLong(0), Extra(a.getString(1), a.getString(2), a.getString(3), a.getInt(4), a.getInt(5), a.getInt(6), a.getInt(7), a.getInt(8), a.getInt(9)))
            }
        } catch (_: Exception) { map.clear() }
    }

    fun save() {
        try {
            val o = JSONObject()
            map.forEach { (k, e) ->
                o.put(k, JSONArray().put(e.mod).put(e.x.genre).put(e.x.albumArtist).put(e.x.composer).put(e.x.year).put(e.x.disc).put(e.x.track)
                    .put(e.x.bitrate).put(e.x.sampleRate).put(e.x.bits))
            }
            file.writeText(o.toString())
        } catch (_: Exception) {}
    }

    @Synchronized fun put(s: Song, x: Extra) { map[s.key] = Entry(s.modifiedSec, x) }
    @Synchronized fun needs(s: Song) = map[s.key]?.mod != s.modifiedSec

    @Synchronized fun apply(s: Song): Song {
        val e = map[s.key] ?: return s
        if (e.mod != s.modifiedSec) return s
        val x = e.x
        return s.copy(
            genre = s.genre.ifBlank { x.genre },
            albumArtist = s.albumArtist.ifBlank { x.albumArtist },
            composer = s.composer.ifBlank { x.composer },
            year = if (s.year == 0) x.year else s.year,
            disc = if (s.disc == 0) x.disc else s.disc,
            track = if (s.track == 0) x.track else s.track,
            bitrateKbps = if (s.bitrateKbps == 0) x.bitrate else s.bitrateKbps,
            sampleRate = if (s.sampleRate == 0) x.sampleRate else s.sampleRate,
            bitDepth = if (s.bitDepth == 0) x.bits else s.bitDepth,
        )
    }
}
