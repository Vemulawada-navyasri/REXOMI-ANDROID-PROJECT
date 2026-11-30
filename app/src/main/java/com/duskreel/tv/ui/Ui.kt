package com.duskreel.tv.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.duskreel.tv.App
import com.duskreel.tv.data.MediaItem
import com.duskreel.tv.data.MediaType
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

object Palette {
    val BG = Color.parseColor("#0E0C1D")
    val SURFACE = Color.parseColor("#1C1933")
    val SURFACE_HI = Color.parseColor("#2C2850")
    val AMBER = Color.parseColor("#FFB454")
    val CORAL = Color.parseColor("#FF6F61")
    val VIOLET = Color.parseColor("#8E7CFF")
    val TEXT = Color.parseColor("#F4F2FF")
    val MUTED = Color.parseColor("#ADA8C9")
    val PROFILE = intArrayOf(AMBER, CORAL, VIOLET, Color.parseColor("#4FD1B5"),
        Color.parseColor("#5AB0FF"), Color.parseColor("#F58AD0"))
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Horizontal and vertical margins that keep content clear of TV overscan. */
const val SAFE_H = 48
const val SAFE_V = 27

val Activity.app: App get() = application as App

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun View.shape(fill: Int, radius: Int = 8, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = context.dp(radius).toFloat()
    if (stroke != 0) setStroke(context.dp(3), stroke)
}

/** Background with a bright ring and lift when the remote focuses the view. */
fun View.focusStyle(normal: Int = Palette.SURFACE, scale: Float = 1.06f) {
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(Palette.SURFACE_HI, stroke = Palette.AMBER))
        addState(intArrayOf(android.R.attr.state_pressed), shape(Palette.SURFACE_HI, stroke = Palette.AMBER))
        addState(intArrayOf(android.R.attr.state_selected), shape(Palette.SURFACE_HI, stroke = Palette.VIOLET))
        addState(intArrayOf(), shape(normal))
    }
    isFocusable = true
    setOnFocusChangeListener { v, focused ->
        val s = if (focused) scale else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(120).start()
    }
}

fun Context.text(value: CharSequence, size: Float = 18f, color: Int = Palette.TEXT, bold: Boolean = false, lines: Int = 0) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        if (lines > 0) {
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
        }
    }

fun Context.button(label: String, onClick: () -> Unit) = Button(this).apply {
    text = label
    isAllCaps = false
    textSize = 18f
    setTextColor(Palette.TEXT)
    stateListAnimator = null
    minHeight = dp(48)
    setPadding(dp(20), dp(8), dp(20), dp(8))
    focusStyle()
    setOnClickListener { onClick() }
}

fun Context.column() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    clipChildren = false
    clipToPadding = false
}

fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    clipChildren = false
    clipToPadding = false
}

fun LinearLayout.add(view: View, width: Int = WRAP, height: Int = WRAP, top: Int = 0, end: Int = 0, weight: Float = 0f) {
    addView(view, LinearLayout.LayoutParams(width, height, weight).apply {
        topMargin = context.dp(top)
        marginEnd = context.dp(end)
    })
}

private val main = Handler(Looper.getMainLooper())

/** Runs [work] off the UI thread and delivers the outcome if the screen is still alive. */
fun <T> Activity.load(work: () -> T, done: (Result<T>) -> Unit) {
    app.io.execute {
        val result = runCatching(work)
        main.post { if (!isDestroyed && !isFinishing) done(result) }
    }
}

fun Throwable.userMessage(): String = message ?: "Something went wrong."

object Images {
    private val pool = Executors.newFixedThreadPool(4)
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    /** [size] is a TMDB width bucket such as w185 or w1280. Failures leave the placeholder showing. */
    fun show(view: ImageView, path: String?, size: String) {
        val url = path?.let { "https://image.tmdb.org/t/p/$size$it" }
        view.tag = url
        view.setImageDrawable(null)
        if (url == null) return
        cache.get(url)?.let { view.setImageBitmap(it); return }
        pool.execute {
            val bitmap = runCatching {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                try {
                    val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                    connection.inputStream.use { BitmapFactory.decodeStream(it, null, options) }
                } finally {
                    connection.disconnect()
                }
            }.getOrNull() ?: return@execute
            cache.put(url, bitmap)
            main.post { if (view.tag == url) view.setImageBitmap(bitmap) }
        }
    }
}

