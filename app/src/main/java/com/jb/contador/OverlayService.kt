package com.jb.contador

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.LifecycleService
import kotlin.math.abs

/**
 * Servicio en primer plano que:
 *  - muestra una notificación fija con botones − / + / cambiar contador;
 *  - muestra una burbuja flotante con − / + cuando la app NO está en pantalla.
 */
class OverlayService : LifecycleService() {

    companion object {
        private const val CHANNEL_ID = "contador_flotante"
        private const val NOTIF_ID = 42
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_INC = "inc"
        const val ACTION_DEC = "dec"
        const val ACTION_NEXT = "next"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, OverlayService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }
    }

    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var appVisible = true
    private val storeListener: () -> Unit = { render() }

    private val processObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            appVisible = true
            hideBubble()
        }

        override fun onStop(owner: LifecycleOwner) {
            appVisible = false
            showBubble()
        }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        createChannel()
        CounterStore.addListener(storeListener)
        ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)

        val active = CounterStore.active()
        when (intent?.action) {
            ACTION_STOP -> {
                CounterStore.bubbleEnabled = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_INC -> active?.let { CounterStore.change(it.id, +1) }
            ACTION_DEC -> active?.let { CounterStore.change(it.id, -1) }
            ACTION_NEXT -> CounterStore.nextActive()
        }
        appVisible = ProcessLifecycleOwner.get().lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (appVisible) hideBubble() else showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processObserver)
        CounterStore.removeListener(storeListener)
        hideBubble()
        super.onDestroy()
    }

    // ---------- Burbuja ----------

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun showBubble() {
        if (bubble != null || !Settings.canDrawOverlays(this)) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)

        val lp = params ?: WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 400
        }
        params = lp

        view.findViewById<View>(R.id.bMinus).setOnClickListener {
            CounterStore.active()?.let { CounterStore.change(it.id, -1) }
            Haptics.tick(this)
        }
        view.findViewById<View>(R.id.bPlus).setOnClickListener {
            CounterStore.active()?.let { CounterStore.change(it.id, +1) }
            Haptics.tick(this)
        }
        view.findViewById<View>(R.id.bNext).setOnClickListener { CounterStore.nextActive() }
        view.findViewById<View>(R.id.bClose).setOnClickListener { hideBubble() }

        // Arrastrar desde el centro para mover; tocar el centro abre la app.
        val center = view.findViewById<View>(R.id.bCenter)
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        center.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x; startY = lp.y
                    touchX = e.rawX; touchY = e.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - touchX).toInt()
                    val dy = (e.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    lp.x = startX + dx
                    lp.y = startY + dy
                    bubble?.let { wm.updateViewLayout(it, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) openApp()
                    true
                }
                else -> false
            }
        }

        wm.addView(view, lp)
        bubble = view
        render()
    }

    private fun hideBubble() {
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
    }

    private fun openApp() {
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // ---------- Pintar burbuja + notificación ----------

    private fun render() {
        val c = CounterStore.active()
        bubble?.let {
            it.findViewById<TextView>(R.id.bName).text = c?.name ?: "-"
            it.findViewById<TextView>(R.id.bValue).text = c?.value?.toString() ?: "0"
        }
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotification())
    }

    private fun createChannel() {
        val ch = NotificationChannel(
            CHANNEL_ID, "Contador flotante", NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun action(action: String, req: Int): PendingIntent =
        PendingIntent.getService(
            this, req,
            Intent(this, OverlayService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun buildNotification(): Notification {
        val c = CounterStore.active()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("${c?.name ?: "Contador"}: ${c?.value ?: 0}")
            .setContentText("Usa los botones para contar")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, "−", action(ACTION_DEC, 1))
            .addAction(0, "+", action(ACTION_INC, 2))
            .addAction(0, "Cambiar", action(ACTION_NEXT, 3))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
