package com.example.tamilclock

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class WidgetProvider2x1 : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        WidgetUpdateHelper.update2x1(
            context,
            appWidgetManager,
            appWidgetIds
        )
        WidgetUpdateHelper.scheduleNextTransitionAlarm(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            WidgetUpdateHelper.ACTION_WIDGET_TRANSITION_TICK -> {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val thisWidget = ComponentName(context, WidgetProvider2x1::class.java)
                val appWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)

                if (appWidgetIds.isNotEmpty()) {
                    WidgetUpdateHelper.update2x1(
                        context,
                        appWidgetManager,
                        appWidgetIds
                    )
                }
                WidgetUpdateHelper.scheduleNextTransitionAlarm(context)
            }
        }
    }
}
