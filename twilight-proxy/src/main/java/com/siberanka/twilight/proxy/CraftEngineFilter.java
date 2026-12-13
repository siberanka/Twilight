package com.siberanka.twilight.proxy;

/** Decides which backend mappings the proxy leaves to CraftEngine's own Geyser extension when it yields to it. */
final class CraftEngineFilter {
    private CraftEngineFilter() {}

    static boolean keepItem(com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield yield, String item, String model) {
        return !yield.items() || model == null || !yield.itemKeys().contains(item + "|" + model);
    }

    static boolean keepBlock(com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield yield, String state) {
        return !yield.blocks() || !yield.blockStates().contains(com.siberanka.twilight.conflicts.CraftEngineExtension.blockKey(state));
    }
}