fun MediaItem.subtitle(): String = listOfNotNull(
    year.ifEmpty { null },
    if (rating > 0) String.format(Locale.US, "★ %.1f", rating) else null,
    if (type == MediaType.TV) "TV" else "Movie"
).joinToString("  •  ")

fun Context.image(): ImageView = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_CROP
    setBackgroundColor(Palette.SURFACE_HI)
}

/** Poster tile used by every row and grid. [progress] draws a viewing bar when not null. */
fun Context.posterCard(title: String, subtitle: String, posterPath: String?, progress: Float? = null): LinearLayout {
    val card = column()
    card.setPadding(dp(4), dp(4), dp(4), dp(4))
    val art = FrameLayout(this)
    // The title sits behind the artwork so a missing poster is still identifiable.
    val fallback = text(title, 16f, Palette.MUTED, lines = 4).apply {
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }
    val poster = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    art.setBackgroundColor(Palette.SURFACE_HI)
    art.addView(fallback, FrameLayout.LayoutParams(MATCH, MATCH))
    art.addView(poster, FrameLayout.LayoutParams(MATCH, MATCH))
    if (progress != null) art.addView(progressBar(progress), FrameLayout.LayoutParams(MATCH, dp(6), Gravity.BOTTOM))
    Images.show(poster, posterPath, "w185")
    card.add(art, MATCH, dp(186))
    card.add(text(title, 16f, lines = 1), MATCH, top = 4)
    card.add(text(subtitle, 14f, Palette.MUTED, lines = 1), MATCH)
    card.contentDescription = "$title, $subtitle"
    return card
}

fun Context.progressBar(fraction: Float): LinearLayout = LinearLayout(this).apply {
    val done = fraction.coerceIn(0f, 1f)
    setBackgroundColor(Color.parseColor("#66000000"))
    addView(View(context).apply { setBackgroundColor(Palette.AMBER) }, LinearLayout.LayoutParams(0, MATCH, done))
    addView(View(context), LinearLayout.LayoutParams(0, MATCH, 1f - done))
}

// Intent helpers

fun Intent.putItem(item: MediaItem): Intent = putExtra("id", item.id)
    .putExtra("type", item.type.path)
    .putExtra("title", item.title)
    .putExtra("overview", item.overview)
    .putExtra("poster", item.posterPath)
    .putExtra("backdrop", item.backdropPath)
    .putExtra("rating", item.rating)
    .putExtra("date", item.date)

fun Intent.item(): MediaItem? {
    val type = MediaType.from(getStringExtra("type")) ?: return null
    return MediaItem(
        id = getIntExtra("id", 0),
        type = type,
        title = getStringExtra("title") ?: return null,
        overview = getStringExtra("overview").orEmpty(),
        posterPath = getStringExtra("poster"),
        backdropPath = getStringExtra("backdrop"),
        rating = getDoubleExtra("rating", 0.0),
        date = getStringExtra("date").orEmpty()
    )
}

fun Activity.openDetails(item: MediaItem) =
    startActivity(Intent(this, DetailsActivity::class.java).putItem(item))

/** [item] is null for the built-in player test, which saves no progress. */
fun Activity.openPlayer(item: MediaItem?, season: Int = 0, episode: Int = 0, label: String = "", restart: Boolean = false) {
    val intent = Intent(this, PlayerActivity::class.java)
        .putExtra("season", season).putExtra("episode", episode)
        .putExtra("label", label).putExtra("restart", restart)
    if (item != null) intent.putItem(item)
    startActivity(intent)
}
