/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.items;

import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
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

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InventoryItemsRescanTest {
    private final List<Runnable> tasks = new ArrayList<>();
    private final List<Runnable> retirements = new ArrayList<>();
    private final InventoryItems items = new InventoryItems(null, Path.of("unused"), (player, task, retired) -> {
        tasks.add(task);
        retirements.add(retired);
    });
    private int inventories;
    private int contents;
    private int cursors;
    private final UUID id = UUID.randomUUID();
    private final PlayerInventory inventory = stub(PlayerInventory.class, (method, args) -> {
        if (method.equals("getContents")) {
            contents++;
            return new ItemStack[0];
        }
        return null;
    });
    private final Player player = stub(Player.class, (method, args) -> {
        if (method.equals("getUniqueId")) return id;
        if (method.equals("getInventory")) {
            inventories++;
            return inventory;
        }
        if (method.equals("getItemOnCursor")) cursors++;
        return null;
    });

    @Test void coalescesClicksAndDragAndScansContentsAndCursor() {
        InventoryClickEvent click = click(player);
        click.setCancelled(true);
        items.onClick(click);
        items.onClick(click(player));
        items.onDrag(drag(player));
        assertEquals(1, tasks.size());
        tasks.get(0).run();
        assertEquals(1, inventories);
        assertEquals(1, contents);
        assertEquals(1, cursors);
        items.onClick(click(player));
        assertEquals(2, tasks.size());
    }

    @Test void retirementAllowsAnotherScan() {
        items.onClick(click(player));
        retirements.get(0).run();
        items.onClick(click(player));
        assertEquals(2, tasks.size());
    }

    @Test void closePreventsPendingScan() {
        items.onClick(click(player));
        items.close();
        tasks.get(0).run();
        assertEquals(0, inventories);
        assertEquals(0, cursors);
    }

    @Test void nonPlayerDoesNotSchedule() {
        HumanEntity human = stub(HumanEntity.class, (method, args) -> null);
        items.onClick(click(human));
        items.onDrag(drag(human));
        assertTrue(tasks.isEmpty());
    }

    @Test void swapHandsSchedulesScan() {
        items.onSwapHands(new PlayerSwapHandItemsEvent(player, null, null));
        assertEquals(1, tasks.size());
        tasks.get(0).run();
        assertEquals(1, contents);
        assertEquals(1, cursors);
    }

    @Test void schedulingFailureAllowsAnotherScan() {
        int[] attempts = {0};
        InventoryItems failing = new InventoryItems(null, Path.of("unused"), (target, task, retired) -> {
            attempts[0]++;
            throw new IllegalStateException();
        });
        failing.onClick(click(player));
        failing.onClick(click(player));
        assertEquals(2, attempts[0]);
    }

    private InventoryClickEvent click(HumanEntity human) {
        return new InventoryClickEvent(view(human), InventoryType.SlotType.CONTAINER, 0,
                ClickType.LEFT, InventoryAction.PICKUP_ALL);
    }

    private InventoryDragEvent drag(HumanEntity human) {
        return new InventoryDragEvent(view(human), null, new ItemStack() { }, false, Map.of());
    }

    private InventoryView view(HumanEntity human) {
        return stub(InventoryView.class, (method, args) -> {
            if (method.equals("getPlayer")) return human;
            if (method.equals("convertSlot")) return args[0];
            if (method.equals("getItem")) throw new AssertionError("Clicked slot was read");
            return null;
        });
    }

    private interface Call {
        Object invoke(String method, Object[] args);
    }

    private static <T> T stub(Class<T> type, Call call) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> call.invoke(method.getName(), args)));
    }
}
