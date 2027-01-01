package app.couchcommander.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.TranslateAnimation
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextSwitcher
import android.widget.TextView
import android.widget.Toast
import app.couchcommander.R
import app.couchcommander.domain.FlashSide
import app.couchcommander.domain.ScoreFlash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A card in the top corner over whatever is on screen (another app, the player), with a short chime, never taking focus. It needs
 * "display over other apps", which scripts/set-home.sh grants; without it, a system toast says the same.
 */
class FlashOverlay(private val context: Context, private val logo: suspend (String) -> Bitmap?) {
    /** Shows [flash] for a few seconds; returns when it's gone, so several come one after another. */
    suspend fun show(flash: ScoreFlash) = withContext(Dispatchers.Main) {
        Log.i("FlashOverlay", "card: ${flash.title} ${flash.line}")
        if (!Settings.canDrawOverlays(context)) return@withContext toast(flash)
        val windows = context.getSystemService(WindowManager::class.java)
        // A slow or missing logo doesn't hold the news back.
        val logos = listOf(flash.home, flash.away).map { side ->
            side?.badge?.let { url -> withTimeoutOrNull(LOGO_WAIT_MS) { logo(url) } }
        }
        val changes = mutableListOf<Pair<TextSwitcher, Int>>()
        val card = card(flash, logos, changes)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(24)
            y = dp(24)
        }
        runCatching { windows.addView(card, params) }.onFailure {
            Log.w("Flash", "overlay refused", it)
            return@withContext toast(flash)
        }
        chime()
        try {
            // The old score is seen first, then rolls over to the new one.
            delay(OLD_SCORE_MS)
            changes.forEach { (score, value) -> score.setText(value.toString()) }
            delay(SHOWN_MS - OLD_SCORE_MS)
        } finally {
            runCatching { windows.removeView(card) }
        }
    }

    private suspend fun toast(flash: ScoreFlash) {
        Toast.makeText(context, "${flash.title}  ${flash.line}", Toast.LENGTH_LONG).show()
        chime()
        delay(SHOWN_MS)
    }

    /** Played as media so it follows the TV's volume; no audio focus, so what's playing carries on. */
    private fun chime() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val player = MediaPlayer.create(context, R.raw.score_chime, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE) ?: return
        player.setOnCompletionListener { it.release() }
        player.start()
    }

    private fun card(flash: ScoreFlash, logos: List<Bitmap?>, changes: MutableList<Pair<TextSwitcher, Int>>) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(7), dp(12), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 18, 18, 24))
                cornerRadius = dp(10).toFloat()
            }
            val title = listOfNotNull(flash.title, flash.minute).joinToString(" · ")
            addView(text(title, 11f, Color.argb(200, 255, 255, 255)))
            val home = flash.home
            val away = flash.away
            if (home == null || away == null) {
                addView(text(flash.line, 14f, Color.WHITE))
            } else {
                addView(team(home, logos[0], changes))
                addView(team(away, logos[1], changes))
            }
        }

    /** Logo, name and score in a row; a changed score is bold and coloured. */
    private fun team(side: FlashSide, logo: Bitmap?, changes: MutableList<Pair<TextSwitcher, Int>>) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(3), 0, 0)
        addView(ImageView(context).apply { setImageBitmap(logo) }, LinearLayout.LayoutParams(dp(18), dp(18)))
        val name = text(side.name, 14f, Color.WHITE, bold = side.changed).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(10), 0)
        }
        // A fixed width, so the two scores line up.
        addView(name, LinearLayout.LayoutParams(dp(140), LinearLayout.LayoutParams.WRAP_CONTENT))
        val score = TextSwitcher(context).apply {
            setFactory {
                text("", 16f, if (side.changed) CHANGED else Color.WHITE, bold = side.changed).apply { gravity = Gravity.END }
            }
            setCurrentText(side.was.toString())
            inAnimation = slide(from = 1f, to = 0f)
            outAnimation = slide(from = 0f, to = -1f)
        }
        if (side.changed) changes += score to side.score
        addView(score, LinearLayout.LayoutParams(dp(22), LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    /** Vertical, in heights of the view, fading as it goes. */
    private fun slide(from: Float, to: Float) = AnimationSet(true).apply {
        addAnimation(TranslateAnimation(0, 0f, 0, 0f, Animation.RELATIVE_TO_SELF, from, Animation.RELATIVE_TO_SELF, to))
        addAnimation(if (to == 0f) AlphaAnimation(0f, 1f) else AlphaAnimation(1f, 0f))
        duration = ROLL_MS
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = true) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val SHOWN_MS = 6_000L
        const val OLD_SCORE_MS = 1_200L
        const val ROLL_MS = 500L
        const val LOGO_WAIT_MS = 1_500L
        val CHANGED = Color.rgb(255, 204, 64)
    }
}
