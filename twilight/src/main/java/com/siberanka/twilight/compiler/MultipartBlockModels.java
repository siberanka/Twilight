/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import java.util.*;
import java.io.IOException;

/** Bounded Java blockstate multipart expansion and orthogonal model rotations. */
final class MultipartBlockModels {
    private MultipartBlockModels() {}
    private static final int MAX_PARTS = 64;
    private static final int MAX_ELEMENTS = 512;

    static boolean matches(JsonElement when, Map<String,String> state, int depth) {
        if (depth > 32) return false;
        if (when == null || when.isJsonNull()) return true;
        if (!when.isJsonObject()) return false;
        for (var entry : when.getAsJsonObject().entrySet()) {
            String key = entry.getKey();
            JsonElement value = entry.getValue();
            if (key.equals("OR") || key.equals("AND")) {
                if (!value.isJsonArray()) return false;
                boolean all = key.equals("AND"), match = all;
                for (JsonElement part : value.getAsJsonArray()) {
                    boolean result = matches(part,state,depth+1);
                    match = all ? match && result : match || result;
                    if (match != all) break;
                }
                if (!match) return false;
            } else {
                if (!value.isJsonPrimitive() || !state.containsKey(key)) return false;
                String expression = value.getAsString();
                boolean negate = expression.startsWith("!");
                if (negate) expression = expression.substring(1);
                boolean found = Arrays.asList(expression.split("\\|")).contains(state.get(key));
                if (found == negate) return false;
            }
        }
        return true;
    }

    /** Weighted Java choices are approximated by their highest-weight variant (stable ties). */
    static JsonObject choose(JsonElement value) {
        if (value == null) return null;
        if (value.isJsonObject()) return value.getAsJsonObject();
        if (!value.isJsonArray() || value.getAsJsonArray().size() > MAX_PARTS) return null;
        JsonObject best = null;
        int weight = Integer.MIN_VALUE;
        for (JsonElement entry : value.getAsJsonArray()) {
            if (!entry.isJsonObject()) continue;
            JsonObject candidate = entry.getAsJsonObject();
            int w = candidate.has("weight") ? candidate.get("weight").getAsInt() : 1;
            if (w < 1) continue;
            if (best == null || w > weight) { best = candidate; weight = w; }
        }
        return best;
    }

    record Part(JsonElement condition, String name, int x, int y, boolean lock) {}

    static List<Part> prepare(JsonArray parts) throws IOException {
        var prepared = new ArrayList<Part>();
        for (JsonElement value : parts) {
            if (!value.isJsonObject()) continue;
            JsonObject part = value.getAsJsonObject();
            JsonObject apply = choose(part.get("apply"));
            if (apply == null || !apply.has("model")) continue;
            String name = JavaModelResolver.qualified(apply.get("model").getAsString(), "minecraft");
            if (name.equals("minecraft:block/air")) continue;
            int x = apply.has("x") ? Math.floorMod(apply.get("x").getAsInt(), 360) : 0;
            int y = apply.has("y") ? Math.floorMod(apply.get("y").getAsInt(), 360) : 0;
            if (x % 90 != 0 || y % 90 != 0) throw new IOException("non-orthogonal blockstate rotation");
            boolean lock = apply.has("uvlock") && apply.get("uvlock").getAsBoolean();
            prepared.add(new Part(part.get("when"), name, x, y, lock));
        }
        return List.copyOf(prepared);
    }

    static List<Part> matching(List<Part> parts, String state) {
        Map<String,String> properties = new HashMap<>();
        for (String pair : state.split(",")) {
            int equal = pair.indexOf('=');
            if (equal > 0) properties.put(pair.substring(0,equal),pair.substring(equal+1));
        }
        return parts.stream().filter(part -> matches(part.condition(), properties, 0)).toList();
    }

