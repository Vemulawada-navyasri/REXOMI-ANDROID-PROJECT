package com.duskreel.tv.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.duskreel.tv.data.Details
import com.duskreel.tv.data.Episode
import com.duskreel.tv.data.MediaItem
import com.duskreel.tv.data.MediaType
import com.duskreel.tv.data.Season
import com.duskreel.tv.data.Store
import com.duskreel.tv.data.nextEpisode

class DetailsActivity : BaseActivity() {

    private lateinit var item: MediaItem
    private var details: Details? = null
    private lateinit var content: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var episodeList: LinearLayout
    private val seasonButtons = ArrayList<Pair<Season, Button>>()
    private var shownSeason: Int? = null
    private var shownEpisodes: List<Episode> = emptyList()
    private var episodeRequest = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        item = intent.item() ?: run { finish(); return }
        content = column().apply { setPadding(0, 0, 0, dp(SAFE_V)) }
        setContentView(ScrollView(this).apply {
            clipChildren = false
            addView(content)
        })
        loadDetails()
    }

    override fun onResume() {
        super.onResume()
        if (redirecting || app.profileId == null || details == null) return
        renderActions()
        renderEpisodes()
    }

    private fun loadDetails() {
        content.removeAllViews()
        content.setPadding(dp(SAFE_H), dp(SAFE_V), dp(SAFE_H), dp(SAFE_V))
        content.add(text(item.title, 34f, bold = true))
        content.add(text("Loading…", 18f, Palette.MUTED), top = 12)
        load({ app.repository.details(item.type, item.id) }) { result ->
            result.onSuccess {
                details = it
                item = it.item
                render(it)
            }.onFailure { error ->
                content.removeAllViews()
                content.add(text(item.title, 34f, bold = true))
                content.add(text(error.userMessage(), 18f, Palette.MUTED), top = 12)
                val again = button("Retry") { loadDetails() }
                content.add(again, top = 16)
                again.requestFocus()
            }
        }
    }

    private fun render(d: Details) {
        content.removeAllViews()
        content.setPadding(0, 0, 0, dp(SAFE_V))
        seasonButtons.clear()
        shownSeason = null

        val header = FrameLayout(this)
        val backdrop = image().apply { alpha = 0.3f }
        Images.show(backdrop, d.item.backdropPath, "w1280")
        header.addView(backdrop, FrameLayout.LayoutParams(MATCH, MATCH))
        val poster = image()
        Images.show(poster, d.item.posterPath, "w342")
        actions = row()
        val runtime = if (d.runtimeMinutes > 0) "${d.runtimeMinutes} min" else null
        val facts = listOfNotNull(d.item.subtitle(), runtime, d.status.ifEmpty { null },
            d.item.date.ifEmpty { null }?.let { "Released $it" }).joinToString("  •  ")
        val info = column().apply {
            add(text(d.item.title, 34f, bold = true, lines = 2))
            add(text(facts, 16f, Palette.AMBER), top = 4)
            add(text(d.genres.joinToString(", ") { it.name }, 16f, Palette.MUTED), top = 4)
            add(text(d.item.overview.ifEmpty { "No synopsis available." }, 18f, lines = 6), top = 10)
            add(actions, top = 16)
        }
        header.addView(row().apply {
            gravity = Gravity.TOP
            setPadding(dp(SAFE_H), dp(SAFE_V), dp(SAFE_H), dp(SAFE_V))
            add(poster, dp(180), dp(270), end = 28)
            add(info, 0, weight = 1f)
        }, FrameLayout.LayoutParams(MATCH, WRAP))
        content.add(header, MATCH)
        renderActions()
        actions.getChildAt(0)?.requestFocus()

        if (d.item.type == MediaType.TV) addSeasons(d)
        addCast(d)
        addRecommendations(d)
    }

    private fun renderActions() {
        val d = details ?: return
        val focused = actions.focusedChild?.let { actions.indexOfChild(it) } ?: -1
        actions.removeAllViews()
        if (d.item.type == MediaType.MOVIE) {
            val saved = app.store.progress(profileId, item)
            if (saved != null && Store.isResumable(saved.positionMs, saved.durationMs)) {
                actions.add(button("Resume") { openPlayer(item) }, end = 12)
                actions.add(button("Start over") { openPlayer(item, restart = true) }, end = 12)
            } else {
                actions.add(button("Play") { openPlayer(item, restart = true) }, end = 12)
            }
        } else {
            val last = app.store.history(profileId).firstOrNull { it.item.key == item.key }
            val resume = last != null && Store.isResumable(last.positionMs, last.durationMs)
            val target = when {
                last == null -> d.seasons.firstOrNull()?.let { it.number to 1 }
                resume -> last.season to last.episode
                // Finished: offer the next one. Barely started: offer the same one again.
                last.positionMs >= last.durationMs / 2 -> nextEpisode(d.seasons, last.season, last.episode)
                    ?: (last.season to last.episode)
                else -> last.season to last.episode
            }
            if (target != null) {
                val (season, episode) = target
                val label = "S$season E$episode"
                actions.add(button(if (resume) "Resume $label" else "Play $label") {
                    openPlayer(item, season, episode, label, restart = !resume)
                }, end = 12)
            }
        }
        val listed = app.store.inWatchlist(profileId, item)
        actions.add(button(if (listed) "✓ In My List" else "+ My List") {
            app.store.toggleWatchlist(profileId, item)
            renderActions()
        })
        if (focused >= 0) actions.getChildAt(focused.coerceAtMost(actions.childCount - 1))?.requestFocus()
    }

    private fun heading(value: String) {
        content.add(text(value, 22f, bold = true).apply { setPadding(dp(SAFE_H), 0, dp(SAFE_H), 0) }, MATCH, top = 18)
    }

    private fun strip(): LinearLayout {
        val items = row().apply {
            gravity = Gravity.TOP
            setPadding(dp(SAFE_H), dp(10), dp(SAFE_H), dp(10))
        }
        content.add(HorizontalScrollView(this).apply {
            clipChildren = false
            isHorizontalScrollBarEnabled = false
            addView(items)
        }, MATCH)
        return items
    }

    private fun addSeasons(d: Details) {
        heading("Seasons and episodes")
        if (d.seasons.isEmpty()) {
            content.add(text("No episode information yet.", 18f, Palette.MUTED).apply { setPadding(dp(SAFE_H), 0, 0, 0) }, top = 8)
            episodeList = column()
            return
        }
        val seasons = strip()
        d.seasons.forEach { season ->
            val chip = button("${season.name} (${season.episodeCount})") { showSeason(season.number) }
            seasonButtons.add(season to chip)
            seasons.add(chip, end = 12)
        }
        episodeList = column().apply { setPadding(dp(SAFE_H), 0, dp(SAFE_H), 0) }
        content.add(episodeList, MATCH)
        val last = app.store.history(profileId).firstOrNull { it.item.key == item.key }
        showSeason(d.seasons.firstOrNull { it.number == last?.season }?.number ?: d.seasons.first().number)
    }

    private fun showSeason(number: Int) {
        shownSeason = number
        shownEpisodes = emptyList()
        seasonButtons.forEach { (season, chip) -> chip.isSelected = season.number == number }
        episodeList.removeAllViews()
        episodeList.add(text("Loading episodes…", 18f, Palette.MUTED))
        val request = ++episodeRequest
        load({ app.repository.episodes(item.id, number) }) { result ->
            if (request != episodeRequest) return@load
            result.onSuccess {
                shownEpisodes = it
                if (it.isEmpty()) {
                    episodeList.removeAllViews()
                    episodeList.add(text("No episodes listed for this season.", 18f, Palette.MUTED))
                } else {
                    renderEpisodes()
                }
            }.onFailure { error ->
                episodeList.removeAllViews()
                episodeList.add(text(error.userMessage(), 18f, Palette.MUTED))
                episodeList.add(button("Retry") { showSeason(number) }, top = 8)
            }
        }
    }

    private fun renderEpisodes() {
        if (details?.item?.type != MediaType.TV || shownEpisodes.isEmpty()) return
        val focused = episodeList.focusedChild?.let { episodeList.indexOfChild(it) } ?: -1
        episodeList.removeAllViews()
        shownEpisodes.forEach { episodeList.add(episodeRow(it), MATCH, top = 10) }
        if (focused >= 0) episodeList.getChildAt(focused)?.requestFocus()
    }

    private fun episodeRow(e: Episode): View {
        val label = "S${e.season} E${e.number}"
        val saved = app.store.progress(profileId, item, e.season, e.number)
        val resume = saved != null && Store.isResumable(saved.positionMs, saved.durationMs)
        val still = image()
        Images.show(still, e.stillPath, "w300")
        val art = FrameLayout(this).apply {
            addView(still, FrameLayout.LayoutParams(MATCH, MATCH))
            if (saved != null) addView(progressBar(saved.fraction), FrameLayout.LayoutParams(MATCH, dp(6), Gravity.BOTTOM))
        }
        val facts = listOfNotNull(e.airDate.ifEmpty { null }, if (e.runtime > 0) "${e.runtime} min" else null,
            if (e.rating > 0) "★ %.1f".format(e.rating) else null).joinToString("  •  ")
        return row().apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            focusStyle(Palette.SURFACE, 1.02f)
            add(art, dp(160), dp(90), end = 16)
            add(column().apply {
                add(text("${e.number}. ${e.name}", 18f, bold = true, lines = 1))
                add(text(facts, 14f, Palette.AMBER))
                add(text(e.overview.ifEmpty { "No synopsis available." }, 16f, Palette.MUTED, lines = 2))
            }, 0, weight = 1f)
            setOnClickListener { openPlayer(item, e.season, e.number, label, restart = !resume) }
        }
    }

    private fun addCast(d: Details) {
        heading("Cast")
        val cast = strip()
        if (d.cast.isEmpty()) cast.add(text("No cast information.", 18f, Palette.MUTED))
        d.cast.forEach { member ->
            val card = posterCard(member.name, member.character, member.profilePath)
            // Focusable so the remote can scroll along the whole cast.
            card.focusStyle(Palette.BG)
            cast.add(card, dp(132), end = 12)
        }
    }

    private fun addRecommendations(d: Details) {
        heading("More like this")
        val more = strip()
        if (d.recommendations.isEmpty()) more.add(text("No recommendations yet.", 18f, Palette.MUTED))
        d.recommendations.forEach { other ->
            val card = posterCard(other.title, other.subtitle(), other.posterPath)
            card.focusStyle(Palette.BG, 1.08f)
            card.setOnClickListener { openDetails(other) }
            more.add(card, dp(132), end = 12)
        }
    }
}
