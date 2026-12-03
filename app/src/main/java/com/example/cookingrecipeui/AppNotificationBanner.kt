package com.example.cookingrecipeui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.google.android.material.snackbar.Snackbar

/**
 * Reusable Sage & Charcoal floating in-app notification banner built on top of [Snackbar].
 * Floats cleanly above the bottom navigation bar when an anchor view is provided, with a circular
 * icon badge, clear two-line hierarchy, and a high-contrast pill action button.
 */
object AppNotificationBanner {

    fun show(
        rootView: View,
        message: String,
        title: String? = null,
        @DrawableRes iconRes: Int = R.drawable.ic_check,
        anchorView: View? = null,
        duration: Int = Snackbar.LENGTH_LONG,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ): Snackbar {
        val snackbar = Snackbar.make(rootView, "", duration)
        if (anchorView != null) {
            snackbar.anchorView = anchorView
        }

        val density = rootView.resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val padTop = (4 * density).toInt()
        val padBottom = (10 * density).toInt()

        val snackbarContainer = snackbar.view as ViewGroup
        snackbarContainer.setBackgroundColor(Color.TRANSPARENT)
        snackbarContainer.setPadding(padH, padTop, padH, padBottom)
        snackbarContainer.clipChildren = false
        snackbarContainer.clipToPadding = false
        snackbarContainer.elevation = 0f

        for (i in 0 until snackbarContainer.childCount) {
            snackbarContainer.getChildAt(i).visibility = View.GONE
        }

        val customView = LayoutInflater.from(rootView.context)
            .inflate(R.layout.view_styled_snackbar, snackbarContainer, false)

        val ivIcon = customView.findViewById<ImageView>(R.id.ivBannerIcon)
        val tvTitle = customView.findViewById<TextView>(R.id.tvBannerTitle)
        val tvMessage = customView.findViewById<TextView>(R.id.tvBannerMessage)
        val btnAction = customView.findViewById<TextView>(R.id.btnBannerAction)

        ivIcon.setImageResource(iconRes)
        if (title.isNullOrBlank()) {
            tvTitle.visibility = View.GONE
        } else {
            tvTitle.visibility = View.VISIBLE
            tvTitle.text = title
        }
        tvMessage.text = message

        if (!actionLabel.isNullOrBlank() && onAction != null) {
            btnAction.visibility = View.VISIBLE
            btnAction.text = actionLabel
            btnAction.setOnClickListener {
                onAction()
                snackbar.dismiss()
            }
        } else {
            btnAction.visibility = View.GONE
        }

        snackbarContainer.addView(customView)
        snackbar.show()
        return snackbar
    }
}
