package me.matsumo.fanbox.core.ui.ads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// デスクトップでは広告を扱わないため、常に無効のスタブ。
class InterstitialAdStateImpl : InterstitialAdState {
    override fun load() {
        // not implemented
    }

    override suspend fun show(): InterstitialAdShowResult = InterstitialAdShowResult.Disabled
}

@Composable
actual fun rememberInterstitialAdState(adUnitId: String, enable: Boolean): InterstitialAdState = remember {
    InterstitialAdStateImpl()
}
