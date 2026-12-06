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
    val emailVerified: Boolean = false,
    val createdAt: String = ""
)

/**
 * Клиент аутентификации v2.
 * Новый флоу: код на почту → пароль → вход по email/телефону.
 */
class AuthRepository(context: Context) {

    companion object {
        const val BASE_URL = "https://vibemusic-auth-production.up.railway.app"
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

    private var cachedBaseUrl: String? = null

    private fun resolveBaseUrl(): String {
        cachedBaseUrl?.let { return it }
        val cached = prefs.getString("auth_base_url", null)
        if (!cached.isNullOrBlank()) { cachedBaseUrl = cached; return cached }
        val resolved = runCatching {
            val req = Request.Builder().url("$BASE_URL/api/health").get().build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                val obj = runCatching { JSONObject(body) }.getOrNull()
                if (resp.isSuccessful && obj?.optString("service", "")?.contains("vibemusic-auth") == true) BASE_URL
                else FALLBACK_URL
            }
        }.getOrElse { FALLBACK_URL }
        if (resolved == BASE_URL) { prefs.edit().putString("auth_base_url", BASE_URL).apply(); cachedBaseUrl = BASE_URL }
        return resolved
    }

    val currentUser: AuthUser?
        get() {
            if (!isLoggedIn) return null
            return prefs.getString("auth_user_json", null)?.let { parseUserJson(it) }
        }

    // ─── Регистрация (3 шага) ───

    /** Шаг 1: отправить код на почту */
    suspend fun sendVerificationCode(email: String): Result<String> =
        authPost("send-code", JSONObject().put("email", email.trim()).toString())

    /** Шаг 2: подтвердить код */
    suspend fun verifyCode(email: String, code: String): Result<String> =
        authPost("verify-code", JSONObject()
            .put("email", email.trim())
            .put("code", code.trim())
            .toString())

    /** Шаг 3: завершить регистрацию (пароль) */
    suspend fun completeRegistration(email: String, password: String): Result<AuthUser> =
        authPostAndParse("complete-registration", JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .toString())

    // ─── Вход ───

    /** Вход по паролю (email или телефон) */
    suspend fun login(login: String, password: String): Result<AuthUser> =
        authPostAndParse("login", JSONObject()
            .put("login", login.trim())
            .put("password", password)
            .toString())

    /** Отправить код для входа (по email или телефону) */
    suspend fun sendLoginCode(login: String): Result<String> =
        authPost("send-code-login", JSONObject().put("login", login.trim()).toString())

    /** Вход по коду */
    suspend fun loginWithCode(login: String, code: String): Result<AuthUser> =
        authPostAndParse("login-with-code", JSONObject()
            .put("login", login.trim())
            .put("code", code.trim())
            .toString())

    // ─── Профиль ───

    /** Добавить/обновить телефон */
    suspend fun updatePhone(phone: String): Result<AuthUser> =
        authPut("profile/phone", JSONObject().put("phone", phone).toString())

    /** Обновить имя */
    suspend fun updateUsername(username: String): Result<AuthUser> =
        authPut("profile/username", JSONObject().put("username", username.trim()).toString())

    // ─── Сессия ───

