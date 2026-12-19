/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import com.siberanka.twilight.menu.MenuAction;
import com.siberanka.twilight.menu.SourceSettings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Operator controls for Twilight operations and sources. */
final class OperatorMenu implements Listener {
    enum Page { MAIN, SOURCES }

    static final Map<Integer, MenuAction> MAIN_SLOTS = Map.of(
            10, MenuAction.STATUS, 11, MenuAction.SCAN, 12, MenuAction.CONVERT,
            13, MenuAction.DEPLOY, 14, MenuAction.ROLLBACK, 15, MenuAction.RELOAD,
            16, MenuAction.DIAGNOSE, 21, MenuAction.NETWORK, 23, MenuAction.SOURCES);
    static final List<SourceSettings.Provider> SOURCE_SLOTS = List.copyOf(SourceSettings.PROVIDERS);
    static final int SOURCE_START = 9;

    static final class Holder implements InventoryHolder {
        final Page page;
        Inventory inventory;

        Holder(Page page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final TwilightPlugin plugin;

    OperatorMenu(TwilightPlugin plugin) {
        this.plugin = plugin;
    }

    void open(Player player, Page page) {
        player.getScheduler().run(plugin, task -> {
            try {
                Holder holder = new Holder(page);
                holder.inventory = Bukkit.createInventory(holder, page == Page.MAIN ? 27 : 36,
                        Component.text(page == Page.MAIN ? "Twilight" : "Twilight sources", NamedTextColor.DARK_PURPLE));
                if (page == Page.MAIN) {
                    renderMain(holder.inventory);
                } else {
                    renderSources(holder.inventory, readConfig());
                }
                player.openInventory(holder.inventory);
            } catch (IOException failure) {
                player.closeInventory();
                plugin.send(player, "config.yml could not be read: " + failure.getMessage());
            }
        }, null);
    }

    String readConfig() throws IOException {
        Path file = plugin.getDataFolder().toPath().resolve("config.yml");
        if (Files.notExists(file)) plugin.saveDefaultConfig();
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private void renderMain(Inventory inventory) {
        MAIN_SLOTS.forEach((slot, action) -> inventory.setItem(slot, actionItem(action)));
    }

    private ItemStack actionItem(MenuAction action) {
        Material material = switch (action) {
            case STATUS -> Material.BOOK;
            case SCAN -> Material.SPYGLASS;
            case CONVERT -> Material.CRAFTING_TABLE;
            case DEPLOY -> Material.ENDER_PEARL;
            case ROLLBACK -> Material.CLOCK;
            case RELOAD -> Material.REPEATER;
            case DIAGNOSE -> Material.COMPASS;
            case NETWORK -> Material.COMPARATOR;
            case SOURCES -> Material.CHEST;
        };
        List<Component> lore = new ArrayList<>();
        lore.add(line(action.description(), NamedTextColor.GRAY));
        if (action.longRunning()) lore.add(line("Runs in the background; results appear in chat.", NamedTextColor.DARK_GRAY));
        return item(material, line(action.label(), NamedTextColor.LIGHT_PURPLE), lore);
    }

    private void renderSources(Inventory inventory, String yaml) {
        for (int i = 0; i < SOURCE_SLOTS.size(); i++) {
            SourceSettings.Provider provider = SOURCE_SLOTS.get(i);
            String mode = SourceSettings.providerMode(yaml, provider.key());
            Material material = switch (mode) {
                case "generated" -> Material.LIGHT_BLUE_CONCRETE;
                case "contents" -> Material.YELLOW_CONCRETE;
                case "off" -> Material.GRAY_CONCRETE;
                default -> Material.LIME_CONCRETE;
            };
            boolean installed = Bukkit.getPluginManager().getPlugin(provider.plugin()) != null;
            inventory.setItem(SOURCE_START + i, item(material, line(provider.plugin(), NamedTextColor.WHITE), List.of(
                    line("Mode: " + mode, NamedTextColor.GRAY),
                    line(installed ? "Installed" : "Not installed", installed ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY),
                    line("Click: next mode", NamedTextColor.DARK_GRAY))));
        }
        inventory.setItem(22, item(Material.GRASS_BLOCK, line("World datapacks", NamedTextColor.WHITE), List.of(
                line(SourceSettings.datapacks(yaml) ? "On" : "Off", NamedTextColor.GRAY),
                line("Click: switch", NamedTextColor.DARK_GRAY))));
        inventory.setItem(30, item(Material.ARROW, line("Back", NamedTextColor.WHITE), List.of()));
        inventory.setItem(32, actionItem(MenuAction.CONVERT));
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.hasPermission("twilight.admin")) {
            player.closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        int slot = event.getRawSlot();
        if (holder.page == Page.MAIN) {
            MenuAction action = MAIN_SLOTS.get(slot);
            if (action == null) return;
            if (action == MenuAction.SOURCES) {
                open(player, Page.SOURCES);
            } else {
                player.closeInventory();
                plugin.runMenuAction(player, action);
            }
            return;
        }
        if (slot == 30) {
            open(player, Page.MAIN);
        } else if (slot == 32) {
            player.closeInventory();
            plugin.runMenuAction(player, MenuAction.CONVERT);
        } else if ((slot >= SOURCE_START && slot < SOURCE_START + SOURCE_SLOTS.size()) || slot == 22) {
            try {
                String yaml = readConfig();
                if (slot == 22) {
                    plugin.setDatapacks(player, !SourceSettings.datapacks(yaml));
                } else {
                    String key = SOURCE_SLOTS.get(slot - SOURCE_START).key();
                    plugin.setSourceMode(player, key, SourceSettings.next(SourceSettings.providerMode(yaml, key)));
                }
                open(player, Page.SOURCES);
            } catch (IOException failure) {
                player.closeInventory();
                plugin.send(player, "config.yml could not be read: " + failure.getMessage());
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Holder) event.setCancelled(true);
    }
}
