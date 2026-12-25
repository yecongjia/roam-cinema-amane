package com.roamcinema.app.data

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 连接家里两台服务的配置：Amane 只提供片单与资料，Emby 负责全部播片请求。
 * toString 刻意脱敏，避免异常或调试输出把凭据带进日志。
 */
@Serializable
data class ConnectionSettings(
    val amaneBaseUrl: String = "http://192.0.2.2:18000",
    val amaneToken: String = "",
    val embyBaseUrl: String = "http://192.0.2.2:8096",
    val embyUsername: String = "",
    val embyPassword: String = "",
) {
    fun normalizedOrThrow(): ConnectionSettings {
        val amaneAddress = amaneBaseUrl.trim().let { if ("://" in it) it else "http://$it" }
        val amane = amaneAddress.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Amane 地址格式不正确，例如 http://192.0.2.2:18000")
        require(amane.scheme == "http" || amane.scheme == "https") { "Amane 地址只支持 http 或 https。" }
        require(amane.encodedPath == "/" && amane.query == null && amane.fragment == null) {
            "请填写 Amane 根地址，不要带 /api、查询参数或 #。"
        }
        require(amane.username.isEmpty() && amane.password.isEmpty()) { "请不要把账号或 Token 写进 Amane 地址。" }
        val amaneRoot = amane.newBuilder().encodedPath("/").query(null).fragment(null).build().toString()

        val token = amaneToken.trim()
        require(token.isNotEmpty()) { "请填写 Amane API Token。" }
        require(token.none { it == '\r' || it == '\n' || it.isISOControl() }) { "Amane API Token 中包含无效字符。" }

        val embyInput = embyBaseUrl.trim().let { if ("://" in it) it else "http://$it" }
        val emby = embyInput.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Emby 地址格式不正确，例如 http://192.0.2.2:8096")
        require(emby.scheme == "http" || emby.scheme == "https") { "Emby 地址只支持 http 或 https。" }
        require(emby.username.isEmpty() && emby.password.isEmpty()) { "请不要把 Emby 账号或密码写进地址。" }
        val rawPath = emby.encodedPath.trimEnd('/')
        // 可以直接粘贴 Emby 网页入口；手机上的 localhost 是手机自己，界面只展示文档用的示例地址。
        val apiPath = when {
            rawPath.isEmpty() && emby.query == null && emby.fragment == null -> "/emby"
            rawPath == "/web" || rawPath == "/web/index.html" -> "/emby"
            rawPath == "/emby" -> {
                require(emby.query == null && emby.fragment == null) { "Emby 地址请只填服务根地址，不要带查询参数或 #。" }
                "/emby"
            }
            else -> throw IllegalArgumentException("Emby 地址请填 http://主机:8096，或带 /emby 的服务地址。")
        }
        val embyApi = emby.newBuilder().encodedPath(apiPath).query(null).fragment(null).build().toString().trimEnd('/')

        val username = embyUsername.trim()
        require(username.isNotEmpty()) { "请填写 Emby 用户名。" }
        require(username.none(Char::isISOControl)) { "Emby 用户名中包含无效字符。" }
        require(embyPassword.isNotEmpty()) { "请填写 Emby 密码。" }
        require(embyPassword.none { it == '\r' || it == '\n' || it.isISOControl() }) { "Emby 密码中包含无效字符。" }

        return copy(
            amaneBaseUrl = amaneRoot,
            amaneToken = token,
            embyBaseUrl = embyApi,
            embyUsername = username,
        )
    }

    override fun toString(): String =
        "ConnectionSettings(amaneBaseUrl=$amaneBaseUrl, embyBaseUrl=$embyBaseUrl, credentials=<redacted>)"
}
