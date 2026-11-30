package com.duskreel.tv.data

enum class MediaType(val path: String) {
    MOVIE("movie"), TV("tv");

    companion object {
        fun from(value: String?): MediaType? = values().firstOrNull { it.path == value }
    }
}

data class MediaItem(
    val id: Int,
    val type: MediaType,
    val title: String,
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val rating: Double = 0.0,
    val date: String = "",
    val genreIds: List<Int> = emptyList()
) {
    val year: String get() = date.take(4)
    val key: String get() = "${type.path}:$id"
}

data class Genre(val id: Int, val name: String)
data class CastMember(val name: String, val character: String, val profilePath: String?)
data class Season(val number: Int, val name: String, val episodeCount: Int, val airDate: String)
data class Episode(
    val season: Int,
    val number: Int,
    val name: String,
    val overview: String,
    val stillPath: String?,
    val airDate: String,
    val runtime: Int,
    val rating: Double
)

data class Details(
    val item: MediaItem,
    val genres: List<Genre>,
    val cast: List<CastMember>,
    val seasons: List<Season>,
    val recommendations: List<MediaItem>,
    val runtimeMinutes: Int,
    val status: String
)

data class Page(val items: List<MediaItem>, val page: Int, val totalPages: Int)
