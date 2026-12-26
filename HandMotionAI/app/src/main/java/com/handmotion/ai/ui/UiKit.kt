package com.handmotion.ai.ui

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.card.MaterialCardView

object UiKit {
    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun color(context: Context, resId: Int): Int = context.getColor(resId)

    fun screenPadding(context: Context): Int = dp(context, 20f)

    /** Section header text. */
    fun sectionTitle(context: Context, text: String): TextView =
        TextView(context).apply {
            setText(text)
            setTextSize(15f)
            setTextColor(color(context, com.handmotion.ai.R.color.text_secondary))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(context, 18f), 0, dp(context, 8f))
        }

    /** Big card container matching the dark theme. */
    fun card(context: Context): MaterialCardView =
        MaterialCardView(context).apply {
            radius = dp(context, 18f).toFloat()
            setCardBackgroundColor(color(context, com.handmotion.ai.R.color.surface_raised))
            strokeColor = color(context, com.handmotion.ai.R.color.outline)
            strokeWidth = dp(context, 1f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 12f) }
        }

    fun bodyText(context: Context, text: String, sizeSp: Float = 15f): TextView =
        TextView(context).apply {
            setText(text)
            setTextSize(sizeSp)
            setTextColor(color(context, com.handmotion.ai.R.color.text_primary))
            lineHeight = dp(context, sizeSp * 1.35f)
        }

    /** Primary call-to-action button. */
    fun accentButton(context: Context, text: String, onClick: () -> Unit): Button {
        val b = Button(context)
        b.setText(text)
        b.setBackgroundColor(color(context, com.handmotion.ai.R.color.accent))
        b.setTextColor(android.graphics.Color.WHITE)
        b.setTypeface(typeface, Typeface.BOLD)
        b.setAllCaps(false)
        b.minimumHeight = dp(context, 48f)
        b.setPadding(dp(context, 16f), dp(context, 12f), dp(context, 16f), dp(context, 12f))
        b.setOnClickListener { onClick() }
        return b
    }

    fun rootScreen(context: Context): Pair<View, LinearLayout> {
        val scroll = android.widget.ScrollView(context).apply {
            setBackgroundColor(color(context, com.handmotion.ai.R.color.ink))
            isFillViewport = true
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                screenPadding(context),
                screenPadding(context),
                screenPadding(context),
                dp(context, 32f)
            )
        }
        scroll.addView(column)
        return scroll to column
    }

    fun fullWidthParams(context: Context) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