    static ResolvedJavaModel resolve(List<Part> parts, JavaModelResolver resolver,
                                     Map<Part, ResolvedJavaModel> cache) throws IOException {
        if (parts.size() > MAX_PARTS) throw new IOException("multipart state exceeds 64 parts");
        List<ResolvedJavaModel> models = new ArrayList<>();
        int elements = 0;
        for (Part part : parts) {
            ResolvedJavaModel model = cache.get(part);
            if (model == null) {
                model = resolver.resolve(part.name(), true);
                if (model.elements() != null && model.elements().size() > MAX_ELEMENTS)
                    throw new IOException("multipart part exceeds " + MAX_ELEMENTS + " elements");
                model = rotate(model, part.x(), part.y(), part.lock());
                cache.put(part, model);
            }
            if (model.elements() != null) elements += model.elements().size();
            if (elements > MAX_ELEMENTS) throw new IOException("multipart state exceeds " + MAX_ELEMENTS + " elements");
            models.add(model);
        }
        return models.isEmpty() ? null : JavaModelResolver.merge(models);
    }

    /** Collect property names throughout nested condition groups. */
    static void conditionProperties(JsonElement condition, Set<String> properties, int depth) {
        if (condition == null || !condition.isJsonObject() || depth > 32) return;
        for (var entry : condition.getAsJsonObject().entrySet()) {
            if (entry.getKey().equals("OR") || entry.getKey().equals("AND")) {
                if (entry.getValue().isJsonArray()) {
                    for (JsonElement child : entry.getValue().getAsJsonArray()) {
                        conditionProperties(child, properties, depth + 1);
                    }
                }
            } else {
                properties.add(entry.getKey());
            }
        }
    }

