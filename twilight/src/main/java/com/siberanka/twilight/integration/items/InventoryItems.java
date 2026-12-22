/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.items;

import com.siberanka.twilight.source.BukkitItemCollector;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Learns custom stacks encountered in player inventories. */
public final class InventoryItems implements Listener, AutoCloseable {
    static final int MAX_ITEMS = 2048;
    private final Plugin plugin;
    private final Path file;
    private final Later later;
    private final Set<UUID> rescans = ConcurrentHashMap.newKeySet();
    private final LearnedKeys keys = new LearnedKeys(MAX_ITEMS);
    private final Map<String, ItemStack> stacks = new LinkedHashMap<>();
    private final Map<String, String> lines = new LinkedHashMap<>();
    private Consumer<String> listener = key -> { };
    private boolean closed;
    private boolean fullWarning;
    private boolean loaded;
    private boolean saving;
    private boolean collected;
    private long revision;

    private InventoryItems(Plugin plugin, Path file) {
        this(plugin, file, (player, task, retired) -> {
            try {
                if (player.getScheduler().runDelayed(plugin, scheduled -> task.run(), retired, 10L) == null) {
                    retired.run();
                }
            } catch (LinkageError | RuntimeException unavailable) {
                Bukkit.getScheduler().runTaskLater(plugin, task, 10L);
            }
        });
    }

    interface Later {
        void run(Player player, Runnable task, Runnable retired);
    }

    InventoryItems(Plugin plugin, Path file, Later later) {
        this.plugin = plugin;
        this.file = file;
        this.later = later;
    }

