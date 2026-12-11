package eu.khaleel.blockerflow.vision

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.hardware.HardwareBuffer
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import androidx.annotation.RequiresApi

/**
 * `:blocker`'s side of the link to `:vision`. All calls and callbacks happen on [handler]'s thread.
 *
 * One look at a time. A look that gets no answer within the timeout (the model process died,
 * hung, or was killed for memory) is answered with null, and the next look carries on: while
 * bound, Android starts `:vision` again by itself.
 */
@RequiresApi(android.os.Build.VERSION_CODES.R)
class VisionClient(private val context: Context, private val handler: Handler) {

    private var service: Messenger? = null
    private var bound = false
    private var nextId = 0
    private var pendingId = -1
    private var pending: ((VisionReply?) -> Unit)? = null

    private val replies = Messenger(Handler(handler.looper) { msg ->
        if (msg.what == VisionProtocol.MSG_SCORES && msg.arg1 == pendingId) {
            val d = msg.data
            finish(
                VisionProtocol.reply(
                    d.getFloatArray(VisionProtocol.KEY_SCORES),
                    d.getInt(VisionProtocol.KEY_LOOKED),
                    d.getInt(VisionProtocol.KEY_REGIONS),
                    d.getLong(VisionProtocol.KEY_MS),
                    d.getBoolean(VisionProtocol.KEY_FLAT_MIDDLE),
                    d.getFloat(VisionProtocol.KEY_FRESH_EXPLICIT)
                )
            )
        }
        true
    })

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder?.let { Messenger(it) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            finish(null)
        }

        override fun onBindingDied(name: ComponentName?) {
            // Android will not reconnect this binding; make a new one on the next look.
            unbind()
        }

        override fun onNullBinding(name: ComponentName?) = unbind()
    }

    val isBound: Boolean get() = bound

    /**
     * Connection callbacks on this client's thread too (by default they come on the main thread,
     * where they raced the watcher's own state). One executor for the client's whole life: Android
     * checks that a connection comes back with the executor it was first registered with.
     */
    private val callbacks = java.util.concurrent.Executor { handler.post(it) }

    fun bind() {
        if (bound) return
        bound = try {
            context.bindService(Intent(context, VisionService::class.java), Context.BIND_AUTO_CREATE, callbacks, connection)
        } catch (e: SecurityException) {
            false
        }
        // A refused bind (MIUI would not start :vision) still leaves the connection registered,
        // and Android says to unbind it. Kept, the next bind crashed the app in
        // LoadedApk$ServiceDispatcher.validate (Play, 1.0.27, Redmi phones, 2026-11-09).
        if (!bound) {
            try { context.unbindService(connection) } catch (_: IllegalArgumentException) {}
        }
    }

    /** Gives the model back: `:vision` frees it, and Android may end the process. */
    fun unbind() {
        if (bound) {
            try { context.unbindService(connection) } catch (_: IllegalArgumentException) {}
        }
        bound = false
        service = null
        finish(null)
    }

    /**
     * Sends [buffer] to be scored; [buffer] is closed here whatever happens.
     * [onReply] is called exactly once, with null if there is no usable answer.
     */
    fun score(buffer: HardwareBuffer, timeoutMs: Long = TIMEOUT_MS, onReply: (VisionReply?) -> Unit) {
        val target = service
        if (pending != null || target == null) {
            // Not connected (yet, or any more): this look is lost. Binding is the watcher's call,
            // never done from here, so a late screenshot cannot reload a model just given back.
            buffer.close()
            onReply(null)
            return
        }
        val id = ++nextId
        pendingId = id
        pending = onReply
        val msg = Message.obtain(null, VisionProtocol.MSG_SCORE, id, 0).apply {
            data = Bundle().apply { putParcelable(VisionProtocol.KEY_FRAME, buffer) }
            replyTo = replies
        }
        try {
            target.send(msg)
        } catch (e: RemoteException) {
            service = null
            finish(null)
        } finally {
            // The buffer's file descriptor was duplicated into the message when it was sent.
            buffer.close()
        }
        handler.postDelayed({ if (pendingId == id) finish(null) }, timeoutMs)
    }

    private fun finish(reply: VisionReply?) {
        val callback = pending ?: return
        pending = null
        pendingId = -1
        callback(reply)
    }

    companion object {
        /**
         * A look on a slow phone, behind another app, can take over a second (device: up to 1 s for
         * four regions on the Xiaomi), and the first one after loading longer. Under
         * WatcherCore.STUCK_AFTER_MS so a lost look is still noticed.
         */
        const val TIMEOUT_MS = 5000L
    }
}
