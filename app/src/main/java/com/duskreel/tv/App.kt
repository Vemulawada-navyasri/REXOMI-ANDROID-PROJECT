package com.duskreel.tv

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.duskreel.tv.data.KeyValue
import com.duskreel.tv.data.Repository
import com.duskreel.tv.data.Store
import com.duskreel.tv.data.TmdbClient
import java.util.concurrent.Executors

class App : Application() {

    lateinit var store: Store
        private set
    val repository = Repository(TmdbClient(BuildConfig.TMDB_API_KEY))
    val io = Executors.newFixedThreadPool(4)

    /** Chosen on every launch and deliberately never persisted. */
    var profileId: String? = null

    private var started = 0

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("duskreel", Context.MODE_PRIVATE)
        store = Store(object : KeyValue {
            override fun read(key: String) = prefs.getString(key, null)
            override fun write(key: String, value: String?) {
                prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
            }
        })
        // When the whole app leaves the screen, forget the profile so the next launch asks again.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started++ }
            override fun onActivityStopped(activity: Activity) {
                started--
                if (started == 0 && !activity.isChangingConfigurations) profileId = null
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, out: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
