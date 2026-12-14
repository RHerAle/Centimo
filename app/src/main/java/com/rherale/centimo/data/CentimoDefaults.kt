package com.rherale.centimo.data

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

// ponytail: single shared OkHttpClient pool + Json codec instead of 5 redundant pools/instances
object CentimoHttp {
    val base: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    fun withTimeouts(
        connectSec: Long = 30,
        readSec: Long = 90,
        writeSec: Long = 90,
        followRedirects: Boolean = true
    ): OkHttpClient = base.newBuilder()
        .connectTimeout(connectSec, TimeUnit.SECONDS)
        .readTimeout(readSec, TimeUnit.SECONDS)
        .writeTimeout(writeSec, TimeUnit.SECONDS)
        .followRedirects(followRedirects)
        .followSslRedirects(followRedirects)
        .build()
}

val CentimoJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
