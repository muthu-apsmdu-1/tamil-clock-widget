package com.example.tamilclock

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class WidgetProvider4x2 : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        WidgetUpdateHelper.update4x2(
            context,
            appWidgetManager,
            appWidgetIds
        )
        ensureAlarmIfNo4x4(context, appWidgetManager)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val thisWidget = ComponentName(context, WidgetProvider4x2::class.java)
                val appWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)

                if (appWidgetIds.isNotEmpty()) {
                    WidgetUpdateHelper.update4x2(
                        context,
                        appWidgetManager,
                        appWidgetIds
                    )
                }
                if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
                    intent.action == Intent.ACTION_TIME_CHANGED ||
                    intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
                    intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
                ) {
                    ensureAlarmIfNo4x4(context, appWidgetManager)
                }
            }
        }
    }

    private fun ensureAlarmIfNo4x4(
        context: Context,
        appWidgetManager: AppWidgetManager
    ) {
        val provider4x4 = ComponentName(context, WidgetProvider4x4::class.java)
        val has4x4 = appWidgetManager.getAppWidgetIds(provider4x4).isNotEmpty()
        if (!has4x4) {
            WidgetUpdateHelper.scheduleNextTransitionAlarm(context)
        }
    }
}
