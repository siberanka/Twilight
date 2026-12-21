/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.items;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The click, drag and swap handlers learn a custom stack before the inventory closes. */
class InventoryItemsEventsTest {
    /** ItemStack is a class, so the test item is a small subclass instead of a proxy. */
    private static final class FakeItem extends ItemStack {
        private final String name;

        FakeItem(String name) {
            super();
            this.name = name;
        }

        @Override public String toString() { return name; }

        @Override public ItemStack clone() { return this; }

        @Override public boolean equals(Object other) { return this == other; }

        @Override public int hashCode() { return System.identityHashCode(this); }
    }

    private static InventoryView view(ItemStack slotItem, ItemStack cursor, Player player) {
        return stub(InventoryView.class, (proxy, method, args) -> switch (method.getName()) {
            case "getItem" -> slotItem;
            case "getCursor" -> cursor;
            case "convertSlot" -> args[0];
            case "getPlayer" -> player;
            case "getType" -> InventoryType.CHEST;
            case "getTitle", "getOriginalTitle" -> "Menu";
            default -> null;
        });
    }

    private static Player playerWithHotbar(ItemStack hotbar) {
        PlayerInventory inventory = stub(PlayerInventory.class, (proxy, method, args) -> switch (method.getName()) {
            case "getItem" -> args[0] instanceof Integer slot && slot == 3 ? hotbar : null;
            default -> null;
        });
        return stub(Player.class, (proxy, method, args) -> switch (method.getName()) {
            case "getInventory" -> inventory;
            case "getName" -> "Tester";
            default -> null;
        });
    }

    private static <T> T stub(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    @Test void clickInvolvesTheClickedSlotAndTheCursor() {
        FakeItem slot = new FakeItem("slot");
        FakeItem cursor = new FakeItem("cursor");
        var event = new InventoryClickEvent(view(slot, cursor, playerWithHotbar(null)),
                InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        assertEquals(List.of(slot, cursor), InventoryItems.clickedStacks(event));
    }

    @Test void clickFromAMenuWithAnEmptyCursorInvolvesTheMenuItem() {
        FakeItem menuItem = new FakeItem("menu");
        var event = new InventoryClickEvent(view(menuItem, null, playerWithHotbar(null)),
                InventoryType.SlotType.CONTAINER, 4, ClickType.LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
        assertEquals(java.util.Arrays.asList(menuItem, null), InventoryItems.clickedStacks(event));
    }

    @Test void clickWithNumberKeyInvolvesTheHotbarItemThatWasSwapped() {
        FakeItem hotbar = new FakeItem("hotbar");
        var event = new InventoryClickEvent(view(null, null, playerWithHotbar(hotbar)),
                InventoryType.SlotType.CONTAINER, 0, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 3);
        assertEquals(java.util.Arrays.asList(null, null, hotbar), InventoryItems.clickedStacks(event));
    }

    @Test void dragInvolvesTheOldCursorAndTheItemsPutIntoSlots() {
        FakeItem oldCursor = new FakeItem("old-cursor");
        FakeItem placed = new FakeItem("placed");
        var event = new InventoryDragEvent(view(placed, oldCursor, playerWithHotbar(null)), oldCursor, oldCursor,
                false, Map.of(1, placed));
        assertEquals(List.of(oldCursor, placed), InventoryItems.draggedStacks(event));
    }

    @Test void swapHandsCarriesBothHands() {
        FakeItem main = new FakeItem("main");
        FakeItem off = new FakeItem("off");
        var event = new PlayerSwapHandItemsEvent(playerWithHotbar(null), main, off);
        assertSame(main, event.getMainHandItem());
        assertSame(off, event.getOffHandItem());
    }

    @Test void listenersAreMonitorsThatIgnoreCancelledEvents() throws Exception {
        for (var entry : Map.of(
                "onClick", InventoryClickEvent.class,
                "onDrag", InventoryDragEvent.class,
                "onSwapHands", PlayerSwapHandItemsEvent.class).entrySet()) {
            EventHandler handler = InventoryItems.class.getMethod(entry.getKey(), entry.getValue())
                    .getAnnotation(EventHandler.class);
            assertNotNull(handler, entry.getKey());
            assertTrue(handler.ignoreCancelled(), entry.getKey());
            assertSame(EventPriority.MONITOR, handler.priority(), entry.getKey());
        }
    }
}


