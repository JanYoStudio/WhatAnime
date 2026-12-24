package pw.janyo.whatanime.module

import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinClientEngineConfig
import platform.UIKit.UIDevice
import pw.janyo.whatanime.base.appVersionName

actual fun httpClientEngine(): HttpClientEngineFactory<HttpClientEngineConfig> = Darwin
actual fun httpClientEngineConfig(config: HttpClientEngineConfig) {
    (config as DarwinClientEngineConfig).apply {
        configureRequest { setTimeoutInterval(40.0) }
        configureSession {
            timeoutIntervalForRequest = 40.0
            timeoutIntervalForResource = 120.0
        }
    }
}

actual fun userAgent(): String {
    val device = UIDevice.currentDevice
    return "WhatAnime/${appVersionName()} (${device.model}; ${device.systemName} ${device.systemVersion})"
}
