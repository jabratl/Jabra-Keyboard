package com.mgb.keyboard

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.Toast

/**
 * v0.75.0 (PLAN_SmartCase_Next Part 2, P9): hold a project in the list of the main app's "Replace projects" page = a small menu: Rename / Delete.
 * Same ProjectStore.rename / ProjectStore.delete as the buttons inside a project and as the keyboard (terms, Keep as is, the place in the list and the active
 * project follow a rename). Delete asks once more. Any problem = nothing happens (the short tap still opens the project).
 */
object ProjectHold {

    @JvmStatic
    fun attach(ctx: Context, prefs: JabraPrefs, v: View, name: String, done: () -> Unit) {
        try {
            v.setOnLongClickListener {
                try { menu(ctx, prefs, name, done) } catch (_: Throwable) { }
                true
            }
        } catch (_: Throwable) { }
    }

    private fun toast(ctx: Context, t: String) { try { Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show() } catch (_: Throwable) { } }

    private fun menu(ctx: Context, prefs: JabraPrefs, name: String, done: () -> Unit) {
        val items = arrayOf<CharSequence>("Rename", "Delete")
        AlertDialog.Builder(ctx)
            .setTitle(name)
            .setItems(items) { _, which ->
                try { if (which == 0) rename(ctx, prefs, name, done) else delete(ctx, prefs, name, done) } catch (_: Throwable) { }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun rename(ctx: Context, prefs: JabraPrefs, name: String, done: () -> Unit) {
        val box = EditText(ctx)
        box.setText(name)
        box.setSelection(box.text.length)
        box.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        AlertDialog.Builder(ctx)
            .setTitle("Rename project")
            .setView(box)
            .setPositiveButton("Rename") { _, _ ->
                try {
                    toast(ctx, ProjectStore.rename(prefs, name, box.text.toString()))
                    done()
                } catch (_: Throwable) { }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun delete(ctx: Context, prefs: JabraPrefs, name: String, done: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle("Delete project?")
            .setMessage(name + "\n\nIts terms and its Keep as is list are deleted.")
            .setPositiveButton("Delete") { _, _ ->
                try {
                    toast(ctx, ProjectStore.delete(prefs, name))
                    done()
                } catch (_: Throwable) { }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
