package com.violetmusic.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AuthUser(
    val id: Long,
    val email: String,
    val username: String,
    val phone: String = "",
    val createdAt: String = ""
)

/**
 * Клиент реальной аутентификации (сервер — каталог server/ в репозитории:
 * Node/Express + JWT + SQLite). Токен и профиль аккаунта хранятся локально
 * в SharedPreferences "violet_music_auth" и восстанавливаются при запуске.
 */
class AuthRepository(context: Context) {

    companion object {
        /**
         * Адрес сервера аутентификации (каталог server/ в репозитории).
         * Задеплой: Railway, проект vibemusic-auth, сервис vibemusic-auth.
         * Домен vibemusic.com не используется — он не наш. При покупке своего
         * домена: привязать его к сервису (railway domain <домен>), добавить
         * CNAME в его DNS и поменять BASE_URL на "https://<домен>".
         */
        const val BASE_URL = "https://vibemusic-auth-production.up.railway.app"

        /**
         * Резервный адрес. Сейчас совпадает с основным: если когда-нибудь
         * появится второй инстанс или кастомный домен — укажите его здесь,
         * и при недоступности основного приложение переключится автоматически.
         */
        const val FALLBACK_URL = "https://vibemusic-auth-production.up.railway.app"
    }

    private val prefs = context.getSharedPreferences("violet_music_auth", Context.MODE_PRIVATE)

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    val isLoggedIn: Boolean
        get() = !prefs.getString("auth_token", null).isNullOrBlank()

    fun getToken(): String? = prefs.getString("auth_token", null)

