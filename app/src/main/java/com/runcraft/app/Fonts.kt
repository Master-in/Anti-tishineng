package com.runcraft.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 鸿蒙字体 HarmonyOS Sans SC：Regular / Medium / Bold 三个字重（res/font 下）。 */
val HarmonyFontFamily = FontFamily(
    Font(R.font.harmonyos_sans_sc_regular, FontWeight.Normal),
    Font(R.font.harmonyos_sans_sc_medium, FontWeight.Medium),
    Font(R.font.harmonyos_sans_sc_bold, FontWeight.Bold),
)

/**
 * 把 Miuix 的 14 个文字样式全部换成鸿蒙字体，再套一层 MiuixTheme。
 * Miuix 的 Text / TextField / Button / TextButton 默认都取这里的 textStyles。
 */
@Composable
fun HarmonyMiuixTheme(content: @Composable () -> Unit) {
    MiuixTheme {
        val b = MiuixTheme.textStyles
        val ts = b.copy(
            main = b.main.copy(fontFamily = HarmonyFontFamily),
            paragraph = b.paragraph.copy(fontFamily = HarmonyFontFamily),
            body1 = b.body1.copy(fontFamily = HarmonyFontFamily),
            body2 = b.body2.copy(fontFamily = HarmonyFontFamily),
            button = b.button.copy(fontFamily = HarmonyFontFamily),
            footnote1 = b.footnote1.copy(fontFamily = HarmonyFontFamily),
            footnote2 = b.footnote2.copy(fontFamily = HarmonyFontFamily),
            headline1 = b.headline1.copy(fontFamily = HarmonyFontFamily),
            headline2 = b.headline2.copy(fontFamily = HarmonyFontFamily),
            subtitle = b.subtitle.copy(fontFamily = HarmonyFontFamily),
            title1 = b.title1.copy(fontFamily = HarmonyFontFamily),
            title2 = b.title2.copy(fontFamily = HarmonyFontFamily),
            title3 = b.title3.copy(fontFamily = HarmonyFontFamily),
            title4 = b.title4.copy(fontFamily = HarmonyFontFamily),
        )
        MiuixTheme(textStyles = ts) { content() }
    }
}
