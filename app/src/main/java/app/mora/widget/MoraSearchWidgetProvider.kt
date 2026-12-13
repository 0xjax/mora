package app.mora.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.mora.MainActivity
import app.mora.R

/**
 * 桌面极简搜索框小组件（纯原生 RemoteViews + Material You 动态取色，零额外依赖）：
 *   - 点击药丸主体：直达 Mora 并自动聚焦拉起键盘；
 *   - 点击剪贴板图标：直查剪贴板词条；
 *   - 点击骰子图标：随便看一词（宽度收缩至 2×1 时自动隐藏次要按钮保持呼吸感）。
 */
class MoraSearchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (appWidgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            updateWidget(context, appWidgetManager, appWidgetId, options)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    private fun updateWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        options: Bundle?,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_search_bar)
        val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280) ?: 280
        views.setViewVisibility(R.id.widget_btn_random, if (minWidthDp >= 210) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_btn_clipboard, if (minWidthDp >= 150) View.VISIBLE else View.GONE)

        views.setOnClickPendingIntent(
            R.id.widget_pill_root,
            launchMainPendingIntent(context, MainActivity.ACTION_QUICK_SEARCH, REQ_SEARCH),
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_clipboard,
            launchMainPendingIntent(context, MainActivity.ACTION_CLIPBOARD_LOOKUP, REQ_CLIPBOARD),
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_random,
            launchMainPendingIntent(context, MainActivity.ACTION_RANDOM_LOOKUP, REQ_RANDOM),
        )

        manager.updateAppWidget(widgetId, views)
    }

    private fun launchMainPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val REQ_SEARCH = 1001
        const val REQ_CLIPBOARD = 1002
        const val REQ_RANDOM = 1003
    }
}
