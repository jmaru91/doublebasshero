package com.doublebasshero.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import com.doublebasshero.engine.Figure
import com.doublebasshero.engine.Pt

/** How long the figure takes from one pose to the next. */
private const val POSE_MS = 1300.0

/**
 * A stick figure doing the exercise. [phase]: where in the loop it is, to follow the metronome;
 * null = it moves on its own (still, if animations are off in the system settings).
 */
@Composable
fun FigureView(figure: Figure, color: Color, modifier: Modifier = Modifier, phase: Double? = null, far: Color = C.dim) {
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var own by remember(figure) { mutableStateOf(1.0 / figure.poses.size) }
    if (phase == null && !still && figure.poses.size > 1) {
        LaunchedEffect(figure) {
            var start = -1L
            while (true) withFrameMillis { now ->
                if (start < 0) start = now
                own = (now - start) / (POSE_MS * figure.poses.size)
            }
        }
    }
    Canvas(modifier.aspectRatio(Figure.WIDTH / Figure.HEIGHT)) {
        val pose = figure.at(phase ?: own)
        val k = size.width / Figure.WIDTH
        fun at(p: Pt) = Offset(p.x * k, p.y * k)
        fun limb(from: Pt, joints: List<Pt>, c: Color) {
            val path = Path().apply {
                moveTo(from.x * k, from.y * k)
                joints.forEach { lineTo(it.x * k, it.y * k) }
            }
            drawPath(path, c, style = Stroke(width = 5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val floor = Figure.FLOOR + 3
        drawLine(C.lineStrong, at(Pt(5f, floor)), at(Pt(145f, floor)), strokeWidth = k)
        figure.wallX?.let { drawLine(C.lineStrong, at(Pt(it, 2f)), at(Pt(it, floor)), strokeWidth = 2 * k) }
        limb(pose.shoulder, pose.farArm, far)
        limb(pose.hip, pose.farLeg, far)
        limb(pose.shoulder, listOf(pose.hip), color)
        limb(pose.hip, pose.nearLeg, color)
        limb(pose.shoulder, pose.nearArm, color)
        drawCircle(color, radius = 6.5f * k, center = at(pose.head))
    }
}
