package com.samuschat.data.api

import com.samuschat.BuildConfig
import com.samuschat.util.Constants
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

object RetrofitClient {
    fun create(tokens: com.samuschat.util.TokenManager): ApiService {
        val logging = HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }
        val base = OkHttpClient.Builder().authenticator(SessionAuthenticator(Constants.BASE_URL,
                { kotlinx.coroutines.runBlocking { tokens.session.first() } },
                { previous, token -> kotlinx.coroutines.runBlocking { tokens.renewSession(previous, token) } }
            )).addInterceptor(logging).connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        val control = base.newBuilder().dispatcher(okhttp3.Dispatcher()).connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS).build()
        val uploads = base.newBuilder().dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 1; maxRequests = 1 })
            .callTimeout(180, TimeUnit.SECONDS).addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(request.newBuilder().method(request.method, request.body?.let { CallAwareUploadBody(it) }).build())
            }.build()
        return Retrofit.Builder().baseUrl(Constants.BASE_URL)
            .callFactory { request ->
                val path = request.url.encodedPath
                when {
                    request.body?.contentType()?.type == "multipart" -> uploads.newCall(request)
                    path.startsWith("/api/calls") || Regex("/api/channels/[0-9]+/call(?:/.*)?").matches(path) -> control.newCall(request)
                    else -> base.newCall(request)
                }
            }
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    }
}
