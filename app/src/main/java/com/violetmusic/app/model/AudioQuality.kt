package com.violetmusic.app.model

/**
 * Пользовательский выбор качества аудио (Настройки → «Качество аудио»).
 * Влияет на выбор пресета транскодирования SoundCloud, битрейта потоков
 * NewPipe/YouTube и приоритета источников при резолве стрима.
 */
enum class AudioQuality(val id: String, val label: String, val hint: String) {
    LOW("low", "Низкое", "Минимальный трафик, оптимизировано для мобильной сети"),
    MEDIUM("medium", "Среднее", "Баланс качества и трафика (~96–128 кбит/с)"),
    HIGH("high", "Высокое", "AAC/MP3 хорошего битрейта, рекомендуемое качество"),
    MAX("max", "Максимальное", "Лучшее доступное: AAC 160k; при скачивании — MP3 320k");

    companion object {
        fun fromId(id: String?): AudioQuality =
            entries.firstOrNull { it.id == id } ?: HIGH
    }
}