package com.pieceofsheit.watchremote.phone

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitMotion
import com.pieceofsheit.watchremote.shared.OrbitPaletteTokens
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine

object UiColors {
    val BACKGROUND = OrbitPaletteTokens.BG_PRIMARY.toInt()
    val BG_ELEVATED = OrbitPaletteTokens.BG_ELEVATED.toInt()
    val SURFACE = OrbitPaletteTokens.SURFACE.toInt()
    val SURFACE_VARIANT = OrbitPaletteTokens.SURFACE_MUTED.toInt()
    val TEXT = OrbitPaletteTokens.TEXT_PRIMARY.toInt()
    val MUTED = OrbitPaletteTokens.TEXT_SECONDARY.toInt()
    val GOOD = OrbitPaletteTokens.SUCCESS.toInt()
    val WARN = OrbitPaletteTokens.WARNING.toInt()
    val ERROR = OrbitPaletteTokens.DANGER.toInt()
    val OUTLINE = OrbitPaletteTokens.HAIRLINE.toInt()

    var ACCENT: Int = OrbitAccent.BLUE.primaryArgb.toInt()
        private set
    var ACCENT_DARK: Int = OrbitAccent.BLUE.softSurfaceArgb.toInt()
        private set
    var ACCENT_INK: Int = OrbitAccent.BLUE.inkOnPrimaryArgb.toInt()
        private set

    fun applyAccent(accent: OrbitAccent) {
        ACCENT = accent.primaryArgb.toInt()
        ACCENT_DARK = accent.softSurfaceArgb.toInt()
        ACCENT_INK = accent.inkOnPrimaryArgb.toInt()
    }
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.sectionTitle(text: String): TextView = TextView(this).apply {
    this.text = text.uppercase()
    textSize = 10.5f
    letterSpacing = 0.12f
    setTextColor(UiColors.MUTED)
    setTypeface(typeface, Typeface.BOLD)
    setPadding(dp(4), dp(24), 0, dp(10))
}

fun Context.bodyText(text: String): TextView = TextView(this).apply {
    this.text = text
    textSize = 15.5f
    setTextColor(UiColors.TEXT)
    setLineSpacing(dp(2).toFloat(), 1f)
}

fun Context.mutedText(text: String): TextView = TextView(this).apply {
    this.text = text
    textSize = 13f
    setTextColor(UiColors.MUTED)
    setLineSpacing(dp(2).toFloat(), 1f)
}

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(16), dp(16), dp(16), dp(16))
    background = GradientDrawable().apply {
        setColor(UiColors.SURFACE)
        cornerRadius = dp(18).toFloat()
        setStroke(dp(1), UiColors.OUTLINE)
    }
    elevation = 0f
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = dp(12) }
}

fun Context.heroCard(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(18), dp(18), dp(18), dp(16))
    background = GradientDrawable().apply {
        orientation = GradientDrawable.Orientation.TL_BR
        colors = intArrayOf(UiColors.ACCENT_DARK, UiColors.SURFACE)
        cornerRadius = dp(22).toFloat()
        setStroke(dp(1), ColorUtils.setAlphaComponent(UiColors.ACCENT, 88))
    }
    elevation = 0f
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = dp(10) }
}

private fun View.attachSpatialPress() {
    setOnTouchListener { v, event ->
        if (OrbitMotion.isReduced(v.context)) return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate()
                .scaleX(0.97f)
                .scaleY(0.97f)
                .setDuration(80L)
                .setInterpolator(DecelerateInterpolator())
                .start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(140L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        false
    }
}

fun Context.tileButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
): MaterialButton = MaterialButton(this).apply {
    text = label
    isAllCaps = false
    textSize = 12.5f
    gravity = Gravity.CENTER
    setTextColor(UiColors.TEXT)
    setIconResource(icon)
    iconTint = ColorStateList.valueOf(UiColors.ACCENT)
    iconGravity = MaterialButton.ICON_GRAVITY_TOP
    iconPadding = dp(7)
    backgroundTintList = ColorStateList.valueOf(UiColors.SURFACE)
    strokeWidth = dp(1)
    strokeColor = ColorStateList.valueOf(UiColors.OUTLINE)
    cornerRadius = dp(16)
    insetTop = 0
    insetBottom = 0
    minHeight = dp(78)
    setPadding(dp(8), dp(11), dp(8), dp(11))
    attachSpatialPress()
    setOnClickListener {
        OrbitSoundEngine.play(context, OrbitCue.TAP, 0.25f)
        onClick()
    }
}

fun Context.primaryButton(text: String, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14.5f
        setTextColor(UiColors.ACCENT_INK)
        backgroundTintList = ColorStateList.valueOf(UiColors.ACCENT)
        cornerRadius = dp(16)
        insetTop = 0
        insetBottom = 0
        minHeight = dp(48)
        setPadding(dp(18), 0, dp(18), 0)
        attachSpatialPress()
        setOnClickListener {
            OrbitSoundEngine.play(context, OrbitCue.TAP, 0.28f)
            onClick()
        }
    }

