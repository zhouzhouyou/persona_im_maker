package com.yuri.persona_im_maker.chat.session.editor.ui

internal fun exportMime(extension: String) = when (extension) {
    "png" -> "image/png"
    "mov" -> "video/quicktime"
    "json" -> "application/json"
    else -> "application/zip"
}