    /**
     * Определяет рабочий адрес auth-сервера. Основной — BASE_URL (vibemusic.com).
     * Если на нём отвечает не наш сервис (например, домен ещё смотрит на старый
     * хостинг), автоматически используется FALLBACK_URL (Railway) — и результат
     * запоминается, чтобы не проверять при каждом запросе. Кэш сбрасывается,
     * если основной/резервный адрес вдруг станет недоступен.
     */
    private fun resolveBaseUrl(): String {
        val cached = prefs.getString("auth_base_url", null)
        if (!cached.isNullOrBlank()) return cached
        val resolved = runCatching {
            val req = Request.Builder().url("$BASE_URL/api/health").get().build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                val obj = runCatching { JSONObject(body) }.getOrNull()
                if (resp.isSuccessful && obj?.optString("service", "") == "vibemusic-auth") {
                    BASE_URL
                } else {
                    FALLBACK_URL
                }
            }
        }.getOrElse { FALLBACK_URL }
        // Кэшируем только подтверждённый основной адрес. Fallback не кэшируем,
        // чтобы после появления DNS приложение само вернулось на BASE_URL.
        if (resolved == BASE_URL) prefs.edit().putString("auth_base_url", BASE_URL).apply()
        return resolved
    }

    val currentUser: AuthUser?
        get() {
            if (!isLoggedIn) return null
            return prefs.getString("auth_user_json", null)?.let { parseUserJson(it) }
        }

    suspend fun register(email: String, password: String, username: String, phone: String = ""): Result<AuthUser> =
        authPost("register", JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("username", username.trim())
            .put("phone", phone.trim())
            .toString())

    suspend fun login(email: String, password: String): Result<AuthUser> =
        authPost("login", JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .toString())

    /**
     * Восстановление сессии при запуске: проверяет сохранённый токен на сервере.
     * При 401 очищает данные; при сетевой ошибке возвращает сохранённый
     * пользователя (мягкий офлайн-режим), чтобы не выбрасывать из аккаунта.
     */
    suspend fun restoreSession(): AuthUser? = withContext(Dispatchers.IO) {
        val token = prefs.getString("auth_token", null)
        if (token.isNullOrBlank()) return@withContext null
        if (BASE_URL.isBlank()) return@withContext currentUser
        try {
            val req = Request.Builder()
                .url("${resolveBaseUrl()}/api/auth/me")
                .header("Authorization", "Bearer $token")
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                val obj = runCatching { JSONObject(body) }.getOrNull()
                when {
                    resp.isSuccessful && obj?.optJSONObject("user") != null -> {
                        val parsed = parseUserFromJson(obj!!.optJSONObject("user"))
                        persistSession(token, parsed)
                        parsed
                    }
                    resp.code == 401 -> {
                        // Токен отозван/истёк (с пустым или не-JSON телом) —
                        // чистим локальную сессию в любом случае
                        logout()
                        null
                    }
                    // Сетевая ошибка, чужой ответ или 5xx — мягкий офлайн-режим
                    else -> currentUser
                }
            }
        } catch (_: Throwable) {
            currentUser
        }
    }

    fun logout() {
        prefs.edit().remove("auth_token").remove("auth_user_json").apply()
    }

    private suspend fun authPost(path: String, bodyJson: String): Result<AuthUser> =
        withContext(Dispatchers.IO) {
            if (BASE_URL.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Сервер авторизации не настроен. Задеплойте каталог server/ " +
                            "(Railway/Render) и укажите его адрес в AuthRepository.BASE_URL."
                    )
                )
            }
            try {
                val primary = postAuth(path, bodyJson, resolveBaseUrl())
                val err = primary.exceptionOrNull()
                // Если основной адрес отвечает «чужим» сайтом — пробуем резервный
                // адрес Railway (без кэширования: DNS может появиться позже).
                if (err is WrongServerException && BASE_URL != FALLBACK_URL) {
                    return@withContext postAuth(path, bodyJson, FALLBACK_URL)
                }
                return@withContext primary
            } catch (_: IOException) {
                Result.failure(IllegalStateException("Нет связи с сервером авторизации. Проверьте интернет."))
            } catch (_: Throwable) {
                Result.failure(IllegalStateException("Ошибка авторизации. Попробуйте ещё раз."))
            }
        }

    /** Исключение: адрес ответил, но это не наш auth-сервер (нет JSON / другой сервис). */
    private class WrongServerException : Exception()

    private fun postAuth(path: String, bodyJson: String, baseUrl: String): Result<AuthUser> {
        val req = Request.Builder()
            .url("$baseUrl/api/auth/$path")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (resp.isSuccessful) {
                val obj = runCatching { JSONObject(body) }.getOrElse { throw WrongServerException() }
                val token = obj.optString("token", "")
                val userObj = obj.optJSONObject("user")
                if (token.isBlank() || userObj == null) {
                    return Result.failure(
                        IllegalStateException("Некорректный ответ сервера авторизации")
                    )
                }
                val user = parseUserFromJson(userObj)
                persistSession(token, user)
                return Result.success(user)
            }
            // Ошибочный код: 4xx/5xx с валидным JSON {"error":...} — ответ самого сервера.
            // Любой другой ответ (HTML старой страницы и т.п.) — чужой сервер.
            val serverError = runCatching { JSONObject(body).optString("error", "") }.getOrNull()
            if (serverError == null) throw WrongServerException()
            return Result.failure(IllegalStateException(httpErrorToMessage(resp.code, serverError)))
        }
    }

    private fun httpErrorToMessage(code: Int, serverError: String): String = when (code) {
        400 -> serverError.ifBlank { "Проверьте данные: email и пароль (минимум 8 символов)." }
        401 -> "Неверный email или пароль."
        409 -> serverError.ifBlank { "Пользователь с таким email уже зарегистрирован." }
        429 -> "Слишком много попыток. Подождите минуту и повторите."
        else -> serverError.ifBlank { "Сервер авторизации вернул ошибку ($code)." }
    }

    private fun persistSession(token: String, user: AuthUser) {
        prefs.edit()
            .putString("auth_token", token)
            .putString("auth_user_json", JSONObject()
                .put("id", user.id)
                .put("email", user.email)
                .put("username", user.username)
                .put("phone", user.phone)
                .put("createdAt", user.createdAt)
                .toString())
            .apply()
    }

    private fun parseUserJson(raw: String): AuthUser? =
        runCatching { parseUserFromJson(JSONObject(raw)) }.getOrNull()

    private fun parseUserFromJson(obj: JSONObject): AuthUser = AuthUser(
        id = obj.optLong("id", 0L),
        email = obj.optString("email", ""),
        username = obj.optString("username", ""),
        phone = obj.optString("phone", ""),
        createdAt = obj.optString("createdAt", "")
    )
}