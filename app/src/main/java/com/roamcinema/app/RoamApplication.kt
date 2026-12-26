package com.roamcinema.app

import android.app.Application
import android.provider.Settings
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.roamcinema.app.data.AmaneApi
import com.roamcinema.app.data.AssetUrls
import com.roamcinema.app.data.CatalogStore
import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.data.CredentialStore
import com.roamcinema.app.data.EmbyApi
import com.roamcinema.app.data.LocalPreferences
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.TimeUnit

class RoamApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /** 让 Compose 的 AsyncImage 与容器共用同一个带同源鉴权的加载器。 */
    override fun newImageLoader(): ImageLoader = container.imageLoader
}

/** ViewModel 在读取已保存的设置或保存新设置后更新；只存在进程内，不落盘。 */
class ActiveConnection {
    @Volatile
    var value: ConnectionSettings? = null
}

/** 给同源的 Amane 图片请求附加 Bearer；外站图片和任何跨源地址绝不带 Token。 */
private class AmaneImageAuthInterceptor(private val active: ActiveConnection) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val config = active.value
        if (config == null || !AssetUrls.isSameOrigin(original.url.toString(), config)) {
            return chain.proceed(original)
        }
        return chain.proceed(
            original.newBuilder()
                .header("Authorization", "Bearer ${config.amaneToken}")
                .build(),
        )
    }
}

class AppContainer(application: Application) {
    val json: Json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    // API 不跟随重定向：Bearer 只送往用户配置的 Amane 根地址；服务端意外重定向时直接报错。
    private val apiClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    private val embyClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    val api: AmaneApi = AmaneApi(apiClient, json)
    val embyApi: EmbyApi = EmbyApi(embyClient, json)
    val deviceId: String = Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf { it.isNotBlank() }?.let { "roam-$it" } ?: "roam-cinema-android"
    val credentials: CredentialStore = CredentialStore(application)
    val preferences: LocalPreferences = LocalPreferences(application)
    val catalog: CatalogStore = CatalogStore(application)
    val activeConnection: ActiveConnection = ActiveConnection()

    private val imageClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .addInterceptor(AmaneImageAuthInterceptor(activeConnection))
        .build()

    val imageLoader: ImageLoader = ImageLoader.Builder(application)
        .okHttpClient(imageClient)
        .crossfade(false)
        .build()
}
