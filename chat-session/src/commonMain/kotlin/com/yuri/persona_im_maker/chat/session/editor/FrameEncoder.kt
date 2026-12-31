package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.ui.graphics.ImageBitmap

internal expect fun ImageBitmap.compressFrame(video: Boolean): ByteArray