    /** Starts loading saved stacks and watching inventories. */
    public static InventoryItems start(Plugin plugin, Path file) {
        InventoryItems items = new InventoryItems(plugin, file);
        try {
            ItemStack.class.getMethod("serializeAsBytes");
            ItemStack.class.getMethod("deserializeBytes", byte[].class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            plugin.getLogger().warning("Inventory item learning needs Paper item serialization; it is disabled.");
            return items;
        }
        Bukkit.getPluginManager().registerEvents(items, plugin);
        // Read at start on the enabling thread: item deserialization is kept off worker threads.
        items.load();
        return items;
    }

    /** Registers the callback for newly learned keys. */
    public synchronized void onNew(Consumer<String> listener) {
        if (!closed) this.listener = listener;
    }

    /** Returns independent copies of learned stacks. */
    public synchronized List<ItemStack> stacks() {
        return stacks.values().stream().map(ItemStack::clone).toList();
    }

    /** Replaces the keys already present in the latest collection. */
    public synchronized void known(Set<String> known) {
        keys.known(known);
        collected = true;
        if (!closed) {
            for (String key : stacks.keySet()) {
                if (!known.contains(key)) listener.accept(key);
            }
        }
    }

    /** Scans a joining player's inventory on its owning thread. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Runnable scan = () -> scan(player);
        try {
            player.getScheduler().run(plugin, task -> scan.run(), null);
        } catch (LinkageError | RuntimeException unavailable) {
            Bukkit.getScheduler().runTask(plugin, scan);
        }
    }

    /** Learns an item picked up by a player. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player) record(event.getItem().getItemStack());
    }

    /** Scans the player's inventory when the player leaves: items received by command are kept for the next start. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        scan(event.getPlayer());
    }

    /**
     * Keeps the custom items in online inventories. A build reads them directly, so they are saved quietly (no new
     * build) and the next start's build still has them before their owner joins again.
     */
    public void learnOnline() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            for (ItemStack stack : player.getInventory().getContents()) record(stack, false);
        }
    }

    /** Scans the player's inventory when an inventory closes. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) scan(player);
    }

    /** Menu plugins cancel the click and give the item later, so the inventory is read afterwards, not the clicked icon. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) rescanSoon(player);
    }

    /** Schedules a scan after an inventory drag. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player) rescanSoon(player);
    }

    /** Schedules a scan after swapping hands. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        rescanSoon(event.getPlayer());
    }

    /** One delayed scan per player; more clicks before it runs add nothing. */
    private void rescanSoon(Player player) {
        UUID id = player.getUniqueId();
        if (!rescans.add(id)) return;
        try {
            later.run(player, () -> {
                rescans.remove(id);
                synchronized (this) {
                    if (closed) return;
                    scan(player);
                    record(player.getItemOnCursor());
                }
            }, () -> rescans.remove(id));
        } catch (LinkageError | RuntimeException failure) {
            rescans.remove(id);
        }
    }

    private void scan(Player player) {
        for (ItemStack stack : player.getInventory().getContents()) record(stack, true);
    }

    private void record(ItemStack stack) {
        record(stack, true);
    }

    private synchronized void record(ItemStack stack, boolean announce) {
        if (closed) return;
        String key = BukkitItemCollector.key(stack);
        if (key == null) return;
        if (lines.containsKey(key)) {
            // Only the build-time pass refreshes: durability and lore change often, and every close would rewrite the file.
            if (!announce) refresh(key, stack);
            return;
        }
        if (keys.contains(key)) return;
        if (keys.full()) {
            if (!fullWarning) plugin.getLogger().warning("Inventory item learning is full; further items are ignored.");
            fullWarning = true;
            return;
        }
        try {
            ItemStack copy = stack.asOne();
            String line = Base64.getEncoder().encodeToString(copy.serializeAsBytes());
            if (!keys.add(key)) return;
            stacks.put(key, copy);
            lines.put(key, line);
            revision++;
            save();
            if (announce) listener.accept(key);
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().log(Level.WARNING, "Could not learn an inventory item", failure);
        }
    }

    /**
     * Keeps a learned item current: the key holds only the base item and model, so a changed component (an elytra's
     * wings, a new name) would otherwise stay at its first saved form and come back after a restart.
     */
    private void refresh(String key, ItemStack stack) {
        try {
            ItemStack copy = stack.asOne();
            String line = Base64.getEncoder().encodeToString(copy.serializeAsBytes());
            if (line.equals(lines.get(key))) return;
            stacks.put(key, copy);
            lines.put(key, line);
            revision++;
            save();
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().log(Level.WARNING, "Could not update a learned inventory item", failure);
        }
    }

    private void load() {
        try {
            if (Files.isRegularFile(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    try {
                        ItemStack stack = ItemStack.deserializeBytes(Base64.getDecoder().decode(line));
                        String key = BukkitItemCollector.key(stack);
                        synchronized (this) {
                            if (key != null && keys.addSaved(key)) {
                                stacks.put(key, stack.asOne());
                                lines.put(key, line);
                                if (collected && !closed && !keys.isKnown(key)) listener.accept(key);
                            }
                        }
                    } catch (RuntimeException | LinkageError ignored) {
                        // A damaged line must not hide other saved items.
                    }
                }
            }
        } catch (IOException failure) {
            plugin.getLogger().log(Level.WARNING, "Could not read " + file.getFileName(), failure);
        } finally {
            synchronized (this) {
                loaded = true;
                if (revision > 0) save();
            }
        }
    }

    private synchronized void save() {
        if (!loaded || saving) return;
        saving = true;
        CompletableFuture.runAsync(() -> {
            long written = -1;
            try {
                Thread.sleep(2000);
                for (;;) {
                    List<String> snapshot;
                    synchronized (this) {
                        snapshot = new ArrayList<>(lines.values());
                        written = revision;
                    }
                    Files.createDirectories(file.toAbsolutePath().getParent());
                    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
                    Files.write(temporary, snapshot, StandardCharsets.UTF_8);
                    try {
                        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    } catch (AtomicMoveNotSupportedException unsupported) {
                        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                    synchronized (this) {
                        if (written == revision) return;
                    }
                }
            } catch (IOException failure) {
                plugin.getLogger().log(Level.WARNING, "Could not save " + file.getFileName(), failure);
            } catch (InterruptedException stopping) {
                Thread.currentThread().interrupt();
            } finally {
                synchronized (this) {
                    saving = false;
                    if (written >= 0 && written != revision) save();
                }
            }
        });
    }

    /** Stops watching and suppresses further callbacks. */
    @Override public synchronized void close() {
        closed = true;
        rescans.clear();
        listener = key -> { };
        HandlerList.unregisterAll(this);
    }
}
