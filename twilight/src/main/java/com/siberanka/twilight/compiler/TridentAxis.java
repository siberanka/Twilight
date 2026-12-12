/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class TridentAxis {
    record Result(double zDegrees, double xDegrees, double tip, double cx, double cy, double cz) {}
    private record Point(double[] p, double weight) {}

    static Optional<Result> of(JsonObject geometry) {
        JsonArray geometries = geometry.getAsJsonArray("minecraft:geometry");
        if (geometries == null || geometries.isEmpty()) return Optional.empty();
        JsonArray bones = geometries.get(0).getAsJsonObject().getAsJsonArray("bones");
        if (bones == null) return Optional.empty();
        List<Point> points = new ArrayList<>();
        int count = 0;
        for (JsonElement element : bones) {
            JsonObject bone = element.getAsJsonObject();
            List<JsonObject> chain = new ArrayList<>();
            JsonObject current = bone;
            while (current != null) {
                if (chain.contains(current) || chain.size() == 64) return Optional.empty();
                chain.add(current);
                JsonObject parent = null;
                if (current.has("parent")) {
                    String name = current.get("parent").getAsString();
                    for (JsonElement candidate : bones) {
                        JsonObject object = candidate.getAsJsonObject();
                        if (object.has("name") && object.get("name").getAsString().equals(name)) {
                            parent = object;
                            break;
                        }
                    }
                }
                current = parent;
            }
            JsonArray cubes = bone.getAsJsonArray("cubes");
            if (cubes == null) continue;
            for (JsonElement cubeElement : cubes) {
                if (++count > 4096) return Optional.empty();
                JsonObject cube = cubeElement.getAsJsonObject();
                double[] origin = vector(cube, "origin");
                double[] size = vector(cube, "size");
                double weight = Math.max(Math.abs(size[0] * size[1] * size[2]), 0.01) / 8;
                for (int mask = 0; mask < 8; mask++) {
                    double[] p = new double[3];
                    for (int j = 0; j < 3; j++) p[j] = origin[j] + ((mask & (1 << j)) == 0 ? 0 : size[j]);
                    rotate(p, cube);
                    for (JsonObject ancestor : chain) rotate(p, ancestor);
                    points.add(new Point(p, weight));
                }
            }
        }
        if (points.isEmpty()) return Optional.empty();
        double[] c = new double[3];
        double total = 0;
        for (Point point : points) {
            total += point.weight;
            for (int i = 0; i < 3; i++) c[i] += point.weight * point.p[i];
        }
        if (total == 0) return Optional.empty();
        for (int i = 0; i < 3; i++) c[i] /= total;
        double[][] covariance = new double[3][3];
        for (Point point : points) {
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) covariance[i][j] += point.weight * (point.p[i] - c[i]) * (point.p[j] - c[j]) / total;
            }
        }
        // A start vector orthogonal to the principal axis would converge to another axis: try four starts and keep
        // the one with the largest variance along it.
        double[][] starts = {{1 / Math.sqrt(3), 1 / Math.sqrt(3), 1 / Math.sqrt(3)}, {1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
        double[] u = null;
        double best = -1;
        for (double[] start : starts) {
            double[] candidate = start.clone();
            boolean degenerate = false;
            for (int iteration = 0; iteration < 200 && !degenerate; iteration++) {
                double[] next = new double[3];
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) next[i] += covariance[i][j] * candidate[j];
                }
                double length = Math.sqrt(dot(next, next));
                if (length < 1e-9) {
                    degenerate = true;
                } else {
                    for (int i = 0; i < 3; i++) candidate[i] = next[i] / length;
                }
            }
            if (degenerate) continue;
            double[] projected = new double[3];
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) projected[i] += covariance[i][j] * candidate[j];
            }
            double variance = dot(candidate, projected);
            if (variance > best + 1e-12) {
                best = variance;
                u = candidate;
            }
        }
        if (u == null) return Optional.empty();
        double plus = 0;
        double minus = 0;
        for (Point point : points) {
            double[] delta = {point.p[0] - c[0], point.p[1] - c[1], point.p[2] - c[2]};
            double t = dot(delta, u);
            double distance = Math.sqrt(Math.max(0, dot(delta, delta) - t * t));
            if (t > 1e-9) plus += point.weight * distance;
            if (t < -1e-9) minus += point.weight * distance;
        }
        boolean flip = minus > plus * (1 + 1e-6);
        if (Math.abs(plus - minus) <= plus * 1e-6) {
            int largest = 0;
            for (int i = 1; i < 3; i++) if (Math.abs(u[i]) > Math.abs(u[largest])) largest = i;
            flip = u[largest] < 0;
        }
        if (flip) for (int i = 0; i < 3; i++) u[i] = -u[i];
        double tip = Double.NEGATIVE_INFINITY;
        for (Point point : points) {
            double[] delta = {point.p[0] - c[0], point.p[1] - c[1], point.p[2] - c[2]};
            tip = Math.max(tip, dot(delta, u));
        }
        // A shaft along +-Z has no defined Z turn; power-iteration noise must not pick 90 degrees.
        double planar = Math.hypot(u[0], u[1]);
        return Optional.of(new Result(planar < 1e-6 ? 0.0 : Math.toDegrees(Math.atan2(u[0], u[1])),
                -Math.toDegrees(Math.atan2(u[2], Math.hypot(u[0], u[1]))), tip, c[0], c[1], c[2]));
    }

    static JsonObject centred(JsonObject geometry, Result r) {
        JsonObject copy = geometry.deepCopy();
        JsonArray geometries = copy.getAsJsonArray("minecraft:geometry");
        if (geometries == null || geometries.isEmpty()) return copy;
        JsonArray bones = geometries.get(0).getAsJsonObject().getAsJsonArray("bones");
        if (bones == null) return copy;
        double[] c = {r.cx, r.cy, r.cz};
        for (JsonElement element : bones) {
            JsonObject bone = element.getAsJsonObject();
            shift(bone, "pivot", c);
            JsonArray cubes = bone.getAsJsonArray("cubes");
            if (cubes != null) for (JsonElement cube : cubes) {
                shift(cube.getAsJsonObject(), "origin", c);
                shift(cube.getAsJsonObject(), "pivot", c);
            }
        }
        return copy;
    }

    private static void shift(JsonObject object, String key, double[] c) {
        if (!object.has(key)) return;
        double[] values = vector(object, key);
        JsonArray result = new JsonArray();
        for (int i = 0; i < 3; i++) result.add(values[i] - c[i]);
        object.add(key, result);
    }

    private static double[] vector(JsonObject object, String key) {
        double[] result = new double[3];
        JsonArray array = object.getAsJsonArray(key);
        if (array != null) for (int i = 0; i < Math.min(3, array.size()); i++) {
            if (!array.get(i).isJsonNull()) result[i] = array.get(i).getAsDouble();
        }
        return result;
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static void rotate(double[] p, JsonObject object) {
        double[] pivot = vector(object, "pivot");
        double[] angles = vector(object, "rotation");
        for (int i = 0; i < 3; i++) p[i] -= pivot[i];
        // Geometry frame Bedrock values are X = -angle, Y = +angle, Z = -angle relative to right-handed rotations.
        // Z was measured live; X and Y follow the Blockbench export rule. Apply X, then Y, then Z as an approximation.
        for (int axis = 0; axis < 3; axis++) {
            double angle = Math.toRadians(angles[axis] * (axis == 1 ? 1 : -1));
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            int a = (axis + 1) % 3;
            int b = (axis + 2) % 3;
            double first = p[a] * cos - p[b] * sin;
            p[b] = p[a] * sin + p[b] * cos;
            p[a] = first;
        }
        for (int i = 0; i < 3; i++) p[i] += pivot[i];
    }
}
