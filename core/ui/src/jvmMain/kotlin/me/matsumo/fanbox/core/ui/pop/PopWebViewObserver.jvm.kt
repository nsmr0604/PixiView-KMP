package me.matsumo.fanbox.core.ui.pop

import com.multiplatform.webview.web.NativeWebView

/** デスクトップでは PoP の観測スクリプトを注入しない。 */
actual fun attachPopWebViewObserver(
    webView: NativeWebView,
    onMessage: (String) -> Unit,
): PopWebViewObserverHandle = object : PopWebViewObserverHandle {
    override fun detach() = Unit
}
