package me.matsumo.fanbox.core.ui.di

import me.matsumo.fanbox.core.ui.ads.RewardAdBridge
import me.matsumo.fanbox.core.ui.ads.RewardAdLoader
import me.matsumo.fanbox.core.ui.ads.RewardHost
import me.matsumo.fanbox.core.ui.extensition.NavigatorExtension
import me.matsumo.fanbox.core.ui.extensition.NavigatorExtensionImpl
import me.matsumo.fanbox.core.ui.extensition.ToastExtension
import me.matsumo.fanbox.core.ui.extensition.ToastExtensionImpl
import org.koin.core.module.Module
import org.koin.dsl.module

actual val uiSubModule: Module = module {

    single<NavigatorExtension> {
        NavigatorExtensionImpl()
    }

    single<ToastExtension> {
        ToastExtensionImpl()
    }

    // デスクトップでは報酬型広告を扱わないため、常に失敗を返すブリッジで登録する。
    single<RewardAdLoader> {
        RewardAdLoader(
            bridge = DesktopRewardAdBridge,
            unitId = "",
        )
    }
}

private object DesktopRewardAdBridge : RewardAdBridge {
    override fun load(
        unitId: String,
        loaded: () -> Unit,
        failed: () -> Unit,
    ) = failed()

    override fun present(
        host: RewardHost,
        earned: () -> Unit,
        dismissed: () -> Unit,
        failed: () -> Unit,
    ) = failed()

    override fun discard() = Unit
}
