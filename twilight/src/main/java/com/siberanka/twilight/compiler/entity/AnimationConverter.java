/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Blockbench animation -> Bedrock animation. Bedrock plays {@code linear} and {@code catmullrom} itself; {@code step}
 * becomes a held value (an extra keyframe just before the next one) and {@code bezier} is resampled, because Bedrock has
 * no bezier. Coordinates follow Blockbench's own Bedrock export: rotation (-x, -y, z), position (-x, y, z).
 */
public final class AnimationConverter {
    public static final Set<String> INTERPOLATIONS = Set.of("linear", "step", "catmullrom", "bezier");
    /** Seconds between samples of a resampled (bezier) segment. */
    static final double SAMPLE_STEP = 0.05;
    /** How long before the next keyframe a step holds its value. */
    static final double STEP_EPSILON = 0.001;

    /** Thrown for an animation that cannot be converted; the model stays in display mode. */
    public static final class Unsupported extends Exception {
        public Unsupported(String reason) {
            super(reason, null, false, false);
        }
    }

    private static final double MAX_SECONDS = 3600;
    private static final int MAX_SAMPLES = 100_000;

    static final class Budget {
        private int remaining = MAX_SAMPLES;

        void take(int count) throws Unsupported {
            remaining -= count;
            if (remaining < 0) throw new Unsupported("animation-sample-limit");
        }
    }

    private AnimationConverter() {}

    /** @param boneByKey animator key (group uuid) -> Bedrock bone name */
    public static JsonObject convert(BbModel.Animation animation, Map<String, String> boneByKey) throws Unsupported {
        return convert(animation, boneByKey, new Budget());
    }

    static JsonObject convert(BbModel.Animation animation, Map<String, String> boneByKey, Budget budget) throws Unsupported {
        if (!Double.isFinite(animation.length) || animation.length > MAX_SECONDS) throw new Unsupported("animation-time-limit");
        if (animation.expressions) throw new Unsupported("expression-keyframes");
        JsonObject out = new JsonObject();
        switch (animation.loop) {
            case "loop" -> out.addProperty("loop", true);
            case "hold" -> out.addProperty("loop", "hold_on_last_frame");
            default -> out.addProperty("loop", false);
        }
        double length = animation.length;
        if (length <= 0) {
            for (var channels : animation.channels.values()) {
                for (var list : channels.values()) if (!list.isEmpty()) length = Math.max(length, list.get(list.size() - 1).time());
            }
        }
        if (!Double.isFinite(length) || length > MAX_SECONDS) throw new Unsupported("animation-time-limit");
        out.addProperty("animation_length", length > 0 ? round(length) : 0.05);
        JsonObject bones = new JsonObject();
        for (Map.Entry<String, Map<String, List<BbModel.Keyframe>>> animator : animation.channels.entrySet()) {
            String bone = boneByKey.get(animator.getKey());
            if (bone == null) continue;
            JsonObject target = bones.has(bone) ? bones.getAsJsonObject(bone) : new JsonObject();
            for (Map.Entry<String, List<BbModel.Keyframe>> channel : animator.getValue().entrySet()) {
                target.add(channel.getKey(), channel(channel.getKey(), channel.getValue(), budget));
            }
            bones.add(bone, target);
        }
        if (bones.isEmpty()) throw new Unsupported("no-bone-keyframes");
        out.add("bones", bones);
        return out;
    }

    static double[] space(String channel, double[] v) {
        return switch (channel) {
            case "rotation" -> new double[]{-v[0], -v[1], v[2]};
            case "position" -> new double[]{-v[0], v[1], v[2]};
            default -> v.clone();
        };
    }

    static JsonElement channel(String name, List<BbModel.Keyframe> keys) throws Unsupported {
        return channel(name, keys, new Budget());
    }

