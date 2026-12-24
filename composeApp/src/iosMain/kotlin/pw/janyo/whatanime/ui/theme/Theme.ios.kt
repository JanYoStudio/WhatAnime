package pw.janyo.whatanime.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

@Composable
actual fun getColorScheme(): ColorScheme {
    val mode by Theme.nightMode.collectAsState()
    val style = when (mode) {
        NightMode.ON -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
        NightMode.OFF -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
        NightMode.AUTO, NightMode.MATERIAL_YOU -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
    }
    SideEffect {
        UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().forEach { scene ->
            scene.windows.filterIsInstance<UIWindow>().forEach { window ->
                if (window.overrideUserInterfaceStyle != style) window.overrideUserInterfaceStyle = style
            }
        }
    }
    return when (mode) {
        NightMode.ON -> DarkColorScheme
        NightMode.OFF -> LightColorScheme
        else -> if (isSystemInDarkTheme()) DarkColorScheme else LightColorScheme
    }
}
