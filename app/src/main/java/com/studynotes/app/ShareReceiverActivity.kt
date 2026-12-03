package com.studynotes.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Invisible entry point for "Open with" and "Share" from other apps. It forwards the PDF to
 * MainActivity as a new task root, so the app lives in its own task instead of inside the
 * sender's (Telegram's) task. Back then returns to the app home, and the app shows as its own
 * window in recents.
 */
class ShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val forward = Intent(intent).apply {
            setClass(this@ShareReceiverActivity, MainActivity::class.java)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        startActivity(forward)
        finish()
    }
}
