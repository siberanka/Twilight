/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.ArrayList;
import java.util.List;

/** Stores source facts without retaining sessions, entities or packet objects. */
final class ModelClickTrace {
    enum Link { MARKED, LINKED, UNMARKED }

    private static final class Source {
        Class<?> entityClass;
        Enum<?> javaType;
        int javaId;
        Link link;
        float width, height;
    }

    private final Source[] ring = new Source[8];
    private int next, size;

    ModelClickTrace() {
        for (int i = 0; i < ring.length; i++) ring[i] = new Source();
    }

    synchronized void add(Class<?> entityClass, Enum<?> javaType, int javaId, Link link, float width, float height) {
        Source slot = ring[next];
        slot.entityClass = entityClass;
        slot.javaType = javaType;
        slot.javaId = javaId;
        slot.link = link;
        slot.width = width;
        slot.height = height;
        next = (next + 1) % ring.length;
        if (size < ring.length) size++;
    }

    synchronized List<String> report() {
        var lines = new ArrayList<String>(size);
        for (int i = 0; i < size; i++) {
            Source slot = ring[(next + ring.length - size + i) % ring.length];
            if (slot.entityClass == null) {
                lines.add("  Model click source: unresolved runtime ID");
                continue;
            }
            lines.add("  Model click source: " + slot.entityClass.getSimpleName() + " " + slot.javaType
                    + " javaId=" + slot.javaId + " " + slot.link + " Bedrock width=" + slot.width + " height=" + slot.height);
        }
        return lines;
    }
}

