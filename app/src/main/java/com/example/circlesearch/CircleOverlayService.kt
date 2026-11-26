package com.example.circlesearch

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlin.math.abs

class CircleOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var selectionWindow: FrameLayout? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var capturing = false

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        isRunning = true
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundCompat(false)
                showBubble()
            }
            ACTION_CAPTURE -> {
                startForegroundCompat(true)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                if (data != null && code == Activity.RESULT_OK) capture(code, data) else showBubble()
            }
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(forProjection: Boolean) {
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Circle Search is active")
            .setContentText("Tap the floating button to select a screen region.")
            .setOngoing(true).setPriority(NotificationCompat.PRIORITY_LOW).build()
        if (Build.VERSION.SDK_INT >= 29) {
            val type = if (forProjection)
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            else android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            startForeground(NOTIFICATION_ID, n, type)
        } else startForeground(NOTIFICATION_ID, n)
    }

    private fun showBubble() {
        if (bubble != null || !android.provider.Settings.canDrawOverlays(this)) return
        val v = TextView(this).apply {
            text = "⌕"; textSize = 30f; gravity = Gravity.CENTER
            setTextColor(-1); setBackgroundResource(android.R.drawable.dialog_holo_dark_frame)
            alpha = .9f; elevation = dp(10)
        }
        val p = WindowManager.LayoutParams(dp(58), dp(58),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.END; x = dp(10); y = dp(230)
        }
        var sx = 0f; var sy = 0f; var px = 0; var py = 0
        var moved = false
        var longPress: Runnable? = null
        var stopTarget: TextView? = null
        fun showStopTarget() {
            if (stopTarget != null) return
            val target = TextView(this).apply {
                text = "×"
                textSize = 34f
                gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundColor(0xDDC62828.toInt())
            }
            stopTarget = target
            val targetParams = WindowManager.LayoutParams(
                dp(76), dp(56), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(24) }
            try { wm.addView(target, targetParams) } catch (_: Exception) { stopTarget = null }
        }
        fun hideStopTarget() {
            stopTarget?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            stopTarget = null
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx=e.rawX; sy=e.rawY; px=p.x; py=p.y; moved=false
                    longPress = Runnable { if (!moved) { removeBubble(); stopSelf() } }
                        .also { handler.postDelayed(it, 850L) }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx=(e.rawX-sx).toInt(); val dy=(e.rawY-sy).toInt()
                    if (abs(dx)>dp(5) || abs(dy)>dp(5)) {
                        if (!moved) showStopTarget()
                        moved=true; longPress?.let(handler::removeCallbacks)
                    }
                    p.x=(px-dx).coerceAtLeast(0); p.y=(py+dy).coerceAtLeast(0)
                    try { wm.updateViewLayout(v,p) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    longPress?.let(handler::removeCallbacks)
                    val screenHeight = resources.displayMetrics.heightPixels
                    val releasedNearStop = moved && e.rawY >= screenHeight - dp(110)
                    hideStopTarget()
                    if (releasedNearStop) {
                        removeBubble()
                        stopSelf()
                    } else if (!moved) {
                        removeBubble()
                        launchConsent()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    longPress?.let(handler::removeCallbacks)
                    hideStopTarget()
                    true
                }
                else -> false
            }
        }
        bubble=v
        try { wm.addView(v,p) } catch (e: Exception) {
            bubble=null; ActivityStatus.log("Could not add bubble: ${e.message}")
        }
    }

    private fun launchConsent() {
        try {
            startActivity(Intent(this, TransparentCaptureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            ActivityStatus.log("Could not open capture consent: ${e.message}")
            showBubble()
        }
    }

    private fun capture(resultCode: Int, data: Intent) {
        if (capturing) return
        capturing=true
        try {
            val mgr=getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection=mgr.getMediaProjection(resultCode,data)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    try { display?.release() } catch (_: Exception) {}
                    display = null
                    try { reader?.close() } catch (_: Exception) {}
                    reader = null
                    projection = null
                    capturing = false
                    if (isRunning) showBubble()
                }
            }, handler)
            val metrics=DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            val w=metrics.widthPixels; val h=metrics.heightPixels; val dpi=metrics.densityDpi
            reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2)
            display=projection?.createVirtualDisplay("CircleSearch",
                w,h,dpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader?.surface,null,handler)
            scope.launch {
                delay(450)
                val image=reader?.acquireLatestImage()
                if (image == null) {
                    ActivityStatus.log("No screenshot frame received.")
                    finishCapture(); showBubble()
                } else {
                    val bitmap=toBitmap(image)
                    image.close()
                    finishCapture()
                    if (bitmap != null) showSelection(bitmap) else showBubble()
                }
            }
        } catch (e: Exception) {
            ActivityStatus.log("Capture failed: ${e.message}")
            finishCapture(); showBubble()
        }
    }

    private fun toBitmap(image: Image): Bitmap? {
        val plane=image.planes.firstOrNull() ?: return null
        val buffer=plane.buffer
        val pixelStride=plane.pixelStride
        val rowStride=plane.rowStride
        val paddedWidth=image.width+(rowStride-pixelStride*image.width)/pixelStride
        val padded=Bitmap.createBitmap(paddedWidth,image.height,Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val result=Bitmap.createBitmap(padded,0,0,image.width,image.height)
        padded.recycle()
        return result
    }

    private fun showSelection(bitmap: Bitmap) {
        val view=CircleSelectionView(this,bitmap,
            onSelection={ rect ->
                try {
                    val left=rect.left.toInt().coerceIn(0,bitmap.width-1)
                    val top=rect.top.toInt().coerceIn(0,bitmap.height-1)
                    val right=rect.right.toInt().coerceIn(left+1,bitmap.width)
                    val bottom=rect.bottom.toInt().coerceIn(top+1,bitmap.height)
                    val crop=Bitmap.createBitmap(bitmap,left,top,right-left,bottom-top)
                    removeSelection()
                    VisualSearchDispatcher(this).dispatch(crop)
                } catch (e: Exception) {
                    ActivityStatus.log("Crop failed: ${e.message}")
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    showBubble()
                }
            },
            onCancel={
                removeSelection()
                if (!bitmap.isRecycled) bitmap.recycle()
                showBubble()
            })
        val container=FrameLayout(this).apply { addView(view,FrameLayout.LayoutParams(-1,-1)) }
        selectionWindow=container
        val params=WindowManager.LayoutParams(-1,-1,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.START }
        try { wm.addView(container,params) } catch (e: Exception) {
            ActivityStatus.log("Selection overlay failed: ${e.message}")
            selectionWindow=null
            if (!bitmap.isRecycled) bitmap.recycle()
            showBubble()
        }
    }

    private fun removeSelection() {
        selectionWindow?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        selectionWindow=null
    }

    private fun removeBubble() {
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble=null
    }

    private fun finishCapture() {
        try { display?.release() } catch (_: Exception) {}
        display=null
        try { reader?.close() } catch (_: Exception) {}
        reader=null
        try { projection?.stop() } catch (_: Exception) {}
        projection=null
        capturing=false
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel=NotificationChannel(CHANNEL,"Circle Search",NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun dp(v: Int)=(v*resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        isRunning=false
        removeSelection(); removeBubble(); finishCapture()
        scope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START="circlesearch.START"
        const val ACTION_CAPTURE="circlesearch.CAPTURE"
        const val ACTION_STOP="circlesearch.STOP"
        const val EXTRA_RESULT_CODE="result_code"
        const val EXTRA_RESULT_DATA="result_data"
        private const val CHANNEL="circle_search_channel"
        private const val NOTIFICATION_ID=7201
        @Volatile var isRunning=false
            private set

        fun notifyCaptureCancelled(context: Context) {
            ActivityStatus.log("Screen capture permission was cancelled.")
            val i=Intent(context,CircleOverlayService::class.java).setAction(ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            } catch (_: Exception) {}
        }
    }
}

object ActivityStatus {
    @Volatile var lastMessage="Ready"
    fun log(message: String) {
        lastMessage=message
        android.util.Log.i("CircleSearch",message)
    }
}
