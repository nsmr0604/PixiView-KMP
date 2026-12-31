package me.matsumo.fanbox.core.logs.logger

import android.content.Context
import kotlinx.serialization.json.JsonObject
import me.matsumo.fanbox.core.model.Setting

// 非公式ビルドでは診断ログを Firebase（Analytics / Crashlytics）へ送信しない。
// 元の実装はコメントアウトして残しており、戻す場合はコメントを外す。
// （iOS 側の LogSenderImpl はもともと no-op 実装）
@Suppress("unused", "UNUSED_PARAMETER")
class LogSenderImpl(context: Context) : LogSender {

    // private val analytics = FirebaseAnalytics.getInstance(context)

    override fun init(setting: Setting) {
        // Firebase.crashlytics.setCustomKeys {
        //     for ((name, value) in setting.crashReportKeys()) {
        //         addKey(name, value)
        //     }
        // }
    }

    override fun updateProperties(setting: Setting) {
        // analytics.setUserId(setting.pixiViewId)
        // for ((name, value) in setting.analyticsUserProperties()) {
        //     analytics.setUserProperty(name, value)
        // }
    }

    override fun sendLog(log: JsonObject) {
        // val event = log.prepareAnalyticsEvent()
        //
        // analytics.logEvent(event.name) {
        //     for ((name, value) in event.parameters) {
        //         addParameter(name, value)
        //     }
        // }
    }
}
