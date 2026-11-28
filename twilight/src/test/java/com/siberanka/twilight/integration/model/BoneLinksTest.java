package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BoneLinksTest {
    @Test
    void onlyTheReportedDisplayIdsAreLinkedNeverNeighbours() {
        Set<Integer> bones = Set.of(10, 11, 12);
        assertTrue(BoneLinks.linked(java.util.List.of(bones), 11));
        assertFalse(BoneLinks.linked(java.util.List.of(bones), 13), "a display next to the model is not a bone");
        assertFalse(BoneLinks.linked(java.util.List.of(), 11));
        assertTrue(BoneLinks.linked(java.util.List.of(Set.of(1), bones), 12), "any live model of the session may own it");
    }
}
