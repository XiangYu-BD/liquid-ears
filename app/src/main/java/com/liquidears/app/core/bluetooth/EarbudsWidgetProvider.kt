package com.liquidears.app.core.bluetooth

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.liquidears.app.LiquidEarsApp
import com.liquidears.app.MainActivity
import com.liquidears.app.R
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudState

class EarbudsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val state = (context.applicationContext as? LiquidEarsApp)?.earbudManager?.activeState?.value
            ?: EarbudState()
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, state))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext as? LiquidEarsApp ?: return
        when (intent.action) {
            ACTION_CYCLE_ANC -> {
                app.earbudManager.cycleNoiseMode()
                updateAllWidgets(context, app.earbudManager.activeState.value)
            }
            ACTION_REFRESH -> {
                app.earbudManager.refreshActive()
            }
        }
    }

    companion object {
        const val ACTION_CYCLE_ANC = "com.liquidears.app.ACTION_WIDGET_CYCLE_ANC"
        const val ACTION_REFRESH = "com.liquidears.app.ACTION_WIDGET_REFRESH"

        fun updateAllWidgets(context: Context, state: EarbudState) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, EarbudsWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildRemoteViews(context, state)
            for (id in ids) {
                mgr.updateAppWidget(id, views)
            }
        }

        private fun buildRemoteViews(context: Context, state: EarbudState): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_earbuds)
            val isGeneric = state.device?.profileType?.brand == EarbudBrand.GENERIC
            val isConnected = state.connectionState == ConnectionState.CONNECTED || state.device?.isMock == true

            views.setTextViewText(R.id.widget_device_name, state.device?.name ?: "LiquidEars")
            val statusText = when {
                state.device?.isMock == true -> "演示 · ${state.noiseMode.label}"
                state.connectionState == ConnectionState.CONNECTED -> {
                    val parts = buildList {
                        if (state.capabilities.supportsAnc) add(state.noiseMode.label)
                        add(state.audioCodec ?: if (isGeneric) "标准蓝牙" else "已连接")
                    }
                    parts.joinToString(" · ")
                }
                else -> "未连接 · 开盖或取出自动连上"
            }
            views.setTextViewText(R.id.widget_status, statusText)

            if (state.capabilities.supportsAnc) {
                views.setViewVisibility(R.id.widget_anc_button, View.VISIBLE)
                views.setTextViewText(R.id.widget_anc_button, "切换 · ${state.noiseMode.label}")
            } else {
                views.setViewVisibility(R.id.widget_anc_button, View.GONE)
            }

            if (isGeneric) {
                val overall = state.battery.left.level ?: state.battery.right.level
                views.setTextViewText(R.id.widget_bat_left, overall?.let { "整机 $it%" } ?: "整机 --")
                views.setViewVisibility(R.id.widget_bat_right, View.GONE)
                views.setViewVisibility(R.id.widget_bat_case, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_bat_right, View.VISIBLE)
                views.setViewVisibility(R.id.widget_bat_case, View.VISIBLE)
                val leftOnline = state.battery.left.level != null
                val rightOnline = state.battery.right.level != null
                val leftTxt = state.battery.left.level?.let { "左 $it%" }
                    ?: if (isConnected && rightOnline) "左 在盒" else "左 --"
                val rightTxt = state.battery.right.level?.let { "右 $it%" }
                    ?: if (isConnected && leftOnline) "右 在盒" else "右 --"
                val caseTxt = state.battery.case.level?.let { "盒 $it%" } ?: "盒 --"
                views.setTextViewText(R.id.widget_bat_left, leftTxt)
                views.setTextViewText(R.id.widget_bat_right, rightTxt)
                views.setTextViewText(R.id.widget_bat_case, caseTxt)
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                context, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)

            val ancIntent = Intent(context, EarbudsWidgetProvider::class.java).apply {
                action = ACTION_CYCLE_ANC
            }
            val ancPi = PendingIntent.getBroadcast(
                context, 1, ancIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_anc_button, ancPi)

            return views
        }
    }
}
