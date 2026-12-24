package pw.janyo.whatanime.ui.theme

import androidx.compose.animation.*
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset

internal object Motion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val StandardDecelerate = CubicBezierEasing(0f, 0f, 0f, 1f)

    const val QuickDuration = 150
    const val StandardDuration = 220
    const val EmphasizedDuration = 300

    fun <T> quickTween() = tween<T>(QuickDuration, easing = StandardEasing)
    fun <T> standardTween() = tween<T>(StandardDuration, easing = StandardEasing)
    fun <T> emphasizedTween() = tween<T>(EmphasizedDuration, easing = EmphasizedDecelerate)

    fun fadeTransform() = ContentTransform(
        fadeIn(quickTween()), fadeOut(quickTween()),
        sizeTransform = SizeTransform { _, _ -> quickTween() },
    )

    fun subtleVerticalTransform() = ContentTransform(
        fadeIn(standardTween()) + slideInVertically(standardTween()) { it / 24 },
        fadeOut(quickTween()) + slideOutVertically(quickTween()) { -it / 32 },
        sizeTransform = null,
    )

    fun iconSwapTransform() = ContentTransform(
        fadeIn(quickTween()) + scaleIn(standardTween(), initialScale = 0.75f),
        fadeOut(quickTween()) + scaleOut(quickTween(), targetScale = 0.75f),
        sizeTransform = null,
    )

    fun expandVerticalEnter() =
        expandVertically(standardTween(), expandFrom = Alignment.Top) + fadeIn(quickTween())

    fun shrinkVerticalExit() =
        shrinkVertically(quickTween(), shrinkTowards = Alignment.Top) + fadeOut(quickTween())

    fun listPlacementSpec() = standardTween<IntOffset>()
}
