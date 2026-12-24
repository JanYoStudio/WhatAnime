package pw.janyo.whatanime.utils

import coil3.PlatformContext
import kotlinx.cinterop.*
import multiplatform.network.cmptoast.ToastDuration
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.getString
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGRectMake
import platform.SystemConfiguration.*
import platform.UIKit.*
import platform.posix.AF_INET
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import whatanime.composeapp.generated.resources.Res
import whatanime.composeapp.generated.resources.hint_unknown_error

@OptIn(ExperimentalForeignApi::class)
actual fun isOnline(): Boolean = memScoped {
    val address = alloc<sockaddr_in>().apply {
        sin_len = sizeOf<sockaddr_in>().toUByte()
        sin_family = AF_INET.toUByte()
        sin_port = 0u
        sin_addr.s_addr = 0u
        for (i in 0 until 8) sin_zero[i] = 0
    }
    val reachability = SCNetworkReachabilityCreateWithAddress(null, address.ptr.reinterpret<sockaddr>())
        ?: return@memScoped false
    try {
        val flags = alloc<UIntVar>()
        if (!SCNetworkReachabilityGetFlags(reachability, flags.ptr)) return@memScoped false
        fun has(flag: UInt) = (flags.value and flag) != 0u
        val reachable = has(kSCNetworkReachabilityFlagsReachable.toUInt())
        val needsConnection = has(kSCNetworkReachabilityFlagsConnectionRequired.toUInt())
        val withoutUserInteraction = (has(kSCNetworkReachabilityFlagsConnectionOnDemand.toUInt()) ||
            has(kSCNetworkReachabilityFlagsConnectionOnTraffic.toUInt())) &&
            !has(kSCNetworkReachabilityFlagsInterventionRequired.toUInt())
        reachable && (!needsConnection || withoutUserInteraction)
    } finally {
        CFRelease(reachability)
    }
}

actual suspend fun copyToClipboard(context: PlatformContext, text: String) {
    UIPasteboard.generalPasteboard.string = text
}

@OptIn(ExperimentalForeignApi::class)
actual suspend fun showSharePanel(context: PlatformContext, shareText: String) {
    val root = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
        .filter { it.activationState == UISceneActivationStateForegroundActive ||
            it.activationState == UISceneActivationStateForegroundInactive }
        .sortedByDescending { it.activationState == UISceneActivationStateForegroundActive }
        .firstNotNullOfOrNull { scene ->
            (scene.keyWindow ?: scene.windows.filterIsInstance<UIWindow>().firstOrNull())?.rootViewController
        }
    if (root == null) {
        showToast(getString(Res.string.hint_unknown_error), duration = ToastDuration.Long)
        return
    }
    val presenter = generateSequence(root) { it.presentedViewController }.last()
    val controller = UIActivityViewController(activityItems = listOf(shareText), applicationActivities = null)
    controller.popoverPresentationController?.apply {
        sourceView = presenter.view
        sourceRect = presenter.view.bounds.useContents {
            CGRectMake(size.width / 2.0, size.height / 2.0, 0.0, 0.0)
        }
        permittedArrowDirections = 0uL
    }
    presenter.presentViewController(controller, animated = true, completion = null)
}
