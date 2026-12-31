package me.matsumo.fanbox

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.matsumo.fanbox.core.model.Destination
import me.matsumo.fanbox.core.ui.navigation.PixiViewNavigator

@Composable
actual fun HandleDeepLink(
    onDeepLink: (Destination) -> Unit,
    onNotification: (Destination) -> Unit,
    onOpenLibraryMessage: () -> Unit,
) {
    // do nothing
}

@Composable
internal actual fun DownloadFailureDialog(navigator: PixiViewNavigator, modifier: Modifier) {
    // デスクトップでは外部フォルダの選択に伴う iOS の案内を表示しない。
}

internal actual fun onNotificationLogout() = Unit
