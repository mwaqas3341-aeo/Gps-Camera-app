package pk.waqas.gpscamera

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

// Shared design system. Every screen builds from these so the app looks like
// one product: same surfaces, spacing, radii, type scale and emphasis in
// light and dark themes.

internal fun Context.cardColor() = ContextCompat.getColor(this, R.color.card)
internal fun Context.pageColor() = ContextCompat.getColor(this, R.color.page)
internal fun Context.inkColor() = ContextCompat.getColor(this, R.color.ink)
internal fun Context.mutedColor() = ContextCompat.getColor(this, R.color.muted)
internal fun Context.outlineColor() = ContextCompat.getColor(this, R.color.outline)
internal fun Context.brandColor() = ContextCompat.getColor(this, R.color.brand)
internal fun Context.onBrandColor() = ContextCompat.getColor(this, R.color.on_brand)
internal fun Context.variantColor() = ContextCompat.getColor(this, R.color.card_variant)
internal fun Context.dotColor(res: Int) = ContextCompat.getColor(this, res)

internal fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

// Rounded surface used for cards and grouped controls
internal fun Context.cardBackground(radiusDp: Int = 14, fill: Int = R.color.card): GradientDrawable {
    val ctx = this
    return GradientDrawable().apply {
        setColor(ContextCompat.getColor(ctx, fill))
        cornerRadius = ctx.dp(radiusDp).toFloat()
    }
}

// Fills and strokes a drawable with theme colors
internal fun Context.outlineBackground(radiusDp: Int = 12): GradientDrawable {
    val ctx = this
    return GradientDrawable().apply {
        setColor(ContextCompat.getColor(ctx, R.color.card))
        setStroke(ctx.dp(1), ContextCompat.getColor(ctx, R.color.outline))
        cornerRadius = ctx.dp(radiusDp).toFloat()
    }
}

// A filled, tinted button with rounded corners and a press state
internal fun Context.primaryButton(text: String, action: () -> Unit): Button {
    val ctx = this
    return Button(ctx).apply {
        this.text = text
        setTextColor(ctx.onBrandColor())
        setTextSize(15f)
        setPadding(ctx.dp(20), ctx.dp(14), ctx.dp(20), ctx.dp(14))
        minimumHeight = ctx.dp(48)
        isAllCaps = false
        background = GradientDrawable().apply {
            setColor(ctx.brandColor())
            cornerRadius = ctx.dp(12).toFloat()
        }
        setOnClickListener { action() }
    }
}

// A subtle, outlined button for secondary actions
internal fun Context.ghostButton(text: String, action: () -> Unit): Button {
    val ctx = this
    return Button(ctx).apply {
        this.text = text
        setTextColor(ctx.inkColor())
        setTextSize(15f)
        setPadding(ctx.dp(20), ctx.dp(14), ctx.dp(20), ctx.dp(14))
        minimumHeight = ctx.dp(48)
        isAllCaps = false
        background = ctx.outlineBackground(12)
        setOnClickListener { action() }
    }
}

// A borderless text button, used in headers and dialogs
internal fun Context.textButton(text: String, color: Int = R.color.brand, action: () -> Unit): Button {
    val ctx = this
    return Button(ctx, null, android.R.attr.borderlessButtonStyle).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(ctx, color))
        setTextSize(15f)
        setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
        isAllCaps = false
        setOnClickListener { action() }
    }
}

// Section heading used across settings-style screens
internal fun Context.sectionHeader(text: String): TextView {
    val ctx = this
    return TextView(ctx).apply {
        this.text = text
        setTextColor(ctx.brandColor())
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextSize(13f)
        setPadding(ctx.dp(8), ctx.dp(18), ctx.dp(8), ctx.dp(6))
    }
}

// A muted helper line under a heading or above a control
internal fun Context.caption(text: String): TextView {
    val ctx = this
    return TextView(ctx).apply {
        this.text = text
        setTextColor(ctx.mutedColor())
        setTextSize(12f)
        setPadding(ctx.dp(4), ctx.dp(8), 0, 0)
    }
}

// Divider line between rows in a card
internal fun Context.divider(): View {
    val ctx = this
    return View(ctx).apply {
        setBackgroundColor(ctx.outlineColor())
        layoutParams = LinearLayout.LayoutParams(-1, ctx.dp(1)).apply {
            topMargin = ctx.dp(8); bottomMargin = ctx.dp(8)
        }
    }
}

// Pressable chip with a selected (brand) and unselected state
internal fun Context.chip(text: String, selected: Boolean = false, action: () -> Unit): Button {
    val ctx = this
    return Button(ctx).apply {
        this.text = text
        isAllCaps = false
        setTextSize(14f)
        setPadding(ctx.dp(18), ctx.dp(12), ctx.dp(18), ctx.dp(12))
        minimumHeight = ctx.dp(44)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_selected), ctx.brandBackground(12))
            addState(intArrayOf(), ctx.outlineBackground(12))
        }
        setTextColor(ContextCompat.getColor(ctx, if (selected) R.color.on_brand else R.color.ink))
        isSelected = selected
        setOnClickListener { action() }
    }
}

private fun Context.brandBackground(radiusDp: Int): GradientDrawable {
    val ctx = this
    return GradientDrawable().apply {
        setColor(ctx.brandColor())
        cornerRadius = ctx.dp(radiusDp).toFloat()
    }
}

// Resolves the platform ripple/selectable background so taps feel native
internal fun Context.selectableBackground(): Int {
    val tv = TypedValue()
    return theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)?.let { tv.resourceId } ?: 0
}

internal fun Context.inkText(size: Float = 15f): TextView {
    val ctx = this
    return TextView(ctx).apply {
        setTextColor(ctx.inkColor())
        setTextSize(size)
    }
}

// Converts a color int to a translucent version (alpha 0..255)
internal fun withAlpha(color: Int, alpha: Int): Int =
    Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