    suspend fun restoreSession(): AuthUser? = withContext(Dispatchers.IO) {
        val token = prefs.getString("auth_token", null)
        if (token.isNullOrBlank()) return@withContext null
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
                    resp.code == 401 -> { logout(); null }
                    else -> currentUser
                }
            }
        } catch (_: Throwable) { currentUser }
    }

    fun logout() {
        cachedBaseUrl = null
        prefs.edit().remove("auth_token").remove("auth_user_json").apply()
    }

    // ─── Приватные методы ───

    private suspend fun authPost(path: String, bodyJson: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val result = postInternal(path, bodyJson, resolveBaseUrl())
                result.map { json -> json.optString("message", "OK") }
            } catch (_: IOException) {
                Result.failure(IllegalStateException("Нет связи с сервером. Проверьте интернет."))
            } catch (_: Throwable) {
                Result.failure(IllegalStateException("Ошибка. Попробуйте ещё раз."))
            }
        }

    private suspend fun authPostAndParse(path: String, bodyJson: String): Result<AuthUser> =
        withContext(Dispatchers.IO) {
            try {
                val result = postInternal(path, bodyJson, resolveBaseUrl())
                result.fold(
                    onSuccess = { json ->
                        try {
                            val token = json.optString("token", "")
                            val userObj = json.optJSONObject("user") ?: return@fold Result.failure(IllegalStateException("Ошибка сервера"))
                            val user = parseUserFromJson(userObj) ?: return@fold Result.failure(IllegalStateException("Ошибка сервера"))
                            if (token.isBlank()) return@fold Result.failure(IllegalStateException("Ошибка сервера"))
                            persistSession(token, user)
                            Result.success(user)
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    },
                    onFailure = { Result.failure(it) }
                )
            } catch (e: IOException) {
                Result.failure(IllegalStateException("Нет связи с сервером. Проверьте интернет."))
            } catch (e: Throwable) {
                Result.failure(IllegalStateException("Ошибка. Попробуйте ещё раз."))
            }
        }

    private suspend fun authPut(path: String, bodyJson: String): Result<AuthUser> =
        withContext(Dispatchers.IO) {
            try {
                val token = getToken() ?: return@withContext Result.failure(IllegalStateException("Не авторизован."))
                val url = "${resolveBaseUrl()}/api/auth/$path"
                val req = Request.Builder()
                    .url(url)
                    .put(bodyJson.toRequestBody("application/json".toMediaType()))
                    .header("Authorization", "Bearer $token")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string() ?: ""
                    if (resp.isSuccessful) {
                        val obj = JSONObject(body)
                        val user = parseUserFromJson(obj.optJSONObject("user") ?: return@use Result.failure(IllegalStateException("Ошибка сервера")))
                        updateSessionUser(user)
                        Result.success(user)
                    } else {
                        val err = runCatching { JSONObject(body).optString("error", "") }.getOrNull() ?: "Ошибка (${resp.code})"
                        Result.failure(IllegalStateException(err))
                    }
                }
            } catch (_: IOException) {
                Result.failure(IllegalStateException("Нет связи с сервером."))
            }
        }

    private fun postInternal(path: String, bodyJson: String, baseUrl: String): Result<JSONObject> {
        val req = Request.Builder()
            .url("$baseUrl/api/auth/$path")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (resp.isSuccessful) {
                val obj = runCatching { JSONObject(body) }.getOrNull()
                if (obj == null) return Result.failure(IllegalStateException("Ошибка сервера"))
                return Result.success(obj)
            }
            val serverError = runCatching { JSONObject(body).optString("error", "") }.getOrNull()
            return Result.failure(IllegalStateException(serverError ?: httpErrorToMessage(resp.code, "")))
        }
    }

    private fun httpErrorToMessage(code: Int, serverError: String): String = when (code) {
        400 -> serverError.ifBlank { "Проверьте введённые данные." }
        401 -> "Неверный email/телефон или пароль."
        404 -> "Аккаунт не найден."
        409 -> "Пользователь с таким email уже зарегистрирован."
        429 -> "Слишком много попыток. Подождите минуту."
        else -> serverError.ifBlank { "Ошибка сервера ($code)." }
    }

    private fun persistSession(token: String, user: AuthUser) {
        prefs.edit()
            .putString("auth_token", token)
            .putString("auth_user_json", userToJson(user).toString())
            .apply()
    }

    private fun updateSessionUser(user: AuthUser) {
        val token = prefs.getString("auth_token", null) ?: return
        persistSession(token, user)
    }

    private fun userToJson(user: AuthUser): JSONObject = JSONObject()
        .put("id", user.id)
        .put("email", user.email)
        .put("username", user.username)
        .put("phone", user.phone)
        .put("emailVerified", user.emailVerified)
        .put("createdAt", user.createdAt)

    private fun parseUserJson(raw: String): AuthUser? =
        runCatching { parseUserFromJson(JSONObject(raw)) }.getOrNull()

    private fun parseUserFromJson(obj: JSONObject): AuthUser = AuthUser(
        id = obj.optLong("id", 0L),
        email = obj.optString("email", ""),
        username = obj.optString("username", ""),
        phone = obj.optString("phone", ""),
        emailVerified = obj.optBoolean("emailVerified", false),
        createdAt = obj.optString("createdAt", "")
    )
}
