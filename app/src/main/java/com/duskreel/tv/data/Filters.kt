package com.duskreel.tv.data

enum class Sort(val label: String) {
    POPULAR("Most popular"), RATING("Highest rated"), NEWEST("Newest")
}

data class Filters(
    val type: MediaType = MediaType.MOVIE,
    val query: String = "",
    val genre: Genre? = null,
    val year: Int? = null,
    val minRating: Int = 0,
    val sort: Sort = Sort.POPULAR
) {
    /** TMDB endpoint and parameters for this filter state. */
    fun request(page: Int, today: String): Pair<String, Map<String, String>> {
        val params = linkedMapOf("page" to page.toString(), "include_adult" to "false")
        val movie = type == MediaType.MOVIE
        if (query.isNotBlank()) {
            params["query"] = query.trim()
            year?.let { params[if (movie) "primary_release_year" else "first_air_date_year"] = it.toString() }
            return "search/${type.path}" to params
        }
        val dateField = if (movie) "primary_release_date" else "first_air_date"
        params["sort_by"] = when (sort) {
            Sort.POPULAR -> "popularity.desc"
            Sort.RATING -> "vote_average.desc"
            Sort.NEWEST -> "$dateField.desc"
        }
        genre?.let { params["with_genres"] = it.id.toString() }
        year?.let { params[if (movie) "primary_release_year" else "first_air_date_year"] = it.toString() }
        if (minRating > 0) params["vote_average.gte"] = minRating.toString()
        // Avoid titles with a single 10/10 vote topping rating-based lists.
        if (sort == Sort.RATING || minRating > 0) params["vote_count.gte"] = "200"
        if (sort == Sort.NEWEST) params["$dateField.lte"] = today
        return "discover/${type.path}" to params
    }

    /** TMDB search ignores genre, rating and sort, so those are applied on the device. */
    fun refine(items: List<MediaItem>): List<MediaItem> {
        if (query.isBlank()) return items
        val filtered = items.filter { item ->
            (genre == null || genre.id in item.genreIds) && item.rating >= minRating
        }
        return when (sort) {
            Sort.POPULAR -> filtered
            Sort.RATING -> filtered.sortedByDescending { it.rating }
            Sort.NEWEST -> filtered.sortedByDescending { it.date }
        }
    }
}
