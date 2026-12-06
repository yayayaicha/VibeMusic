package com.violetmusic.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * После перезагрузки системы (и после обновления APK) Android не вызывает
 * onUpdate у уже добавленных виджетов — они остаются с пустым или устаревшим
 * содержимым до первого тапа. Восстанавливаем снимок из сохранённого состояния.
 *
 * Сервис воспроизведения после ребута не работает, поэтому сохранённый флаг
 * "playing" сбрасываем — иначе виджет рисовал бы кнопку «пауза» поверх мёртвого
 * плеера.
 */
class WidgetBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val app = context.applicationContext
                runCatching {
                    app.getSharedPreferences("violet_widget_state", Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("playing", false)
                        .apply()
                    WidgetUpdater.pushAllWidgets(app)
                }
            }
        }
    }
}
