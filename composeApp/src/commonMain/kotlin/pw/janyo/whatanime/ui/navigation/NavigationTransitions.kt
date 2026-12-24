package pw.janyo.whatanime.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import pw.janyo.whatanime.ui.theme.Motion

// 预测性返回会按手势进度定位转场，所有分量都使用有限时长的补间。
internal fun pageEnter(): EnterTransition =
    slideInHorizontally(Motion.emphasizedTween()) { it / 4 } +
        fadeIn(tween(Motion.StandardDuration, easing = Motion.StandardDecelerate)) +
        scaleIn(Motion.emphasizedTween(), initialScale = 0.97f)

internal fun pageExit(): ExitTransition =
    slideOutHorizontally(tween(260, easing = Motion.EmphasizedDecelerate)) { -it / 6 } +
        fadeOut(tween(180, easing = Motion.StandardEasing)) +
        scaleOut(tween(260, easing = Motion.EmphasizedDecelerate), targetScale = 0.96f)

internal fun pagePopEnter(): EnterTransition =
    slideInHorizontally(tween(260, easing = Motion.EmphasizedDecelerate)) { -it / 6 } +
        fadeIn(tween(200, easing = Motion.StandardDecelerate)) +
        scaleIn(tween(260, easing = Motion.EmphasizedDecelerate), initialScale = 0.96f)

internal fun pagePopExit(): ExitTransition =
    slideOutHorizontally(tween(280, easing = Motion.EmphasizedDecelerate)) { it / 4 } +
        fadeOut(Motion.standardTween()) +
        scaleOut(tween(280, easing = Motion.EmphasizedDecelerate), targetScale = 0.96f)
