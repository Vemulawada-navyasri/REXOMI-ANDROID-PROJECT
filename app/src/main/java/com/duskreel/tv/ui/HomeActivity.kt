package com.duskreel.tv.ui

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.duskreel.tv.BuildConfig
import com.duskreel.tv.data.Genre
import com.duskreel.tv.data.MediaItem
import com.duskreel.tv.data.MediaType

class HomeActivity : BaseActivity() {

    private class Section(val root: LinearLayout, val title: TextView, val items: LinearLayout)

    private lateinit var content: LinearLayout
    private lateinit var banner: FrameLayout
    private lateinit var profileButton: android.widget.Button
    private lateinit var continueWatching: Section
    private lateinit var myList: Section
    private lateinit var recommendations: Section
    private var recommendationSeed: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = column().apply { setPadding(0, dp(SAFE_V), 0, dp(SAFE_V)) }

        profileButton = button("Profile") { finish() }
        val search = button("Search & filters") { startActivity(Intent(this, SearchActivity::class.java)) }
        content.add(row().apply {
            setPadding(dp(SAFE_H), 0, dp(SAFE_H), 0)
            add(text("Duskreel", 28f, Palette.AMBER, bold = true), 0, weight = 1f)
            add(search, end = 16)
            add(profileButton)
        }, MATCH)

        banner = FrameLayout(this)
        content.add(banner, MATCH, dp(280), top = 12)

        continueWatching = section("Continue Watching")
        if (BuildConfig.TMDB_API_KEY.isEmpty()) {
            showBannerMessage("No TMDB API key was configured when this app was built. See README.md.", null)
        } else {
            loadBanner()
            remote("Trending Today") { app.repository.trending("day") }
            remote("Trending This Week") { app.repository.trending("week") }
            remote("Latest Movies") { app.repository.latestMovies() }
            remote("Popular Movies") { app.repository.popular(MediaType.MOVIE) }
            remote("Popular TV Shows") { app.repository.popular(MediaType.TV) }
            remote("Ongoing Shows") { app.repository.ongoingShows() }
            remote("Airing Today") { app.repository.airingToday() }
            remote("Upcoming Movies") { app.repository.upcomingMovies() }
            remote("Top Rated Movies") { app.repository.topRated(MediaType.MOVIE) }
            remote("Top Rated TV Shows") { app.repository.topRated(MediaType.TV) }
            genreRow("Movie Genres", MediaType.MOVIE)
            genreRow("TV Genres", MediaType.TV)
            recommendations = section("Recommendations")
        }
        myList = section("My List")
        content.add(text("This product uses the TMDB API but is not endorsed or certified by TMDB.", 14f, Palette.MUTED)
            .apply { setPadding(dp(SAFE_H), 0, dp(SAFE_H), 0) }, MATCH, top = 20)