    static ResolvedJavaModel rotate(ResolvedJavaModel model, int x, int y, boolean lock) {
        if (model.elements() == null || (x == 0 && y == 0)) return model;
        JsonArray elements = new JsonArray();
        for (JsonElement value : model.elements()) {
            JsonObject element = value.getAsJsonObject().deepCopy();
            double[] from = vector(element.getAsJsonArray("from")), to = vector(element.getAsJsonArray("to"));
            double[] low = {Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY};
            double[] high = {Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
            for (int bits=0;bits<8;bits++) {
                double[] corner = point(new double[]{(bits&1)==0?from[0]:to[0],(bits&2)==0?from[1]:to[1],(bits&4)==0?from[2]:to[2]},x,y);
                for (int i=0;i<3;i++) {low[i]=Math.min(low[i],corner[i]); high[i]=Math.max(high[i],corner[i]);}
            }
            element.add("from", array(low)); element.add("to",array(high));
            if (element.has("rotation")) {
                JsonObject rotation = element.getAsJsonObject("rotation");
                if (rotation.has("origin")) rotation.add("origin",array(point(vector(rotation.getAsJsonArray("origin")),x,y)));
                String axis = rotation.has("axis") ? rotation.get("axis").getAsString() : "y";
                double[] direction = turn(switch(axis) {case "x"->new double[]{1,0,0};case "z"->new double[]{0,0,1};default->new double[]{0,1,0};},x,y);
                for(int i=0;i<3;i++) if(Math.abs(direction[i])>0.5) {
                    rotation.addProperty("axis",List.of("x","y","z").get(i));
                    if(rotation.has("angle")) rotation.addProperty("angle",rotation.get("angle").getAsDouble()*direction[i]);
                }
            }
            JsonObject original = element.getAsJsonObject("faces");
            if (original != null) {
                JsonObject faces = new JsonObject();
                for(var entry: original.entrySet()) {
                    String old = entry.getKey(), next = face(turn(normal(old),x,y));
                    JsonObject f = entry.getValue().getAsJsonObject();
                    if (lock) {
                        JsonArray authored = f.getAsJsonArray("uv");
                        double[] uv = authored == null ? BedrockPackCompiler.defaultFaceUv(old, from, to)
                                : new double[]{authored.get(0).getAsDouble(), authored.get(1).getAsDouble(),
                                authored.get(2).getAsDouble(), authored.get(3).getAsDouble()};
                        double[] a = faceUv(next, point(facePoint(old, uv[0], uv[1], from, to), x, y));
                        double[] b = faceUv(next, point(facePoint(old, uv[2], uv[3], from, to), x, y));
                        double minU = Math.min(a[0], b[0]);
                        double maxU = Math.max(a[0], b[0]);
                        double minV = Math.min(a[1], b[1]);
                        double maxV = Math.max(a[1], b[1]);
                        f.add("uv", array(new double[]{uv[0] > uv[2] ? maxU : minU,
                                uv[1] > uv[3] ? maxV : minV, uv[0] > uv[2] ? minU : maxU,
                                uv[1] > uv[3] ? minV : maxV}));
                    } else if (!f.has("uv")) {
                        f.add("uv", array(BedrockPackCompiler.defaultFaceUv(old, from, to)));
                    }
                    if(f.has("cullface")) f.addProperty("cullface",face(turn(normal(f.get("cullface").getAsString()),x,y)));
                    if(!lock) {
                        double[] u = turn(uAxis(old),x,y), targetU=uAxis(next), targetV=vAxis(next);
                        int extra = dot(u,targetU)>0.5?0:dot(u,targetV)>0.5?90:dot(u,targetU)<-0.5?180:270;
                        int previous=f.has("rotation")?f.get("rotation").getAsInt():0;
                        f.addProperty("rotation",Math.floorMod(previous+extra,360));
                    }
                    faces.add(next,f);
                }
                element.add("faces",faces);
            }
            elements.add(element);
        }
        return new ResolvedJavaModel(model.identifier(),elements,model.textures(),model.display(),model.handheld(),model.frontLight(),List.of(),model.ambientOcclusion());
    }
    // Texture coordinates: up (x,z), down (x,16-z), north (16-x,16-y),
    // south (x,16-y), west (z,16-y), and east (16-z,16-y).
    private static double[] facePoint(String face, double u, double v, double[] from, double[] to) {
        return switch (face) {
            case "up" -> new double[]{u, to[1], v};
            case "down" -> new double[]{u, from[1], 16 - v};
            case "north" -> new double[]{16 - u, 16 - v, from[2]};
            case "south" -> new double[]{u, 16 - v, to[2]};
            case "west" -> new double[]{from[0], 16 - v, u};
            case "east" -> new double[]{to[0], 16 - v, 16 - u};
            default -> throw new IllegalArgumentException("unknown face: " + face);
        };
    }

    private static double[] faceUv(String face, double[] p) {
        return switch (face) {
            case "up" -> new double[]{p[0], p[2]};
            case "down" -> new double[]{p[0], 16 - p[2]};
            case "north" -> new double[]{16 - p[0], 16 - p[1]};
            case "south" -> new double[]{p[0], 16 - p[1]};
            case "west" -> new double[]{p[2], 16 - p[1]};
            case "east" -> new double[]{16 - p[2], 16 - p[1]};
            default -> throw new IllegalArgumentException("unknown face: " + face);
        };
    }

    private static double[] vector(JsonArray a) {
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    private static JsonArray array(double[] a) {
        JsonArray result = new JsonArray();
        for (double n : a) {
            result.add(n);
        }
        return result;
    }

    private static double[] point(double[] p, int x, int y) {
        double[] q = turn(new double[]{p[0] - 8, p[1] - 8, p[2] - 8}, x, y);
        return new double[]{q[0] + 8, q[1] + 8, q[2] + 8};
    }

    private static double[] turn(double[] p, int x, int y) {
        for (int i = 0; i < x / 90; i++) {
            p = new double[]{p[0], p[2], -p[1]};
        }
        for (int i = 0; i < y / 90; i++) {
            p = new double[]{-p[2], p[1], p[0]};
        }
        return p;
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] normal(String f) {
        return switch (f) {
            case "up" -> new double[]{0, 1, 0};
            case "down" -> new double[]{0, -1, 0};
            case "east" -> new double[]{1, 0, 0};
            case "west" -> new double[]{-1, 0, 0};
            case "south" -> new double[]{0, 0, 1};
            default -> new double[]{0, 0, -1};
        };
    }

    private static String face(double[] p) {
        for (String f : List.of("up", "down", "east", "west", "south", "north")) {
            if (dot(p, normal(f)) > 0.5) {
                return f;
            }
        }
        throw new IllegalArgumentException("unknown face");
    }

    private static double[] uAxis(String f) {
        return switch (f) {
            case "north" -> new double[]{-1, 0, 0};
            case "east" -> new double[]{0, 0, -1};
            case "west" -> new double[]{0, 0, 1};
            default -> new double[]{1, 0, 0};
        };
    }

    private static double[] vAxis(String f) {
        return switch (f) {
            case "up" -> new double[]{0, 0, 1};
            case "down" -> new double[]{0, 0, -1};
            default -> new double[]{0, -1, 0};
        };
    }
}
