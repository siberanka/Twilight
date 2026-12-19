/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import com.siberanka.twilight.menu.FormText;
import com.siberanka.twilight.menu.MenuAction;
import com.siberanka.twilight.menu.SourceSettings;
import org.bukkit.entity.Player;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Native operator forms for players connected through the local Geyser plugin. Forms are built with the form
 * classes Geyser itself loaded: Floodgate ships its own copy of them, and a form built from that copy would not
 * match Geyser's method signatures.
 */
final class BedrockOperatorForms {
    private BedrockOperatorForms() {}

    /** Sends the requested page when a local Bedrock connection is available. */
    static boolean open(TwilightPlugin plugin, Player player, OperatorMenu.Page page) {
        GeyserConnection connection = GeyserApi.api().connectionByUuid(player.getUniqueId());
        if (connection == null) return false;
        if (page == OperatorMenu.Page.MAIN) {
            MenuAction[] actions = MenuAction.values();
            return send(connection, "Twilight", "Choose an operation. Results appear in chat.", FormText.mainButtons(), index -> {
                if (index < 0 || index >= actions.length) return;
                MenuAction action = actions[index];
                if (action == MenuAction.SOURCES) {
                    reopen(plugin, player, OperatorMenu.Page.SOURCES);
                } else {
                    player.getScheduler().run(plugin, task -> {
                        if (player.isOnline() && player.hasPermission("twilight.admin")) plugin.runMenuAction(player, action);
                    }, null);
                }
            });
        }

        String yaml;
        try {
            yaml = plugin.operatorMenu().readConfig();
        } catch (IOException failure) {
            plugin.send(player, "config.yml could not be read: " + failure.getMessage());
            return true;
        }
        List<SourceSettings.Provider> providers = SourceSettings.PROVIDERS;
        List<String> modes = providers.stream().map(provider -> SourceSettings.providerMode(yaml, provider.key())).toList();
        boolean datapacks = SourceSettings.datapacks(yaml);
        List<String> buttons = new ArrayList<>();
        for (int i = 0; i < providers.size(); i++) {
            SourceSettings.Provider provider = providers.get(i);
            boolean installed = plugin.getServer().getPluginManager().getPlugin(provider.plugin()) != null;
            buttons.add(FormText.sourceButton(provider.plugin(), modes.get(i), installed));
        }
        buttons.add("World datapacks\n" + (datapacks ? "on" : "off"));
        buttons.add("Convert");
        buttons.add("Back");
        return send(connection, "Twilight sources",
                "Tap a plugin to switch its mode (auto, generated, contents, off). Run Convert afterwards.", buttons, index -> {
            if (index < 0 || index >= providers.size() + 3) return;
            if (index == providers.size() + 2) {
                reopen(plugin, player, OperatorMenu.Page.MAIN);
                return;
            }
            player.getScheduler().run(plugin, task -> {
                if (!player.isOnline() || !player.hasPermission("twilight.admin")) return;
                if (index < providers.size()) {
                    if (plugin.setSourceMode(player, providers.get(index).key(), SourceSettings.next(modes.get(index)))) {
                        reopen(plugin, player, OperatorMenu.Page.SOURCES);
                    }
                } else if (index == providers.size()) {
                    if (plugin.setDatapacks(player, !datapacks)) reopen(plugin, player, OperatorMenu.Page.SOURCES);
                } else {
                    plugin.runMenuAction(player, MenuAction.CONVERT);
                }
            }, null);
        });
    }

    /** Builds a simple form with Geyser's form classes and sends it; false when that is not possible. */
    private static boolean send(GeyserConnection connection, String title, String content, List<String> buttons,
                                IntConsumer clicked) {
        try {
            ClassLoader loader = connection.getClass().getClassLoader();
            Class<?> simpleForm = Class.forName("org.geysermc.cumulus.form.SimpleForm", true, loader);
            Class<?> builderType = Class.forName("org.geysermc.cumulus.form.SimpleForm$Builder", true, loader);
            Class<?> formBuilder = Class.forName("org.geysermc.cumulus.form.util.FormBuilder", true, loader);
            Class<?> response = Class.forName("org.geysermc.cumulus.response.SimpleFormResponse", true, loader);
            Class<?> form = Class.forName("org.geysermc.cumulus.form.Form", true, loader);
            Class<?> connectionType = Class.forName("org.geysermc.api.connection.Connection", true, loader);
            Object builder = simpleForm.getMethod("builder").invoke(null);
            formBuilder.getMethod("title", String.class).invoke(builder, title);
            builderType.getMethod("content", String.class).invoke(builder, content);
            var button = builderType.getMethod("button", String.class);
            for (String label : buttons) button.invoke(builder, label);
            var clickedButtonId = response.getMethod("clickedButtonId");
            Consumer<Object> handler = result -> {
                try {
                    clicked.accept((Integer) clickedButtonId.invoke(result));
                } catch (IllegalAccessException | InvocationTargetException unreadable) {
                    // A response without a button id: nothing was chosen.
                }
            };
            formBuilder.getMethod("validResultHandler", Consumer.class).invoke(builder, handler);
            Object built = formBuilder.getMethod("build").invoke(builder);
            return (Boolean) connectionType.getMethod("sendForm", form).invoke(connection, built);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static void reopen(TwilightPlugin plugin, Player player, OperatorMenu.Page page) {
        player.getScheduler().runDelayed(plugin, task -> {
            if (player.isOnline() && player.hasPermission("twilight.admin")) plugin.openMenuPage(player, page);
        }, null, 2L);
    }
}
