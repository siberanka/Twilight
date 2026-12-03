package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DisplayWireTest {
    @Test void anglesRebuildTheRotationAtBothGimbalPolesAndAcrossRandomOrientations() {
        Random random = new Random(49187);
        for (int sample = 0; sample < 400; sample++) {
            double x = random.nextDouble(-180, 180), z = random.nextDouble(-180, 180);
            double y = sample < 100 ? 90 : sample < 200 ? -90 : random.nextDouble(-89.9, 89.9);
            double[] quaternion = eulerQuaternion(x, y, z);
            float[] wire = wire(pose(quaternion), null);
            double[] rebuilt = eulerQuaternion(wire[6], wire[7], wire[8]);
            assertSameRotation(quaternion, rebuilt, 1e-6);
            assertSameRotation(quaternion, eulerQuaternion(wire[9], wire[10], wire[11]), 1e-6);
        }
    }

    @Test void translationAndScalePassThroughAndIdentityIsAllZeroAngles() {
        float[] pose = {1, 2, 3, 4, 5, 6, 0, 0, 0, 1, 0, 0, 0, 1};
        float[] wire = wire(pose, null);
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6, 0, 0, 0, 0, 0, 0}, wire, 0f);
        assertArrayEquals(DisplayWire.IDENTITY, wire(DisplayPose.identity().values(), null), 0f);
    }

    @Test void aTurnAcrossPlusMinus180KeepsTurningTheShortWay() {
        float[] first = wire(pose(eulerQuaternion(0, 170, 0)), DisplayWire.IDENTITY);
        float[] second = wire(pose(eulerQuaternion(0, -170, 0)), first);
        assertArrayEquals(new float[]{0, 170, 0}, new float[]{first[6], first[7], first[8]}, 1e-3f, "no 180 degree flips of x and z");
        assertArrayEquals(new float[]{0, 190, 0}, new float[]{second[6], second[7], second[8]}, 1e-3f, "20 degrees further, not 340 back");
    }

    /** Client: both ends exact, the middle linear; for one axis this is the slerp. */
    @Test void linearAnglesEqualTheSlerpForARotationAboutOneAxis() {
        DisplayPose a = new DisplayPose(pose(eulerQuaternion(0, 10, 0))), b = new DisplayPose(pose(eulerQuaternion(0, 100, 0)));
        float[] wa = wire(a.values(), DisplayWire.IDENTITY), wb = wire(b.values(), wa);
        DisplayPose middle = a.interpolate(b, 0.3);
        float[] wm = wire(middle.values(), wa);
        for (int i = 0; i < DisplayWire.SIZE; i++) assertEquals(wa[i] + (wb[i] - wa[i]) * 0.3, wm[i], 1e-3, "component " + i);
    }

    @Test void aTurnThroughThePoleKeepsItsOtherTwoAngles() {
        for (int sign : new int[]{-1, 1}) {
            float[] a = wire(pose(eulerQuaternion(80, 0, 80)), null);
            double[] target = eulerQuaternion(80, sign * 90, 80);
            float[] b = wire(pose(target), a);
            assertSameRotation(target, eulerQuaternion(b[6], b[7], b[8]), 1e-6);
            assertSameRotation(eulerQuaternion(80, sign * 45, 80),
                    eulerQuaternion((a[6] + b[6]) / 2, (a[7] + b[7]) / 2, (a[8] + b[8]) / 2), 1e-6);
        }
    }

    private static float[] pose(double[] quaternion) {
        float[] pose = {0, 0, 0, 1, 1, 1, 0, 0, 0, 1, 0, 0, 0, 1};
        for (int i = 0; i < 4; i++) {
            pose[6 + i] = (float) quaternion[i];
            pose[10 + i] = (float) quaternion[i];
        }
        return pose;
    }

    private static float[] wire(float[] pose, float[] previous) {
        float[] out = new float[DisplayWire.SIZE];
        DisplayWire.encode(new DisplayPose(pose).values(), previous, out);
        return out;
    }

    // Independent quaternion composition: Z * Y * X, matching the nested rig.
    private static double[] eulerQuaternion(double x, double y, double z) {
        double[] result = {0, 0, 0, 1};
        double[] degrees = {x, y, z};
        for (int axis = 0; axis < 3; axis++) {
            double[] q = {0, 0, 0, Math.cos(Math.toRadians(degrees[axis]) / 2)};
            q[axis] = Math.sin(Math.toRadians(degrees[axis]) / 2);
            double[] r = result;
            result = new double[]{q[3]*r[0]+q[0]*r[3]+q[1]*r[2]-q[2]*r[1],
                    q[3]*r[1]-q[0]*r[2]+q[1]*r[3]+q[2]*r[0],
                    q[3]*r[2]+q[0]*r[1]-q[1]*r[0]+q[2]*r[3],
                    q[3]*r[3]-q[0]*r[0]-q[1]*r[1]-q[2]*r[2]};
        }
        return result;
    }

    private static void assertSameRotation(double[] expected, double[] actual, double tolerance) {
        double dot = 0;
        for (int i = 0; i < 4; i++) dot += expected[i] * actual[i];
        assertEquals(1, Math.abs(dot), tolerance, "Quaternion rotation differs");
    }
}
