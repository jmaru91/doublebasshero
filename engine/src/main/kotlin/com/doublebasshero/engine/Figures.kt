package com.doublebasshero.engine

data class Pt(val x: Float, val y: Float)

/** A stick figure's joints on a 150 × 100 board, the floor at y = [Figure.FLOOR]. Limbs start at the shoulder or the hip. */
data class Pose(
    val head: Pt,
    val shoulder: Pt,
    val hip: Pt,
    /** Elbow, hand. */
    val nearArm: List<Pt>,
    val farArm: List<Pt>,
    /** Knee, ankle, toes. */
    val nearLeg: List<Pt>,
    val farLeg: List<Pt>,
)

/** A drawn exercise: the figure moves through [poses] and back to the first; a single pose holds still. */
data class Figure(
    val poses: List<Pose>,
    /** x of a wall, if the exercise needs one. */
    val wallX: Float? = null,
) {
    /** The pose at [phase] of the loop (0 = start, 1 = back at the start), easing in and out of each pose. */
    fun at(phase: Double): Pose {
        if (poses.size == 1) return poses[0]
        val x = phase.mod(1.0) * poses.size
        val i = x.toInt().coerceAtMost(poses.size - 1)
        val u = ((x - i - 0.1) / 0.8).coerceIn(0.0, 1.0)
        return mix(poses[i], poses[(i + 1) % poses.size], (u * u * (3 - 2 * u)).toFloat())
    }

    companion object {
        const val WIDTH = 150f
        const val HEIGHT = 100f
        const val FLOOR = 91f

        private fun mix(a: Pt, b: Pt, t: Float) = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        private fun mix(a: List<Pt>, b: List<Pt>, t: Float) = a.zip(b) { p, q -> mix(p, q, t) }
        private fun mix(a: Pose, b: Pose, t: Float) = Pose(
            mix(a.head, b.head, t), mix(a.shoulder, b.shoulder, t), mix(a.hip, b.hip, t),
            mix(a.nearArm, b.nearArm, t), mix(a.farArm, b.farArm, t), mix(a.nearLeg, b.nearLeg, t), mix(a.farLeg, b.farLeg, t),
        )
    }
}

/** The drawings of the warm-up and of the rest-day routine. */
object Figures {
    private fun pts(vararg xy: Int) = xy.toList().chunked(2).map { (x, y) -> Pt(x.toFloat(), y.toFloat()) }
    private fun pt(x: Int, y: Int) = Pt(x.toFloat(), y.toFloat())
    /** Both arms and both legs together. */
    private fun side(head: Pt, shoulder: Pt, hip: Pt, arm: List<Pt>, leg: List<Pt>) = Pose(head, shoulder, hip, arm, arm, leg, leg)

    private val standing = Pose(
        pt(75, 9), pt(75, 20), pt(75, 48), pts(77, 34, 79, 47), pts(73, 34, 74, 47), pts(76, 67, 75, 86, 83, 86), pts(76, 67, 75, 86, 83, 86),
    )

    val SQUAT = Figure(listOf(standing, side(pt(80, 32), pt(75, 43), pt(61, 67), pts(88, 46, 101, 45), pts(80, 66, 75, 86, 83, 86))))

    val LUNGE = run {
        val top = Pose(pt(85, 9), pt(85, 20), pt(85, 48), pts(87, 34, 89, 47), pts(83, 34, 84, 47), pts(86, 67, 85, 86, 93, 86), pts(86, 67, 85, 86, 93, 86))
        val near = pts(85, 67, 85, 86, 93, 86)
        val far = pts(62, 85, 44, 80, 42, 87)
        val low = Pose(pt(68, 28), pt(67, 39), pt(66, 67), pts(70, 53, 74, 65), pts(64, 53, 62, 65), near, far)
        Figure(listOf(top, low, top, low.copy(nearLeg = far, farLeg = near)))
    }

    /** Front view. */
    val JACK = run {
        val closed = Pose(pt(75, 11), pt(75, 22), pt(75, 48), pts(67, 35, 65, 48), pts(83, 35, 85, 48), pts(73, 67, 72, 86, 68, 88), pts(77, 67, 78, 86, 82, 88))
        val half = Pose(pt(75, 7), pt(75, 18), pt(75, 44), pts(61, 20, 47, 20), pts(89, 20, 103, 20), pts(69, 62, 64, 80, 60, 84), pts(81, 62, 86, 80, 90, 84))
        val open = Pose(pt(75, 13), pt(75, 24), pt(75, 49), pts(62, 16, 63, 2), pts(88, 16, 87, 2), pts(65, 67, 57, 86, 52, 88), pts(85, 67, 93, 86, 98, 88))
        Figure(listOf(closed, half, open, half))
    }