    private static JsonElement channel(String name, List<BbModel.Keyframe> keys, Budget budget) throws Unsupported {
        budget.take(keys.size());
        for (BbModel.Keyframe k : keys) {
            if (!Double.isFinite(k.time()) || k.time() < 0 || k.time() > MAX_SECONDS) throw new Unsupported("animation-time-limit");
            if (!INTERPOLATIONS.contains(k.interpolation())) throw new Unsupported("unknown-interpolation:" + k.interpolation());
        }
        if (keys.size() == 1) return vector(space(name, keys.get(0).values()));
        boolean bezier = false, catmull = false, step = false;
        for (BbModel.Keyframe k : keys) {
            bezier |= k.interpolation().equals("bezier");
            catmull |= k.interpolation().equals("catmullrom");
            step |= k.interpolation().equals("step");
        }
        JsonObject out = new JsonObject();
        if (bezier) {
            // Resample every segment with Blockbench's own curve rules.
            TreeMap<Double, double[]> samples = new TreeMap<>();
            for (int i = 0; i + 1 < keys.size(); i++) {
                BbModel.Keyframe a = keys.get(i), b = keys.get(i + 1);
                double span = b.time() - a.time();
                int n = Math.max(2, (int) Math.ceil(span / SAMPLE_STEP));
                budget.take(n + 1);
                for (int j = 0; j <= n; j++) {
                    double t = a.time() + span * j / n;
                    samples.put(round(t), space(name, sample(keys, i, t)));
                }
            }
            samples.forEach((t, v) -> out.add(time(t), vector(v)));
            return out;
        }
        TreeMap<Double, double[]> points = new TreeMap<>();
        for (int i = 0; i < keys.size(); i++) {
            BbModel.Keyframe k = keys.get(i);
            points.put(round(k.time()), space(name, k.values()));
            if (k.interpolation().equals("step") && i + 1 < keys.size()) {
                double held = round(keys.get(i + 1).time() - STEP_EPSILON);
                if (held > round(k.time())) {
                    budget.take(1);
                    points.put(held, space(name, k.values()));
                }
            }
        }
        boolean smooth = catmull && !step;
        for (Map.Entry<Double, double[]> p : points.entrySet()) {
            if (smooth) {
                JsonObject kf = new JsonObject();
                kf.add("post", vector(p.getValue()));
                kf.addProperty("lerp_mode", "catmullrom");
                out.add(time(p.getKey()), kf);
            } else {
                out.add(time(p.getKey()), vector(p.getValue()));
            }
        }
        return out;
    }

    /** The value of a channel at {@code t} inside segment {@code i} (keys i and i+1), following Blockbench. */
    static double[] sample(List<BbModel.Keyframe> keys, int i, double t) {
        BbModel.Keyframe before = keys.get(i), after = keys.get(i + 1);
        double[] out = new double[3];
        double span = after.time() - before.time();
        double f = span <= 0 ? 0 : (t - before.time()) / span;
        if (before.interpolation().equals("step")) return before.values().clone();
        boolean useBezier = before.interpolation().equals("bezier") || after.interpolation().equals("bezier");
        boolean useCatmull = !useBezier && (before.interpolation().equals("catmullrom") || after.interpolation().equals("catmullrom"));
        for (int axis = 0; axis < 3; axis++) {
            double v0 = before.values()[axis], v1 = after.values()[axis];
            if (useBezier) {
                out[axis] = bezier(before, after, axis, t);
            } else if (useCatmull) {
                double p0 = keys.get(Math.max(0, i - 1)).values()[axis], p3 = keys.get(Math.min(keys.size() - 1, i + 2)).values()[axis];
                out[axis] = 0.5 * ((2 * v0) + (-p0 + v1) * f + (2 * p0 - 5 * v0 + 4 * v1 - p3) * f * f + (-p0 + 3 * v0 - 3 * v1 + p3) * f * f * f);
            } else {
                out[axis] = v0 + (v1 - v0) * f;
            }
        }
        return out;
    }

    static double bezier(BbModel.Keyframe a, BbModel.Keyframe b, int axis, double t) {
        double t0 = a.time(), t3 = b.time();
        double t1 = Math.min(t0 + a.bezierRightTime()[axis], t3), t2 = Math.max(t3 + b.bezierLeftTime()[axis], t0);
        double v0 = a.values()[axis], v3 = b.values()[axis];
        double v1 = v0 + a.bezierRightValue()[axis], v2 = v3 + b.bezierLeftValue()[axis];
        double lo = 0, hi = 1;
        for (int n = 0; n < 40; n++) {
            double u = (lo + hi) / 2;
            if (cubic(t0, t1, t2, t3, u) < t) lo = u; else hi = u;
        }
        return cubic(v0, v1, v2, v3, (lo + hi) / 2);
    }

    private static double cubic(double p0, double p1, double p2, double p3, double u) {
        double m = 1 - u;
        return m * m * m * p0 + 3 * m * m * u * p1 + 3 * m * u * u * p2 + u * u * u * p3;
    }

    static JsonArray vector(double[] v) {
        JsonArray array = new JsonArray();
        for (double d : v) array.add(round(d));
        return array;
    }

    static double round(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue() + 0.0;
    }

    static String time(double seconds) {
        BigDecimal value = BigDecimal.valueOf(seconds).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros();
        return (value.scale() <= 0 ? value.setScale(1) : value).toPlainString().toLowerCase(Locale.ROOT);
    }
}
