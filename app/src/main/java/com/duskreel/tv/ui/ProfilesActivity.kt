package com.duskreel.tv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.duskreel.tv.data.Profile
import com.duskreel.tv.data.Store

class ProfilesActivity : Activity() {
    private var managing = false
    private lateinit var heading: android.widget.TextView
    private lateinit var tiles: LinearLayout
    private lateinit var manage: android.widget.Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.profileId = null
        heading = text("", 36f, bold = true)
        tiles = row().apply { setPadding(dp(SAFE_H), dp(16), dp(SAFE_H), dp(16)) }
        manage = button("") { managing = !managing; render(); manage.requestFocus() }
        val scroller = HorizontalScrollView(this).apply {
            clipChildren = false
            isHorizontalScrollBarEnabled = false
            addView(tiles)
        }
        setContentView(column().apply {
            gravity = Gravity.CENTER
            add(heading)
            add(scroller, top = 24)
            add(manage, top = 24)
        })
    }

    override fun onResume() {
        super.onResume()
        app.profileId = null
        render()
    }

    private fun render() {
        val profiles = app.store.profiles()
        if (profiles.isEmpty()) managing = false
        heading.text = if (managing) "Choose a profile to edit" else "Who's watching?"
        manage.text = if (managing) "Done" else "Manage profiles"
        manage.visibility = if (profiles.isEmpty()) View.GONE else View.VISIBLE
        tiles.removeAllViews()
        profiles.forEach { profile ->
            tiles.add(tile(profile.name.take(1).uppercase(), profile.name, profile.color) {
                if (managing) edit(profile) else enter(profile)
            }, end = 24)
        }
        if (profiles.size < Store.MAX_PROFILES && !managing) {
            tiles.add(tile("+", "Add profile", Palette.SURFACE_HI) { create() })
        }
        tiles.getChildAt(0)?.requestFocus()
    }

    private fun tile(initial: String, label: String, color: Int, onClick: () -> Unit): View {
        val tile = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            focusStyle(Palette.BG, 1.1f)
            setOnClickListener { onClick() }
            contentDescription = label
        }
        val avatar = FrameLayout(this)
        avatar.background = tile.shape(color, 16)
        avatar.addView(text(initial, 48f, if (color == Palette.SURFACE_HI) Palette.TEXT else Palette.BG, bold = true)
            .apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
        tile.add(avatar, dp(112), dp(112))
        tile.add(text(label, 20f, lines = 1).apply { gravity = Gravity.CENTER }, dp(112), top = 8)
        return tile
    }

    private fun enter(profile: Profile) {
        app.profileId = profile.id
        startActivity(Intent(this, HomeActivity::class.java))
    }

    private fun create() = askName("New profile", "") { name ->
        val color = Palette.PROFILE[app.store.profiles().size % Palette.PROFILE.size]
        app.store.addProfile(name, color)
        render()
    }

    private fun edit(profile: Profile) {
        AlertDialog.Builder(this)
            .setTitle(profile.name)
            .setItems(arrayOf("Rename", "Delete")) { _, which ->
                if (which == 0) {
                    askName("Rename profile", profile.name) { app.store.renameProfile(profile.id, it); render() }
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("Delete ${profile.name}?")
                        .setMessage("This also removes its My List and viewing progress.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ -> app.store.deleteProfile(profile.id); render() }
                        .show()
                }
            }
            .show()
    }

    private fun askName(title: String, current: String, onName: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(current)
            setSingleLine()
            hint = "Name"
            filters = arrayOf(InputFilter.LengthFilter(Store.MAX_NAME))
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) onName(name)
            }
            .show()
        input.requestFocus()
    }
}
