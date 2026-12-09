package com.pieceofsheit.watchremote.wear

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

internal data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    fun normalized(): Quat? {
        val len = sqrt(w * w + x * x + y * y + z * z)
        if (!len.isFinite() || len < 0.0001f) return null
        return Quat(w / len, x / len, y / len, z / len)
    }

    fun conjugate(): Quat = Quat(w, -x, -y, -z)

    operator fun times(other: Quat): Quat = Quat(
        w = w * other.w - x * other.x - y * other.y - z * other.z,
        x = w * other.x + x * other.w + y * other.z - z * other.y,
        y = w * other.y - x * other.z + y * other.w + z * other.x,
        z = w * other.z + x * other.y - y * other.x + z * other.w,
    )
}

/**
 * Quaternion and rotation helpers for the air mouse.
 *
 * Android rotation vectors are (x, y, z, w). The delta is computed as
 * `conjugate(previous) * current`, which expresses the rotation in the previous
 * device frame. Using `current * conjugate(previous)` would express it in the
 * world frame and make the cursor axes depend on the watch's heading.
 */
internal object MotionMath {
    /** Converts `SensorManager.getQuaternionFromVector` [w, x, y, z] into a normalized [Quat]. */
    fun fromSensorQuat(q: FloatArray): Quat? {
        if (q.size < 4) return null
        return Quat(q[0], q[1], q[2], q[3]).normalized()
    }

    /** Returns shortest-arc axis (in the `from` frame) and angle in radians for `conj(from) * to`. */
    fun relativeAxisAngle(from: Quat, to: Quat): Pair<Vec3, Float>? {
        var rel = from.conjugate() * to
        if (rel.w < 0f) rel = Quat(-rel.w, -rel.x, -rel.y, -rel.z)
        val vecLen = sqrt(rel.x * rel.x + rel.y * rel.y + rel.z * rel.z)
        if (!vecLen.isFinite() || vecLen < 1e-5f) return null
        val angle = 2f * atan2(vecLen, rel.w.coerceAtLeast(0f))
        return Vec3(rel.x / vecLen, rel.y / vecLen, rel.z / vecLen) to angle
    }

    /** World-frame rotation angle around World Up (+Z) between two poses. */
    fun worldYawAngle(from: Quat, to: Quat): Float {
        var rel = to * from.conjugate()
        if (rel.w < 0f) rel = Quat(-rel.w, -rel.x, -rel.y, -rel.z)
        return 2f * atan2(abs(rel.z), rel.w.coerceAtLeast(0f))
    }

    /** Anchors horizontal forward/right unit vectors from the watch's pose. */
    fun horizonFrame(rotation: FloatArray): Pair<Vec3, Vec3>? {
        if (rotation.size < 9) return null
        // -Z_dev points away from the user's face when looking at the watch.
        var fx = -rotation[2]
        var fy = -rotation[5]
        var fLen = hypot(fx, fy)
        if (fLen < 0.25f) {
            // Watch face is nearly flat horizontal; fall back to 12 o'clock (+Y_dev).
            fx = rotation[1]
            fy = rotation[4]
            fLen = hypot(fx, fy)
        }
        if (fLen < 0.2f) return null
        val forward = Vec3(fx / fLen, fy / fLen, 0f)
        val right = Vec3(forward.y, -forward.x, 0f)
        return forward to right
    }
    fun angularVelocity(
        previousX: Float,
        previousY: Float,
        previousZ: Float,
        previousW: Float,
        x: Float,
        y: Float,
        z: Float,
        w: Float,
        dtMs: Long,
    ): Triple<Float, Float, Float> {
        val dw = previousW * w + previousX * x + previousY * y + previousZ * z
        var dx = previousW * x - previousX * w - previousY * z + previousZ * y
        var dy = previousW * y + previousX * z - previousY * w - previousZ * x
        var dz = previousW * z - previousX * y + previousY * x - previousZ * w
        if (dw < 0f) {
            dx = -dx
            dy = -dy
            dz = -dz
        }

        val dt = dtMs.coerceAtLeast(1L) / 1000f
        return Triple(2f * dx / dt, 2f * dy / dt, 2f * dz / dt)
    }

    /**
     * Rotates a device-frame angular velocity into the world frame using a
     * row-major 3x3 rotation matrix from [android.hardware.SensorManager].
     *
     * The world frame is gravity-aligned, so `z` is yaw (horizontal pointing)
     * and `x` is pitch (vertical pointing) no matter how the wrist is held.
     */
    fun toWorld(
        omegaX: Float,
        omegaY: Float,
        omegaZ: Float,
        rotation: FloatArray,
    ): Triple<Float, Float, Float> {
        if (rotation.size < 9) return Triple(omegaX, omegaY, omegaZ)
        val x = rotation[0] * omegaX + rotation[1] * omegaY + rotation[2] * omegaZ
        val y = rotation[3] * omegaX + rotation[4] * omegaY + rotation[5] * omegaZ
        val z = rotation[6] * omegaX + rotation[7] * omegaY + rotation[8] * omegaZ
        return Triple(x, y, z)
    }

    /** Smoothly decaying magnitude used by the bias tracker. */
    fun magnitude(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z)

    /**
     * True when the watch screen is roughly vertical (facing a person rather
     * than the ceiling). Twist clicks are only unambiguous in that pose.
     */
    fun clickPoseEligible(rotation: FloatArray): Boolean =
        rotation.size < 9 || abs(rotation[8]) < 0.72f
}
