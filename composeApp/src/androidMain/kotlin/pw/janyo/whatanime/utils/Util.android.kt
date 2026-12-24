package pw.janyo.whatanime.utils

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.PlatformContext
import org.koin.java.KoinJavaComponent
import pw.janyo.whatanime.base.appName

actual fun isOnline(): Boolean {
    val connectivityManager =
        KoinJavaComponent.get<ConnectivityManager>(ConnectivityManager::class.java)
    val network = connectivityManager.activeNetwork ?: return false
    return connectivityManager.getNetworkCapabilities(network)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

actual suspend fun copyToClipboard(context: PlatformContext, text: String) {
    val clipboardManager =
        KoinJavaComponent.get<ClipboardManager>(ClipboardManager::class.java)
    val clipData = ClipData.newPlainText(appName, text)
    clipboardManager.setPrimaryClip(clipData)
}

actual suspend fun showSharePanel(context: PlatformContext, shareText: String) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_TEXT, shareText)
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(shareIntent, ""))
}