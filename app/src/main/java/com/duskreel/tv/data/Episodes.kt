package com.duskreel.tv.data

/** The episode after [season]/[episode], assuming TMDB's usual 1..count numbering. Specials are skipped. */
fun nextEpisode(seasons: List<Season>, season: Int, episode: Int): Pair<Int, Int>? {
    val current = seasons.firstOrNull { it.number == season } ?: return null
    if (episode < current.episodeCount) return season to episode + 1
    if (season == 0) return null
    val following = seasons.filter { it.number > season }.minByOrNull { it.number } ?: return null
    return following.number to 1
}
