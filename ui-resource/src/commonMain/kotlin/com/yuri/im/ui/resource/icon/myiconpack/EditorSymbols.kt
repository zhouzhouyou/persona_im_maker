package com.yuri.im.ui.resource.icon.myiconpack

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import com.yuri.im.ui.resource.icon.MyIconPack

// Google Material Symbols Outlined, 24px (Apache 2.0). SVG viewBox is 0 -960 960 960.
private fun symbol(name: String, path: String) = ImageVector.Builder(
    name, 24.dp, 24.dp, 960f, 960f,
).apply {
    group(translationY = 960f) {
        addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
    }
}.build()

private val home by lazy { symbol("home", "M240-200h120v-240h240v240h120v-360L480-740 240-560v360Zm-80 80v-480l320-240 320 240v480H520v-240h-80v240H160Zm320-350Z") }
private val copy by lazy { symbol("content_copy", "M360-240q-33 0-56.5-23.5T280-320v-480q0-33 23.5-56.5T360-880h360q33 0 56.5 23.5T800-800v480q0 33-23.5 56.5T720-240H360Zm0-80h360v-480H360v480ZM200-80q-33 0-56.5-23.5T120-160v-560h80v560h440v80H200Zm160-240v-480 480Z") }
private val image by lazy { symbol("image", "M200-120q-33 0-56.5-23.5T120-200v-560q0-33 23.5-56.5T200-840h560q33 0 56.5 23.5T840-760v560q0 33-23.5 56.5T760-120H200Zm0-80h560v-560H200v560Zm40-80h480L570-480 450-320l-90-120-120 160Zm-40 80v-560 560Z") }
private val back by lazy { symbol("arrow_back", "m313-440 224 224-57 56-320-320 320-320 57 56-224 224h487v80H313Z") }

val MyIconPack.Home get() = home
val MyIconPack.Copy get() = copy
val MyIconPack.Image get() = image
val MyIconPack.Back get() = back

private val search by lazy { symbol("search", "M784-120 532-372q-30 24-69 38t-83 14q-109 0-184.5-75.5T120-580q0-109 75.5-184.5T380-840q109 0 184.5 75.5T640-580q0 44-14 83t-38 69l252 252-56 56ZM380-400q75 0 127.5-52.5T560-580q0-75-52.5-127.5T380-760q-75 0-127.5 52.5T200-580q0 75 52.5 127.5T380-400Z") }
private val up by lazy { symbol("expand_less", "M296-296 240-352 480-592 720-352 664-296 480-480Z") }
private val down by lazy { symbol("expand_more", "M480-344 240-584 296-640 480-456 664-640 720-584Z") }
val MyIconPack.Search get() = search
val MyIconPack.ExpandLess get() = up
val MyIconPack.ExpandMore get() = down

private val undo by lazy { symbol("undo", "M280-200v-80h284q63 0 109.5-40T720-420q0-60-46.5-100T564-560H312l104 104-56 56-200-200 200-200 56 56-104 104h252q97 0 166.5 63T800-420q0 94-69.5 157T564-200H280Z") }
private val redo by lazy { symbol("redo", "M396-200q-97 0-166.5-63T160-420q0-94 69.5-157T396-640h252L544-744l56-56 200 200-200 200-56-56 104-104H396q-63 0-109.5 40T240-420q0 60 46.5 100T396-280h284v80H396Z") }
val MyIconPack.Undo get() = undo
val MyIconPack.Redo get() = redo

private val toTop by lazy { symbol("vertical_align_top", "M160-800h640v80H160v-80Zm280 640v-328L336-384l-56-56 200-200 200 200-56 56-104-104v328h-80Z") }
private val toBottom by lazy { symbol("vertical_align_bottom", "M160-240h640v80H160v-80Zm320-80L280-520l56-56 104 104v-328h80v328l104-104 56 56-200 200Z") }
val MyIconPack.ToTop get() = toTop
val MyIconPack.ToBottom get() = toBottom
