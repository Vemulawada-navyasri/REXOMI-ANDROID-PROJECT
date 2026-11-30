package com.duskreel.tv.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import com.duskreel.tv.R

class SplashActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val next = Runnable {
        startActivity(Intent(this, ProfilesActivity::class.java))
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.profileId = null

        val logo = ImageView(this).apply { setImageResource(R.drawable.ic_logo) }
        val name = text("Duskreel", 52f, bold = true).apply { letterSpacing = 0.08f }
        val tagline = text("Stories after sundown", 20f, Palette.MUTED)
        val root = column().apply {
            gravity = Gravity.CENTER
            setBackgroundColor(Palette.BG)
            add(logo, dp(180), dp(180))
            add(name, top = 8)
            add(tagline, top = 4)
        }
        setContentView(root)

        // The sun rises and settles, then the wordmark and tagline follow.
        logo.alpha = 0f
        logo.translationY = dp(60).toFloat()
        logo.scaleX = 0.6f
        logo.scaleY = 0.6f
        logo.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setInterpolator(OvershootInterpolator()).setDuration(900).start()
        listOf(name to 600L, tagline to 1000L).forEach { (view, delay) ->
            view.alpha = 0f
            view.translationY = dp(20).toFloat()
            view.animate().alpha(1f).translationY(0f).setInterpolator(DecelerateInterpolator())
                .setStartDelay(delay).setDuration(600).start()
        }
    }

    override fun onStart() {
        super.onStart()
        handler.postDelayed(next, 2400)
    }

    override fun onStop() {
        handler.removeCallbacks(next)
        super.onStop()
    }
}
