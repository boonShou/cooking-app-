package com.example.cookingrecipeui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * Dedicated navigation and role-routing helper that enforces a strict separation between:
 * - USER Mode (`MainActivity` + `Home | Plan | Explore | Saved | Profile`)
 * - CHEF Mode (`ChefStudioActivity` + `Studio | My Menus | Create + | Inspiration | Profile`)
 * - ADMIN Mode (`AdminDashboardActivity`)
 */
object ChefBottomNavHelper {

    enum class ChefNavTab {
        STUDIO,
        MY_MENUS,
        CREATE,
        INSPIRATION,
        PROFILE
    }

    fun routeByRole(
        activity: Activity,
        role: String = UserPreferencesManager.getUserRole(activity),
        clearBackStack: Boolean = false
    ) {
        val targetClass = when (role) {
            UserPreferencesManager.ROLE_ADMIN -> AdminDashboardActivity::class.java
            UserPreferencesManager.ROLE_CHEF -> ChefStudioActivity::class.java
            else -> MainActivity::class.java
        }
        val intent = Intent(activity, targetClass).apply {
            flags = if (clearBackStack) {
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            } else {
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        }
        activity.startActivity(intent)
    }

    /**
     * Reconfigures any 5-slot `bottomNav` LinearLayout into the dedicated Chef Studio
     * navigation bar (`Studio | My Menus | Create + | Inspiration | Profile`) when the
     * active user is a `ROLE_CHEF`.
     */
    fun bindChefBottomNav(
        activity: Activity,
        bottomNav: LinearLayout,
        activeTab: ChefNavTab,
        onSameTabReselect: (() -> Unit)? = null
    ) {
        if (bottomNav.childCount < 5) return

        val primaryColor = ContextCompat.getColor(activity, R.color.primary_color)
        val inactiveColor = ContextCompat.getColor(activity, R.color.text_secondary)

        data class SlotSpec(
            val tab: ChefNavTab,
            val iconRes: Int,
            val labelRes: Int
        )

        val specs = listOf(
            SlotSpec(ChefNavTab.STUDIO, R.drawable.ic_home, R.string.nav_chef_studio),
            SlotSpec(ChefNavTab.MY_MENUS, R.drawable.ic_bookmark, R.string.nav_chef_my_menus),
            SlotSpec(ChefNavTab.CREATE, R.drawable.ic_add, R.string.nav_chef_create),
            SlotSpec(ChefNavTab.INSPIRATION, R.drawable.ic_explore, R.string.nav_chef_inspiration),
            SlotSpec(ChefNavTab.PROFILE, R.drawable.ic_profile, R.string.nav_profile)
        )

        specs.forEachIndexed { index, spec ->
            val slot = bottomNav.getChildAt(index) as? LinearLayout ?: return@forEachIndexed
            val isSelected = spec.tab == activeTab
            val tintColor = if (isSelected) primaryColor else inactiveColor

            var iconView: ImageView? = null
            var labelView: TextView? = null
            for (i in 0 until slot.childCount) {
                val child: View = slot.getChildAt(i)
                if (child is ImageView && iconView == null) iconView = child
                if (child is TextView && labelView == null) labelView = child
            }

            iconView?.apply {
                setImageResource(spec.iconRes)
                imageTintList = ColorStateList.valueOf(tintColor)
                contentDescription = activity.getString(spec.labelRes)
            }
            labelView?.apply {
                setText(spec.labelRes)
                setTextColor(tintColor)
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            }

            slot.setOnClickListener {
                if (isSelected) {
                    onSameTabReselect?.invoke()
                    return@setOnClickListener
                }
                when (spec.tab) {
                    ChefNavTab.STUDIO -> {
                        val intent = Intent(activity, ChefStudioActivity::class.java).apply {
                            putExtra(ChefStudioActivity.EXTRA_INITIAL_SECTION, ChefStudioActivity.SECTION_STUDIO)
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        activity.startActivity(intent)
                    }
                    ChefNavTab.MY_MENUS -> {
                        val intent = Intent(activity, ChefStudioActivity::class.java).apply {
                            putExtra(ChefStudioActivity.EXTRA_INITIAL_SECTION, ChefStudioActivity.SECTION_MY_MENUS)
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        activity.startActivity(intent)
                    }
                    ChefNavTab.CREATE -> {
                        activity.startActivity(Intent(activity, AddRecipeActivity::class.java))
                    }
                    ChefNavTab.INSPIRATION -> {
                        val intent = Intent(activity, ExploreMenuActivity::class.java).apply {
                            putExtra(ExploreMenuActivity.EXTRA_CHEF_INSPIRATION_MODE, true)
                        }
                        activity.startActivity(intent)
                    }
                    ChefNavTab.PROFILE -> {
                        activity.startActivity(Intent(activity, ProfileActivity::class.java))
                    }
                }
            }
        }
    }
}