    val PUSH_UP = Figure(
        listOf(
            side(pt(106, 53), pt(95, 58), pt(68, 68), pts(95, 73, 95, 87), pts(46, 76, 24, 84, 27, 88)),
            side(pt(108, 75), pt(97, 78), pt(69, 80), pts(83, 71, 95, 87), pts(47, 82, 24, 84, 27, 88)),
        ),
    )

    val SUPERMAN = Figure(
        listOf(
            side(pt(99, 80), pt(88, 84), pt(60, 84), pts(107, 86, 126, 86), pts(40, 85, 20, 86, 13, 86)),
            side(pt(98, 69), pt(87, 75), pt(60, 84), pts(106, 68, 125, 62), pts(40, 79, 20, 72, 13, 70)),
        ),
    )

    val PLANK = Figure(listOf(side(pt(106, 65), pt(95, 70), pt(68, 74), pts(95, 86, 109, 87), pts(46, 79, 24, 84, 27, 88))))

    val GLUTE_BRIDGE = Figure(
        listOf(
            side(pt(24, 81), pt(36, 84), pt(66, 84), pts(50, 87, 63, 87), pts(84, 68, 90, 86, 98, 87)),
            side(pt(24, 81), pt(36, 84), pt(65, 70), pts(50, 87, 63, 87), pts(84, 65, 90, 86, 98, 87)),
        ),
    )

    val BIRD_DOG = run {
        val base = Pose(pt(99, 57), pt(88, 62), pt(55, 62), pts(88, 75, 88, 87), pts(91, 75, 92, 87), pts(55, 86, 36, 86, 31, 88), pts(59, 86, 40, 86, 35, 88))
        val arm = pts(102, 60, 116, 58)
        val leg = pts(36, 61, 17, 59, 14, 65)
        Figure(listOf(base, base.copy(nearArm = arm, farLeg = leg), base, base.copy(farArm = arm, nearLeg = leg)))
    }

    val DEAD_BUG = run {
        val base = Pose(pt(28, 80), pt(40, 84), pt(70, 84), pts(40, 69, 40, 55), pts(43, 69, 44, 55), pts(72, 64, 91, 64, 92, 57), pts(75, 65, 94, 67, 95, 60))
        val arm = pts(27, 71, 13, 69)
        val leg = pts(91, 78, 110, 80, 112, 73)
        Figure(listOf(base, base.copy(nearArm = arm, farLeg = leg), base, base.copy(farArm = arm, nearLeg = leg)))
    }

    val QUAD_STRETCH = Figure(
        listOf(standing.copy(nearArm = pts(63, 35, 56, 53), farArm = pts(88, 27, 102, 28), nearLeg = pts(74, 67, 56, 61, 53, 53))),
        wallX = 105f,
    )

    /** Standing: the back leg is the one that stretches. */
    val HIP_FLEXOR = Figure(
        listOf(
            Pose(pt(74, 12), pt(73, 23), pt(72, 52), pts(61, 35, 70, 47), pts(90, 31, 107, 28), pts(58, 70, 43, 84, 48, 90), pts(92, 64, 91, 86, 99, 87)),
            Pose(pt(77, 13), pt(76, 24), pt(76, 53), pts(64, 36, 74, 48), pts(92, 32, 107, 28), pts(61, 71, 43, 84, 48, 90), pts(95, 65, 91, 86, 99, 87)),
        ),
        wallX = 110f,
    )

    /** Front view, sitting. */
    val BUTTERFLY = run {
        fun at(kneeY: Int) = Pose(
            pt(75, 32), pt(75, 44), pt(75, 78), pts(61, 60, 72, 82), pts(89, 60, 78, 82), pts(54, kneeY, 72, 87, 74, 89), pts(96, kneeY, 78, 87, 76, 89),
        )
        Figure(listOf(at(78), at(83)))
    }

    val CALF_STRETCH = Figure(
        listOf(Pose(pt(95, 18), pt(88, 28), pt(73, 52), pts(101, 30, 115, 27), pts(101, 32, 115, 31), pts(62, 68, 50, 86, 59, 87), pts(92, 66, 88, 86, 97, 87))),
        wallX = 118f,
    )

    val HAMSTRING = Figure(
        listOf(Pose(pt(98, 25), pt(88, 31), pt(66, 48), pts(87, 45, 81, 57), pts(89, 46, 84, 58), pts(79, 65, 92, 84, 98, 77), pts(70, 67, 62, 86, 70, 87))),
    )
}
