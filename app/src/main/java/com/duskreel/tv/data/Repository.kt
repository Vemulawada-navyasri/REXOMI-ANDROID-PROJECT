package com.duskreel.tv.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** The TMDB queries the app needs. All calls block. */
class Repository(private val client: TmdbClient) {

    private fun list(path: String, type: MediaType?, params: Map<String, String> = emptyMap()) =
        TmdbParser.page(client.get(path, params), type).items

    fun trending(window: String) = list("trending/all/$window", null)
    fun latestMovies() = list("discover/movie", MediaType.MOVIE, mapOf(
        "sort_by" to "primary_release_date.desc", "primary_release_date.lte" to date(0),
        "vote_count.gte" to "20", "include_adult" to "false"))
    fun popular(type: MediaType) = list("${type.path}/popular", type)
    /** "Returning Series" (status 0) that has aired an episode in the last 60 days. */
    fun ongoingShows() = list("discover/tv", MediaType.TV, mapOf(
        "with_status" to "0", "air_date.gte" to date(-60), "air_date.lte" to date(0),
        "sort_by" to "popularity.desc"))
    fun airingToday() = list("tv/airing_today", MediaType.TV)
    fun upcomingMovies() = list("discover/movie", MediaType.MOVIE, mapOf(
        "primary_release_date.gte" to date(1), "sort_by" to "popularity.desc", "include_adult" to "false"))
    fun topRated(type: MediaType) = list("${type.path}/top_rated", type)
    fun recommendations(item: MediaItem) = list("${item.type.path}/${item.id}/recommendations", item.type)
    fun genres(type: MediaType) = TmdbParser.genres(client.get("genre/${type.path}/list"))

    fun search(filters: Filters, page: Int): Page {
        val (path, params) = filters.request(page, date(0))
        val result = TmdbParser.page(client.get(path, params), filters.type)
        return result.copy(items = filters.refine(result.items))
    }

    fun details(type: MediaType, id: Int) = TmdbParser.details(
        client.get("${type.path}/$id", mapOf("append_to_response" to "credits,recommendations")), type)

    fun episodes(showId: Int, season: Int) = TmdbParser.episodes(client.get("tv/$showId/season/$season"))

    private fun date(offsetDays: Int): String {
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offsetDays) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
    }
}
