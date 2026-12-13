package dev.eduarddragu.anotherledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import dev.eduarddragu.anotherledger.MainActivity
import dev.eduarddragu.anotherledger.R
import dev.eduarddragu.anotherledger.data.Store
import dev.eduarddragu.anotherledger.domain.Money
import dev.eduarddragu.anotherledger.domain.dashboard
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Home screen widget: shows this month's kept %, left and spent figures using resource color
 * references so the launcher (including dark-mode Niagara during daytime) resolves day/night
 * tokens properly, and adapts cleanly to compact launcher slots without clipping.
 */
class LedgerWidget : AppWidgetProvider() {
  override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
    Store.init(context.applicationContext)
    appWidgetIds.forEach { id ->
      val opts = appWidgetManager.getAppWidgetOptions(id)
      appWidgetManager.updateAppWidget(id, buildViews(context, opts))
    }
  }

  override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
    Store.init(context.applicationContext)
    appWidgetManager.updateAppWidget(appWidgetId, buildViews(context, newOptions))
  }

  companion object {
    fun updateAll(context: Context) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, LedgerWidget::class.java))
      if (ids.isEmpty()) return
      ids.forEach { id ->
        val opts = manager.getAppWidgetOptions(id)
        manager.updateAppWidget(id, buildViews(context, opts))
      }
    }

    private fun buildViews(context: Context, options: Bundle?): RemoteViews {
      val today = LocalDate.now()
      val month = YearMonth.from(today)
      val snap = Store.ledger.value.dashboard(month, today)
      val monthLabel = month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).uppercase()
      val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110) ?: 110
      val compact = minHeightDp in 1..84

      val views = RemoteViews(context.packageName, R.layout.widget_ledger)
      views.setViewVisibility(R.id.widget_eyebrow_row, if (compact) View.GONE else View.VISIBLE)
      views.setTextViewText(R.id.widget_eyebrow_month, monthLabel)

      if (snap.paid) {
        val rate = snap.savingsRate ?: 0
        val positive = rate > 0
        views.setTextViewText(R.id.widget_lead, "$rate%")
        views.setColorStateList(R.id.widget_lead, "setTextColor", if (positive) R.color.widget_accent else R.color.widget_text)
        views.setTextViewText(R.id.widget_unit, if (compact) "KEPT · $monthLabel" else "KEPT")
        views.setColorStateList(R.id.widget_unit, "setTextColor", if (positive) R.color.widget_accent else R.color.widget_muted)

        views.setTextViewText(R.id.widget_detail_label, "Left ")
        views.setTextViewText(R.id.widget_detail_primary, Money.format(snap.left, whole = true))
        views.setTextViewText(R.id.widget_detail_secondary, " · Spent ${Money.format(snap.summary.spent, whole = true)}")
      } else {
        views.setTextViewText(R.id.widget_lead, Money.format(snap.summary.spent, whole = true))
        views.setColorStateList(R.id.widget_lead, "setTextColor", R.color.widget_text)
        views.setTextViewText(R.id.widget_unit, if (compact) "SPENT · $monthLabel" else "SPENT")
        views.setColorStateList(R.id.widget_unit, "setTextColor", R.color.widget_muted)

        if (snap.worth > 0) {
          views.setTextViewText(R.id.widget_detail_label, "Worth ")
          views.setTextViewText(R.id.widget_detail_primary, Money.format(snap.worth, whole = true))
          views.setTextViewText(R.id.widget_detail_secondary, "")
        } else {
          views.setTextViewText(R.id.widget_detail_label, "Tap + to add")
          views.setTextViewText(R.id.widget_detail_primary, "")
          views.setTextViewText(R.id.widget_detail_secondary, "")
        }
      }

      val showInvested = snap.paid || snap.worth > 0 || snap.summary.invested != 0L
      views.setViewVisibility(R.id.widget_invested_sep, if (showInvested) View.VISIBLE else View.GONE)
      views.setViewVisibility(R.id.widget_invested_value, if (showInvested) View.VISIBLE else View.GONE)
      views.setTextViewText(R.id.widget_invested_value, "Invested ${Money.format(snap.summary.invested, whole = true)}")

      val openHome =
        PendingIntent.getActivity(
          context,
          1,
          Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP },
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      val openAdd =
        PendingIntent.getActivity(
          context,
          2,
          Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ADD, true)
          },
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      views.setOnClickPendingIntent(R.id.widget_root, openHome)
      views.setOnClickPendingIntent(R.id.widget_add, openAdd)
      return views
    }
  }
}
