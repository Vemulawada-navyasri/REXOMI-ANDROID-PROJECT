package com.duskreel.tv.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Minimal string storage, backed by SharedPreferences in the app and a map in tests. */
interface KeyValue {
    fun read(key: String): String?
    fun write(key: String, value: String?)
}

data class Profile(val id: String, val name: String, val color: Int)

data class Progress(
    val item: MediaItem,
    val season: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
) {
    val fraction: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/** Local profiles with a separate watchlist and viewing progress for each one. */
class Store(private val kv: KeyValue, private val clock: () -> Long = System::currentTimeMillis) {

    fun profiles(): List<Profile> = array("profiles").map {
        Profile(it.optString("id"), it.optString("name"), it.optInt("color"))
    }

    fun addProfile(name: String, color: Int): Profile {
        val clean = name.trim().take(MAX_NAME)
        require(clean.isNotEmpty()) { "Name is required" }
        require(profiles().size < MAX_PROFILES) { "Profile limit reached" }
        val used = profiles().map { it.id }.toSet()
        var n = clock()
        while ("p$n" in used) n++
        val profile = Profile("p$n", clean, color)
        saveProfiles(profiles() + profile)
        return profile
    }

    fun renameProfile(id: String, name: String) {
        val clean = name.trim().take(MAX_NAME)
        if (clean.isEmpty()) return
        saveProfiles(profiles().map { if (it.id == id) it.copy(name = clean) else it })
    }

    fun deleteProfile(id: String) {
        saveProfiles(profiles().filter { it.id != id })
        kv.write("list:$id", null)
        kv.write("progress:$id", null)
    }

    fun watchlist(profileId: String): List<MediaItem> = array("list:$profileId").mapNotNull(::readItem)

    fun inWatchlist(profileId: String, item: MediaItem) = watchlist(profileId).any { it.key == item.key }

    /** Returns true if the title is in the list after the call. */
    fun toggleWatchlist(profileId: String, item: MediaItem): Boolean {
        val current = watchlist(profileId)
        val present = current.any { it.key == item.key }
        val next = if (present) current.filter { it.key != item.key } else listOf(item) + current
        kv.write("list:$profileId", JSONArray(next.map(::writeItem)).toString())
        return !present
    }

    /** All saved positions, newest first. Finished entries are kept so "next episode" can be worked out. */
    fun history(profileId: String): List<Progress> = array("progress:$profileId").mapNotNull { o ->
        val item = o.optJSONObject("item")?.let(::readItem) ?: return@mapNotNull null
        Progress(item, o.optInt("s"), o.optInt("e"), o.optLong("pos"), o.optLong("dur"), o.optLong("at"))
    }.sortedByDescending { it.updatedAt }

    fun progress(profileId: String, item: MediaItem, season: Int = 0, episode: Int = 0): Progress? =
        history(profileId).firstOrNull { it.item.key == item.key && it.season == season && it.episode == episode }

    /** One entry per title: the most recently watched one, if it is unfinished. */
    fun continueWatching(profileId: String): List<Progress> =
        history(profileId).distinctBy { it.item.key }.filter { isResumable(it.positionMs, it.durationMs) }

    fun saveProgress(profileId: String, item: MediaItem, season: Int, episode: Int, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0 || profiles().none { it.id == profileId }) return
        val entry = Progress(item, season, episode, positionMs.coerceIn(0, durationMs), durationMs, clock())
        val others = history(profileId).filterNot {
            it.item.key == item.key && it.season == season && it.episode == episode
        }
        val all = (listOf(entry) + others).take(MAX_HISTORY)
        kv.write("progress:$profileId", JSONArray(all.map {
            JSONObject().put("item", writeItem(it.item)).put("s", it.season).put("e", it.episode)
                .put("pos", it.positionMs).put("dur", it.durationMs).put("at", it.updatedAt)
        }).toString())
    }

    private fun saveProfiles(list: List<Profile>) = kv.write("profiles", JSONArray(list.map {
        JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)
    }).toString())

    private fun array(key: String): List<JSONObject> {
        val raw = kv.read(key) ?: return emptyList()
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }
        } catch (e: JSONException) {
            emptyList() // corrupted data should not crash the app
        }
    }

    private fun writeItem(i: MediaItem): JSONObject = JSONObject()
        .put("id", i.id).put("media_type", i.type.path).put("title", i.title).put("overview", i.overview)
        .put("poster_path", i.posterPath ?: "").put("backdrop_path", i.backdropPath ?: "")
        .put("vote_average", if (i.rating.isNaN()) 0.0 else i.rating).put("release_date", i.date)
        .put("genre_ids", JSONArray(i.genreIds))

    private fun readItem(o: JSONObject): MediaItem? = TmdbParser.item(o, null)

    companion object {
        const val MAX_PROFILES = 6
        const val MAX_NAME = 20
        private const val MAX_HISTORY = 100

        /** Worth resuming: at least 3 seconds in and less than 95% watched. */
        fun isResumable(positionMs: Long, durationMs: Long) =
            durationMs > 0 && positionMs >= 3_000 && positionMs < durationMs * 95 / 100
    }
}
