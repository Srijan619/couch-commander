package app.couchcommander.system

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.couchcommander.domain.ScoreFlash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * A card in the top corner over whatever is on screen (another app, the player), never taking focus. It needs
 * "display over other apps", which scripts/set-home.sh grants; without it, a system toast says the same.
 */
class FlashOverlay(private val context: Context) {
    /** Shows [flash] for a few seconds; returns when it's gone, so several come one after another. */
    suspend fun show(flash: ScoreFlash) = withContext(Dispatchers.Main) {
        if (!Settings.canDrawOverlays(context)) return@withContext toast(flash)
        val windows = context.getSystemService(WindowManager::class.java)
        val card = card(flash)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(32)
            y = dp(32)
        }
        runCatching { windows.addView(card, params) }.onFailure {
            Log.w("Flash", "overlay refused", it)
            return@withContext toast(flash)
        }
        try {
            delay(SHOWN_MS)
        } finally {
            runCatching { windows.removeView(card) }
        }
    }

    private suspend fun toast(flash: ScoreFlash) {
        Toast.makeText(context, "${flash.title}  ${flash.line}", Toast.LENGTH_LONG).show()
        delay(SHOWN_MS)
    }

    private fun card(flash: ScoreFlash) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(12), dp(20), dp(14))
        background = GradientDrawable().apply {
            setColor(Color.argb(235, 18, 18, 24))
            cornerRadius = dp(16).toFloat()
        }
        addView(text(flash.title, 13f, Color.argb(200, 255, 255, 255)))
        addView(text(flash.line, 20f, Color.WHITE))
    }

    private fun text(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val SHOWN_MS = 5_000L
    }
}
