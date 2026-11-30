package com.duskreel.tv.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.TextView
import com.duskreel.tv.data.Filters
import com.duskreel.tv.data.Genre
import com.duskreel.tv.data.MediaItem
import com.duskreel.tv.data.MediaType
import com.duskreel.tv.data.Sort
import java.util.Calendar

class SearchActivity : BaseActivity() {

    private var filters = Filters()
    private val items = ArrayList<MediaItem>()
    private var page = 0
    private var totalPages = 1
    private var loading = false
    private var failed = false
    private var generation = 0

    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var retry: Button
    private lateinit var grid: GridView
    private lateinit var typeButton: Button
    private lateinit var genreButton: Button
    private lateinit var yearButton: Button
    private lateinit var ratingButton: Button
    private lateinit var sortButton: Button

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = items[position]
            return posterCard(item.title, item.subtitle(), item.posterPath).apply {
                layoutParams = AbsListView.LayoutParams(MATCH, WRAP)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val type = MediaType.from(intent.getStringExtra("type")) ?: MediaType.MOVIE
        val genreId = intent.getIntExtra("genreId", 0)
        val genre = if (genreId == 0) null else Genre(genreId, intent.getStringExtra("genreName").orEmpty())
        filters = Filters(type = type, genre = genre)

        input = EditText(this).apply {
            hint = "Search by title"
            setSingleLine()
            textSize = 20f
            setTextColor(Palette.TEXT)
            setHintTextColor(Palette.MUTED)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, event ->
                val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                if (action == EditorInfo.IME_ACTION_SEARCH || enter) { submit(); true } else false
            }
        }
        typeButton = button("") { chooseType() }
        genreButton = button("") { chooseGenre() }
        yearButton = button("") { chooseYear() }
        ratingButton = button("") { chooseRating() }
        sortButton = button("") { chooseSort() }
        status = text("", 18f, Palette.MUTED)
        retry = button("Retry") { loadNext() }.apply { visibility = View.GONE }
        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(132)
            stretchMode = GridView.STRETCH_SPACING
            verticalSpacing = dp(12)
            setSelector(android.graphics.drawable.StateListDrawable().also { states ->
                states.addState(intArrayOf(android.R.attr.state_focused), shape(0x00000000, stroke = Palette.AMBER))
                states.addState(intArrayOf(), shape(0x00000000))
            })
            setDrawSelectorOnTop(true)
            adapter = this@SearchActivity.adapter
            setOnItemClickListener { _, _, position, _ -> openDetails(items[position]) }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView, state: Int) {}
                override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                    if (total > 0 && first + visible >= total - 6 && !failed) loadNext()
                }
            })
        }

        setContentView(column().apply {
            setPadding(dp(SAFE_H), dp(SAFE_V), dp(SAFE_H), dp(SAFE_V))
            add(row().apply {
                add(input, 0, end = 16, weight = 1f)
                add(button("Search") { submit() })
            }, MATCH)
            add(row().apply {
                listOf(typeButton, genreButton, yearButton, ratingButton, sortButton).forEach { add(it, end = 10) }
            }, MATCH, top = 12)
            add(row().apply { add(status, end = 16); add(retry) }, MATCH, top = 10)
            add(grid, MATCH, 0, top = 8, weight = 1f)
        })
        typeButton.requestFocus()
        restart()
    }

    private fun submit() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        filters = filters.copy(query = input.text.toString().trim())
        restart()
    }

    private fun labels() {
        typeButton.text = if (filters.type == MediaType.MOVIE) "Movies" else "TV shows"
        genreButton.text = filters.genre?.name ?: "Any genre"
        yearButton.text = filters.year?.toString() ?: "Any year"
        ratingButton.text = if (filters.minRating == 0) "Any rating" else "★ ${filters.minRating}+"
        sortButton.text = if (filters.query.isNotEmpty() && filters.sort == Sort.POPULAR) "Best match" else filters.sort.label
    }

    private fun restart() {
        generation++
        items.clear()
        adapter.notifyDataSetChanged()
        page = 0
        totalPages = 1
        loading = false
        failed = false
        labels()
        loadNext()
    }

    private fun loadNext() {
        if (loading || page >= totalPages) return
        loading = true
        failed = false
        retry.visibility = View.GONE
        status.text = "Loading…"
        val request = generation
        val current = filters
        val next = page + 1
        // Search filtering happens on the device, so skip ahead past pages with no matches (at most 5).
        load({
            var result = app.repository.search(current, next)
            while (result.items.isEmpty() && result.page < result.totalPages && result.page < next + 4) {
                result = app.repository.search(current, result.page + 1)
            }
            result
        }) { outcome ->
            if (request != generation) return@load
            loading = false
            outcome.onSuccess { result ->
                page = result.page
                totalPages = minOf(result.totalPages, 500) // TMDB's paging limit
                val known = items.map { it.key }.toSet()
                items.addAll(result.items.filter { it.key !in known })
                adapter.notifyDataSetChanged()
                status.text = when {
                    items.isEmpty() -> "No results. Try a different search or fewer filters."
                    filters.query.isNotEmpty() -> "Results for “${filters.query}” (filters apply to loaded results)"
                    else -> "Browse"
                }
            }.onFailure {
                failed = true
                status.text = it.userMessage()
                retry.visibility = View.VISIBLE
            }
        }
    }

    private fun choose(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(options.toTypedArray(), selected) { dialog, which ->
                dialog.dismiss()
                onPick(which)
                restart()
            }
            .show()
    }

    private fun chooseType() = choose("Type", listOf("Movies", "TV shows"), filters.type.ordinal) {
        val type = MediaType.values()[it]
        // Movie and TV genre ids differ, so the genre resets with the type.
        if (type != filters.type) filters = filters.copy(type = type, genre = null)
    }

    private fun chooseGenre() {
        val type = filters.type
        load({ app.repository.genres(type) }) { result ->
            result.onSuccess { genres ->
                val selected = genres.indexOfFirst { it.id == filters.genre?.id } + 1
                choose("Genre", listOf("Any genre") + genres.map { it.name }, selected) {
                    filters = filters.copy(genre = if (it == 0) null else genres[it - 1])
                }
            }.onFailure { status.text = it.userMessage() }
        }
    }

    private fun chooseYear() {
        val now = Calendar.getInstance().get(Calendar.YEAR)
        val years = (now downTo 1950).toList()
        choose("Year", listOf("Any year") + years.map { it.toString() }, years.indexOf(filters.year) + 1) {
            filters = filters.copy(year = if (it == 0) null else years[it - 1])
        }
    }

    private fun chooseRating() {
        val values = listOf(0, 5, 6, 7, 8)
        choose("Minimum rating", values.map { if (it == 0) "Any rating" else "$it and above" },
            values.indexOf(filters.minRating)) { filters = filters.copy(minRating = values[it]) }
    }

    private fun chooseSort() = choose("Sort by", Sort.values().map { it.label }, filters.sort.ordinal) {
        filters = filters.copy(sort = Sort.values()[it])
    }
}