fun Context.secondaryButton(text: String, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14f
        setTextColor(UiColors.TEXT)
        backgroundTintList = ColorStateList.valueOf(UiColors.SURFACE_VARIANT)
        strokeWidth = dp(1)
        strokeColor = ColorStateList.valueOf(UiColors.OUTLINE)
        cornerRadius = dp(16)
        insetTop = 0
        insetBottom = 0
        minHeight = dp(44)
        setPadding(dp(14), 0, dp(14), 0)
        attachSpatialPress()
        setOnClickListener {
            OrbitSoundEngine.play(context, OrbitCue.TAP, 0.25f)
            onClick()
        }
    }

fun Context.textButton(text: String, color: Int = UiColors.ACCENT, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 13.5f
        setTextColor(color)
        backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        strokeWidth = 0
        insetTop = 0
        insetBottom = 0
        minHeight = dp(40)
        setPadding(dp(10), 0, dp(10), 0)
        setOnClickListener { onClick() }
    }

fun Context.statusPill(text: String, color: Int): TextView = TextView(this).apply {
    this.text = text
    textSize = 11.5f
    setTextColor(color)
    setTypeface(typeface, Typeface.BOLD)
    setPadding(dp(9), dp(4), dp(9), dp(4))
    background = GradientDrawable().apply {
        cornerRadius = dp(20).toFloat()
        setColor(ColorUtils.setAlphaComponent(color, 34))
    }
}

fun TextView.setPill(text: String, color: Int) {
    this.text = text
    setTextColor(color)
    background = GradientDrawable().apply {
        cornerRadius = context.dp(20).toFloat()
        setColor(ColorUtils.setAlphaComponent(color, 34))
    }
}

fun Context.statusDot(color: Int): View = View(this).apply {
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }
    layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
}

fun View.setDotColor(color: Int) {
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }
}

fun Context.switchRow(text: String): SwitchMaterial = SwitchMaterial(this).apply {
    this.text = text
    textSize = 14.5f
    setTextColor(UiColors.TEXT)
    applyOrbitSwitchTint()
    isChecked = false
    setPadding(0, dp(4), 0, dp(4))
}

fun SwitchMaterial.applyOrbitSwitchTint() {
    val states = arrayOf(
        intArrayOf(android.R.attr.state_checked),
        intArrayOf(),
    )
    thumbTintList = ColorStateList(
        states,
        intArrayOf(UiColors.ACCENT, 0xFFB8BECB.toInt()),
    )
    trackTintList = ColorStateList(
        states,
        intArrayOf(ColorUtils.setAlphaComponent(UiColors.ACCENT, 115), UiColors.SURFACE_VARIANT),
    )
}

fun Context.textField(hintText: String, multiline: Boolean = false): EditText = EditText(this).apply {
    hint = hintText
    textSize = 16f
    setTextColor(UiColors.TEXT)
    setHintTextColor(UiColors.MUTED)
    setPadding(dp(14), dp(12), dp(14), dp(12))
    background = GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(UiColors.SURFACE_VARIANT)
        setStroke(dp(1), UiColors.OUTLINE)
    }
    inputType = if (multiline) {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    } else {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
    if (multiline) {
        minLines = 5
        gravity = android.view.Gravity.TOP or android.view.Gravity.START
    } else {
        setSingleLine(true)
    }
}

fun Context.iconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
): ImageButton = ImageButton(this).apply {
    setImageResource(icon)
    setColorFilter(UiColors.MUTED)
    this.contentDescription = contentDescription
    background = android.graphics.drawable.RippleDrawable(
        ColorStateList.valueOf(0x33FFFFFF),
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(UiColors.SURFACE_VARIANT)
        },
        null,
    )
    setPadding(dp(9), dp(9), dp(9), dp(9))
    setOnClickListener { onClick() }
}

fun Context.numberInput(default: Int): EditText = EditText(this).apply {
    inputType = InputType.TYPE_CLASS_NUMBER
    setText(default.toString())
    selectAll()
    setTextColor(UiColors.TEXT)
    setHintTextColor(UiColors.MUTED)
}

fun Context.divider(): View = View(this).apply {
    setBackgroundColor(UiColors.OUTLINE)
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(1),
    ).apply { topMargin = dp(2); bottomMargin = dp(2) }
}

fun TextView.bold(size: Float = 15f) {
    textSize = size
    setTextColor(UiColors.TEXT)
    setTypeface(typeface, Typeface.BOLD)
}

fun Context.roundedPanel(
    color: Int = UiColors.SURFACE,
    radiusDp: Int = 16,
    strokeColor: Int? = UiColors.OUTLINE,
): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radiusDp).toFloat()
    strokeColor?.let { setStroke(dp(1), it) }
}

fun Context.iconBadge(
    @DrawableRes icon: Int,
    tint: Int = UiColors.ACCENT,
    backgroundArgb: Int = UiColors.ACCENT_DARK,
    sizeDp: Int = 36,
): android.widget.FrameLayout {
    val badge = android.widget.FrameLayout(this).apply {
        background = roundedPanel(backgroundArgb, sizeDp / 2, null)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }
    badge.addView(
        android.widget.ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(tint)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                dp(sizeDp / 2),
                dp(sizeDp / 2),
                Gravity.CENTER,
            )
        },
    )
    return badge
}
