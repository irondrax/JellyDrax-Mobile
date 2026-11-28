package app.finpocket

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout

/**
 * Applies the current JellyDrax look to native screens.
 * Views opt into special roles with android:tag: "dim", "accent", "danger", "card", "bar", "outline", "flat", "keep".
 */
object Ui {
    val look: Look get() = LookPrefs.current()

    fun dp(v: View, x: Float) = x * v.resources.displayMetrics.density

    fun apply(activity: Activity, root: View) {
        val l = look
        root.background = if (l.gradient && l.bg != l.bg2)
            GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(l.bg, l.bg2))
        else GradientDrawable().apply { setColor(l.bg) }
        activity.window.decorView.setBackgroundColor(l.bg)
        WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = l.p.light
            isAppearanceLightNavigationBars = l.p.light
        }
        walk(root, l)
    }

    /** Tints a view subtree without touching window or root background. */
    fun tint(v: View) = walk(v, look)

    fun card(v: View, color: Int = look.surface, radiusDp: Float = look.corners.cardPx.toFloat() + 2) =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(v, radiusDp) }

    private fun walk(v: View, l: Look) {
        val tag = v.tag as? String
        if (tag == "keep") return
        when (tag) {
            "card" -> v.background = card(v, l.surface)
            "bar" -> v.setBackgroundColor(l.surface)
            "bgfill" -> v.setBackgroundColor(l.bg)
        }
        when (v) {
            is Chip -> {
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                v.chipBackgroundColor = ColorStateList(states, intArrayOf(Look.withAlpha(l.accent, 0.25f), l.surface2))
                v.setTextColor(l.p.text)
                v.chipStrokeColor = ColorStateList(states, intArrayOf(l.accent, l.divider))
                v.checkedIconTint = ColorStateList.valueOf(l.accent)
            }
            is MaterialButton -> {
                val pill = if (l.corners == Corners.SHARP) dp(v, 6f) else dp(v, if (l.corners == Corners.EXTRA) 28f else 22f)
                v.cornerRadius = pill.toInt()
                when (tag) {
                    "outline" -> {
                        v.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        v.strokeColor = ColorStateList.valueOf(Look.withAlpha(l.accent, 0.7f))
                        v.strokeWidth = dp(v, 1.2f).toInt()
                        v.setTextColor(l.accent)
                        v.iconTint = ColorStateList.valueOf(l.accent)
                    }
                    "flat" -> {
                        v.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        v.setTextColor(l.accent)
                    }
                    "danger" -> {
                        v.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
                        v.strokeColor = ColorStateList.valueOf(Color.parseColor("#E5534B"))
                        v.strokeWidth = dp(v, 1.2f).toInt()
                        v.setTextColor(Color.parseColor("#E5534B"))
                    }
                    else -> {
                        v.backgroundTintList = ColorStateList.valueOf(l.accent)
                        v.setTextColor(l.onAccent)
                        v.iconTint = ColorStateList.valueOf(l.onAccent)
                    }
                }
            }
            is MaterialSwitch -> {
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                v.trackTintList = ColorStateList(states, intArrayOf(l.accent, l.surface2))
                v.thumbTintList = ColorStateList(states, intArrayOf(if (Look.luminance(l.accent) > 0.6) Color.parseColor("#0B0B10") else Color.WHITE, l.p.dim))
                v.setTextColor(l.p.text)
            }
            is CompoundButton -> {
                v.buttonTintList = ColorStateList.valueOf(l.accent)
                v.setTextColor(l.p.text)
            }
            is EditText -> {
                v.setTextColor(l.p.text)
                v.setHintTextColor(l.p.dim)
            }
            is TextView -> when (tag) {
                "dim", "bar" -> v.setTextColor(l.p.dim)
                "accent" -> v.setTextColor(l.accent)
                "danger", "keepcolor" -> {}
                else -> v.setTextColor(l.p.text)
            }
            is ImageButton -> v.imageTintList = ColorStateList.valueOf(l.p.text)
            is ProgressBar -> {
                v.progressTintList = ColorStateList.valueOf(l.accent)
                v.indeterminateTintList = ColorStateList.valueOf(l.accent)
                v.progressBackgroundTintList = ColorStateList.valueOf(l.surface2)
            }
            is ImageView -> if (tag == "icon") v.imageTintList = ColorStateList.valueOf(l.p.text)
        }
        if (v is TextInputLayout) {
            v.boxStrokeColor = l.accent
            v.hintTextColor = ColorStateList.valueOf(l.accent)
            v.defaultHintTextColor = ColorStateList.valueOf(l.p.dim)
            v.setBoxBackgroundColorStateList(ColorStateList.valueOf(Color.TRANSPARENT))
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), l)
    }
}
