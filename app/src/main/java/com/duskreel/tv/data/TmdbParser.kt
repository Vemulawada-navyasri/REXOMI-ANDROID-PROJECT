package com.duskreel.tv.data

import org.json.JSONArray
import org.json.JSONObject

/** Pure JSON to model conversion, kept free of Android UI classes so it can be unit tested. */
object TmdbParser {

    // Android's optString() returns the text "null" for JSON null, so check explicitly.
    fun JSONObject.str(name: String): String = if (isNull(name)) "" else optString(name, "")
    private fun JSONObject.path(name: String): String? = str(name).ifEmpty { null }

    private fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T?): List<T> {
        if (this == null) return emptyList()
        val out = ArrayList<T>(length())
        for (i in 0 until length()) optJSONObject(i)?.let { o -> transform(o)?.let(out::add) }
        return out
    }

    /** Returns null for entries that are not a movie or show (for example people in trending). */
    fun item(o: JSONObject, fallback: MediaType?): MediaItem? {
        val declared = o.str("media_type")
        val type = if (declared.isEmpty()) fallback else MediaType.from(declared)
        val id = o.optInt("id", 0)
        if (type == null || id == 0) return null
        val title = o.str("title").ifEmpty { o.str("name") }
        if (title.isEmpty()) return null
        val ids = o.optJSONArray("genre_ids")
        return MediaItem(
            id = id,
            type = type,
            title = title,
            overview = o.str("overview"),
            posterPath = o.path("poster_path"),
            backdropPath = o.path("backdrop_path"),
            rating = o.optDouble("vote_average", 0.0),
            date = o.str("release_date").ifEmpty { o.str("first_air_date") },
            genreIds = if (ids == null) emptyList() else (0 until ids.length()).map { ids.optInt(it) }
        )
    }

    fun page(o: JSONObject, fallback: MediaType?): Page = Page(
        items = o.optJSONArray("results").mapObjects { item(it, fallback) }.distinctBy { it.key },
        page = o.optInt("page", 1),
        totalPages = o.optInt("total_pages", 1)
    )

    fun genres(o: JSONObject): List<Genre> =
        o.optJSONArray("genres").mapObjects { Genre(it.optInt("id"), it.str("name")) }

    fun details(o: JSONObject, type: MediaType): Details {
        val base = item(o, type) ?: throw TmdbException("This title is unavailable.")
        val genres = genres(o)
        val cast = o.optJSONObject("credits")?.optJSONArray("cast").mapObjects {
            CastMember(it.str("name"), it.str("character"), it.path("profile_path"))
        }.take(20)
        val seasons = o.optJSONArray("seasons").mapObjects {
            Season(it.optInt("season_number"), it.str("name"), it.optInt("episode_count"), it.str("air_date"))
        }.filter { it.episodeCount > 0 }.sortedBy { if (it.number == 0) Int.MAX_VALUE else it.number }
        val recommendations = o.optJSONObject("recommendations")?.let { page(it, type).items }.orEmpty()
        val runtime = if (type == MediaType.MOVIE) o.optInt("runtime")
        else o.optJSONArray("episode_run_time")?.optInt(0) ?: 0
        return Details(
            item = base.copy(genreIds = genres.map { it.id }),
            genres = genres,
            cast = cast,
            seasons = seasons,
            recommendations = recommendations,
            runtimeMinutes = runtime,
            status = o.str("status")
        )
    }

    fun episodes(o: JSONObject): List<Episode> = o.optJSONArray("episodes").mapObjects {
        Episode(
            season = it.optInt("season_number"),
            number = it.optInt("episode_number"),
            name = it.str("name"),
            overview = it.str("overview"),
            stillPath = it.path("still_path"),
            airDate = it.str("air_date"),
            runtime = it.optInt("runtime"),
            rating = it.optDouble("vote_average", 0.0)
        )
    }
}
