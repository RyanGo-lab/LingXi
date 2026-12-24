package app.lingxi

import kotlin.math.*

// Centres from the middle of the usable stage, measured in the same units as width.
internal data class DiscLayout(
    val diameter: Float, val recordX: Float, val recordY: Float,
    val jacketX: Float, val jacketY: Float
) {
    val sleeve get() = diameter * .70f
    val water get() = max(recordY + diameter * .5f, jacketY + sleeve * .54f) + diameter * .042f
}

internal fun discLayout(width: Float, height: Float): DiscLayout {
    // Fold from a diagonal arrangement to a horizontal one without hiding the label.
    val angle = (1.54f - width / height.coerceAtLeast(1f)).coerceIn(0f, 1f) * 1.34f
    val x = .36f + .37f * cos(angle)
    val y = .70f * sin(angle)
    val spanX = x + .89f
    val spanY = max(1f, y + .89f)
    val d = minOf(width * .92f / spanX, height * .94f / (spanY + .19f), 550f).coerceAtLeast(0f)
    val cx = (spanX - 1f) * .5f * d
    val cy = (1f - spanY - .15f) * .5f * d
    return DiscLayout(d, cx, cy, cx - x * d, cy + y * d)
}

internal fun jacketPulse(bass:Float,hit:Float)=(.64f*bass+.36f*hit).coerceIn(0f,1f)

internal class DiscMotor {
    var angle = 0f
        private set
    var speed = 0f
        private set
    fun step(seconds: Float, playing: Boolean) {
        // A brief coast preserves orientation across pause, seek and resume.
        val dt = seconds.coerceIn(0f, .06f)
        val target = if (playing) 1f else 0f
        val old = speed
        speed += (target - speed) * (1f - exp(-dt * if (playing) 5.8f else 4.8f))
        if (abs(target - speed) < .002f) speed = target
        angle = (angle + (old + speed) * 15f * dt) % 360f
    }
}
