/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Version tolerant calls into another plugin's public API: methods are found on public types only and cached. */
final class Reflect {
    private static final ClassValue<Map<String, Object>> CACHE = new ClassValue<>() {
        @Override protected Map<String, Object> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };
    private static final Object NONE = new Object();

    private Reflect() {}

    /** Calls a public method by name and argument count; returns null when it is missing or throws. */
    static Object call(Object target, String name, Object... args) {
        if (target == null) return null;
        Method m = find(target.getClass(), name, args.length);
        if (m != null && !accepts(m, args)) m = overload(target.getClass(), name, args);
        if (m == null) return null;
        try {
            return m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    private static boolean accepts(Method m, Object[] args) {
        Class<?>[] types = m.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (args[i] == null) {
                if (types[i].isPrimitive()) return false;
            } else if (!types[i].isPrimitive() && !types[i].isInstance(args[i])) return false;
        }
        return true;
    }

    /** The public method of that name whose parameters take these arguments (overloads with the same argument count). */
    private static Method overload(Class<?> type, String name, Object[] args) {
        ArrayDeque<Class<?>> queue = new ArrayDeque<>();
        queue.add(type);
        while (!queue.isEmpty()) {
            Class<?> c = queue.poll();
            if (Modifier.isPublic(c.getModifiers())) {
                for (Method m : c.getMethods()) {
                    if (m.getName().equals(name) && m.getParameterCount() == args.length && Modifier.isPublic(m.getDeclaringClass().getModifiers()) && accepts(m, args)) return m;
                }
            }
            if (c.getSuperclass() != null) queue.add(c.getSuperclass());
            queue.addAll(java.util.Arrays.asList(c.getInterfaces()));
        }
        return null;
    }

    static Method find(Class<?> type, String name, int argc) {
        String key = name + "/" + argc;
        Map<String, Object> methods = CACHE.get(type);
        Object cached = methods.get(key);
        if (cached != null) return cached == NONE ? null : (Method) cached;
        Method found = null;
        ArrayDeque<Class<?>> queue = new ArrayDeque<>();
        queue.add(type);
        while (!queue.isEmpty() && found == null) {
            Class<?> c = queue.poll();
            if (Modifier.isPublic(c.getModifiers())) {
                for (Method m : c.getMethods()) {
                    if (m.getName().equals(name) && m.getParameterCount() == argc && Modifier.isPublic(m.getDeclaringClass().getModifiers())) {
                        found = m;
                        break;
                    }
                }
            }
            if (c.getSuperclass() != null) queue.add(c.getSuperclass());
            queue.addAll(java.util.Arrays.asList(c.getInterfaces()));
        }
        methods.put(key, found == null ? NONE : found);
        return found;
    }

    static float number(Object value, float fallback) {
        return value instanceof Number n ? n.floatValue() : fallback;
    }

    static boolean bool(Object value) {
        return value instanceof Boolean b && b;
    }
}
