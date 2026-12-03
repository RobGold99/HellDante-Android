package com.helldante.app.data

import java.text.Collator

object Sorter {
    private val coll: Collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    fun cmp(a: String, b: String): Int = coll.compare(a, b)

    private fun trackCmp(a: Song, b: Song): Int {
        val d = (if (a.disc == 0) 1 else a.disc).compareTo(if (b.disc == 0) 1 else b.disc)
        return if (d != 0) d else a.track.compareTo(b.track)
    }

    fun songs(list: List<Song>, spec: SortSpec, plays: Map<String, Int>, last: Map<String, Long>): List<Song> {
        val key = SongKey.entries.firstOrNull { it.name == spec.key } ?: SongKey.Title
        if (key == SongKey.Default) return if (spec.asc) list else list.reversed()
        val byTitle = Comparator<Song> { a, b -> cmp(a.title, b.title) }
        val c: Comparator<Song> = when (key) {
            SongKey.Title, SongKey.Default -> byTitle
            SongKey.Artist -> Comparator<Song> { a, b -> cmp(a.artist, b.artist) }
                .thenComparing { a, b -> cmp(a.album, b.album) }.thenComparing { a, b -> trackCmp(a, b) }
            SongKey.Album -> Comparator<Song> { a, b -> cmp(a.album, b.album) }.thenComparing { a, b -> trackCmp(a, b) }
            SongKey.Track -> Comparator<Song> { a, b -> trackCmp(a, b) }
            SongKey.Added -> Comparator<Song> { a, b -> a.addedSec.compareTo(b.addedSec) }
            SongKey.Modified -> Comparator<Song> { a, b -> a.modifiedSec.compareTo(b.modifiedSec) }
            SongKey.Year -> Comparator<Song> { a, b -> a.year.compareTo(b.year) }
            SongKey.Duration -> Comparator<Song> { a, b -> a.durationMs.compareTo(b.durationMs) }
            SongKey.Size -> Comparator<Song> { a, b -> a.size.compareTo(b.size) }
            SongKey.Plays -> Comparator<Song> { a, b -> (plays[a.key] ?: 0).compareTo(plays[b.key] ?: 0) }
            SongKey.LastPlayed -> Comparator<Song> { a, b -> (last[a.key] ?: 0L).compareTo(last[b.key] ?: 0L) }
            SongKey.Folder -> Comparator<Song> { a, b -> cmp(a.folder, b.folder) }
        }
        val sorted = list.sortedWith(if (key == SongKey.Title) c else c.thenComparing(byTitle))
        return if (spec.asc) sorted else sorted.reversed()
    }

    fun groups(list: List<Group>, spec: SortSpec, plays: Map<String, Int>): List<Group> {
        val key = GroupKey.entries.firstOrNull { it.name == spec.key } ?: GroupKey.Name
        val byName = Comparator<Group> { a, b -> cmp(a.title, b.title) }
        val c: Comparator<Group> = when (key) {
            GroupKey.Name -> byName
            GroupKey.Count -> Comparator<Group> { a, b -> a.songs.size.compareTo(b.songs.size) }
            GroupKey.Length -> Comparator<Group> { a, b -> a.totalMs.compareTo(b.totalMs) }
            GroupKey.Added -> Comparator<Group> { a, b -> a.added.compareTo(b.added) }
            GroupKey.Modified -> Comparator<Group> { a, b -> a.modified.compareTo(b.modified) }
            GroupKey.Plays -> Comparator<Group> { a, b ->
                a.songs.sumOf { plays[it.key] ?: 0 }.compareTo(b.songs.sumOf { plays[it.key] ?: 0 })
            }
        }
        val sorted = list.sortedWith(if (key == GroupKey.Name) c else c.thenComparing(byName))
        return if (spec.asc) sorted else sorted.reversed()
    }

    // Natural orders used when a list is first built.
    fun trackOrder(l: List<Song>) = l.sortedWith { a, b -> trackCmp(a, b).let { if (it != 0) it else cmp(a.title, b.title) } }
    fun artistOrder(l: List<Song>) = l.sortedWith(
        Comparator<Song> { a, b -> cmp(a.album, b.album) }.thenComparing { a, b -> trackCmp(a, b) }.thenComparing { a, b -> cmp(a.title, b.title) }
    )
    fun titleOrder(l: List<Song>) = l.sortedWith { a, b -> cmp(a.title, b.title) }
}

object Groups {
    fun build(songs: List<Song>, split: Boolean): Library {
        fun group(kind: Kind, key: String, title: String, subtitle: String, list: List<Song>) = Group(
            kind, key, title, subtitle, list, list.firstOrNull(),
            list.sumOf { it.durationMs }, list.maxOfOrNull { it.addedSec } ?: 0, list.maxOfOrNull { it.modifiedSec } ?: 0
        )

        val albums = songs.groupBy { it.albumId }.map { (id, l) ->
            val sorted = Sorter.trackOrder(l)
            val aa = l.firstOrNull { it.albumArtist.isNotBlank() }?.albumArtist
            val artists = l.map { it.artist }.distinct()
            val sub = aa ?: if (artists.size > 1) "Various artists" else artists.firstOrNull() ?: ""
            group(Kind.Album, "a$id", l.first().album, sub, sorted)
        }

        val byArtist = LinkedHashMap<String, MutableList<Song>>()
        for (s in songs) for (n in s.artists(split)) byArtist.getOrPut(n) { ArrayList() }.add(s)
        val artists = byArtist.map { (n, l) ->
            val albumsCount = l.map { it.albumId }.distinct().size
            group(Kind.Artist, n, n, "$albumsCount ${if (albumsCount == 1) "album" else "albums"}", Sorter.artistOrder(l))
        }

        val byGenre = LinkedHashMap<String, MutableList<Song>>()
        for (s in songs) {
            val names = if (s.genre.isBlank()) listOf("Unknown genre") else s.genre.split(";").map { it.trim() }.filter { it.isNotEmpty() }
            for (n in names) byGenre.getOrPut(n) { ArrayList() }.add(s)
        }
        val genres = byGenre.map { (n, l) -> group(Kind.Genre, n, n, "", l.sortedWith { a, b -> Sorter.cmp(a.artist, b.artist).let { if (it != 0) it else Sorter.cmp(a.title, b.title) } }) }

        val folders = songs.groupBy { it.folder }.map { (f, l) ->
            group(Kind.Folder, f, f.substringAfterLast('/').ifBlank { "Storage" }, f, Sorter.titleOrder(l))
        }
        return Library(albums, artists, genres, folders)
    }
}
