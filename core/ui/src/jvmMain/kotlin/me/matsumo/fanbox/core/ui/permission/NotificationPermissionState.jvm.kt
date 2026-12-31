package me.matsumo.fanbox.core.ui.permission

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** デスクトップでは通知の許可を要求する先がないため、常に許可済みとして扱う。 */
@Composable
actual fun rememberNotificationPermissionState(referrer: String): NotificationPermissionState = remember(referrer) {
    DesktopNotificationPermissionState()
}

private class DesktopNotificationPermissionState : NotificationPermissionState {
    override val isGranted: Boolean = true

    override suspend fun reportPromptShown() = Unit

    override fun request() = Unit
}
