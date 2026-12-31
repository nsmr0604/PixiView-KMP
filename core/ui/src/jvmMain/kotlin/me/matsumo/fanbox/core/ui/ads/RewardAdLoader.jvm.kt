package me.matsumo.fanbox.core.ui.ads

import androidx.compose.runtime.Composable

/** デスクトップでは報酬型広告の表示先がないため、ホストを返さない。 */
@Composable
actual fun currentRewardHost(): RewardHost? = null
