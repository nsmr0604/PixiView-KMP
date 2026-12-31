package me.matsumo.fanbox.feature.post.gif

import coil3.decode.Decoder

/** デスクトップでは GIF をアニメーション再生しないため、専用のデコーダーを指定しない。 */
internal actual val gifDecoderFactory: Decoder.Factory? = null