        setContentView(ScrollView(this).apply {
            clipChildren = false
            addView(content)
        })
        search.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        if (redirecting || app.profileId == null) return
        profileButton.text = app.store.profiles().firstOrNull { it.id == profileId }
            ?.let { "${it.name} (switch)" } ?: "Switch profile"
        refreshLocalRows()
    }

    private fun refreshLocalRows() {
        val watching = app.store.continueWatching(profileId)
        keepingFocus(continueWatching) {
            continueWatching.root.visibility = if (watching.isEmpty()) View.GONE else View.VISIBLE
            watching.forEach { p ->
                val label = if (p.item.type == MediaType.TV) "S${p.season} E${p.episode}" else ""
                val minutes = ((p.durationMs - p.positionMs) / 60_000).toInt()
                val left = if (minutes > 0) "$minutes min left" else "Under a minute left"
                val card = posterCard(p.item.title, listOf(label, left).filter { it.isNotEmpty() }.joinToString("  •  "),
                    p.item.posterPath, p.fraction)
                addCard(continueWatching, card) { openPlayer(p.item, p.season, p.episode, label) }
            }
        }
        val saved = app.store.watchlist(profileId)
        keepingFocus(myList) {
            if (saved.isEmpty()) message(myList, "Titles you add from their details page appear here.")
            else saved.forEach { addItem(myList, it) }
        }
        if (BuildConfig.TMDB_API_KEY.isNotEmpty()) refreshRecommendations(saved.firstOrNull())
    }

    private fun refreshRecommendations(firstSaved: MediaItem?) {
        val seed = app.store.history(profileId).firstOrNull()?.item ?: firstSaved
        val key = seed?.key ?: ""
        if (key == recommendationSeed) return
        recommendationSeed = key
        recommendations.items.removeAllViews()
        if (seed == null) {
            recommendations.title.text = "Recommendations"
            message(recommendations, "Watch something or add it to My List to get recommendations.")
            return
        }
        recommendations.title.text = "Recommendations: because of ${seed.title}"
        fill(recommendations, { app.repository.recommendations(seed) })
    }

    /** Rebuilds a row without dropping the remote's focus when it was inside that row. */
    private fun keepingFocus(section: Section, rebuild: () -> Unit) {
        val focused = section.items.focusedChild?.let { section.items.indexOfChild(it) } ?: -1
        section.items.removeAllViews()
        rebuild()
        if (focused >= 0) {
            val target = section.items.getChildAt(focused.coerceAtMost(section.items.childCount - 1))
            if (target == null || section.root.visibility != View.VISIBLE || !target.requestFocus()) {
                profileButton.requestFocus()
            }
        }
    }

    private fun section(title: String): Section {
        val heading = text(title, 22f, bold = true, lines = 1)
        val items = row().apply { setPadding(dp(SAFE_H), dp(10), dp(SAFE_H), dp(10)) }
        val scroller = HorizontalScrollView(this).apply {
            clipChildren = false
            clipToPadding = false
            isHorizontalScrollBarEnabled = false
            addView(items)
        }
        val root = column().apply {
            add(heading.apply { setPadding(dp(SAFE_H), 0, dp(SAFE_H), 0) }, MATCH)
            add(scroller, MATCH)
        }
        content.add(root, MATCH, top = 14)
        return Section(root, heading, items)
    }

    private fun message(section: Section, value: String) {
        section.items.add(text(value, 18f, Palette.MUTED))
    }

    private fun addCard(section: Section, card: View, onClick: () -> Unit) {
        card.focusStyle(Palette.BG, 1.08f)
        card.setOnClickListener { onClick() }
        section.items.add(card, dp(132), end = 12)
    }

    private fun addItem(section: Section, item: MediaItem) =
        addCard(section, posterCard(item.title, item.subtitle(), item.posterPath)) { openDetails(item) }

    private fun remote(title: String, query: () -> List<MediaItem>) = fill(section(title), query)

    private fun fill(section: Section, query: () -> List<MediaItem>) {
        section.items.removeAllViews()
        message(section, "Loading…")
        val seed = recommendationSeed
        load(query) { result ->
            // Drop a late answer for an older recommendation seed.
            if (section.title.text.startsWith("Recommendations") && seed != recommendationSeed) return@load
            section.items.removeAllViews()
            result.onSuccess { items ->
                if (items.isEmpty()) message(section, "Nothing to show right now.")
                else items.forEach { addItem(section, it) }
            }.onFailure { error ->
                message(section, error.userMessage() + "  ")
                section.items.add(button("Retry") { fill(section, query) })
            }
        }
    }

    private fun genreRow(title: String, type: MediaType) {
        val section = section(title)
        fun fetch() {
            section.items.removeAllViews()
            message(section, "Loading…")
            load({ app.repository.genres(type) }) { result ->
                section.items.removeAllViews()
                result.onSuccess { genres ->
                    if (genres.isEmpty()) message(section, "No genres available.")
                    genres.forEach { genre -> section.items.add(button(genre.name) { openGenre(type, genre) }, end = 12) }
                }.onFailure {
                    message(section, it.userMessage() + "  ")
                    section.items.add(button("Retry") { fetch() })
                }
            }
        }
        fetch()
    }

    private fun openGenre(type: MediaType, genre: Genre) {
        startActivity(Intent(this, SearchActivity::class.java)
            .putExtra("type", type.path).putExtra("genreId", genre.id).putExtra("genreName", genre.name))
    }

    private fun showBannerMessage(value: String, retry: (() -> Unit)?) {
        banner.removeAllViews()
        banner.addView(column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(SAFE_H), 0, dp(SAFE_H), 0)
            add(text(value, 20f, Palette.MUTED))
            add(row().apply {
                if (retry != null) add(button("Retry") { retry() }, end = 16)
                add(button("Test video player") { openPlayer(null) })
            }, top = 16)
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun loadBanner() {
        showBannerMessage("Loading featured title…", null)
        load({ app.repository.trending("day") }) { result ->
            result.onSuccess { items ->
                val featured = items.firstOrNull { it.backdropPath != null }
                if (featured != null) showFeatured(featured)
                else showBannerMessage("No featured title right now.", ::loadBanner)
            }.onFailure { showBannerMessage(it.userMessage(), ::loadBanner) }
        }
    }

    private fun showFeatured(item: MediaItem) {
        banner.removeAllViews()
        val art = image()
        Images.show(art, item.backdropPath, "w1280")
        val scrim = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Palette.BG, 0xCC0E0C1D.toInt(), 0x000E0C1D))
        }
        val info = column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(SAFE_H), 0, 0, 0)
            add(text(item.title, 34f, bold = true, lines = 2))
            add(text(item.subtitle(), 18f, Palette.AMBER), top = 4)
            add(text(item.overview, 16f, Palette.TEXT, lines = 3), top = 8)
            add(row().apply {
                if (item.type == MediaType.MOVIE) add(button("Play") { openPlayer(item) }, end = 16)
                add(button("Details") { openDetails(item) })
            }, top = 14)
        }
        banner.addView(art, FrameLayout.LayoutParams(MATCH, MATCH))
        banner.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
        banner.addView(info, FrameLayout.LayoutParams(dp(520), MATCH))
    }
}
