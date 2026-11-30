package com.bido.budgetsync.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.bido.budgetsync.MainActivity
import com.bido.budgetsync.R
import com.bido.budgetsync.data.AppDatabase
import com.bido.budgetsync.data.Calc
import com.bido.budgetsync.data.Prefs
import com.bido.budgetsync.data.Themes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.util.Locale

/**
 * Home-screen widget: what is left after spending this month, and two buttons that open the app straight onto the
 * Add screen. The number comes from the same offline calculation as the app, so it needs no connection.
 */
class BudgetWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = build(context)
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Redraws every placed widget, for example after a new entry. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BudgetWidget::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, BudgetWidget::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }

        private fun open(context: Context, what: String?, code: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction("open-${what ?: "app"}")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            what?.let { intent.putExtra(MainActivity.EXTRA_OPEN, it) }
            return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private suspend fun build(context: Context): RemoteViews {
            com.bido.budgetsync.data.LegacyImport.run(context)
            val prefs = Prefs(context)
            val db = AppDatabase.get(context)
            val entries = Calc.entries(db.expenseDao().allNow())
            val summary = Calc.summarize(
                entries, db.customCategoryDao().allNow(), prefs.monthBounds.monthOf(java.time.LocalDate.now()),
                Calc.planMap(db.planDao().allNow()), Calc.closings(db.monthClosingDao().allNow()), prefs.monthBounds,
            )
            return RemoteViews(context.packageName, R.layout.widget_budget).apply {
                setTextViewText(R.id.widget_left, String.format(Locale.US, "%,.0f EGP", summary.left))
                // the same soft coral as the app's banner when the month is in the red
                setTextColor(R.id.widget_left, if (summary.left < 0) 0xFFFFBDB2.toInt() else 0xFFFFFFFF.toInt())
                setTextViewText(R.id.widget_sub, "left to spend")
                setOnClickPendingIntent(R.id.widget_root, open(context, null, 10))
                setOnClickPendingIntent(R.id.widget_add_expense, open(context, "expense", 11))
                setOnClickPendingIntent(R.id.widget_add_income, open(context, "income", 12))
                // The chosen colour theme: its prebuilt banner gradient, and its first banner colour as the text on the white buttons (at least 4.5:1 on white). A Custom
                // theme uses the preset nearest its accent (RemoteViews can only show prebuilt gradients); wallpaper
                // colours are not followed here.
                val theme = Themes.resolve(prefs.themeChoice).let { if (it.id == Themes.CUSTOM) Themes.nearestPreset(it.accent) else it }
                setInt(R.id.widget_root, "setBackgroundResource", background(theme.id))
                setTextColor(R.id.widget_add_expense, theme.bannerStart)
                setTextColor(R.id.widget_add_income, theme.bannerStart)
            }
        }

        private fun background(themeId: String): Int = when (themeId) {
            "ocean" -> R.drawable.widget_bg_ocean
            "plum" -> R.drawable.widget_bg_plum
            "sunset" -> R.drawable.widget_bg_sunset
            "graphite" -> R.drawable.widget_bg_graphite
            "forest" -> R.drawable.widget_bg_forest
            "rose" -> R.drawable.widget_bg_rose
            "midnight" -> R.drawable.widget_bg_midnight
            else -> R.drawable.widget_bg
        }
    }
}
