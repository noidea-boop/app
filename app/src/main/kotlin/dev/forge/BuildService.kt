package dev.forge

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import java.util.concurrent.atomic.AtomicBoolean

/** Runs in its own process (:build) so a compiler OOM kills this, not the UI. */
class BuildService : Service() {
    companion object {
        const val MSG_RUN = 1
        const val MSG_LOG = 2
        const val MSG_DONE = 3
    }

    private val busy = AtomicBoolean(false)

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { m ->
        if (m.what == MSG_RUN) { start(m.replyTo); true } else false
    })

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private fun start(client: Messenger) {
        if (!busy.compareAndSet(false, true)) { reply(client, MSG_DONE, "already running", false); return }
        // 256 MB stack: kotlinc recurses deeply and the default 1 MB thread stack is a coin flip.
        Thread(null, {
            var ok = false
            var text: String
            try {
                text = Pipeline(this) { reply(client, MSG_LOG, it) }.run().absolutePath
                ok = true
            } catch (t: Throwable) {
                text = android.util.Log.getStackTraceString(t)
            }
            busy.set(false)
            reply(client, MSG_DONE, text, ok)
        }, "forge-build", 256L * 1024 * 1024).start()
    }

    private fun reply(c: Messenger, what: Int, text: String, ok: Boolean = false) {
        runCatching {
            c.send(Message.obtain(null, what).apply {
                data = Bundle().apply { putString("text", text); putBoolean("ok", ok) }
            })
        }
    }
}
