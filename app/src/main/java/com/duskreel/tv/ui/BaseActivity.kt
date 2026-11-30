package com.duskreel.tv.ui

import android.app.Activity
import android.content.Intent

/** Screens that need a chosen profile. Without one (fresh launch or process restart) go back to the start. */
abstract class BaseActivity : Activity() {
    protected val profileId: String get() = app.profileId.orEmpty()
    protected var redirecting = false
        private set

    override fun onStart() {
        super.onStart()
        if (app.profileId == null) {
            redirecting = true
            startActivity(Intent(this, SplashActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
    }
}
