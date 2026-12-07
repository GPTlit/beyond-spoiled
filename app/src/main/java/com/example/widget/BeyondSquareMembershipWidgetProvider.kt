package com.example.widget

import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.example.beyond.business.BeyondBusinessRepository

class BeyondSquareMembershipWidgetProvider : BaseBeyondWidgetProvider() {

    override suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_square_membership)
        val (isPremium, daysRemaining, strictPaywall) = BeyondBusinessRepository.cachedMembershipSummary(context)

        when {
            isPremium -> {
                views.setTextViewText(R.id.widget_sq_pass_badge, "PREMIUM")
                views.setTextViewText(R.id.widget_sq_pass_status, "Beyond Pass")
                views.setTextViewText(
                    R.id.widget_sq_pass_sub,
                    if (daysRemaining > 0) "$daysRemaining days left" else "Active Membership"
                )
            }
            strictPaywall -> {
                views.setTextViewText(R.id.widget_sq_pass_badge, "UPGRADE")
                views.setTextViewText(R.id.widget_sq_pass_status, "Locked Mode")
                views.setTextViewText(R.id.widget_sq_pass_sub, "Tap to subscribe")
            }
            else -> {
                views.setTextViewText(R.id.widget_sq_pass_badge, "OPEN")
                views.setTextViewText(R.id.widget_sq_pass_status, "Free Access")
                views.setTextViewText(R.id.widget_sq_pass_sub, "All content unlocked")
            }
        }

        views.setOnClickPendingIntent(
            R.id.widget_sq_pass_root,
            BeyondWidgetHelpers.routePendingIntent(context, "subscription", 716)
        )
        return views
    }
}
