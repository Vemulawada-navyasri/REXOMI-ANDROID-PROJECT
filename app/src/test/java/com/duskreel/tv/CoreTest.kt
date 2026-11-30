package com.duskreel.tv

import com.duskreel.tv.data.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private class Memory : KeyValue {
        val map = HashMap<String, String>()
        override fun read(key: String) = map[key]
        override fun write(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private var now = 1_000L
    private val memory = Memory()
    private val store = Store(memory) { now++ }
    private val movie = MediaItem(1, MediaType.MOVIE, "One", posterPath = "/a.jpg", rating = 7.5, genreIds = listOf(18))
    private val show = MediaItem(1, MediaType.TV, "Show")

    @Test fun profilesKeepSeparateListsAndProgress() {
        val a = store.addProfile("A", 1)
        val b = store.addProfile("B", 2)
        assertTrue(store.toggleWatchlist(a.id, movie))
        store.saveProgress(a.id, movie, 0, 0, 10_000, 30_000)
        assertEquals(listOf(movie), store.watchlist(a.id))
        assertTrue(store.watchlist(b.id).isEmpty())
        assertTrue(store.history(b.id).isEmpty())
        assertFalse(store.toggleWatchlist(a.id, movie))
    }

    @Test fun movieAndShowWithSameIdDoNotCollide() {
        val p = store.addProfile("A", 1)
        store.toggleWatchlist(p.id, movie)
        assertFalse(store.inWatchlist(p.id, show))
    }

    @Test fun deletingProfileRemovesItsData() {
        val p = store.addProfile("A", 1)
        store.toggleWatchlist(p.id, movie)
        store.saveProgress(p.id, movie, 0, 0, 10_000, 30_000)
        store.deleteProfile(p.id)
        assertEquals(setOf("profiles"), memory.map.keys)
        store.saveProgress(p.id, movie, 0, 0, 10_000, 30_000)
        assertEquals(setOf("profiles"), memory.map.keys)
    }

    @Test fun continueWatchingUsesLatestUnfinishedEntryPerTitle() {
        val p = store.addProfile("A", 1)
        store.saveProgress(p.id, show, 1, 1, 10_000, 30_000)
        store.saveProgress(p.id, show, 1, 2, 12_000, 30_000)
        assertEquals(2, store.continueWatching(p.id).single().episode)
        store.saveProgress(p.id, show, 1, 2, 30_000, 30_000)
        assertTrue(store.continueWatching(p.id).isEmpty())
    }

    @Test fun resumeThresholds() {
        assertFalse(Store.isResumable(2_999, 30_000))
        assertTrue(Store.isResumable(3_000, 30_000))
        assertFalse(Store.isResumable(28_500, 30_000))
        assertFalse(Store.isResumable(5_000, 0))
    }

    @Test fun corruptStorageIsIgnored() {
        memory.map["profiles"] = "not json"
        assertTrue(store.profiles().isEmpty())
    }

    @Test fun parserSkipsPeopleAndHandlesNulls() {
        val json = JSONObject("""{"page":1,"total_pages":3,"results":[
            {"id":5,"media_type":"person","name":"Someone"},
            {"id":6,"media_type":"tv","name":"A Show","poster_path":null,"overview":null,"first_air_date":"2020-02-03"},
            {"id":7,"media_type":"movie","title":"A Film","genre_ids":[18,35]}]}""")
        val page = TmdbParser.page(json, null)
        assertEquals(listOf(6, 7), page.items.map { it.id })
        assertNull(page.items[0].posterPath)
        assertEquals("", page.items[0].overview)
        assertEquals("2020", page.items[0].year)
        assertEquals(listOf(18, 35), page.items[1].genreIds)
        assertEquals(3, page.totalPages)
    }

    @Test fun parserReadsDetails() {
        val d = TmdbParser.details(JSONObject("""{"id":9,"name":"S","status":"Returning Series",
            "genres":[{"id":18,"name":"Drama"}],
            "seasons":[{"season_number":0,"name":"Specials","episode_count":2},
                       {"season_number":1,"name":"Season 1","episode_count":8},
                       {"season_number":2,"name":"Season 2","episode_count":0}],
            "credits":{"cast":[{"name":"N","character":"C","profile_path":null}]},
            "recommendations":{"results":[{"id":10,"name":"R"}]}}"""), MediaType.TV)
        assertEquals(listOf(1, 0), d.seasons.map { it.number })
        assertEquals("N", d.cast.single().name)
        assertEquals(MediaType.TV, d.recommendations.single().type)
        assertEquals(listOf(18), d.item.genreIds)
    }

    @Test fun discoverRequestCarriesFilters() {
        val (path, params) = Filters(MediaType.TV, genre = Genre(18, "Drama"), year = 2024,
            minRating = 7, sort = Sort.NEWEST).request(2, "2026-01-01")
        assertEquals("discover/tv", path)
        assertEquals("18", params["with_genres"])
        assertEquals("2024", params["first_air_date_year"])
        assertEquals("7", params["vote_average.gte"])
        assertEquals("2026-01-01", params["first_air_date.lte"])
        assertEquals("2", params["page"])
    }

    @Test fun searchFiltersAreAppliedLocally() {
        val f = Filters(query = "x", genre = Genre(18, "Drama"), minRating = 7)
        assertEquals("search/movie", f.request(1, "2026-01-01").first)
        assertEquals(listOf(movie), f.refine(listOf(movie, movie.copy(id = 2, rating = 5.0),
            movie.copy(id = 3, genreIds = emptyList()))))
    }

    @Test fun nextEpisodeCrossesSeasons() {
        val seasons = listOf(Season(1, "1", 2, ""), Season(2, "2", 3, ""), Season(0, "Specials", 1, ""))
        assertEquals(1 to 2, nextEpisode(seasons, 1, 1))
        assertEquals(2 to 1, nextEpisode(seasons, 1, 2))
        assertNull(nextEpisode(seasons, 2, 3))
        assertNull(nextEpisode(seasons, 0, 1))
    }

    @Test fun missingKeyGivesReadableError() {
        val error = runCatching { TmdbClient("").get("movie/popular") }.exceptionOrNull()
        assertTrue(error is TmdbException)
    }
}
