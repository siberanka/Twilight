/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

/**
 * What a display's pose looks like on the wire to the Bedrock client: translation (3), scale (3), then the left and
 * right rotation as Euler angles in degrees (3 each), in the order the pack's nested bones apply them.
 *
 * <p>The client used to receive the two quaternions and slerp and convert them itself, in a script of about 5 KB that
 * Bedrock builds for every display entity: with some 1,800 displays in a world the client needed minutes to leave it
 * (W6-H1). Converting here, once per pose change, leaves the client a linear interpolation of 12 numbers. Both ends of
 * a segment are exact; between them the rotation moves linearly in the angles, which is the slerp for a rotation about
 * one axis and differs only slightly for short segments about several (display interpolations last a few ticks).
 */
public final class DisplayWire {
    public static final String ACTOR_ID = "twilight:item_display_v3";
    public static final String POSE_PROPERTY_PREFIX = "twilight:pose_v3_";
    public static final int SIZE = 12;
    static final float PROPERTY_LIMIT = 1_000_000f;
    public static final float[] IDENTITY = {0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0, 0};

    private DisplayWire() {}

    /**
     * @param pose     a normalised {@link DisplayPose} value array (14 components)
     * @param previous the wire values sent before (the nearest equivalent angles are chosen, so a rotation that
     *                 passes +-90 or +-180 keeps turning the short way), or null
     * @param out      receives the {@link #SIZE} wire values
     */
    public static void encode(float[] pose, float[] previous, float[] out) {
        if (pose.length != DisplayPose.SIZE || out.length != SIZE) throw new IllegalArgumentException("Wrong pose size");
        System.arraycopy(pose, 0, out, 0, 6);
        euler(pose, 6, previous, 6, out);
        euler(pose, 10, previous, 9, out);
    }

    /** Euler angles (degrees) of a unit quaternion for the bone chain Z, Y, X (see the pack's nested rotation bones). */
    private static void euler(float[] pose, int from, float[] previous, int to, float[] out) {
        double x = pose[from], y = pose[from + 1], z = pose[from + 2], w = pose[from + 3];
        double n = Math.max(Math.sqrt(x * x + y * y + z * z + w * w), 0.000001);
        x /= n;
        y /= n;
        z /= n;
        w /= n;
        double sy = Math.clamp(2 * (w * y - z * x), -1.0, 1.0);
        // At the pole, Z - sign(Y) * X is fixed. Split its change between X and Z.
        boolean singular = Math.abs(sy) > 1 - 1e-14;
        double ex = singular ? 0 : Math.atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y));
        double ez = singular ? Math.atan2(2 * (w * z - x * y), 1 - 2 * (x * x + z * z))
                : Math.atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z));
        double[] angles = {Math.toDegrees(ex), Math.toDegrees(Math.asin(sy)), Math.toDegrees(ez)};
        if (singular) {
            angles[1] = Math.copySign(90, sy);
            if (previous != null) {
                double sign = Math.copySign(1, sy);
                double before = previous[to + 2] - sign * previous[to];
                double delta = Math.IEEEremainder(angles[2] - before, 360);
                angles[0] = previous[to] - sign * delta / 2;
                angles[2] = previous[to + 2] + delta / 2;
                angles = nearest(angles, previous, to);
            }
        } else if (previous != null) {
            // (x, y, z) and (x + 180, 180 - y, z + 180) are the same rotation; take the one nearest what was sent
            // before, each angle shifted by whole turns, so a rotation past +-90 or +-180 does not swing the long way.
            double[] alternative = {angles[0] + 180, 180 - angles[1], angles[2] + 180};
            double[] near = nearest(angles, previous, to), other = nearest(alternative, previous, to);
            angles = distance(other, previous, to) < distance(near, previous, to) ? other : near;
        }
        for (int i = 0; i < 3; i++) {
            double angle = angles[i];
            // A display can accumulate turns for hours. Rebase at the property edge to an equivalent angle.
            if (Math.abs(angle) > PROPERTY_LIMIT) angle -= Math.copySign(360, angle);
            out[to + i] = (float) angle;
        }
    }

    private static double[] nearest(double[] angles, float[] previous, int to) {
        double[] result = new double[3];
        for (int i = 0; i < 3; i++) result[i] = angles[i] + 360 * Math.rint((previous[to + i] - angles[i]) / 360);
        return result;
    }

    private static double distance(double[] angles, float[] previous, int to) {
        double sum = 0;
        for (int i = 0; i < 3; i++) sum += Math.abs(angles[i] - previous[to + i]);
        return sum;
    }
}
