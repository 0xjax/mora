package app.mora.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.mora.QuickLookupActivity
import app.mora.R

/**
 * 桌面极简搜索框小组件（纯原生 RemoteViews + Material You 动态取色，90% 轻透底板）：
 *   - 点击药丸主体：浮出独立透明快捷查词窗并自动拉起键盘，不切走桌面、不打断主应用；
 *   - 点击骰子图标：直接在桌面壁纸上方浮出随机一词卡片（宽度收缩至 2×1 时自动隐藏）。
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
        views.setViewVisibility(R.id.widget_btn_random, if (minWidthDp >= 160) View.VISIBLE else View.GONE)

        views.setOnClickPendingIntent(
            R.id.widget_pill_root,
            launchQuickLookupPendingIntent(context, QuickLookupActivity.ACTION_SEARCH, REQ_SEARCH),
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_random,
            launchQuickLookupPendingIntent(context, QuickLookupActivity.ACTION_RANDOM, REQ_RANDOM),
        )

        manager.updateAppWidget(widgetId, views)
    }

    private fun launchQuickLookupPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, QuickLookupActivity::class.java).apply {
            this.action = action
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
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
        const val REQ_RANDOM = 1003
    }
}
