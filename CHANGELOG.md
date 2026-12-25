# Changelog

> Türkçe: [aşağıda](#türkçe)

All notable changes in Twilight are documented here.

## 1.0.7 - 2026-12-25

Stable release of the 1.0.7 prereleases below (1.0.7-pre.1 to 1.0.7-pre.4), with these changes after 1.0.7-pre.4.

### Fixed

- Name tags, plates and speech bubbles made of several images (CustomNameplates) keep Java's layout on Bedrock: the parts of a plate touch, the text sits on the plate, and backgrounds show their colour.
- Text displays that ride an entity (name tags of players, villagers, animals and mobs) float at Java's height on Bedrock.
- Two text displays of one name tag no longer cover each other from some directions on Bedrock; before, the text of a bubble or a plate could be missing.
- Name tag plates, player list names, renamed items and boss bars that arrive in the first moment after a player joins also get Java's layout. Before, a plate could stay too low and miss parts until it changed.
- Boss bar names whose background, icon and text are layered stay layered in more cases: a colour that needs no reset costs no space in Bedrock's 256-character limit, and a percent sign no longer turns the layers off.
- When BetterHud shares Bedrock's eight boss bars with other plugins, a health or food bar is shown whole or not at all, no longer as an empty frame.
- On Bedrock, a BetterHud bar's fill stays in its frame when other plugins' boss bars are shown; it sat up to six pixels too low.
- A percent sign in a boss bar name is shown once on Bedrock instead of twice (`80%%`).
- Boss bars keep Java's order on Bedrock. Geyser creates them again when a player has joined and after every world change, in no particular order.
- Boss bars no longer disappear now and then when a Bedrock player changes worlds. The client drops them when it closes its loading screen, so they are sent again after that.
- Bedrock's HUD animations run at full speed again with packs that replace the boss bar sprites, such as BetterHud's. Titles stayed on screen about four times too long there: a five-second title took about 19 seconds. A boss bar name that a plugin repeats without a change is no longer sent again.
- Bedrock draws the notches of a boss bar whose colour a pack makes invisible, as Java does, for example notched yellow bars with BetterHud's pack.
- Text displays that get on an entity after they were shown (name plates after a plugin reload, for example) no longer stay about 0.2 blocks too high on Bedrock.
- With `ui.java-tab-names` (proxy: `bedrock.tab-names`), Bedrock players of current versions no longer lose the connection when a plugin changes a player's tab list name.
- Bedrock's player list shows these names as plain text. Current versions wrote the colour codes out as letters, for example `§r§8[§r§cV`. The player's own name follows changes too.
- With `ui.java-chat-sprites`, the head of a player without a skin of their own shows the same default skin as on Java.
- Icons and text in a boss bar's name are drawn over the bar on Bedrock as on Java, no longer under it (for example Magic's spell icon).
- Magic's wands, spell icons and sounds reach Bedrock without any setup ([#9](https://github.com/siberanka/Twilight/issues/9)). Magic keeps no copy of its resource pack on the server, it sends players a web address, so Twilight found nothing to convert unless the file was added to `sources.additional` by hand. Twilight now downloads the pack Magic sends, checks it for changes at every build and keeps the last copy when the address cannot be reached. `sources.providers.magic: off` turns this off.
- Magic's wand GUI shows for Bedrock players without a change in Magic's configuration. Magic draws it only for players who confirmed its pack, which Bedrock players never did; Twilight now tells Magic that they have it.
- `/oraxen reload all` and `/nexo reload` no longer publish an incomplete pack while the plugin is still writing its own; the build starts when the plugin announces its finished pack.
- A datapack item whose `item_model` has no namespace no longer stops the build.
- Behind twilight-proxy, ModelEngine and BetterModel models show for the first Bedrock player of a server a few seconds after the join instead of up to a minute later.
- `ui.scoreboard-numbers: java` also hides the numbers on Geyser-Spigot and Geyser-BungeeCord; there the scoreboard title was left as it was. It also works on servers without custom fonts, for example with only TAB installed; before, the setting had no effect there.
- With Geyser 2.12, `ui.nametag-background: auto` no longer removes the background of coloured text displays when CustomNameplates is installed.
- Twilight creates its operation log on its own thread, so a slow disk no longer holds up the server thread when a build starts.
- `/twilight rollback` with a number that does not exist answers with the valid range and no longer prints a stack trace, and `/twilight diagnose` names the real reason when the pack host could not start.

### Documentation

- README, wiki and compatibility tables were checked line by line against the code and corrected, including biome colours on twilight-proxy, the proxy configuration example, the blocks custom blocks may use and `/twilight diagnose`.

## 1.0.7-pre.4 - 2026-12-24

### Fixed

- twilight-proxy no longer stays on an older pack when a server builds twice within 30 seconds. The server ignored the request for the second pack, and the proxy received it only when another player joined or the pack was built again. A pack that differs from the last one sent is now transferred at once, and a request that cannot be served yet is followed by a new offer 45 seconds later. Proxies that read the pack from the server's folder on the same machine were not affected.
- A player who joined through twilight-proxy before its Geyser had finished starting made the server build once without and once with the models of item displays, and furniture or model bones could be missing on Bedrock until the next join. The proxy now waits until Geyser knows its display entity before it tells the server what it shows.

## 1.0.7-pre.3 - 2026-12-23

### Added

- When the running Geyser offers a content refresh (`GeyserApi#refreshCustomContent()`; Geyser's official builds do not), Twilight uses it after a deployment: new and changed items, blocks, player heads, entity models, mob skins and trident projectiles reach Bedrock players who join afterwards without a restart, on a server and on twilight-proxy. Connected players keep the content they joined with and are told once to reconnect. A refresh that fails or takes longer than five minutes leads to the usual restart notice. Settings: `geyser.runtime-refresh`, `geyser.runtime-refresh-players` and the same keys under `item-mappings` on the proxy. With an official Geyser nothing changes.

### Fixed

- Item displays that ride a mob sit at Java's height on Bedrock. BetterModel models in display mode were too low, by 0.55 block on a zombie and 0.19 block on a pig.

### Credits

- The runtime refresh was proposed by [ege-kilavuz](https://github.com/ege-kilavuz) in [#8](https://github.com/siberanka/Twilight/issues/8). siberanka designed and wrote Twilight's side independently.

## 1.0.7-pre.2 - 2026-12-23

### Fixed

- ModelEngine and BetterModel models saved with Blockbench 4.x or older now play their animations on Bedrock in the right direction with `models.render: auto`. Their X and Y rotations and sideways movement were mirrored, so arms, wings, necks or whole bodies could bend the wrong way, while `render: display` was correct. Models saved with Blockbench 5 were not affected.
- With `models.render: auto`, ModelEngine models no longer move away from their seat as they turn. When a model's root bone was not centred in Blockbench, the body turned around that bone instead of the model's origin, so a rider looked misplaced: about 0.28 block for a root bone 2.25 pixels off centre, and twice that at scale 2. This happened with every ModelEngine version.
- With `models.render: auto`, ModelEngine models stand on the ground instead of 0.125 block below it.
- Models that use inverse kinematics are now shown in display mode, with the reason `inverse-kinematics`, because Bedrock cannot solve the chain. Before, the affected limbs silently kept the wrong pose. This covers BetterModel models with an IK target and ModelEngine R4.2.0 or later, including chains added by other plugins; older ModelEngine versions ignore IK, so their models are unchanged.

## 1.0.7-pre.1 - 2026-12-22

### Added

- `/twilight diagnose` starts its entity model section with a `Model provider` line for each of ModelEngine and BetterModel: `not installed`, `disabled`, `<version>: attached`, `<version>: attached (incomplete, missing ActiveModel.getScale)` (ModelEngine only), or `<version>: API not reachable (<missing class or method>); its models stay in display mode`. The incomplete and unreachable cases were previously silent and now also produce one warning each.

### Changed

- With `geyser.learn-inventory-items` on, the player's inventory and cursor are checked half a second after an inventory click or drag, including a cancelled click where a menu plugin gives the item itself, and after a hand swap. Previously these items waited for inventory close, pickup, join or quit. Items given later than half a second still wait for the next of those events; the clicked menu icon is never learned.
- Removed unused seat offset code; no visible change.

### Credits

- Both ideas came from [ege-kilavuz](https://github.com/ege-kilavuz): provider diagnostics ([#6](https://github.com/siberanka/Twilight/pull/6)) and inventory learning ([#7](https://github.com/siberanka/Twilight/pull/7)). siberanka reimplemented and extended both with independent code and tests.

## 1.0.6 - 2026-12-19

Stable release of the 1.0.6 prereleases below (1.0.6-pre.1 to 1.0.6-pre.18), with no changes after 1.0.6-pre.18 other than the version.

### Summary

- HUDs from overlapping glyphs (CustomNameplates, TAB, AuraSkills, Magic, BetterHud, CustomFishing) keep their Java layout on Bedrock; boss bars use Java's colours; Java dialogs, including datapack dialogs shown by id and server link labels, show custom-font icons and translations; text displays follow Java's billboards and alignment.
- Opt-in Java text: `ui.java-item-text`, `ui.java-tab-names`, `ui.sidebar-width: java`, `ui.scoreboard-numbers` and `ui.java-chat-sprites` (block and item sprites and player heads, also with Geyser on twilight-proxy).
- Items from Java 1.21.4+ item definitions, datapack trades, learned inventory items, Java bow and crossbow pull times with `generation.held-weapons`, exact dye colours in item displays, Riptide for custom tridents and Java's skin clean-up.
- `/twilight menu` operator menu for Java and Bedrock players.

## 1.0.6-pre.18 - 2026-12-19

### Fixed

- A server stopped within seconds of starting no longer logs a warning with a stack trace from the scan of plugin configurations for player heads.

### Documentation

- `ui.java-item-text` was tested live in creative inventories: moving a named item keeps the server's item unchanged.
- Custom tridents with Riptide were tested live on Geyser 2.12.2 and launch Bedrock players in rain; the earlier note that the client does not charge them no longer applies.

## 1.0.6-pre.17 - 2026-12-19

### Added

- With `ui.java-chat-sprites` on, Java 26.1+ player head objects in chat are drawn as 8x8 faces at Java size, with the hat layer when requested. Skins come from the object's textures, players who joined, the Mojang profile service (when `generation.download-vanilla-assets` is on; cached in `cache/chat-head-profiles.txt`) or Java's default skins.

### Fixed

- Servers whose packs have no custom fonts now learn chat sprites; before, no sprite was learned until a pack with a text layout existed.
- Player skins are cleaned up as Java does: a legacy 64x32 skin's hat layer without any see-through pixel is ignored, so heads such as Notch's no longer show a black square on head models. Skins cached by earlier versions are reused.

## 1.0.6-pre.16 - 2026-12-19

### Added

- With Geyser on twilight-proxy, the proxy reports the chat block and item sprites it lays out to the player's backend over the signed pack channel; with `ui.java-chat-sprites` on, that backend draws them after its next build. Twilight and twilight-proxy must both be updated.
- Dialogs registered by datapacks and shown by id (including pause-menu and quick-action dialogs) and custom server link labels get the Java text layout and custom-font icons on Bedrock.

### Fixed

- A newly seen chat sprite always starts a pack build; before, the automatic build was skipped when nothing else had changed.

## 1.0.6-pre.15 - 2026-12-19

### Fixed

- With `geyser.learn-inventory-items`, a learned item whose components change while its model stays the same (for example an elytra given new wings) is updated at the next pack build. Before, the first saved form came back after a restart, and a custom elytra could lose its wings on Bedrock.

## 1.0.6-pre.14 - 2026-12-19

### Fixed

- With `generation.held-weapons`, custom bows switch their pull models on Bedrock at Java's draw times (0.65 and 0.9 seconds). Current Bedrock clients kept them on the idle model while drawing.
- With `generation.held-weapons`, custom crossbows show their three charging models at Java's times (0.725 and 1.25 seconds without Quick Charge). Before, the crossbow stayed on the first charging model until it was loaded.
- Bows in older packs that list their pull models with `pulling` and `pull` predicates get the same fix in the default configuration.
- With `geyser.learn-inventory-items`, items that a player received by command or from a plugin are now saved at every pack build and when the player leaves. Before, a restart before that player opened an inventory or joined again removed the items from the Bedrock pack until another build and restart.

## 1.0.6-pre.13 - 2026-12-19

### Changed

- Dyed items in Java item displays, including furniture and decorations, now match Java's multiplied colour when the definition tints a layer with `minecraft:dye` and the stack has `dyed_color`: white takes the dye colour, grey becomes darker and black stays black.
- The server remembers up to 16 displayed dye colours per item model in `displayed-items.txt`; the next pack build adds pre-coloured models. Until then and beyond that limit, the previous half-strength overlay is used.
- ModelEngine and BetterModel bone tints, damage flashes and custom model data colours still use the half-strength overlay because they change at run time.

## 1.0.6-pre.12 - 2026-12-19

### Added

- `/twilight menu` (alias `gui`, permission `twilight.admin`) opens an operator menu for players; the console continues to use subcommands and existing commands are unchanged.
- Status, Scan, Convert, Deploy, Roll back, Reload, Diagnose, Network and Sources run the corresponding command operations; results appear in chat and long operations run in the background. Roll back restores the previous Geyser snapshot.
- Sources shows the `sources.providers` mode and installed status for ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel, ModelEngine, CustomNameplates, BetterHud and RealisticSeasons. Selecting a provider cycles through auto, generated, contents and off; a switch controls `sources.datapacks`. Each change writes only that value to `plugins/Twilight/config.yml`, preserving comments, other settings and layout, then reloads configuration. Changes are refused during another Twilight operation; use Convert to rebuild the pack. The page also has Back.
- Java players use a protected chest menu; Bedrock players using Geyser on the same server get a native form with the same buttons. Bedrock players behind a Velocity or BungeeCord proxy running Geyser get the chest menu shown by Geyser.
- `/twilight menus` excludes Twilight's own menu from its report.

## 1.0.6-pre.11 - 2026-12-19

### Added

- With `ui.java-text-surfaces` and `ui.java-text-layers` (both default), layered titles and subtitles use up to four labels. Ordinary titles keep Bedrock's box; layered ones omit it because Java draws no box. Ordinary titles and subtitles look as before. The next pack build applies this.
- Tested CustomFishing 2.3.29 with its resource pack and EcoItems 2026.50 free edition with eco 2026.50 on Paper 26.3, Geyser 2.12.2 and a Bedrock client: CustomFishing's minigame title and subtitle bars were at Java's positions, and competition messages, items and market menu were checked; EcoItems showed item names and has no custom textures to convert in its free edition.

### Notes

- Emoji that no font provides, such as CustomFishing's fishing rod emoji, show as a missing-character box on Java and on Bedrock alike.

## 1.0.6-pre.10 - 2026-12-19

### Added

- When BetterHud sends its HUD to Bedrock, Twilight shows it at Java's positions after a pack rebuild with BetterHud's pack. BetterHud's default leaves this unchanged.

### Known limits

- Bedrock's eight boss bars are shared with other plugins; HUD layers that do not fit are omitted. Where BetterHud's HUD overlaps another plugin's line on Java (its compass over CustomNameplates' info line), it overlaps the same way on Bedrock.

## 1.0.6-pre.9 - 2026-12-18

### Added

- Datapack discovery reads Minecraft 26.x villager and wandering trader trade inputs and outputs, applying `given_item_modifier` only to the output, so trade-only results get Bedrock mappings. This is on by default within datapack discovery and only adds items.
- Opt-in `geyser.learn-inventory-items` remembers custom items found after the last build and schedules a build about a minute later; Geyser item changes still need the restart described by `geyser.restart-for-item-changes`.

### Known limits

- Items placed directly in an inventory are noticed on the next close, pickup or join; loot functions changing only counts, names, lore or enchantments are not evaluated; backend biome changes alone do not trigger a build.

## 1.0.6-pre.8 - 2026-12-18

### Added

- `ui.sidebar-width` selects `bedrock` (default, unchanged pack) or `java`, which rebuilds the sidebar body without Bedrock's 170-pixel title and 100-pixel line cuts. Changes need a pack rebuild; numbers still follow `ui.scoreboard-numbers`. This works wherever the Twilight pack is used, including Paper with Geyser-Spigot and setups behind twilight-proxy.

### Known limits

- Titles using a wide image and negative spaces for a background panel may place text next to the image rather than over it. The sidebar background colour and tab list scoreboard are unchanged.

## 1.0.6-pre.7 - 2026-12-18

### Added

- Opt in to `ui.java-chat-sprites` on Paper with Geyser-Spigot to draw Java 26.1+ chat block and item objects inline at Java size. It defaults to `false`, requires `ui.java-text-layout` and a restart. Twilight remembers up to 1024 sprites and schedules a pack build about a minute after a new sprite appears; up to 512 go into a pack.
- Until the new pack is built and the player has it, sprites show as names. Textures come from server resource packs or official vanilla assets when `generation.download-vanilla-assets` is enabled (default); animated, non-square and missing textures keep their names.

### Known limits

- Player heads remain text; chat click and hover events are not shown on Bedrock, and `fallback` is unused. Sprites are not learned when Geyser runs on twilight-proxy. With the setting off, no file or extra pack content is created and chat stays unchanged.

## 1.0.6-pre.6 - 2026-12-18

### Added

- Opt in to Java tab list names for Bedrock's player list with `ui.java-tab-names` on Paper with Geyser-Spigot or `bedrock.tab-names` on twilight-proxy. Both default to `false` and require their respective text layout setting; the backend setting takes effect on restart. Name changes are resent, cleared names revert to usernames, and failures leave Geyser's list unchanged.

### Known limits

- Bedrock also uses these names as command suggestions. Tab list headers, footers, ping and names built only from scoreboard team prefixes and suffixes are not covered.

## 1.0.6-pre.5 - 2026-12-18

### Added

- Opt in to pack images in item names and lore with `ui.java-item-text` on Paper with Geyser-Spigot or `bedrock.item-text` on twilight-proxy. Both default to `false` and require their respective text layout setting. Server items are unchanged; anvil edits reach the server as plain letters.

### Fixed

- On Geyser 2.12.x, vertical and horizontal text display billboards now face the camera, and left- or right-aligned lines use Java font widths; lines with unknown widths remain centred. This follows `ui.java-text-surfaces` (default `true`).

### Known limits

- Creative inventories have not yet been tested live. Text display shadows are not drawn, non-uniform scale appears uniform, and Geyser wraps long lines using its own widths. Geyser 2.11.3 still uses name tags.

## 1.0.6-pre.4 - 2026-12-18

### Added

- Java dialogs (Minecraft 1.21.6 and newer) use chat's Java text layout in Bedrock forms: custom-font icons show as pack images and translation keys resolve. Plain text, legacy colours and Turkish letters stay unchanged.
- Covers titles, external titles, body text, item descriptions, button and input labels, single-option choice names and inline nested dialogs up to 8 levels. On Paper with Geyser-Spigot and twilight-proxy (Velocity and BungeeCord), this follows `ui.java-text-surfaces` (default `true`); no new option or rebuild is needed. It works with Geyser 2.11.3 to 2.12.2 and falls back to Geyser's original dialog on failure.
- Not covered: registry-id dialogs and the server-links dialog retain Geyser's text; Geyser does not show button tooltips. Typed text, defaults, action ids, commands, URLs and option ids are never changed.

## 1.0.6-pre.3 - 2026-12-18

### Added

- `ui.scoreboard-numbers` selects `shown` (default), `hidden`, or `java`, which hides numbers for blank or fixed number formats. `java` needs Java text layout and otherwise falls back to `shown` with a notice. Changes need a rebuild.
- The Geyser-Spigot backend and twilight-proxy bridge custom trident Riptide launches, applying 0.75 x (1 + level) blocks per tick along the look direction when the server starts a spin. Vanilla tridents are untouched. With Twilight's mappings on Geyser 2.12.2 the Bedrock client does not charge a custom trident, so the spin does not start; the bridge applies where the client can use it (observed in rain on 2.12.1). Making custom tridents usable on Bedrock is planned separately.

### Not included

- The GPL-3.0 GeyserFontFixer font pack: Bedrock's own font already draws almost every character Java draws; 80 rare characters differ.
- Flat glass panes UI: fixed Bedrock item IDs change with client versions and custom items, risking the wrong item being drawn.
- No Red Scoreboard Numbers pack: it has no licence; `ui.scoreboard-numbers` replaces it.

### Credits

- The scoreboard number ([#7](https://github.com/engrkarlo/Twilight/pull/7), bundled packs) and custom trident Riptide ([#8](https://github.com/engrkarlo/Twilight/pull/8)) ideas came from Karlo_W ([engrkarlo](https://github.com/engrkarlo)) in the [fork](https://github.com/engrkarlo/Twilight). siberanka reimplemented them with independent code and tests and extended them with Java-exact scoreboard mode.

## 1.0.6-pre.2 - 2026-12-18

### Added

- Packs for Java 1.21.4 and later that define custom model data items in a vanilla item definition
  (`assets/minecraft/items/<item>.json`) instead of a legacy model override now become Bedrock custom items. The
  Magic plugin's wands are an example; before, they showed as plain sticks. Legacy overrides keep priority.
- The opt-in `twilight.textDump` system property (a file path) records every text packet the layout bridge handles,
  before and after the rewrite, for support. It is off by default and writes on a background thread with size limits.

### Fixed

- CustomNameplates' action bar can embed another plugin's glyph line, such as Magic's wand GUI. Placing every glyph
  at its Java position needs more layers, so the line fell back to a single label and the embedded HUD slid to the
  right with its icons side by side. The action bar now gets up to 8 layers (chest titles and boss bars keep 4).
- CustomNameplates' action bar, sent as a score component, reached Bedrock as raw characters; the children of score
  and NBT components are now laid out like text, as Java shows them.
- Layered boss bar names (CustomNameplates' HUD) use the first of twelve block-size profiles that fits, and a padded
  block may turn one or two plain spaces into a spacer. Long or edited CustomNameplates boss bars that used to fall
  back to one unaligned line keep their layout.
- Every boss bar colour that no pack hides is drawn with the pack's sprites or Java's own, so blue, pink and the
  others match Java instead of Bedrock's tinted bar.
- Characters a pack draws from Java's legacy unicode pages (for example CJK text in CustomNameplates greetings) are
  laid out with their Java widths, so greetings sit on their backgrounds.
- Overlay system chat, which Java shows exactly like the action bar, goes through the action bar layout instead of
  a Bedrock tip box.
- Bedrock's dark action bar box is cleared whenever the Java text layout is on, also without custom glyphs.
- Fonts too large for Bedrock's private-use pages (BetterHud's Unifont font has 114,000 glyphs) fall back to
  Bedrock's own font with a notice instead of failing the build.

## 1.0.6-pre.1 - 2026-12-17

### Fixed

- Action bar HUDs drawn from overlapping glyphs, such as the spell hotbar of the Magic plugin, now show their
  icons inside their frames on Bedrock. Such a HUD needed more stacked text layers than the action bar had, so the
  layout fell back to drawing the glyphs side by side. The action bar now gets up to 6 layers (chest titles and boss
  bars keep 4), and where no exact placement exists a glyph may move one pixel to the right into empty space. Packs
  built by earlier versions keep 4 layers until the next build. Reported in [issue #4](https://github.com/siberanka/Twilight/issues/4).

## 1.0.5 - 2026-12-13

### Added

- CraftEngine's own Geyser extension (CraftEngine 26.11) is detected, with the new setting
  `integrations.conflicts.craftengine-extension: auto | twilight | other` (default `auto`) on the backend and on
  twilight-proxy. With `auto` and the extension's generated `craftengine.cedata`, Twilight leaves the CraftEngine
  items and block states the extension registers, its display entities and the Java menu/text layout to it and
  converts everything else. Before, both registered the same items: in our test Geyser rejected 94 of CraftEngine's
  item variants; now none. Without data the extension converts nothing and Twilight converts CraftEngine as
  before. With Geyser on a proxy, twilight-proxy filters what it registers and tells the backends, which then build
  without the menu/text layout. `/twilight diagnose` shows the setting and every decision is logged once.

### Changed

- `frame-shadow-hitbox` is now on by default (backend `geyser.frame-shadow-hitbox`, proxy
  `bedrock.frame-shadow-hitbox`): invisible item frames that show a model cast no round shadow on Bedrock and still
  take hits and clicks. Configurations written by 1.0.3 or 1.0.4 keep their `false`; set it to `true` by hand.

### Fixed

- Provider and inventory items (ItemsAdder, Nexo, Oraxen, CraftEngine and others) that carry Java's `consumable`
  or `food` component now get it in their Geyser mapping, as datapack items already did, so Bedrock treats them as
  usable or edible. Before, a Bedrock tap with such an item could leave the Java "using" state running for seconds,
  so right-click items fired repeatedly.
- A Geyser `extensions` folder with a very large number of files no longer costs unbounded memory when Twilight
  reads the installed extensions; file names read from other tools' files are cleaned before they are logged.

### Compatibility

- Tested live with Bedrock: Oraxen 1.222.1 on Paper 26.4 behind Velocity (Geyser on the proxy, ViaVersion and
  ViaBackwards 5.13.0 on the backend) and on Leaf 26.3; BetterModel 3.8.0 on Paper 26.2 and 26.3; CraftEngine 26.11
  with its Geyser extension on Leaf 26.3. CraftEngine 26.12-SNAPSHOT and BetterModel 3.9.0-SNAPSHOT do not enable on
  Paper 26.4 yet (provider side).

## 1.0.4 - 2026-12-12

### Fixed

- Plain vanilla items and player heads in invisible item frames, as Stellarity and furniture datapacks use them,
  are now learned by display discovery and shown on Bedrock as floating display models, as Java draws them.
  Visible frames still show only custom items as display models, and frames holding a filled map keep Geyser's
  frame so map art shows its contents.

### Credits

- The invisible-frame fix follows a branch by Karlo_W ([engrkarlo](https://github.com/engrkarlo)) in the
  [fork](https://github.com/engrkarlo/Twilight). siberanka reimplemented it with independent code and tests and
  added the filled-map guard.

## 1.0.3 - 2026-12-12

### Highlights

- Datapack content such as Stellarity and Terralith, custom equipment, item displays and mob textures reach
  Bedrock through new settings. Each one was tested in a game on Bedrock 26.70 with Geyser 2.12.2 on Paper 1.21.11.
- Paper 26.3 (also Folia 26.3) and Geyser 2.12.2 are supported. On Paper 26.4, Twilight starts and builds packs,
  but Geyser 2.12.2 does not start there and cannot join a 26.4 backend through a proxy yet; Bedrock players on
  26.4 need a Geyser release that supports it.

### Added

- `generation.vanilla-item-names` (default `true`) gives unnamed converted items their base item name in
  the player's language where Bedrock provides it; names set on Java items take precedence.
- `generation.max-animated-texture-frame` (default `0`) optionally caps animated model atlas frames at
  64–2048 pixels; `0` keeps original resolution. Inventory icons and glyphs are excluded.
- `generation.datapack-discovery` discovers custom items and display models from recognized static commands,
  loot tables and macro placements before players encounter them.
- `generation.datapack-static-analysis` requires discovery and analyses functions, tags, literal macros,
  storage-fed calls, command NBT and structures within bounds; problems appear as build notices.
- `geyser.datapack-head-limit` (default `0`) limits extra static datapack loot heads to 0–4096. Zero retains
  only active/configured and entity heads; eager discovery at 4096 slows Geyser startup.
- `generation.item-display-contexts` uses inventory, right-hand and frame models for items without custom
  model data or predicates. Frame models are built for observed items on the next rebuild.
- `generation.animated-equipment` animates supported worn textures, including wings, using the
  `animated-textures` mode; unsupported animations retain their first frame.
- `generation.wearable-rigs` uses authored armour rigs except wings; invalid rigs retain native armour.
  Head-sized cubes need appropriate inflation to prevent the player's hat layer showing through.
- `generation.emissive-items` makes matching `_e` or `_emissive` pixels glow on ordinary held items.
  Enchanted items retain glint without glow; animated textures, held weapons and worn equipment have no glow
  and are named in build notices.
- `generation.pack-texture-deduplication` reuses duplicate generated textures; vanilla and font paths are excluded.
- `generation.placed-furniture` prioritizes and adds placed furniture models to item displays; item display
  support must be enabled.
- `generation.horse-armor-slots` allows up to 256 mapped custom horse armour items in the Bedrock mount slot.
  Java validates equipment; local Geyser and the Bedrock network layer are required.
- `generation.dynamic-composite-items` exports state-dependent layered items as separate variants.
  When off, their default look is used and the items are named in build notices.
- `generation.animation-sampling` samples animations exceeding Bedrock's frame capacity over the same cycle
  instead of freezing on the first frame.
- `geyser.visible-frame-models` (default `true`) shows custom display models in visible item frames.
- `geyser.entity-textures` converts supported entity textures and downloads Mojang files (Minecraft EULA).
- `geyser.entity-texture-variants` converts conditional entity textures; it requires `geyser.entity-textures`
  and downloads Mojang files (Minecraft EULA).
- Proxy `bedrock.visible-frame-models` (default `true`) shows custom models in visible item frames; backends
  must also enable `geyser.visible-frame-models`.
- `generation.multipart-blocks` converts supported custom multipart blocks with `geyser.custom-blocks`.
  It selects highest-weight alternatives, limits distinct models to 128 per block and may fall back to vanilla.
- `generation.held-weapons` converts supported custom held weapons and use poses, including spears and
  tridents; the spear runtime bridge starts with local Geyser. Custom shields keep their static model and
  Bedrock draws its own blocking pose.
- `generation.player-weapon-animations` converts player weapon animations and downloads Mojang files
  (Minecraft EULA).
- `generation.trident-projectiles` shows supported custom trident models in flight and stuck, unlike Java's
  vanilla model. Predicate variants are excluded; local Geyser and supported projectile item lookup are required.
- `generation.provider-wearables` uses matching Oraxen or Nexo metadata and armour layers for supported worn
  items, subject to available provider data and textures.
- `generation.offhand-cosmetics` uses authored first- and third-person offhand appearances, including hidden
  views, and draws 3D custom items in the offhand in first person (it patches Mojang's player animation).
- `generation.biome-ambience` converts ambience for assigned custom biome slots; it requires
  `world.bedrock-biome-matching` and available vanilla biome data.
- `generation.vanilla-biome-overrides` includes vanilla biome IDs in overrides with local Geyser.
- `geyser.frame-shadow-hitbox` (proxy: `bedrock.frame-shadow-hitbox`) uses a separate item-frame interaction box to
  reduce the rendered shadow.

Unless stated otherwise, these settings default to `false`. See the [wiki](WIKI.md) for details and limits.

### Changed

- Player heads shown by the server are learned for skin inclusion in the next build; skull item names follow
  the player's locale.
- Pocket screens for hoppers, droppers and dispensers use the Java container layout. Item displays use Java tint.
- Duplicate sound definitions are written once. Startup logs report catalogued custom horse armour.

### Fixed

- A broken item definition no longer stops the build. With dynamic composites off, state-dependent layers
  use their default look.
- Unreadable source archives are skipped so other sources can still be converted.
- Damageable custom items retain their undamaged appearance until damaged, correcting a Geyser condition that
  matched every damageable item in 1.0.2.
- A short network failure while downloading Mojang reference files no longer leaves a pack without the features
  that need them until the content changes: downloads are retried, and an incomplete build is built again next time.
- Custom armour that only a resource pack's model overrides describe (no item plugin registers it) is worn on
  Bedrock as its base armour from the first build, as on Java, instead of staying invisible until it was worn and
  the server restarted.
- twilight-proxy: when a player joins while the proxy's Geyser is still starting, the backend no longer builds its
  pack twice (first without display models, then with them), and a pack replaced during its transfer no longer
  leaves a "transfer stopped" warning or holds back the newer pack.

### Security

- Crafted datapack NBT/SNBT with deep nesting, huge numbers, truncated arrays or very long paths is rejected
  with a notice instead of exhausting stack or memory.

### Upgrade notes

- New settings are added with defaults without resetting the configuration. After changing generation settings,
  rebuild with `/twilight convert`; restart the server running Geyser when block or entity registrations change.

### Credits

This release builds on work by Karlo_W ([engrkarlo](https://github.com/engrkarlo)) in the
[fork](https://github.com/engrkarlo/Twilight), including [PR #1](https://github.com/engrkarlo/Twilight/pull/1).
siberanka reimplemented and extended the work with independent code and tests.

- Datapack discovery and static analysis.
- Multipart blocks.
- Mob textures and variants.
- Biome ambience.
- Vanilla biome overrides.
- Held weapons.
- Player weapon animations.
- Trident projectiles.
- Animated equipment and wearable rigs.
- Provider wearables.
- Offhand cosmetics.
- Emissive items.
- Texture deduplication and the animated-frame cap.
- Placed furniture.
- Horse armour slots.

## 1.0.2 - 2026-12-04

### Highlights

- ModelEngine and BetterModel models can render as animated Bedrock entities with Geyser 2.11.3 or newer.
  New installs use `models.render: auto`. Existing values are preserved, and older configs missing the key
  keep `display`. A player gets a model entity only when their session's pack contains that model.
- In Bedrock client tests, leaving a world with 57 BetterModel models took about 13–18 seconds in entity mode,
  down from over 150 seconds in earlier display-mode tests. Leaving a world with 2,000 item displays took
  18–20 seconds, down from 150–300 seconds.

### Added

- Entity mode works with local Geyser and with twilight-proxy on Velocity and BungeeCord
  (`bedrock.entity-models: true` by default). ModelEngine entity tracking supports Folia's entity and region
  schedulers. See the [compatibility matrix](docs/COMPATIBILITY.md) for validation coverage.
- Build summaries give per-model display fallback reasons. `/twilight diagnose` and `/twilightproxy diagnose`
  show runtime model status and ModelEngine interaction diagnostics.
- Java `.mcmeta` texture animation and detection of conflicts with other Bedrock content tools are included
  from the prerelease. Configure them with `generation.animated-textures` and `integrations.conflicts`.

### Changed

- Display contract v3 reduces client work when leaving heavy scenes. Item-display updates are merged and
  budgeted per session, with nearer displays prioritised and only changed properties sent.
- Item displays use item dye colours for bone tints and damage flashes. Java multiplies the texture by the
  tint, while Bedrock mixes it in as an overlay, so the same tint can look brighter on Bedrock.

### Fixed

- Fixed Bedrock attacks and right clicks that could miss ModelEngine models at close range or when aiming
  low in 1.0.2-pre.1. ModelEngine ignored clicks that landed on its bone displays or packet-only pivots.
  Clicks on those entities and the base entity now reach the
  model's hitbox in entity and display modes, including restored models, Folia and Velocity or BungeeCord
  with twilight-proxy. Proxy and backend negotiate the routing capability so older peers keep working.
- ItemsAdder's `output/generated.zip` no longer stops a pack build when its ZIP headers declare incorrect
  entry sizes.
- BetterModel models on living entities no longer turn twice with their carrier. The dismount hint is
  translated for every supported Bedrock locale.
- Existing models are discovered after startup and reload. BetterModel carrier lookup avoids unsafe
  off-thread access. Proxy switches clear model entities from the previous backend.
- Fixed model reconciliation with relocated Geyser classes on Velocity and misleading proxy rate-limit
  warnings for ignored updates.
- HTTP pack links work across differing game and download addresses, including NAT and NetherNet, when
  `pack-host.require-player-address: false` is set.
- Skipped recipes are logged once at info level with the recipe identifier. Direct servers no longer report
  a remembered proxy. The Twilight chat and console prefix displays its section sign correctly.

### Security

- The signed model channel enforces per-backend traffic and retained-state budgets and checks replay and
  update ordering. Queued Geyser work is bounded per session, including for slow clients.
- Pack hosting tightens request and connection limits. Resource ingestion checks archive, image, animation
  and model limits before expensive processing.
- Each source ZIP entry read counts once toward the archive's expanded `generation.maximum-source-bytes`
  budget, with a 128 MiB expanded ceiling per entry. Entries outside `assets/` and `data/` are not decompressed. The
  proxy pack manifest check and vanilla asset cache also enforce their limits on actual expanded bytes.

### Upgrade notes

- Rebuild the Bedrock pack for display contract v3. On a proxy network, update Twilight on the backends and
  twilight-proxy on the proxy, then publish the rebuilt backend packs.
- Geyser registers new or changed entity models from published packs at startup, like custom items. Restart
  the server after the build, or the proxy after it receives the packs. Affected models use displays until
  registration. `geyser.restart-for-item-changes: when-empty` covers local entity models and
  `item-mappings.restart: when-empty` covers the proxy.

## 1.0.2-pre.1 - 2026-11-28

- New setting `generation.animated-textures`: `full` (default) exports animated textures as described below,
  `simple` is cheaper (blocks as in `full`; held items and displays get at most 8 evenly sampled states and no
  pre-rendered interpolation), `off` shows the first frame only and gives the pack of a version without animation
  support. Animation exports are smaller: equal state textures are shared across items, equal neighbouring states
  merge into longer steps, and states are written as indexed PNGs. On a real ItemsAdder pack with 358 animated
  items the pack is 45.2 MB with `full` (65.1 MB before), 41.3 MB with `simple` and 36.4 MB with `off`.
- Animated textures (`.png.mcmeta`) play on Bedrock where Bedrock can show them. Java's frame order, per-frame
  times, frame size (also non-square frames) and `interpolate` are read like Java's sprite loader (frames with a
  missing index or a time below one are skipped; a frame size that does not divide the image draws the missing
  texture, as on Java, instead of failing the item).
  - Custom blocks play as Bedrock flipbooks (`textures/flipbook_textures.json`): the sequence and the per-frame
    times become a frame list with the common tick unit, and an interpolated texture with equal frame times uses
    Bedrock's own frame blending. Interpolation that Bedrock cannot blend (unequal frame times, several
    interpolated textures in one block model) shows the nearest frame and a notice says so.
  - Held items and item displays (furniture, model bones, vanilla items and blocks shown as displays) play through
    texture frames that a render controller picks by time. Interpolated frames are rendered into extra states, within
    limits. Flat animated items are drawn by an attachable instead of the item icon so their held model can
    animate; the inventory icon of any item stays its first frame, because Bedrock's item atlas cannot animate.
  - Limits never fail a build: very long cycles, many states or very large textures freeze the slowest animation on
    its first frame with a notice. Armour layers, fonts and glyphs still show the first frame.
- Conflicts with other Bedrock content tools are detected at start and resolved automatically
  (`integrations.conflicts`, backend and proxy). With the GeyserModelEngine extension in Geyser's folder, Twilight
  keeps drawing ModelEngine and BetterModel bones (GeyserModelEngine can draw nothing for a model, for example on
  ModelEngine R4.1.0, and a missing model is worse than a doubled one) and logs one warning at every start: remove
  GeyserModelEngine, its extension and GeyserUtils, or set `model-bones: other` to leave models to it. With GeyserDisplayEntity or ScaffoldingExtension,
  Twilight's display bridge stays off instead of racing it for Geyser's `item_display`. Each decision is logged
  once with the setting that changes it (`model-bones`, `display-entities`: `auto`, `twilight`, `other`).
- Mapping files of other tools (java2bedrock.sh, Rainbow, hand-written) that map the same Java items as Twilight
  and a copy of Twilight's pack under another name are reported once per file (at most `max-notices`, then one
  summary line). `foreign-mappings: retire` moves them out of Geyser to `retired/`; the default only reports.
- New `/twilight diagnose` and `/twilightproxy diagnose`: which layers run and why the others do not (Geyser
  options such as `enable-custom-content: false`, Floodgate, Via, Folia and forks, missing GeyserModelEngine
  parts), plus every conflict finding; also saved to `reports/diagnostics.txt`.
- twilight-proxy announces its version with its capabilities (the flag bits stay compatible with older backends);
  a backend warns when the minor versions differ.
- New migration guide: [docs/MIGRATION.md](docs/MIGRATION.md).
- Documentation: the compatibility table no longer says MythicMobs mobs are not implemented; ModelEngine,
  BetterModel and MythicMobs mobs show through the item-display bridge (verified live on a backend and through a
  proxy), without a custom Bedrock entity.

## 1.0.1 - 2026-11-27

- BetterModel 3.3 models show on Bedrock. 3.3 writes every bone into one
  item definition that dispatches on the bone's custom model data; Twilight made a Bedrock item out of each bone
  (over a thousand, none of them the one Geyser picked for an item display) and the display bridge found nothing to
  show. Such bones now get display models like the bones of BetterModel 3.4 and ModelEngine, found by item model and
  custom model data. In item definitions that dispatch on a number (`range_dispatch`) the highest threshold a value
  reaches now wins, as on Java; the first entry used to win, which showed the wrong model of ascending lists.
- A font file with a stray trailing comma (an add-on pack's `font/default.json`, for example ItemsAdder's
  AddonTextures/MinionGUI) no longer stops the whole conversion in strict mode. Java reads the comma as a missing
  provider, logs an error and drops that pack's definition of the font; Twilight now does the same, with a notice
  ("font definitions are malformed and ignored, as on Java"), instead of rejecting the build.
- Documented that the custom blocks of a proxy network are one registry while each server's pack draws only its own
  states: a state another server turns into a block shows as a missing-texture cube or an invisible block on a
  server whose pack lacks it (see the wiki, Custom blocks).

## 1.0.1-pre.3 - 2026-11-27

- `geyser.elytra-per-player` also works with Geyser on the proxy: twilight-proxy reads the wings table of the pack
  each Bedrock player loaded, so every backend keeps its own elytras. Set the option on the backends; the proxy
  needs no setting. A player who switches servers without a transfer keeps the first server's wings table until
  rejoining.
- Custom bows and crossbows with a single model (no pull states) now move in first person while drawn on Bedrock,
  like Java: the weapon swings to the middle of the view with Java's own drawing pose, combined with the model's
  `firstperson_righthand` transform. Weapons with pull states and vanilla-looking ones are unchanged. The slight
  growth Java adds with the charge is not shown.
- Lit CraftEngine blocks (lamps, the lit copper coil) give off their light on Bedrock. CraftEngine keeps the
  `luminance` of a block in its server settings, not in the resource pack, so Twilight reads it from CraftEngine
  when a build starts and the Bedrock block emits the same light level. Needs a Geyser restart after the build
  that adds the light, like other block changes. Other content plugins' block light is not read.

## 1.0.1-pre.2 - 2026-11-27

- Invisible item frames: furniture and 3D items in frames facing north are drawn again, and frames facing east,
  west, up and down are no longer about one block out of place. Newer Geyser builds turn the frame entity by its
  facing after spawning it, and Twilight's display followed that turn. Visible frames are unchanged.
- Custom datapack biomes through the proxy (issue #3): with Geyser on Velocity or BungeeCord they showed as ocean
  on Bedrock. twilight-proxy maps each Bedrock player's custom biomes with the tables of the pack that player
  loaded, so backends with different custom biomes keep their own looks, also after server switches and
  reconnects, and a biome name shared by two servers no longer borrows the other's look. Needs both JARs.
  Backends without Twilight or with `world.bedrock-biome-matching: false` are unchanged. Biome-only changes while
  a player is online (seasons plugins, `/fillbiome`) show when the chunks are sent again.
- CraftEngine blocks built on cactus, sugar cane, sapling and oak leaves states (copper coil, reeds, flowers,
  saplings, palm leaves) show their own look on Bedrock with Java's collision and outline; leaves and cane-based
  blocks get Java's plains foliage and grass colour. Natural cactus, sugar cane, saplings and leaves stay vanilla
  unless the pack reskins those states on Java too.
- Block models taller or wider than Bedrock's 30 pixels per axis are trimmed by their outermost pixels with a
  notice, and parts without volume are skipped, because one invalid block makes Bedrock drop every custom block.
- Area effect clouds with radius 0 no longer show Geyser's particle swirl on Bedrock; entities riding them stay
  seated.
- New experimental option `geyser.elytra-per-player` (default `false`): a Bedrock player also sees their own
  custom elytra, standing and gliding, and vanilla elytras stay vanilla. It takes precedence over
  `elytra-override`, works with Geyser on the backend server (not yet on the proxy) and needs a Geyser restart
  after the first build with custom elytras.
- Identical content always builds a byte-identical pack across restarts (the texture order of multi-texture block
  models depended on the JVM run), so Bedrock players are not asked to download an unchanged pack again.

## 1.0.1-pre.1 - 2026-11-26

- Geyser 2.12.1 (build 1298) support: the Java entity type registry Twilight used is gone on that build, which broke
  item and block displays, furniture, dropped 3D items and point-cloud adaptation (an error at start). Twilight
  finds the registry on each build, and earlier Geyser 2.11 and 2.12 builds keep working. The menu and text layout
  reads Geyser's client UI profile on builds that changed it and falls back to the classic profile.
- Bedrock viewers see other players' custom elytras (CraftEngine, ItemsAdder, Oraxen, Nexo) with their own wings,
  standing and gliding, also when Geyser runs on the proxy. A Bedrock player's own custom elytra still looks vanilla
  to that player.
- New option `geyser.elytra-override` (default `false`): redraws the vanilla elytra itself with the custom wings,
  for servers whose only elytra is one custom skin. It changes every worn elytra on Bedrock, vanilla ones too.
- Large 3D handhelds (axes, tridents, pickaxes, shields) are scaled and placed like Java's first person view
  instead of showing 1.3 to 1.8 times smaller. Flat items, bows, crossbows and the third person view are unchanged.
- Models whose faces name their texture under a non-standard key are repaired during conversion instead of
  failing strict mode, with a `model-repaired` notice. Ambiguous faces still fail strict mode, now with the
  element and face in the message.
- Custom blocks keep Java's ambient occlusion and face shading: `"ambientocclusion": false` and `"shade": false`
  turn off Bedrock's `ambient_occlusion` and `face_dimming` for those materials.
- Resource pack host: a client banned for misbehaving is recorded as banned before the refusal is sent, so a
  reconnect that races the response cannot slip through.

## 1.0.0-beta.6 - 2026-10-18

- Worn custom armour shows on Bedrock players, armour stands and mobs: equipment assets (CraftEngine, Oraxen,
  1.21.2+ packs) and ItemsAdder's leather-coloured armour get their layers, dyed equipment keeps its colour, and
  wearable items that are not armour (hats, wings) can be equipped by Bedrock players.
- Models with inverted elements (`from` larger than `to`, such as CraftEngine's globe) draw the faces Java draws.
- Faces of asymmetric models are no longer mirrored east to west; items worn on the head face forward and held 3D
  models keep Java's first person pose, rotation and offset.
- Furniture in invisible item frames shows its model upright, as on Java.
- CraftEngine and ItemsAdder blocks on mushroom block states show their own look instead of a vanilla mushroom
  (Geyser's built-in pack overrode them).
- Grayscale textures keep their shade (they were much lighter on Bedrock).
- New builds reach Bedrock players without a restart or `geyser reload`: players who join afterwards get the new
  pack, including models of furniture seen for the first time. Only new custom items, blocks and player heads
  still need a restart, and Twilight no longer disconnects Bedrock players by reloading Geyser after a build.
- 1.21.4 servers: CraftEngine items whose model was only readable through a non-public class are converted again.
- Oraxen and Nexo: the start-up build waits for the pack they write at every start, so a restart no longer asks
  for another one. ItemsAdder: builds wait until its items are loaded and look again once it has rewritten its pack.
- A provider item that cannot be built is reported once as a notice instead of blocking the build; a missing
  bitmap font texture is a notice, as Java skips that font provider.
- Worn equipment texture paths stay under the 80 characters some Bedrock platforms accept.
- The JARs carry `LICENSE` and `NOTICE` in `META-INF`.

## 1.0.0-beta.5 - 2026-10-17

- Geyser 2.12 support, keeping Geyser 2.11: item and block displays, dropped 3D items, point-cloud adaptation and
  the network layer work on both (Geyser 2.12 dropped two registries and changed a packet field Twilight used).
- Item definitions of CraftEngine and other 1.21.4+ packs: properties Geyser's item mappings cannot read
  (`using_item`, `display_context`, pulling and use duration) become the state players see most instead of making
  Geyser refuse the item (topaz bows, crossbows, fishing rods and spears showed as their base item), and
  `fishing_rod/cast` and `bundle/fullness` get Geyser's names. A model named without a namespace is
  `minecraft:` as on Java (CraftEngine's custom block items showed as their base item).
- Armour trims on custom armour items (`trims/items/helmet_trim_gold` and the like) are recoloured like Java's
  atlas does instead of showing the missing texture.
- The same content always builds the same pack: providers that list their items in another order on every start
  (CraftEngine) no longer make every start ask for another restart.
- No stack overflow on entity data after a Geyser reload: Twilight's translator wrappers no longer wrap each other
  in a loop.
- A warning at start when TCPShield would refuse Geyser's connection (`enable-geyser-support: false`), with the
  setting that fixes it.

## 1.0.0-beta.4 - 2026-10-17

- `config.yml` of Twilight and of twilight-proxy is kept current at every start and reload: settings of a
  newer version are added with their defaults and explanations where the default file has them, invalid
  values (wrong type, out of range, unknown option) are set back to their defaults one by one with a
  warning, and a file that is not readable YAML is restored from the last version that worked (or the
  defaults). A copy of the old file is kept in `config-backups/` first (the newest ten); the new file is
  written atomically and only when it passes every check and stays the same in a second run, and a file
  Twilight wrote is never changed again by it, so repairs cannot loop. Comments, order, quoting, line
  endings, unknown keys (reported) and the administrator's own lists stay as they are; links, files that
  are not UTF-8, larger than 1 MiB or use YAML anchors are only read.

## 1.0.0-beta.3 - 2026-10-16

- Bedrock network layer on every Geyser Twilight runs on (backend or proxy): movement and data of entities a
  Bedrock player cannot see, behind them or behind walls of at least three solid blocks, are held back and
  merged, and sent as one up-to-date update when the entity comes into view or every few seconds. Distant
  entities get fewer movement updates, every connection has an update budget, and struggling connections
  get up to two zlib levels more. Every limit (view angle, distances, wall thickness, refresh, budget)
  defaults to `auto` and follows the player's ping and input rate. Entities with a name tag and display
  entities are never hidden by walls, nearby entities always get every update, and nothing but entity
  movement and data is ever held. `bedrock-network` in both configurations; `/twilight network` and
  `/twilightproxy network` show the effect per player. Line-of-sight workers default to half of
  spigot.yml's `netty-threads` (a quarter of the processors on a proxy), 1-4.

## 1.0.0-beta.2 - 2026-10-16

- Displays and holograms (FancyHolograms, DecentHolograms, furniture plugins, display builds), also when sent
  only as packets: block displays show the block state's model, rotated and tinted like Java; item displays show
  every item, flat ones as Java's one-pixel extrusion and items without custom data with their own model; the
  billboard modes face the camera and the brightness override sets the light as on Java. Each new item or block
  state is learned when a display first shows it and added by the next build.
- Dropped items of custom items with a 3D model lie on the ground with their model, bobbing and spinning like
  Java; other dropped items stay Bedrock's own.
- Display models no longer show a box's east texture on its west side (an item display or block display of a
  crafting table or a furnace looked mirrored).
- Player heads show their skins on Bedrock instead of Steve's, in menus of any plugin, hands, armour stands,
  item frames and holograms, on the server and through the proxy: Twilight learns the heads menus and the world
  show, reads the ones plugin configurations name (Base64 profiles, skin URLs and hashes, user names, HeadDatabase
  ids) and Geyser registers them as custom skulls (`geyser.player-heads`, `bedrock.player-heads`). Heads in item
  displays are drawn with their skin as Java draws them.
- Heads of players show their skins too: the skins of the players who join, Java and Bedrock, are kept
  (`player-skins.txt`, the 1024 most recent by default: `geyser.player-head-skins-of-players`) and registered
  after the heads the server shows, without starting a build or asking for a restart. The configuration scan
  reads TrMenu's `head:` and `skin:` forms, skips libraries, generated packs and per-player data, and limits
  each plugin's folder, so it covers every plugin of a large server in a few seconds.
- Chest titles without custom characters (no image, offset or shift) are no longer moved: they go out as Java
  sent them and show at Java's position in a label of their own, on desktop and on phones. Only titles that need
  it are laid out with spacers, so a plain title can no longer drift or disappear on devices whose GUI scale
  rounds the spacers.
- `/twilight menus` analyses the menus players open, whatever plugin made them: which titles Bedrock gets plain
  and which laid out, offset tags a plugin left unreplaced, characters the pack has no image for, player heads and
  custom items per menu, with the plugin that owns the menu (`reports/menus.json`).

## 1.0.0-beta.1 - 2026-10-15

First public beta of Twilight and twilight-proxy.

- Builds a Bedrock resource pack and Geyser item mappings from the server's plugins, datapacks and resource
  packs (ItemsAdder, CraftEngine, Nexo, Oraxen, BetterModel, ModelEngine, RealisticSeasons, CustomNameplates),
  validates the result and deploys it transactionally; strict builds keep the last good pack.
- Custom items with their models, 3D block items, custom blocks on note blocks, mushroom blocks and tripwire,
  sounds, and datapack and plugin biomes in their exact colours.
- Java text layout for Bedrock players: custom glyphs, negative and positive spaces, offset tags that content
  plugins left unreplaced (`:offset_N:`, `%img_offset_N%`, `%nexo_shift_N%`, `<shift:N>`), named fonts,
  translations, layered menu art, boss bars and Java's chest layout on desktop and on phones. Large glyphs sit
  on pages of their own, so phones load far less texture memory.
- Item displays: furniture and ModelEngine, BetterModel and MythicMobs mobs and NPCs follow Java's pose,
  interpolation and display context, also when plugins send them only as packets. Display models load in
  sheets, and only items the server shows get one.
- twilight-proxy for Velocity and BungeeCord forks (Waterfall, FlameCord): gives each Bedrock player the pack of
  the server they join and runs the text layout, translations, item displays, custom blocks and loading
  protection in the proxy's Geyser. Proxy and backends talk over signed plugin messages.
- Pack hosting over HTTP for fast downloads, an update check against GitHub and GitLab, and a developer API
  with events.
- License: the [Twilight License](LICENSE), the PolyForm Noncommercial License 1.0.0 with additional terms:
  Twilight may be built and run on any server or network, including ones that earn money; selling it, under
  any name, is not permitted; anyone who copies, quotes or adapts any part of it must credit Twilight
  ([NOTICE](NOTICE)).
- 279 tests pass (243 Twilight, 36 proxy).

---

## Türkçe

### Değişiklik günlüğü

Twilight'taki tüm önemli değişiklikler burada belgelenir.

#### 1.0.7 - 2026-12-25

Aşağıdaki 1.0.7 ön sürümlerinin (1.0.7-pre.1 ile 1.0.7-pre.4 arası) kararlı sürümüdür; 1.0.7-pre.4'ten sonraki değişiklikler şunlardır.

##### Düzeltilenler

- Birden çok görselden oluşan ad etiketleri, ad plakaları ve konuşma balonları (CustomNameplates) Bedrock'ta Java düzenini korur: plakanın parçaları birbirine değer, yazı plakanın üzerinde durur ve arka planlar kendi rengini gösterir.
- Bir varlığa binen yazı görüntüleri (oyuncuların, köylülerin, hayvanların ve mobların ad etiketleri) Bedrock'ta Java'daki yükseklikte durur.
- Tek bir ad etiketinin iki yazı görüntüsü Bedrock'ta artık bazı yönlerden birbirini örtmez; önceden balonun veya plakanın yazısı görünmeyebiliyordu.
- Oyuncu katıldıktan sonraki ilk anda gelen ad plakaları, oyuncu listesi adları, yeniden adlandırılmış eşyalar ve boss çubukları da Java düzenini alır. Önceden bir plaka, değişene kadar fazla aşağıda ve eksik parçalarla kalabiliyordu.
- Arka planı, simgesi ve yazısı üst üste binen boss çubuğu adları daha çok durumda katmanlı kalır: sıfırlama gerektirmeyen bir renk, Bedrock'un 256 karakterlik sınırında yer harcamaz ve yüzde işareti katmanları artık kapatmaz.
- BetterHud, Bedrock'un sekiz boss çubuğunu diğer eklentilerle paylaştığında bir can veya açlık çubuğu artık boş bir çerçeve olarak değil, ya bütün olarak gösterilir ya da hiç gösterilmez.
- Bedrock'ta BetterHud çubuğunun dolgusu, başka eklentilerin boss çubukları gösterilirken çerçevesinin içinde kalır; önceden altı piksele kadar aşağıda duruyordu.
- Boss çubuğu adındaki yüzde işareti Bedrock'ta iki kez (`80%%`) değil, bir kez gösterilir.
- Boss çubukları Bedrock'ta Java'daki sırayı korur. Geyser onları oyuncu katıldığında ve her dünya değişiminden sonra gelişigüzel bir sırayla yeniden oluşturur.
- Bedrock oyuncusu dünya değiştirdiğinde boss çubukları artık ara sıra kaybolmaz. İstemci yükleme ekranını kapatırken onları siliyordu; artık bundan sonra yeniden gönderilirler.
- Bedrock'un HUD animasyonları, BetterHud'unki gibi boss çubuğu görsellerini değiştiren paketlerle yeniden tam hızda çalışır. Başlıklar orada yaklaşık dört kat uzun kalıyordu: beş saniyelik başlık yaklaşık 19 saniye sürüyordu. Bir eklentinin değiştirmeden tekrarladığı boss çubuğu adı artık yeniden gönderilmez.
- Bedrock, bir paketin görünmez yaptığı renkteki boss çubuğunun çentiklerini artık Java gibi çizer; örneğin BetterHud paketiyle çentikli sarı çubuklar.
- Gösterildikten sonra bir varlığa binen yazı görüntüleri (örneğin eklenti yeniden yüklendikten sonra ad plakaları) Bedrock'ta artık yaklaşık 0,2 blok yukarıda kalmaz.
- `ui.java-tab-names` (proxy: `bedrock.tab-names`) açıkken bir eklenti bir oyuncunun sekme listesi adını değiştirdiğinde güncel sürümdeki Bedrock oyuncularının bağlantısı artık kopmaz.
- Bedrock'un oyuncu listesi bu adları düz yazıyla gösterir. Güncel sürümler renk kodlarını harf olarak yazıyordu, örneğin `§r§8[§r§cV`. Oyuncunun kendi adı da değişiklikleri izler.
- `ui.java-chat-sprites` açıkken kendi görünümü olmayan bir oyuncunun kafası, Java'dakiyle aynı varsayılan görünümü gösterir.
- Boss çubuğu adındaki simge ve yazılar Bedrock'ta da Java'daki gibi çubuğun önünde çizilir, artık arkasında kalmaz (örneğin Magic'in büyü simgesi).
- Magic'in asaları, büyü simgeleri ve sesleri Bedrock'a hiçbir kurulum gerekmeden ulaşır ([#9](https://github.com/siberanka/Twilight/issues/9)). Magic, kaynak paketinin bir kopyasını sunucuda tutmaz, oyunculara bir web adresi gönderir; bu yüzden dosya `sources.additional` ayarına elle eklenmedikçe Twilight dönüştürecek bir şey bulamıyordu. Twilight artık Magic'in gönderdiği paketi indirir, her derlemede değişip değişmediğine bakar ve adrese ulaşılamadığında son kopyayı kullanır. `sources.providers.magic: off` bunu kapatır.
- Magic'in asa arayüzü, Magic yapılandırması değiştirilmeden Bedrock oyuncularında görünür. Magic onu yalnızca paketini onaylayan oyunculara çizer, Bedrock oyuncuları ise bunu hiç yapmazdı; Twilight artık pakete sahip olduklarını Magic'e bildirir.
- `/oraxen reload all` ve `/nexo reload`, eklenti kendi paketini hâlâ yazarken artık eksik bir paket yayımlamaz; derleme, eklenti biten paketini duyurduğunda başlar.
- `item_model` değerinde ad alanı bulunmayan bir datapack eşyası artık derlemeyi durdurmaz.
- twilight-proxy arkasında ModelEngine ve BetterModel modelleri, sunucuya giren ilk Bedrock oyuncusuna bir dakikaya kadar gecikmek yerine girişten birkaç saniye sonra görünür.
- `ui.scoreboard-numbers: java` artık Geyser-Spigot ve Geyser-BungeeCord'da da sayıları gizler; önceden skor tablosu başlığı orada olduğu gibi kalıyordu. Özel fontu olmayan, örneğin yalnızca TAB kurulu sunucularda da çalışır; önceden ayar orada etkisizdi.
- Geyser 2.12 ile `ui.nametag-background: auto`, CustomNameplates kuruluyken renkli yazı görüntülerinin arka planını artık kaldırmaz.
- Twilight işlem günlüğünü kendi iş parçacığında oluşturur; yavaş bir disk, derleme başlarken sunucu iş parçacığını artık bekletmez.
- `/twilight rollback` var olmayan bir numarada geçerli aralığı söyler ve artık hata dökümü yazmaz; `/twilight diagnose` paket sunucusu başlatılamadığında gerçek nedeni gösterir.

##### Belgeler

- README, wiki ve uyumluluk tabloları satır satır kodla karşılaştırılıp düzeltildi; twilight-proxy'deki biyom renkleri, proxy yapılandırma örneği, özel blokların kullanabildiği bloklar ve `/twilight diagnose` buna dahildir.

#### 1.0.7-pre.4 - 2026-12-24

##### Düzeltilenler

- Bir sunucu 30 saniye içinde iki kez derleme yaptığında twilight-proxy artık eski pakette kalmaz. Sunucu ikinci paketin isteğini yok sayıyordu ve proxy onu ancak başka bir oyuncu katıldığında veya paket yeniden derlendiğinde alıyordu. Son gönderilenden farklı bir paket artık hemen aktarılır; o an karşılanamayan bir istekten 45 saniye sonra paket yeniden önerilir. Paketi aynı makinedeki sunucu klasöründen okuyan proxy'ler etkilenmiyordu.
- Geyser'i henüz açılmamışken twilight-proxy üzerinden katılan bir oyuncu, sunucunun eşya görüntülerinin modelleri olmadan ve sonra onlarla birlikte iki kez derleme yapmasına yol açıyordu; mobilyalar veya model kemikleri bir sonraki katılıma kadar Bedrock'ta görünmeyebiliyordu. Proxy artık sunucuya ne gösterdiğini söylemeden önce Geyser'in görüntü varlığını tanımasını bekler.

#### 1.0.7-pre.3 - 2026-12-23

##### Eklenenler

- Çalışan Geyser içerik yenilemesi sunuyorsa (`GeyserApi#refreshCustomContent()`; resmî Geyser derlemeleri sunmaz) Twilight, dağıtımdan sonra onu kullanır: yeni ve değişen eşyalar, bloklar, oyuncu kafaları, varlık modelleri, mob görünümleri ve trident mermileri, sonradan katılan Bedrock oyuncularına yeniden başlatmadan ulaşır; sunucuda da twilight-proxy'de de. Bağlı oyuncular katıldıkları içeriği korur ve bir kez yeniden bağlanmaları söylenir. Başarısız olan veya beş dakikadan uzun süren yenilemede olağan yeniden başlatma bildirimi verilir. Ayarlar: `geyser.runtime-refresh`, `geyser.runtime-refresh-players` ve proxy'de `item-mappings` altındaki aynı anahtarlar. Resmî Geyser ile hiçbir şey değişmez.

##### Düzeltilenler

- Bir moba binen eşya görüntüleri Bedrock'ta Java'daki yükseklikte durur. Display modundaki BetterModel modelleri zombide 0,55, domuzda 0,19 blok alçaktaydı.

##### Katkılar

- Çalışırken yenilemeyi [ege-kilavuz](https://github.com/ege-kilavuz) [#8](https://github.com/siberanka/Twilight/issues/8) içinde önerdi. Twilight tarafını siberanka bağımsız olarak tasarlayıp yazdı.

#### 1.0.7-pre.2 - 2026-12-23

##### Düzeltilenler

- Blockbench 4.x veya daha eski sürümle kaydedilmiş ModelEngine ve BetterModel modellerinin animasyonları, `models.render: auto` iken Bedrock'ta artık doğru yönde oynar. X ve Y dönüşleri ile yana hareketleri ters çevriliyordu; bu yüzden kollar, kanatlar, boyunlar veya gövdenin tamamı yanlış yöne bükülebiliyordu, `render: display` ise doğruydu. Blockbench 5 ile kaydedilen modeller etkilenmiyordu.
- `models.render: auto` iken ModelEngine modelleri dönerken artık koltuklarından uzaklaşmaz. Modelin kök kemiği Blockbench'te ortalanmamışsa gövde, modelin merkezi yerine o kemiğin etrafında dönüyordu ve binici yanlış yerde görünüyordu: merkezden 2,25 piksel uzaktaki bir kök kemikte yaklaşık 0,28 blok, 2 ölçekte bunun iki katı. Bu, her ModelEngine sürümünde oluyordu.
- `models.render: auto` iken ModelEngine modelleri artık zeminin 0,125 blok altında değil, zeminin üzerinde durur.
- Ters kinematik (IK) kullanan modeller artık `inverse-kinematics` nedeniyle görüntü modunda gösterilir, çünkü Bedrock bu zinciri çözemez. Önceden etkilenen uzuvlar hiçbir uyarı olmadan yanlış pozda kalıyordu. Bu, IK hedefi olan BetterModel modellerini ve başka eklentilerin eklediği zincirler dahil ModelEngine R4.2.0 ve üstünü kapsar; daha eski ModelEngine sürümleri IK'yi yok saydığından modelleri değişmez.

#### 1.0.7-pre.1 - 2026-12-22

##### Eklenenler

- `/twilight diagnose`, varlık modeli bölümüne ModelEngine ve BetterModel için birer `Model provider` satırıyla başlar: `not installed`, `disabled`, `<version>: attached`, `<version>: attached (incomplete, missing ActiveModel.getScale)` (yalnızca ModelEngine) veya `<version>: API not reachable (<missing class or method>); its models stay in display mode`. Önceden sessiz kalan eksik ve erişilemeyen API durumları artık birer kez uyarı olarak da günlüğe yazılır.

##### Değişenler

- `geyser.learn-inventory-items` açıkken oyuncunun envanteri ve imleci, envanterde tıklama veya sürüklemeden yarım saniye sonra ve el değiştirmeden sonra kontrol edilir; menü eklentisinin tıklamayı iptal edip eşyayı kendisinin vermesi de buna dahildir. Önceden bu eşyalar envanter kapatma, eşya alma, katılma veya çıkışı beklerdi. Yarım saniyeden sonra verilen eşyalar yine bu olaylardan sonrakini bekler; tıklanan menü simgesi asla öğrenilmez.
- Kullanılmayan oturma konumu ofset kodu kaldırıldı; görünür değişiklik yoktur.

##### Katkıda bulunanlar

- İki fikir de [ege-kilavuz](https://github.com/ege-kilavuz) tarafından önerildi: sağlayıcı tanılaması ([#6](https://github.com/siberanka/Twilight/pull/6)) ve envanter öğrenimi ([#7](https://github.com/siberanka/Twilight/pull/7)). siberanka ikisini de bağımsız kod ve testlerle yeniden uygulayıp genişletti.

#### 1.0.6 - 2026-12-19

Aşağıdaki 1.0.6 ön sürümlerinin (1.0.6-pre.1 ile 1.0.6-pre.18 arası) kararlı sürümüdür; 1.0.6-pre.18'den sonra sürüm numarası dışında değişiklik yoktur.

##### Özet

- Üst üste binen gliflerden oluşan HUD'lar (CustomNameplates, TAB, AuraSkills, Magic, BetterHud, CustomFishing) Bedrock'ta Java düzenini korur; boss çubukları Java'nın renklerini kullanır; kimlikle gösterilen datapack diyalogları ve sunucu bağlantısı etiketleri dahil Java diyalogları özel font simgelerini ve çevirileri gösterir; yazı görüntüleri Java'nın billboard ve hizalamasını izler.
- İsteğe bağlı Java yazısı: `ui.java-item-text`, `ui.java-tab-names`, `ui.sidebar-width: java`, `ui.scoreboard-numbers` ve `ui.java-chat-sprites` (blok ve eşya sprite'ları ile oyuncu kafaları, Geyser twilight-proxy üzerindeyken de).
- Java 1.21.4+ eşya tanımlarından eşyalar, datapack takasları, öğrenilen envanter eşyaları, `generation.held-weapons` ile Java'nın yay ve arbalet çekme süreleri, eşya görüntülerinde tam boya renkleri, özel mızraklar için Riptide ve Java'nın skin temizliği.
- Java ve Bedrock oyuncuları için `/twilight menu` operatör menüsü.

#### 1.0.6-pre.18 - 2026-12-19

##### Düzeltilenler

- Başladıktan birkaç saniye sonra durdurulan bir sunucu, eklenti yapılandırmalarındaki oyuncu kafalarının taranmasından kaynaklanan yığın izli bir uyarı artık yazmaz.

##### Belgeler

- `ui.java-item-text` yaratıcı mod envanterlerinde canlı test edildi: adlandırılmış bir eşyayı taşımak sunucudaki eşyayı değiştirmez.
- Riptide büyülü özel mızraklar Geyser 2.12.2 üzerinde canlı test edildi ve yağmurda Bedrock oyuncularını fırlatır; istemcinin onları doldurmadığını söyleyen önceki not artık geçerli değildir.

#### 1.0.6-pre.17 - 2026-12-19

##### Eklenenler

- `ui.java-chat-sprites` açıkken Java 26.1+ sohbetindeki oyuncu kafası nesneleri Java boyutunda 8x8 yüz olarak, istenirse şapka katmanıyla çizilir. Skin'ler nesnenin dokularından, katılmış oyunculardan, Mojang profil hizmetinden (`generation.download-vanilla-assets` açıkken; `cache/chat-head-profiles.txt` içinde önbelleğe alınır) veya Java'nın varsayılan skin'lerinden alınır.

##### Düzeltilenler

- Paketinde özel font olmayan sunucular artık sohbet sprite'larını öğrenir; önceden yazı yerleşimli bir paket oluşana kadar hiçbir sprite öğrenilmiyordu.
- Oyuncu skin'leri Java'daki gibi temizlenir: eski 64x32 bir skin'in hiç saydam pikseli olmayan şapka katmanı yok sayılır; böylece Notch'unki gibi kafalar kafa modellerinde artık siyah kare göstermez. Önceki sürümlerin önbelleğe aldığı skin'ler yeniden kullanılır.

#### 1.0.6-pre.16 - 2026-12-19

##### Eklenenler

- Geyser twilight-proxy üzerindeyken proxy, yerleştirdiği sohbet blok ve eşya sprite'larını imzalı paket kanalı üzerinden oyuncunun arka ucuna bildirir; `ui.java-chat-sprites` açıksa o arka uç bunları sonraki derlemeden sonra çizer. Twilight ve twilight-proxy'nin ikisi de güncellenmelidir.
- Datapack'lerin kaydettiği ve kimlikle gösterilen diyaloglar (duraklatma menüsü ve hızlı eylem diyalogları dahil) ile özel sunucu bağlantısı etiketleri Bedrock'ta Java yazı yerleşimini ve özel font simgelerini alır.

##### Düzeltilenler

- Yeni görülen bir sohbet sprite'ı her zaman paket derlemesi başlatır; önceden başka bir şey değişmemişse otomatik derleme atlanıyordu.

#### 1.0.6-pre.15 - 2026-12-19

##### Düzeltilenler

- `geyser.learn-inventory-items` açıkken modeli aynı kalıp bileşenleri değişen öğrenilmiş bir eşya (örneğin yeni kanatlar verilen bir elytra) sonraki paket derlemesinde güncellenir. Önceden ilk kaydedilen biçim yeniden başlatmadan sonra geri geliyordu ve özel bir elytra Bedrock'ta kanatlarını kaybedebiliyordu.

#### 1.0.6-pre.14 - 2026-12-19

##### Düzeltilenler

- `generation.held-weapons` açıkken özel yaylar Bedrock'ta çekme modellerini Java'nın çekme sürelerinde (0,65 ve 0,9 saniye) değiştirir. Güncel Bedrock istemcileri çekerken bekleme modelinde kalıyordu.
- `generation.held-weapons` açıkken özel arbaletler üç doldurma modelini Java'nın sürelerinde (Hızlı Doldurma olmadan 0,725 ve 1,25 saniye) gösterir. Önceden arbalet dolana kadar ilk doldurma modelinde kalıyordu.
- Çekme modellerini `pulling` ve `pull` koşullarıyla listeleyen eski paketlerdeki yaylar varsayılan yapılandırmada da aynı düzeltmeyi alır.
- `geyser.learn-inventory-items` açıkken bir oyuncunun komutla veya bir eklentiden aldığı eşyalar artık her paket derlemesinde ve oyuncu çıkarken kaydedilir. Önceden o oyuncu bir envanter açmadan veya yeniden katılmadan önceki bir yeniden başlatma, eşyaları başka bir derleme ve yeniden başlatmaya kadar Bedrock paketinden çıkarıyordu.

#### 1.0.6-pre.13 - 2026-12-19

##### Değişenler

- Mobilya ve süslemeler dahil Java eşya görüntülerindeki boyalı eşyalar, tanım bir katmanı `minecraft:dye` ile renklendirdiğinde ve eşya yığınında `dyed_color` olduğunda artık Java'nın çarpılmış rengiyle eşleşir: beyaz boya rengini alır, gri koyulaşır ve siyah siyah kalır.
- Sunucu gösterilen boya renklerinden eşya modeli başına en fazla 16 tanesini `displayed-items.txt` içinde saklar; sonraki paket derlemesi önceden renklendirilmiş modelleri ekler. O zamana kadar ve sınırın ötesinde önceki yarım güçlü kaplama kullanılır.
- ModelEngine ve BetterModel kemik renkleri, hasar parlamaları ve özel model verisi renkleri çalışma zamanında değiştikleri için yarım güçlü kaplamayı kullanmaya devam eder.

#### 1.0.6-pre.12 - 2026-12-19

##### Eklenenler

- `/twilight menu` (takma ad `gui`, izin `twilight.admin`) oyuncular için bir operatör menüsü açar; konsol alt komutları kullanmaya devam eder ve mevcut komutlar değişmez.
- Status, Scan, Convert, Deploy, Roll back, Reload, Diagnose, Network ve Sources ilgili komutların işlemlerini çalıştırır; sonuçlar sohbette görünür ve uzun işlemler arka planda çalışır. Roll back önceki Geyser anlık görüntüsünü geri yükler.
- Sources, ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel, ModelEngine, CustomNameplates, BetterHud ve RealisticSeasons için `sources.providers` modunu ve eklentinin kurulu olup olmadığını gösterir. Bir sağlayıcıyı seçmek auto, generated, contents ve off arasında sırayla geçiş yapar; bir anahtar `sources.datapacks` ayarını kontrol eder. Her değişiklik `plugins/Twilight/config.yml` dosyasında yalnızca o değeri yazar, yorumları, diğer ayarları ve düzeni korur, ardından yapılandırmayı yeniden yükler. Başka bir Twilight işlemi sırasında değişiklikler reddedilir; paketi yeniden derlemek için Convert kullanılır. Sayfada Back de bulunur.
- Java oyuncuları eşya alınamayan bir sandık menüsü kullanır; aynı sunucudaki Geyser üzerinden gelen Bedrock oyuncuları aynı düğmeleri içeren yerel bir form alır. Geyser çalıştıran Velocity veya BungeeCord proxy arkasındaki Bedrock oyuncuları Geyser'ın gösterdiği sandık menüsünü alır.
- `/twilight menus` raporunda Twilight'ın kendi menüsüne yer vermez.

#### 1.0.6-pre.11 - 2026-12-19

##### Eklenenler

- `ui.java-text-surfaces` ve `ui.java-text-layers` ile (ikisi de varsayılan) katmanlı başlık ve alt başlıklar en fazla dört etiket kullanır. Normal başlıklar Bedrock kutusunu korur; Java kutu çizmediği için katmanlılarda kutu çıkarılır. Normal başlık ve alt başlıklar eskisi gibi görünür. Değişiklik sonraki paket derlemesinde uygulanır.
- CustomFishing 2.3.29 kaynak paketiyle ve EcoItems 2026.50 ücretsiz sürümü eco 2026.50 ile Paper 26.3, Geyser 2.12.2 ve bir Bedrock istemcisinde test edildi: CustomFishing mini oyun başlık ve alt başlık çubukları Java'daki konumlarındaydı; yarışma mesajları, eşyalar ve pazar menüsü kontrol edildi. EcoItems eşya adlarını gösterdi ve ücretsiz sürümünde dönüştürülecek özel doku yoktur.

##### Notlar

- Hiçbir fontun sağlamadığı emojiler, örneğin CustomFishing'in olta emojisi, Java'da da Bedrock'ta da eksik karakter kutusu olarak görünür.

#### 1.0.6-pre.10 - 2026-12-19

##### Eklenenler

- BetterHud HUD'unu Bedrock'a gönderdiğinde Twilight, BetterHud paketiyle yeniden derlemeden sonra onu Java'daki konumlarda gösterir. BetterHud'ın varsayılanı bu durumu değiştirmez.

##### Bilinen sınırlar

- Bedrock'un sekiz boss çubuğu diğer eklentilerle paylaşılır; sığmayan HUD katmanları gösterilmez. BetterHud'ın HUD'u Java'da başka bir eklentinin satırıyla çakıştığında (pusulası CustomNameplates'in bilgi satırının üstünde), Bedrock'ta da aynı şekilde çakışır.

#### 1.0.6-pre.9 - 2026-12-18

##### Eklenenler

- Veri paketi keşfi Minecraft 26.x köylü ve gezgin tüccar ticaretlerinin girdilerini ve çıktılarını okur, `given_item_modifier` değiştiricisini yalnızca çıktıya uygular; böylece yalnızca ticaret sonucu olan eşyalar Bedrock eşlemesi alır. Bu, veri paketi keşfi kapsamında varsayılan olarak açıktır ve yalnızca eşya ekler.
- İsteğe bağlı `geyser.learn-inventory-items`, son derlemeden sonra bulunan özel eşyaları hatırlar ve yaklaşık bir dakika sonrasına derleme planlar; Geyser eşya değişiklikleri için `geyser.restart-for-item-changes` ayarının açıkladığı yeniden başlatma gerekir.

##### Bilinen sınırlar

- Doğrudan envantere konan eşyalar sonraki envanter kapatma, eşya alma veya katılmada fark edilir; yalnızca sayıları, adları, açıklamaları veya büyüleri değiştiren ganimet işlevleri değerlendirilmez; yalnızca arka uç biyomlarının değişmesi derleme başlatmaz.

#### 1.0.6-pre.8 - 2026-12-18

##### Eklenenler

- `ui.sidebar-width`, `bedrock` (varsayılan, paket değişmez) veya Bedrock'un başlık için 170, satır için 100 piksellik kırpmaları olmadan yan tablo gövdesini yeniden oluşturan `java` değerini seçer. Değişiklik paket yeniden derlemesi gerektirir; sayılar `ui.scoreboard-numbers` ayarını izlemeye devam eder. Twilight paketinin kullanıldığı her yerde, Geyser-Spigot'lu Paper ve twilight-proxy arkasındaki kurulumlar dahil çalışır.

##### Bilinen sınırlar

- Arka plan paneli için geniş görsel ve negatif boşluklar kullanan başlıklarda yazı görselin üzerine değil yanına yerleşebilir. Yan tablonun arka plan rengi ve sekme listesindeki skor tablosu değişmez.

#### 1.0.6-pre.7 - 2026-12-18

##### Eklenenler

- Geyser-Spigot'lu Paper'da `ui.java-chat-sprites` seçeneğini açarak Java 26.1+ sohbetindeki blok ve eşya nesnelerini Java boyutunda satır içinde gösterin. Varsayılanı `false` değeridir; `ui.java-text-layout` ve yeniden başlatma gerektirir. Twilight en fazla 1024 sprite hatırlar ve yeni bir sprite görüldükten yaklaşık bir dakika sonra paket oluşturmayı planlar; bir pakete en fazla 512 sprite girer.
- Yeni paket oluşturulup oyuncuya ulaşana kadar sprite'lar adlarıyla görünür. Dokular sunucu kaynak paketlerinden veya `generation.download-vanilla-assets` açıkken (varsayılan) resmî vanilla varlıklarından alınır; animasyonlu, kare olmayan ve eksik dokular adlarıyla görünmeye devam eder.

##### Bilinen sınırlar

- Oyuncu kafaları yazı olarak kalır; sohbetin tıklama ve üzerine gelme olayları Bedrock'ta gösterilmez ve `fallback` kullanılmaz. Geyser twilight-proxy'de çalışırken sprite'lar öğrenilmez. Ayar kapalıyken dosya veya ek paket içeriği oluşmaz ve sohbet değişmez.

#### 1.0.6-pre.6 - 2026-12-18

##### Eklenenler

- Geyser-Spigot'lu Paper'da `ui.java-tab-names` veya twilight-proxy'de `bedrock.tab-names` ile Java sekme listesi adlarını Bedrock oyuncu listesi için isteğe bağlı açın. İkisi de varsayılan olarak `false` değerindedir ve ilgili yazı yerleşimi ayarını gerektirir; arka uç ayarı yeniden başlatıldığında uygulanır. Ad değişiklikleri yeniden gönderilir, temizlenen adlar kullanıcı adına döner ve hata durumunda Geyser'in listesi değişmez.

##### Bilinen sınırlar

- Bedrock bu adları komut önerilerinde de kullanır. Sekme listesi üst ve alt bilgileri, ping ve yalnızca skor tablosu takım önekleri ve soneklerinden oluşan adlar kapsanmaz.

#### 1.0.6-pre.5 - 2026-12-18

##### Eklenenler

- Geyser-Spigot'lu Paper'da `ui.java-item-text` veya twilight-proxy'de `bedrock.item-text` ile eşya adlarında ve açıklamalarında paket görsellerini isteğe bağlı açın. İkisi de varsayılan olarak `false` değerindedir ve ilgili yazı yerleşimi ayarını gerektirir. Sunucudaki eşyalar değişmez; örste düzenlenen adlar sunucuya düz harfler olarak ulaşır.

##### Düzeltilenler

- Geyser 2.12.x üzerinde dikey ve yatay yazı görüntüsü billboard'ları artık kameraya döner; sola veya sağa hizalı satırlarda Java font genişlikleri kullanılır. Genişliği bilinmeyen satırlar ortalı kalır. Bu, `ui.java-text-surfaces` ayarını (varsayılan `true`) izler.

##### Bilinen sınırlar

- Yaratıcı mod envanterleri henüz canlı test edilmedi. Yazı görüntüsü gölgeleri çizilmez, eşit olmayan ölçek eşit görünür ve Geyser uzun satırları kendi genişliklerine göre böler. Geyser 2.11.3 hâlâ ad etiketleri kullanır.

#### 1.0.6-pre.4 - 2026-12-18

##### Eklenenler

- Java diyalogları (Minecraft 1.21.6 ve yenisi), Bedrock formlarında sohbetle aynı Java yazı yerleşimini kullanır: özel font simgeleri paket görselleriyle gösterilir ve çeviri anahtarları çözülür. Düz yazı, eski renkler ve Türkçe harfler değişmez.
- Başlıklar, dış başlıklar, gövde yazısı, eşya açıklamaları, düğme ve giriş etiketleri, tek seçenekli seçim adları ve 8 seviyeye kadar satır içinde iç içe diyaloglar kapsanır. Geyser-Spigot'lu Paper ve twilight-proxy'de (Velocity ve BungeeCord) `ui.java-text-surfaces` (varsayılan `true`) izlenir; yeni seçenek veya yeniden derleme gerekmez. Geyser 2.11.3 ile 2.12.2 arasında çalışır ve hata durumunda Geyser'in özgün diyaloğuna geri döner.
- Kapsam dışı: kayıt kimliğiyle belirtilen diyaloglar ve sunucu bağlantıları diyaloğu Geyser'in yazısını korur; Geyser düğme ipuçlarını göstermez. Yazılan metin, varsayılanlar, eylem kimlikleri, komutlar, URL'ler ve seçenek kimlikleri hiç değiştirilmez.

#### 1.0.6-pre.3 - 2026-12-18

##### Eklenenler

- `ui.scoreboard-numbers`, `shown` (varsayılan), `hidden` veya boş ya da sabit sayı biçimleri için sayıları gizleyen `java` değerini seçer. `java`, Java yazı yerleşimini gerektirir; yoksa bildirimle `shown` kullanılır. Değişiklik yeniden derleme gerektirir.
- Geyser-Spigot arka ucu ve twilight-proxy özel üç dişli mızrak Riptide fırlatışlarını köprüler; sunucu dönüşü başlattığında bakış yönünde tick başına 0,75 x (1 + seviye) blok uygular. Vanilla mızraklara dokunulmaz. Twilight eşlemeleriyle Geyser 2.12.2 üzerinde Bedrock istemcisi özel mızrağı doldurmaz, bu yüzden dönüş başlamaz; köprü istemcinin mızrağı kullanabildiği yerlerde çalışır (2.12.1 üzerinde yağmurda gözlendi). Özel mızrakların Bedrock'ta kullanılabilir olması ayrıca planlanıyor.

##### Dahil edilmeyenler

- GPL-3.0 lisanslı GeyserFontFixer font paketi: Bedrock'un kendi fontu Java'nın çizdiği karakterlerin neredeyse tamamını çizer; 80 nadir karakter farklıdır.
- Flat glass panes arayüzü: sabit Bedrock eşya kimlikleri istemci sürümü ve özel eşyalarla değişir, yanlış eşya çizilebilir.
- No Red Scoreboard Numbers paketi: lisansı yoktur; yerine `ui.scoreboard-numbers` kullanılır.

##### Katkıda bulunanlar

- Skor tablosu sayıları ([#7](https://github.com/engrkarlo/Twilight/pull/7), birlikte sunulan paketler) ve özel mızrak Riptide ([#8](https://github.com/engrkarlo/Twilight/pull/8)) fikirleri Karlo_W'nun ([engrkarlo](https://github.com/engrkarlo)) [fork'undan](https://github.com/engrkarlo/Twilight) gelir. siberanka bunları bağımsız kod ve testlerle yeniden uyguladı; bunları Java ile birebir skor tablosu moduyla genişletti.

#### 1.0.6-pre.2 - 2026-12-18

##### Eklenenler

- Özel model verili eşyaları eski model geçersiz kılmaları yerine vanilya eşya tanımında
  (`assets/minecraft/items/<eşya>.json`) tanımlayan Java 1.21.4 ve sonrası paketler artık Bedrock özel eşyası olur.
  Magic eklentisinin asaları bir örnektir; önceden düz çubuk görünüyorlardı. Eski geçersiz kılmalar önceliğini korur.
- İsteğe bağlı `twilight.textDump` sistem özelliği (bir dosya yolu), destek için yerleşim köprüsünün işlediği her
  yazı paketini yeniden yazımdan önce ve sonra kaydeder. Varsayılan olarak kapalıdır; boyut sınırlarıyla arka plan
  iş parçacığında yazar.

##### Düzeltilenler

- CustomNameplates'in eylem çubuğu başka bir eklentinin glif satırını (örneğin Magic'in asa arayüzünü) içine
  alabilir. Her glifi Java konumuna koymak daha fazla katman gerektirdiği için satır tek etikete düşüyor, gömülü HUD
  simgeleri yan yana olacak şekilde sağa kayıyordu. Eylem çubuğu artık 8 katmana kadar kullanır (sandık başlıkları
  ve boss çubukları 4'te kalır).
- Skor bileşeni olarak gönderilen CustomNameplates eylem çubuğu Bedrock'a ham karakterler olarak ulaşıyordu; skor ve
  NBT bileşenlerinin alt öğeleri artık Java'daki gibi yazı olarak yerleştirilir.
- Katmanlı boss çubuğu adları (CustomNameplates HUD'u) on iki blok boyutu profilinden sığan ilkini kullanır ve
  doldurulan bir blok bir iki düz boşluğu aralayıcıya çevirebilir. Eskiden tek ve hizasız satıra düşen uzun ya da
  düzenlenmiş CustomNameplates boss çubukları düzenini korur.
- Hiçbir paketin gizlemediği her boss çubuğu rengi paketin ya da Java'nın kendi görselleriyle çizilir; mavi, pembe
  ve diğerleri Bedrock'un renklendirdiği çubuk yerine Java ile aynı görünür.
- Paketlerin Java'nın eski unicode sayfalarından çizdiği karakterler (örneğin CustomNameplates karşılamalarındaki
  CJK yazı) Java genişlikleriyle yerleştirilir; karşılamalar arka planlarının üzerine oturur.
- Java'nın eylem çubuğuyla aynı gösterdiği üst katman sistem sohbeti, Bedrock ipucu kutusu yerine eylem çubuğu
  yerleşiminden geçer.
- Java yazı yerleşimi açıkken Bedrock'un koyu eylem çubuğu kutusu özel glif olmasa da temizlenir.
- Bedrock'un özel kullanım sayfalarına sığmayan fontlar (BetterHud'ın Unifont fontunda 114.000 glif var) derlemeyi
  durdurmak yerine bir bildirimle Bedrock'un kendi fontuna düşer.

#### 1.0.6-pre.1 - 2026-12-17

##### Düzeltilenler

- Üst üste binen gliflerle çizilen eylem çubuğu HUD'ları (örneğin Magic eklentisinin büyü çubuğu) Bedrock'ta artık
  simgelerini çerçevelerinin içinde gösterir. Böyle bir HUD eylem çubuğunun sahip olduğundan fazla yazı katmanına
  ihtiyaç duyuyordu; yerleşim de glifleri yan yana çizmeye dönüyordu. Eylem çubuğu artık 6 katmana kadar kullanır
  (sandık başlıkları ve boss çubukları 4'te kalır) ve tam yerleşim yoksa bir glif boş alana bir piksel sağa
  kayabilir. Önceki sürümlerin derlediği paketler bir sonraki derlemeye kadar 4 katmanla kalır.
  [Sorun #4](https://github.com/siberanka/Twilight/issues/4) ile bildirildi.

#### 1.0.5 - 2026-12-13

##### Eklenenler

- CraftEngine'in kendi Geyser uzantısı (CraftEngine 26.11) artık algılanır; arka uçta ve twilight-proxy'de yeni
  `integrations.conflicts.craftengine-extension: auto | twilight | other` ayarı vardır (varsayılan `auto`). `auto`
  ile ve uzantının ürettiği `craftengine.cedata` varken Twilight, uzantının kaydettiği CraftEngine eşyalarını ve
  blok durumlarını, görüntü varlıklarını ve Java menü/yazı yerleşimini ona bırakır; geri kalan her şeyi dönüştürür.
  Önceden ikisi aynı eşyaları kaydediyordu: testimizde Geyser CraftEngine'in 94 eşya varyantını reddetti; artık hiç
  reddetmiyor. Veri yoksa uzantı hiçbir şey dönüştürmez ve Twilight CraftEngine'i eskisi gibi dönüştürür. Geyser
  proxy'deyken twilight-proxy kaydettiklerini süzer ve arka uçlara bildirir; arka uçlar da menü/yazı yerleşimi olmadan
  derler. `/twilight diagnose` ayarı gösterir ve her karar bir kez günlüğe yazılır.

##### Değişenler

- `frame-shadow-hitbox` artık varsayılan olarak açık (arka uçta `geyser.frame-shadow-hitbox`, proxy'de
  `bedrock.frame-shadow-hitbox`): model gösteren görünmez eşya çerçeveleri Bedrock'ta yuvarlak gölge bırakmaz ve
  vuruş ile tıklamaları almaya devam eder. 1.0.3 veya 1.0.4'ün yazdığı yapılandırmalar `false` değerini korur; elle
  `true` yapın.

##### Düzeltmeler

- Java'nın `consumable` veya `food` bileşenini taşıyan sağlayıcı ve envanter eşyaları (ItemsAdder, Nexo, Oraxen,
  CraftEngine ve diğerleri) artık bunu, veri paketi eşyalarında olduğu gibi Geyser eşlemelerine taşır; böylece
  Bedrock bunları kullanılabilir veya yenebilir sayar. Önceden böyle bir eşyayla Bedrock'ta tek dokunuş Java'daki
  "kullanma" durumunu saniyelerce açık bırakabiliyor, sağ tık eşyaları tekrar tekrar tetikleniyordu.
- Çok sayıda dosya içeren bir Geyser `extensions` klasörü, Twilight kurulu uzantıları okurken artık sınırsız bellek
  harcatmaz; başka araçların dosyalarından okunan dosya adları günlüğe yazılmadan önce temizlenir.

##### Uyumluluk

- Bedrock ile canlı test edildi: Oraxen 1.222.1, Velocity arkasındaki Paper 26.4'te (Geyser proxy'de, arka uçta
  ViaVersion ve ViaBackwards 5.13.0) ve Leaf 26.3'te; BetterModel 3.8.0, Paper 26.2 ve 26.3'te; CraftEngine 26.11
  Geyser uzantısıyla Leaf 26.3'te. CraftEngine 26.12-SNAPSHOT ve BetterModel 3.9.0-SNAPSHOT henüz Paper 26.4'te
  etkinleşmiyor (sağlayıcı tarafı).

#### 1.0.4 - 2026-12-12

##### Düzeltmeler

- Stellarity ve mobilya veri paketlerinin kullandığı görünmez eşya çerçevelerindeki sade vanilla eşyaları ve oyuncu
  kafaları artık eşya görüntüsü keşfiyle öğrenilir ve Bedrock'ta Java'daki gibi havada duran görüntü modelleriyle
  gösterilir. Görünür çerçeveler görüntü modeli olarak yine yalnızca özel eşyaları gösterir; dolu harita tutan
  çerçeveler Geyser'ın çerçevesini korur, böylece harita sanatı kendi içeriğini gösterir.

##### Katkıda bulunanlar

- Görünmez çerçeve düzeltmesi, Karlo_W'nun ([engrkarlo](https://github.com/engrkarlo))
  [fork'undaki](https://github.com/engrkarlo/Twilight) bir dala dayanır. siberanka bunu bağımsız kod ve testlerle
  yeniden yazdı ve dolu harita korumasını ekledi.

#### 1.0.3 - 2026-12-12

##### Öne çıkanlar

- Stellarity ve Terralith gibi veri paketi içerikleri, özel ekipman, eşya görüntüleri ve mob dokuları yeni ayarlarla
  Bedrock'a ulaşır. Her biri Paper 1.21.11 üzerinde Geyser 2.12.2 ve Bedrock 26.70 ile oyun içinde test edildi.
- Paper 26.3 (Folia 26.3 dahil) ve Geyser 2.12.2 desteklenir. Paper 26.4'te Twilight açılır ve paket derler; ancak
  Geyser 2.12.2 orada henüz başlamaz ve bir proxy üzerinden 26.4 arka sunucusuna bağlanamaz. 26.4'teki Bedrock
  oyuncuları, bu sürümü destekleyen bir Geyser sürümüne ihtiyaç duyar.

##### Eklenenler

- `generation.vanilla-item-names` (varsayılan `true`), adı olmayan dönüştürülmüş eşyalara Bedrock'ta
  bulunduğu ölçüde oyuncunun dilinde temel eşya adını verir; Java'da verilmiş ad önceliklidir.
- `generation.max-animated-texture-frame` (varsayılan `0`), animasyonlu model atlası karelerini isteğe bağlı
  64–2048 piksel ile sınırlar; `0` özgün çözünürlüğü korur. Envanter simgeleri ve glifler etkilenmez.
- `generation.datapack-discovery`, tanınan statik komutlar, ganimet tabloları ve makro yerleştirmelerindeki
  özel eşya ve görüntü modellerini oyuncular karşılaşmadan önce keşfeder.
- `generation.datapack-static-analysis` keşif gerektirir; fonksiyonları, etiketleri, sabit argümanlı makroları,
  storage çağrılarını, komut NBT'sini ve yapıları sınırlı biçimde inceler; sorunlar derleme bildirimi olur.
- `geyser.datapack-head-limit` (varsayılan `0`), ek statik veri paketi ganimet kafalarını 0–4096 ile sınırlar.
  Sıfır yalnızca etkin/yapılandırılmış ve varlık kafalarını tutar; 4096 kapsamlı keşifle Geyser açılışını yavaşlatır.
- `generation.item-display-contexts`, özel model verisi veya koşulu olmayan eşyalarda envanter, sağ el ve
  çerçeve modellerini kullanır. Görülen eşyaların çerçeve modelleri sonraki derlemede oluşturulur.
- `generation.animated-equipment`, kanatlar dahil desteklenen giyilmiş dokuları `animated-textures`
  moduyla canlandırır; desteklenmeyen animasyonlar ilk karede kalır.
- `generation.wearable-rigs`, kanatlar dışında hazırlanmış zırh rig'lerini kullanır; geçersiz rig'lerde yerel
  zırh kalır. Oyuncunun şapka katmanının görünmemesi için kafa boyutundaki küpler uygun genişletme gerektirir.
- `generation.emissive-items`, sıradan elde tutulan eşyalarda eşleşen `_e` veya `_emissive` piksellerini
  parlatır. Büyülü eşyalar parlama olmadan büyü ışıltısını korur; animasyonlu dokular, eldeki silahlar ve
  giyilen ekipman parlamaz ve derleme bildirimlerinde adları yer alır.
- `generation.pack-texture-deduplication`, yinelenen üretilmiş dokuları paylaşır; vanilla ve font yolları hariçtir.
- `generation.placed-furniture`, yerleştirilmiş mobilya modellerine öncelik verir ve bunları eşya görüntülerine
  ekler; eşya görüntüsü desteği açık olmalıdır.
- `generation.horse-armor-slots`, Bedrock binek zırh yuvasında eşlenmiş en fazla 256 özel at zırhına izin verir.
  Ekipmanı Java doğrular; yerel Geyser ve Bedrock ağ katmanı gerekir.
- `generation.dynamic-composite-items`, duruma göre değişen katmanlı eşyaları ayrı varyantlar olarak üretir.
  Kapalıyken varsayılan görünüm kullanılır ve eşyalar derleme bildiriminde adlandırılır.
- `generation.animation-sampling`, Bedrock'un kare kapasitesini aşan animasyonları ilk karede dondurmak yerine
  aynı döngü boyunca örneklenmiş karelerle oynatır.
- `geyser.visible-frame-models` (varsayılan `true`), görünür eşya çerçevelerinde özel görüntü modellerini gösterir.
- `geyser.entity-textures`, desteklenen varlık dokularını dönüştürür ve Mojang dosyalarını indirir (Minecraft EULA).
- `geyser.entity-texture-variants`, koşullu varlık dokularını dönüştürür; `geyser.entity-textures` gerektirir
  ve Mojang dosyalarını indirir (Minecraft EULA).
- Proxy'deki `bedrock.visible-frame-models` (varsayılan `true`), görünür çerçevelerde özel modelleri gösterir;
  arka uçlarda da `geyser.visible-frame-models` açık olmalıdır.
- `generation.multipart-blocks`, `geyser.custom-blocks` ile desteklenen çok parçalı özel blokları dönüştürür.
  En yüksek ağırlıklı seçenekleri seçer, blok başına 128 farklı modelle sınırlar ve vanilla görünüme dönebilir.
- `generation.held-weapons`, mızrak ve üç dişli mızrak dahil desteklenen özel elde tutulan silahları ve kullanım
  pozlarını dönüştürür; mızrak çalışma zamanı köprüsü yerel Geyser ile başlar. Özel kalkanlar sabit modellerini
  korur, bloklama pozunu Bedrock kendisi çizer.
- `generation.player-weapon-animations`, oyuncu silah animasyonlarını dönüştürür ve Mojang dosyalarını indirir
  (Minecraft EULA).
- `generation.trident-projectiles`, Java'nın vanilla modeli yerine desteklenen özel üç dişli mızrak modellerini
  uçarken ve saplanmış halde gösterir. Koşullu varyantlar hariçtir; yerel Geyser ve desteklenen mermi eşyası
  sorgulaması gerekir.
- `generation.provider-wearables`, desteklenen giyilen eşyalarda eşleşen Oraxen veya Nexo verilerini ve zırh
  katmanlarını kullanır; kullanılabilir sağlayıcı verilerine ve dokulara bağlıdır.
- `generation.offhand-cosmetics`, gizli görünümler dahil hazırlanmış birinci ve üçüncü şahıs sol el görünümlerini
  kullanır ve sol eldeki 3B özel eşyaları birinci şahısta çizer (Mojang'ın oyuncu animasyonunu yamalar).
- `generation.biome-ambience`, atanmış özel biyom yuvalarının ortamını dönüştürür;
  `world.bedrock-biome-matching` ve kullanılabilir vanilla biyom verileri gerekir.
- `generation.vanilla-biome-overrides`, yerel Geyser ile biyom değiştirmelerine vanilla biyom kimliklerini ekler.
- `geyser.frame-shadow-hitbox` (proxy'de `bedrock.frame-shadow-hitbox`), çizilen gölgeyi azaltmak için eşya
  çerçevesine ayrı bir etkileşim kutusu kullanır.

Aksi belirtilmedikçe bu ayarların varsayılanı `false` değeridir. Ayrıntılar ve sınırlar için [wiki'ye](WIKI.md) bakın.

##### Değişenler

- Sunucunun gösterdiği oyuncu kafaları öğrenilir ve görünümleri sonraki derlemeye alınır; kafa eşyası adları
  oyuncunun diline uyar.
- Huni, bırakıcı ve dağıtıcı için pocket ekranları Java konteyner düzenini kullanır. Eşya görüntüleri Java rengini kullanır.
- Yinelenen ses tanımları bir kez yazılır. Açılış günlüğü kataloglanan özel at zırhı sayısını bildirir.

##### Düzeltmeler

- Bozuk bir eşya tanımı artık derlemeyi durdurmaz. Dinamik bileşikler kapalıyken duruma bağlı katmanlar
  varsayılan görünümünü kullanır.
- Okunamayan kaynak arşivleri atlanır; diğer kaynaklar dönüştürülmeye devam eder.
- Hasar alabilen özel eşyalar gerçekten hasar alana kadar hasarsız görünür; 1.0.2'de tüm bu eşyalara uyan
  Geyser koşulundan kaynaklanan sorun düzeltildi.
- Mojang referans dosyaları indirilirken yaşanan kısa bir ağ hatası, artık içerik değişene kadar bu dosyalara ihtiyaç
  duyan özellikler olmadan bir paket bırakmaz: indirmeler yeniden denenir ve eksik kalan bir derleme bir sonraki seferde yeniden yapılır.
- Yalnızca bir kaynak paketinin model geçersiz kılmalarının tanımladığı (hiçbir eşya eklentisinin kaydetmediği) özel
  zırhlar, giyilip sunucu yeniden başlatılana kadar görünmez kalmak yerine ilk derlemeden itibaren Java'daki gibi temel
  zırh olarak Bedrock'ta giyilir.
- twilight-proxy: proxy'nin Geyser'ı hâlâ açılırken bir oyuncu katıldığında arka sunucu paketini artık iki kez
  (önce görüntü modelleri olmadan, sonra onlarla) derlemez; aktarımı sürerken değişen bir paket de artık "aktarım
  durdu" uyarısı bırakmaz veya yeni paketi bekletmez.

##### Güvenlik

- Derin iç içe yapılar, çok büyük sayılar, kesilmiş diziler veya çok uzun yollar içeren hazırlanmış veri paketi
  NBT/SNBT verileri, yığını veya belleği tüketmek yerine bir bildirimle reddedilir.

##### Güncelleme notları

- Yeni ayarlar yapılandırma sıfırlanmadan varsayılanlarıyla eklenir. Üretim ayarlarını değiştirdikten sonra
  `/twilight convert` ile paketi yeniden derleyin; blok veya varlık kayıtları değiştiğinde Geyser'ı çalıştıran
  sunucuyu yeniden başlatın.

##### Katkıda bulunanlar

Bu sürüm, Karlo_W'nun ([engrkarlo](https://github.com/engrkarlo)) [fork'unda](https://github.com/engrkarlo/Twilight)
yaptığı çalışmalara ve [PR #1](https://github.com/engrkarlo/Twilight/pull/1) katkısına dayanır. siberanka bu
çalışmaları bağımsız kod ve testlerle yeniden uygulayıp genişletti.

- Veri paketi keşfi ve statik analiz.
- Çok parçalı bloklar.
- Mob dokuları ve varyantları.
- Biyom ortamı.
- Vanilla biyom değiştirmeleri.
- Elde tutulan silahlar.
- Oyuncu silah animasyonları.
- Üç dişli mızrak mermileri.
- Animasyonlu ekipman ve giyilebilir rig'ler.
- Sağlayıcıya ait giyilebilirler.
- Diğer el kozmetikleri.
- Işıyan eşyalar.
- Doku tekilleştirme ve animasyon karesi sınırı.
- Yerleştirilmiş mobilyalar.
- At zırhı yuvaları.

#### 1.0.2 - 2026-12-04

##### Öne çıkanlar

- ModelEngine ve BetterModel modelleri Geyser 2.11.3 veya üstünde animasyonlu Bedrock varlıkları olarak
  gösterilebilir. Yeni kurulumlar `models.render: auto` kullanır. Mevcut değer korunur, anahtarın bulunmadığı
  eski yapılandırmalara `display` eklenir. Oyuncu modeli ancak oturumunun paketinde varsa varlık olarak görür.
- Bedrock istemcisiyle yapılan testlerde 57 BetterModel modeli olan bir dünyadan çıkış, varlık modunda yaklaşık
  13–18 saniye sürdü. Eski görüntü modu testlerinde bu süre 150 saniyeyi aşıyordu. 2.000 eşya görüntüsü olan bir
  dünyadan çıkış 18–20 saniye sürdü. Önceki testlerde 150–300 saniye sürüyordu.

##### Eklenenler

- Varlık modu, yerel Geyser ile ve Velocity ya da BungeeCord üzerinde twilight-proxy ile çalışır
  (`bedrock.entity-models: true` varsayılandır). ModelEngine varlık takibi Folia'nın varlık ve bölge
  zamanlayıcılarını destekler. Doğrulama kapsamı için [uyumluluk tablosuna](docs/COMPATIBILITY.md#türkçe) bakın.
- Derleme özetleri her modelin görüntü moduna geçme nedenini bildirir. `/twilight diagnose` ve
  `/twilightproxy diagnose` çalışma anındaki model durumunu ve ModelEngine etkileşim tanılamasını gösterir.
- Ön sürümde gelen Java `.mcmeta` doku animasyonları ve diğer Bedrock içerik araçlarıyla çakışma algılama
  bu sürüme dahil edildi. Bunları `generation.animated-textures` ve `integrations.conflicts` ile ayarlayabilirsiniz.

##### Değişenler

- Görüntü sözleşmesi v3, yoğun sahnelerden çıkarken istemcinin iş yükünü azaltır. Eşya görüntüsü güncellemeleri
  oturum başına birleştirilip sınırlandırılır. Yakındaki görüntülere öncelik verilir ve yalnızca değişen özellikler gönderilir.
- Eşya görüntüleri, kemik renkleri ve hasar parlaması için eşyanın boya rengini kullanır. Java dokuyu renkle
  çarpar, Bedrock ise rengi dokuya karıştırır. Bu yüzden aynı renk Bedrock'ta daha parlak görünebilir.

##### Düzeltmeler

- 1.0.2-pre.1'de Bedrock oyuncularının ModelEngine modellerine yakından veya aşağı nişan alarak yaptığı
  saldırıların ve sağ tıklamaların boşa gitmesi düzeltildi. ModelEngine, kemik görüntülerine ya da yalnızca
  paketlerle gönderilen pivotlara isabet eden tıklamaları yok sayıyordu. Bu varlıklara ve temel varlığa
  yapılan tıklamalar artık varlık ve görüntü modlarında modelin
  çarpışma kutusuna ulaşır. Buna yeniden başlatmada geri yüklenen modeller, Folia ve twilight-proxy ile
  Velocity veya BungeeCord da dahildir. Proxy ile arka uç yönlendirme desteğini karşılıklı bildirir ve
  eski sürümler çalışmaya devam eder.
- ItemsAdder'ın `output/generated.zip` dosyası, ZIP başlıklarında yanlış girdi boyutları bildirildiğinde
  artık paket derlemesini durdurmaz.
- Canlı bir varlığa bağlı BetterModel modeli taşıyıcısıyla birlikte iki kez dönmez. Desteklenen tüm Bedrock
  dillerinde çevrilmiş inme ipucu gösterilir.
- Dünyadaki modeller açılış ve yeniden yükleme sonrasında bulunur. BetterModel taşıyıcısı aranırken yanlış iş
  parçacığından erişim önlenir. Proxy'de sunucu değiştirirken önceki arka ucun model varlıkları temizlenir.
- Velocity'de Geyser sınıflarının yeniden konumlandırılmasından kaynaklanan model eşitleme hatası ve yok sayılan
  güncellemeler için gösterilen yanıltıcı proxy hız sınırı uyarısı düzeltildi.
- `pack-host.require-player-address: false` ayarlandığında, NAT veya NetherNet dahil oyun ve indirme
  adreslerinin farklı olduğu bağlantılarda HTTP paket bağlantıları çalışır.
- Atlanan tarifler, tarif kimliğiyle bir kez bilgi düzeyinde günlüğe yazılır. Doğrudan bağlanılan sunucular
  daha önce hatırlanan proxy'yi bildirmez. Twilight sohbet ve konsol önekindeki bölüm işareti doğru görüntülenir.

##### Güvenlik

- İmzalı model kanalı, arka uç başına trafik ve saklanan durum sınırlarını uygular, yinelenen ve sırası bozuk
  güncellemeleri denetler. Geyser'da yavaş istemciler dahil her oturum için kuyruğa alınan iş miktarı sınırlıdır.
- Paket sunucusunda istek ve bağlantı sınırları sıkılaştırıldı. Kaynaklar işlenirken arşiv, görsel, animasyon
  ve model sınırları yüksek maliyetli işlemlerden önce denetlenir.
- Kaynak ZIP'te okunan her girdi, arşivin açılmış verileri için `generation.maximum-source-bytes` sınırına
  bir kez sayılır. Her girdi açıldığında en fazla 128 MiB olabilir. `assets/` ve `data/` dışındaki girdiler
  açılmaz. Proxy paketinin manifest denetimi ve vanilla varlık önbelleği de kendi sınırlarını açılan
  gerçek bayt sayısına uygular.

##### Yükseltme notları

- Görüntü sözleşmesi v3 için Bedrock paketini yeniden derleyin. Proxy kullanılan ağlarda arka uçlarda Twilight'ı,
  proxy'de twilight-proxy'yi güncelleyin ve yeniden derlenen arka uç paketlerini yayımlayın.
- Geyser, özel eşyalarda olduğu gibi yeni veya değişen model varlıklarını yayımlanan paketlerden açılışta
  kaydeder. Derlemeden sonra sunucuyu, proxy kullanıyorsanız paketleri aldıktan sonra proxy'yi yeniden başlatın.
  Etkilenen modeller kayıt tamamlanana dek görüntü modunda kalır.
  `geyser.restart-for-item-changes: when-empty` yerel model varlıkları, `item-mappings.restart: when-empty`
  proxy için geçerlidir.

#### 1.0.2-pre.1 - 2026-11-28

- Yeni ayar `generation.animated-textures`: `full` (varsayılan) animasyonlu dokuları aşağıda anlatıldığı gibi dışa
  aktarır, `simple` daha ucuzdur (bloklar `full` gibi; elde tutulan eşyalar ve görüntüler en çok 8 eşit aralıklı
  durum alır, önceden çizilmiş ara geçiş yoktur), `off` yalnızca ilk kareyi gösterir ve animasyon desteği olmayan
  bir sürümün paketini verir. Animasyon dışa aktarımı küçüldü: eşit durum dokuları eşyalar arasında paylaşılır,
  yan yana eşit durumlar daha uzun adımlara birleşir ve durumlar indeksli PNG olarak yazılır. 358 animasyonlu
  eşyası olan gerçek bir ItemsAdder paketinde paket `full` ile 45,2 MB (öncesinde 65,1 MB), `simple` ile 41,3 MB,
  `off` ile 36,4 MB'dir.

- Animasyonlu dokular (`.png.mcmeta`), Bedrock'un gösterebildiği her yerde Bedrock'ta oynar. Java'nın kare sırası,
  kare başına süreleri, kare boyutu (kare olmayan kareler dahil) ve `interpolate` değeri Java'nın sprite
  yükleyicisi gibi okunur (eksik indeksli veya süresi birin altındaki kareler atlanır; kare boyutu görüntüyü
  bölmüyorsa, eşyayı hatayla düşürmek yerine Java'daki gibi eksik doku çizilir).
  - Özel bloklar Bedrock flipbook'u olarak oynar (`textures/flipbook_textures.json`): sıra ve kare başına süreler,
    ortak tik birimiyle bir kare listesine dönüşür; kare süreleri eşit olan ara geçişli doku Bedrock'un kendi kare
    harmanlamasını kullanır. Bedrock'un harmanlayamadığı ara geçiş (eşit olmayan kare süreleri, bir blok modelinde
    birden çok ara geçişli doku) en yakın kareyi gösterir ve bir bildirim bunu söyler.
  - Elde tutulan eşyalar ve eşya görüntüleri (mobilya, model kemikleri, görüntü olarak gösterilen vanilla eşya ve
    bloklar) bir çizim denetleyicisinin zamana göre seçtiği doku kareleriyle oynar. Ara geçişli kareler sınırlar
    içinde ek durumlara çizilir. Düz animasyonlu eşyalar, elde tutulan modelleri oynayabilsin diye eşya simgesi
    yerine bir attachable ile çizilir; Bedrock'un eşya atlası animasyon oynatamadığı için herhangi bir eşyanın
    envanter simgesi ilk kare kalır.
  - Sınırlar derlemeyi asla başarısız kılmaz: çok uzun döngüler, çok sayıda durum veya çok büyük dokular en yavaş
    animasyonu ilk karesinde dondurur ve bir bildirim ekler. Zırh katmanları, yazı tipleri ve glifler ilk kareyi
    göstermeye devam eder.
- Diğer Bedrock içerik araçlarıyla çakışmalar başlangıçta algılanır ve otomatik çözülür
  (`integrations.conflicts`, arka uç ve proxy). Geyser klasöründe GeyserModelEngine uzantısı varsa Twilight
  ModelEngine ve BetterModel kemiklerini çizmeye devam eder (GeyserModelEngine bir model için, örneğin ModelEngine
  R4.1.0 üzerinde, hiçbir şey çizmeyebilir ve eksik model iki kat modelden kötüdür) ve her başlangıçta tek uyarı
  yazar: GeyserModelEngine'i, uzantısını ve GeyserUtils'i kaldırın ya da modelleri ona bırakmak için
  `model-bones: other` yapın. GeyserDisplayEntity
  ya da ScaffoldingExtension varsa Twilight'ın görüntü köprüsü, Geyser'ın `item_display` türü için onunla yarışmak
  yerine kapalı kalır. Her karar, değiştiren ayarla (`model-bones`, `display-entities`: `auto`, `twilight`,
  `other`) bir kez günlüğe yazılır.
- Diğer araçların (java2bedrock.sh, Rainbow, elle yazılmış) Twilight ile aynı Java eşyaları eşleyen eşleme
  dosyaları ve başka adla duran Twilight paketi kopyası dosya başına bir kez bildirilir (en fazla
  `max-notices`, sonra tek özet satırı). `foreign-mappings: retire` onları Geyser'dan `retired/` içine taşır;
  varsayılan yalnızca bildirir.
- Yeni `/twilight diagnose` ve `/twilightproxy diagnose`: hangi katmanlar çalışıyor, diğerleri neden çalışmıyor
  (`enable-custom-content: false` gibi Geyser ayarları, Floodgate, Via, Folia ve fork'lar, eksik GeyserModelEngine
  parçaları) ve her çakışma bulgusu; `reports/diagnostics.txt` dosyasına da yazılır.
- twilight-proxy sürümünü yeteneklerle birlikte duyurur (bayrak bitleri eski arka uçlarla uyumlu kalır); küçük
  sürümler ayrışırsa arka uç uyarır.
- Yeni geçiş rehberi: [docs/MIGRATION.md](docs/MIGRATION.md).
- Belgeler: uyumluluk tablosu artık MythicMobs moblarının uygulanmadığını söylemiyor; ModelEngine, BetterModel ve
  MythicMobs mobları eşya görüntüsü köprüsüyle gösterilir (bir arka uçta ve proxy üzerinden canlı doğrulandı),
  özel Bedrock varlığı olmadan.

#### 1.0.1 - 2026-11-27

- BetterModel 3.3 modelleri Bedrock'ta görünür. 3.3 her kemiği, kemiğin
  özel model verisine göre ayrışan tek bir eşya tanımına yazar; Twilight her kemikten bir Bedrock eşyası üretiyordu
  (bin üzerinde, hiçbiri Geyser'ın eşya ekranı için seçtiği değil) ve ekran köprüsü gösterecek bir şey bulamıyordu.
  Bu kemikler artık BetterModel 3.4 ve ModelEngine kemikleri gibi ekran modeli alır ve eşya modeli ile özel model
  verisiyle bulunur. Sayıya göre ayrışan (`range_dispatch`) eşya tanımlarında artık değerin ulaştığı en yüksek eşik
  kazanır, Java'daki gibi; önceden ilk kayıt kazanıyordu ve artan listelerde yanlış model görünüyordu.
- Başıboş bir sondaki virgül içeren yazı tipi dosyası (bir eklenti paketinin `font/default.json` dosyası, örneğin
  ItemsAdder'ın AddonTextures/MinionGUI klasörü) artık sıkı modda dönüşümün tamamını durdurmaz. Java virgülü eksik
  bir sağlayıcı olarak okur, hata kaydeder ve o paketin yazı tipi tanımını atar; Twilight da aynısını yapar ve
  derlemeyi reddetmek yerine bir bildirim ekler ("font definitions are malformed and ignored, as on Java").
- Bir proxy ağının özel bloklarının tek bir kayıt olduğu, her sunucunun paketinin ise yalnızca kendi durumlarını çizdiği
  belgelendi: başka bir sunucunun bloğa çevirdiği bir durum, paketinde bulunmayan sunucuda eksik doku küpü ya da
  görünmez blok olarak görünür (wiki, Özel bloklar bölümüne bakın).

#### 1.0.1-pre.3 - 2026-11-27

- `geyser.elytra-per-player` proxy'deki Geyser ile de çalışır: twilight-proxy her Bedrock oyuncusunun yüklediği
  paketin kanat tablosunu okur, böylece her arka uç kendi elytralarını korur. Seçeneği arka uçlarda açın; proxy'de
  ayar gerekmez. Transfer olmadan sunucu değiştiren oyuncu, yeniden katılana kadar ilk sunucunun kanat tablosunu
  kullanır.
- Tek modelli (çekme durumu olmayan) özel yaylar ve tatar yayları Bedrock'ta çekilirken birinci şahıs görünümde
  artık Java gibi hareket eder: silah, Java'nın kendi çekme duruşuyla ve modelin `firstperson_righthand`
  dönüşümüyle birleştirilerek görüşün ortasına gelir. Çekme durumlu ve vanilla görünümlü silahlar değişmedi.
  Java'nın şarjla eklediği hafif büyüme gösterilmez.
- Yanan CraftEngine blokları (lambalar, yanan bakır bobin) Bedrock'ta ışık yayar. CraftEngine bir bloğun
  `luminance` değerini kaynak paketinde değil sunucu ayarlarında tutar; Twilight bunu derleme başlarken
  CraftEngine'den okur ve Bedrock bloğu aynı ışık seviyesini yayar. Işığı ekleyen derlemeden sonra, diğer blok
  değişiklikleri gibi Geyser'ın yeniden başlatılması gerekir. Diğer içerik eklentilerinin blok ışığı okunmaz.

#### 1.0.1-pre.2 - 2026-11-27

- Görünmez eşya çerçeveleri: kuzeye bakan çerçevelerdeki mobilyalar ve 3B eşyalar yeniden çizilir; doğuya, batıya,
  yukarı ve aşağı bakan çerçeveler artık yaklaşık bir blok yanlış yerde durmaz. Yeni Geyser derlemeleri çerçeve
  varlığını oluşturduktan sonra baktığı yöne göre döndürür ve Twilight'ın görüntüsü bu dönüşü izliyordu. Görünür
  çerçeveler değişmedi.
- Proxy üzerinden özel datapack biyomları (issue #3): Geyser Velocity veya BungeeCord üzerindeyken Bedrock'ta
  okyanus görünüyordu. twilight-proxy her Bedrock oyuncusunun özel biyomlarını o oyuncunun yüklediği paketin
  tablolarıyla eşler; farklı özel biyomlara sahip arka uçlar sunucu değiştirmelerden ve yeniden bağlanmalardan
  sonra da kendi görünümlerini korur ve iki sunucunun paylaştığı bir biyom adı artık diğerinin görünümünü almaz.
  İki JAR da gerekir. Twilight olmayan veya `world.bedrock-biome-matching: false` olan arka uçlar değişmedi.
  Oyuncu çevrimiçiyken yalnızca biyomu değiştiren işlemler (mevsim eklentileri, `/fillbiome`) parçalar yeniden
  gönderildiğinde görünür.
- Kaktüs, şeker kamışı, fide ve meşe yaprağı durumları üzerine kurulan CraftEngine blokları (bakır bobin, kamışlar,
  çiçekler, fideler, palmiye yaprakları) Bedrock'ta Java'nın çarpışması ve çerçevesiyle kendi görünümlerini
  gösterir; yapraklar ve kamış tabanlı bloklar Java'nın ova yaprak ve çim rengini alır. Doğal kaktüs, şeker kamışı,
  fide ve yapraklar, paket Java'da da o durumları yeniden kaplamadıkça vanilla kalır.
- Bedrock'un eksen başına 30 piksel sınırından uzun veya geniş blok modelleri en dış piksellerinden kırpılır ve
  bildirim verilir; hacmi olmayan parçalar atlanır, çünkü tek bir geçersiz blok Bedrock'un tüm özel blokları
  düşürmesine yol açar.
- Yarıçapı 0 olan alan etkisi bulutları artık Bedrock'ta Geyser'ın parçacık girdabını göstermez; üzerlerinde binen
  varlıklar oturmaya devam eder.
- Yeni deneysel `geyser.elytra-per-player` seçeneği (varsayılan `false`): Bedrock oyuncusu kendi özel elytrasını da
  dururken ve süzülürken görür, vanilla elytralar vanilla kalır. `elytra-override` üzerinde önceliklidir, arka uç
  sunucudaki Geyser ile çalışır (proxy'de henüz değil) ve özel elytra içeren ilk derlemeden sonra Geyser'ın
  yeniden başlatılmasını gerektirir.
- Aynı içerik yeniden başlatmalarda her zaman bayt bayt aynı paketi derler (çok dokulu blok modellerinin doku
  sırası JVM çalıştırmasına bağlıydı); Bedrock oyuncularından değişmemiş paketi yeniden indirmeleri istenmez.

#### 1.0.1-pre.1 - 2026-11-26

- Geyser 2.12.1 (1298 numaralı derleme) desteği: Twilight'ın kullandığı Java varlık türü kaydı o derlemede
  kaldırıldı; bu da eşya ve blok görüntülerini, mobilyaları, düşen 3B eşyaları ve nokta bulutu uyarlamasını bozuyordu
  (açılışta hata). Twilight kaydı her derlemede bulur; önceki Geyser 2.11 ve 2.12 derlemeleri çalışmaya devam eder.
  Menü ve yazı yerleşimi, bunu değiştiren derlemelerde Geyser'ın istemci arayüz profilini okur ve klasik profile
  döner.
- Bedrock oyuncuları diğer oyuncuların özel elytralarını (CraftEngine, ItemsAdder, Oraxen, Nexo) kendi kanatlarıyla,
  dururken ve süzülürken görür; Geyser proxy'de çalışıyorsa da. Bir Bedrock oyuncusunun kendi özel elytrası o
  oyuncuya hâlâ vanilla görünür.
- Yeni `geyser.elytra-override` seçeneği (varsayılan `false`): vanilla elytrayı özel kanatlarla yeniden çizer;
  tek elytrası tek bir özel görünüm olan sunucular içindir. Bedrock'ta giyilen her elytrayı, vanilla olanlar dahil,
  değiştirir.
- Büyük 3B el eşyaları (baltalar, üç dişli mızraklar, kazmalar, kalkanlar) 1,3 ila 1,8 kat küçük görünmek yerine
  Java'nın birinci şahıs görünümü gibi ölçeklenir ve yerleştirilir. Düz eşyalar, yaylar, arbaletler ve üçüncü şahıs
  görünüm değişmedi.
- Yüzleri dokusunu standart olmayan bir anahtar altında adlandıran modeller katı modda başarısız olmak yerine
  dönüştürme sırasında onarılır ve bir `model-repaired` bildirimi verilir. Belirsiz yüzler katı modda yine hata
  verir; artık iletide öğe ve yüz de bulunur.
- Özel bloklar Java'nın ortam kapanmasını ve yüz gölgelendirmesini korur: `"ambientocclusion": false` ve
  `"shade": false`, o malzemeler için Bedrock'ın `ambient_occlusion` ve `face_dimming` ayarlarını kapatır.
- Kaynak paketi sunucusu: kötü davranışı nedeniyle yasaklanan bir istemci ret gönderilmeden önce yasaklı olarak
  kaydedilir; böylece yanıtla yarışan bir yeniden bağlanma içeri sızamaz.

#### 1.0.0-beta.6 - 2026-10-18

- Giyilen özel zırhlar Bedrock oyuncularında, zırh askılarında ve moblarda görünür: ekipman varlıkları
  (CraftEngine, Oraxen, 1.21.2+ paketleri) ve ItemsAdder'ın deri renkli zırhları katmanlarını alır, boyanmış
  ekipman rengini korur ve zırh olmayan giyilebilir eşyaları (şapkalar, kanatlar) Bedrock oyuncuları da kuşanabilir.
- Ters öğeli modeller (`from` değeri `to` değerinden büyük, örneğin CraftEngine'in küresi) Java'nın çizdiği
  yüzleri çizer.
- Asimetrik modellerin yüzleri artık doğu-batı yönünde aynalanmaz; başa giyilen eşyalar öne bakar ve elde tutulan
  3B modeller Java'nın birinci şahıs duruşunu, dönüşünü ve kaymasını korur.
- Görünmez eşya çerçevelerindeki mobilyalar Java'daki gibi modellerini dik gösterir.
- Mantar bloğu durumlarını kullanan CraftEngine ve ItemsAdder blokları vanilla mantar yerine kendi görünümlerini
  gösterir (Geyser'ın yerleşik paketi bunları eziyordu).
- Gri tonlu dokular tonlarını korur (Bedrock'ta çok daha açık görünüyordu).
- Yeni derlemeler Bedrock oyuncularına yeniden başlatma veya `geyser reload` olmadan ulaşır: sonradan giren
  oyuncular ilk kez görülen mobilyaların modelleri dahil yeni paketi alır. Yalnızca yeni özel eşyalar, bloklar ve
  oyuncu kafaları hâlâ yeniden başlatma gerektirir ve Twilight bir derlemeden sonra Geyser'ı yeniden yükleyerek
  Bedrock oyuncularının bağlantısını artık koparmaz.
- 1.21.4 sunucuları: modeli yalnızca herkese açık olmayan bir sınıf üzerinden okunabilen CraftEngine eşyaları
  yeniden dönüştürülür.
- Oraxen ve Nexo: açılış derlemesi, her açılışta yazdıkları paketi bekler; böylece bir yeniden başlatma artık
  bir yenisini istemez. ItemsAdder: derlemeler eşyaları yüklenene kadar bekler ve paketini yeniden yazdıktan
  sonra bir kez daha bakar.
- Derlenemeyen bir sağlayıcı eşyası derlemeyi durdurmak yerine bir kez bildirim olarak raporlanır; eksik bir
  bitmap font dokusu, Java o font sağlayıcısını atladığı için bildirimdir.
- Giyilen ekipman doku yolları, bazı Bedrock platformlarının kabul ettiği 80 karakterin altında kalır.
- JAR'lar `META-INF` içinde `LICENSE` ve `NOTICE` taşır.

#### 1.0.0-beta.5 - 2026-10-17

- Geyser 2.11'i koruyarak Geyser 2.12 desteği: eşya ve blok görüntüleri, düşen 3B eşyalar, nokta bulutu uyarlaması
  ve ağ katmanı ikisinde de çalışır (Geyser 2.12, Twilight'ın kullandığı iki kaydı kaldırdı ve bir paket alanını
  değiştirdi).
- CraftEngine'in ve diğer 1.21.4+ paketlerin eşya tanımları: Geyser'ın eşya eşlemelerinin okuyamadığı özellikler
  (`using_item`, `display_context`, çekme ve kullanım süresi) Geyser'ın eşyayı reddetmesine yol açmak yerine
  oyuncuların en çok gördüğü durum olur (topaz yaylar, arbaletler, oltalar ve mızraklar temel eşya olarak
  görünüyordu); `fishing_rod/cast` ve `bundle/fullness` Geyser'ın adlarını alır. Ad alanı olmadan adı verilen bir
  model Java'daki gibi `minecraft:` olur (CraftEngine'in özel blok eşyaları temel eşya olarak görünüyordu).
- Özel zırh eşyalarındaki zırh süslemeleri (`trims/items/helmet_trim_gold` ve benzerleri) eksik doku göstermek
  yerine Java'nın atlasının yaptığı gibi yeniden renklendirilir.
- Aynı içerik her zaman aynı paketi derler: eşyalarını her açılışta başka sırayla listeleyen sağlayıcılar
  (CraftEngine) artık her açılışta yeni bir yeniden başlatma istetmez.
- Geyser yeniden yüklendikten sonra varlık verilerinde yığın taşması yok: Twilight'ın çevirici sarmalayıcıları
  artık birbirini döngüye sokacak şekilde sarmaz.
- TCPShield Geyser'ın bağlantısını reddedecekse (`enable-geyser-support: false`) açılışta, düzelten ayarla
  birlikte bir uyarı.

#### 1.0.0-beta.4 - 2026-10-17

- Twilight'ın ve twilight-proxy'nin `config.yml` dosyası her açılışta ve yeniden yüklemede güncel tutulur:
  daha yeni bir sürümün ayarları varsayılanları ve açıklamalarıyla varsayılan dosyadaki yerlerine eklenir,
  geçersiz değerler (yanlış tür, aralık dışı, bilinmeyen seçenek) bir uyarıyla tek tek varsayılanlarına
  döndürülür ve okunabilir YAML olmayan bir dosya çalışan son sürümünden (veya varsayılanlardan) geri yüklenir.
  Önce eski dosyanın bir kopyası `config-backups/` içine alınır (en yeni on tane); yeni dosya atomik olarak ve
  yalnızca her denetimi geçip ikinci bir çalıştırmada aynı kaldığında yazılır ve Twilight'ın yazdığı bir dosya
  onun tarafından bir daha değiştirilmez; bu yüzden onarımlar döngüye giremez. Yorumlar, sıra, tırnaklar,
  satır sonları, bilinmeyen anahtarlar (bildirilir) ve yöneticinin kendi listeleri olduğu gibi kalır;
  bağlantılar, UTF-8 olmayan, 1 MiB'tan büyük veya YAML çapaları kullanan dosyalar yalnızca okunur.

#### 1.0.0-beta.3 - 2026-10-16

- Twilight'ın çalıştığı her Geyser'da (arka uç veya proxy) Bedrock ağ katmanı: bir Bedrock oyuncusunun
  göremediği, arkasındaki veya en az üç katı bloktan oluşan duvarların ardındaki varlıkların hareketi ve
  verileri bekletilir ve birleştirilir; varlık görüşe girdiğinde veya birkaç saniyede bir tek bir güncel
  güncelleme olarak gönderilir. Uzaktaki varlıklar daha az hareket güncellemesi alır, her bağlantının bir
  güncelleme bütçesi vardır ve zorlanan bağlantılar en fazla iki zlib seviyesi fazla alır. Her sınır (görüş
  açısı, mesafeler, duvar kalınlığı, yenileme, bütçe) varsayılan olarak `auto` olur ve oyuncunun ping'ini
  ve girdi hızını izler. Ad etiketi olan varlıklar ve görüntü varlıkları duvarlarla asla gizlenmez, yakındaki
  varlıklar her zaman her güncellemeyi alır ve varlık hareketi ve verileri dışında hiçbir şey bekletilmez.
  İki yapılandırmada da `bedrock-network`; `/twilight network` ve `/twilightproxy network` etkisini oyuncu
  başına gösterir. Görüş çizgisi iş parçacıkları varsayılan olarak spigot.yml'deki `netty-threads`
  değerinin yarısıdır (proxy'de işlemcilerin dörtte biri), 1-4.

#### 1.0.0-beta.2 - 2026-10-16

- Görüntüler ve hologramlar (FancyHolograms, DecentHolograms, mobilya eklentileri, görüntü yapıları), yalnızca
  paket olarak gönderildiklerinde de: blok görüntüleri blok durumunun modelini Java gibi döndürülmüş ve
  renklendirilmiş gösterir; eşya görüntüleri her eşyayı gösterir, düz olanları Java'nın bir piksellik kabartması
  olarak, özel verisi olmayanları kendi modelleriyle; billboard modları kameraya döner ve parlaklık geçersiz
  kılma ışığı Java'daki gibi ayarlar. Her yeni eşya veya blok durumu bir görüntü onu ilk gösterdiğinde öğrenilir
  ve sonraki derlemede eklenir.
- 3B modeli olan özel eşyaların düşen eşyaları yerde modelleriyle durur, Java gibi zıplayıp döner; diğer düşen
  eşyalar Bedrock'un kendi eşyaları olarak kalır.
- Görüntü modelleri bir kutunun doğu dokusunu artık batı yüzünde göstermez (bir çalışma masası veya fırın eşya ya
  da blok görüntüsü ayna görüntüsü gibi görünüyordu).
- Oyuncu kafaları Bedrock'ta Steve'inki yerine kendi skinleriyle görünür; her eklentinin menülerinde, ellerde, zırh
  standlarında, eşya çerçevelerinde ve hologramlarda, sunucuda ve proxy üzerinden: Twilight menülerin ve dünyanın
  gösterdiği kafaları öğrenir, eklenti yapılandırmalarının adını verdiklerini okur (Base64 profiller, skin URL'leri
  ve hash'leri, kullanıcı adları, HeadDatabase kimlikleri) ve Geyser onları özel kafa olarak kaydeder
  (`geyser.player-heads`, `bedrock.player-heads`). Eşya görüntülerindeki kafalar Java'nın çizdiği gibi skinleriyle
  çizilir.
- Oyuncuların kafaları da skinleriyle görünür: katılan Java ve Bedrock oyuncularının skinleri tutulur
  (`player-skins.txt`, varsayılan olarak en son 1024 oyuncu: `geyser.player-head-skins-of-players`) ve derleme
  başlatmadan veya yeniden başlatma istemeden sunucunun gösterdiği kafalardan sonra kaydedilir. Yapılandırma
  taraması TrMenu'nün `head:` ve `skin:` biçimlerini okur; kütüphaneleri, üretilmiş paketleri ve oyuncu başına
  verileri atlar ve her eklentinin klasörünü sınırlar; böylece büyük bir sunucunun tüm eklentilerini birkaç
  saniyede kapsar.
- Özel karakter içermeyen (görsel, offset veya kaydırma olmayan) sandık başlıkları artık kaydırılmaz: Java'nın
  gönderdiği gibi gider ve masaüstünde de telefonda da Java'nın konumunda kendi etiketinde görünür. Yalnızca
  gereken başlıklar boşluk glifleriyle yerleştirilir; böylece düz bir başlık, GUI ölçeği boşlukları yuvarlayan
  cihazlarda artık kaymaz veya kaybolmaz.
- `/twilight menus`, oyuncuların açtığı menüleri hangi eklenti yapmış olursa olsun analiz eder: Bedrock'un hangi
  başlıkları düz, hangilerini yerleştirilmiş aldığı, bir eklentinin değiştirmeden bıraktığı offset etiketleri,
  paketin görseli olmayan karakterler, menü başına oyuncu kafaları ve özel eşyalar, menünün sahibi olan eklentiyle
  birlikte (`reports/menus.json`).

#### 1.0.0-beta.1 - 2026-10-15

Twilight ve twilight-proxy'nin ilk herkese açık betası.

- Sunucunun eklentilerinden, datapack'lerinden ve kaynak paketlerinden (ItemsAdder, CraftEngine, Nexo, Oraxen,
  BetterModel, ModelEngine, RealisticSeasons, CustomNameplates) bir Bedrock kaynak paketi ve Geyser eşya
  eşlemeleri derler, sonucu doğrular ve işlem bütünlüğüyle dağıtır; katı derlemeler son iyi paketi korur.
- Modelleriyle özel eşyalar, 3B blok eşyaları, nota bloğu, mantar bloğu ve tuzak teli üzerindeki özel bloklar,
  sesler ve birebir renkleriyle datapack ve eklenti biyomları.
- Bedrock oyuncuları için Java yazı yerleşimi: özel glifler, negatif ve pozitif boşluklar, içerik eklentilerinin
  değiştirmeden bıraktığı kaydırma etiketleri (`:offset_N:`, `%img_offset_N%`, `%nexo_shift_N%`,
  `<shift:N>`), adlandırılmış fontlar, çeviriler, katmanlı menü görselleri, boss çubukları ve masaüstünde ve
  telefonlarda Java'nın sandık yerleşimi. Büyük glifler kendi sayfalarında durur; böylece telefonlar çok daha
  az doku belleği yükler.
- Eşya görüntüleri: mobilyalar ve ModelEngine, BetterModel ve MythicMobs mobları ve NPC'leri, eklentiler
  onları yalnızca paket olarak gönderdiğinde de Java'nın pozunu, ara geçişini ve görüntü bağlamını izler.
  Görüntü modelleri sayfalar hâlinde yüklenir ve yalnızca sunucunun gösterdiği eşyalar bir model alır.
- Velocity ve BungeeCord türevleri (Waterfall, FlameCord) için twilight-proxy: her Bedrock oyuncusuna katıldığı
  sunucunun paketini verir; yazı yerleşimini, çevirileri, eşya görüntülerini, özel blokları ve yükleme
  korumasını proxy'deki Geyser'da çalıştırır. Proxy ve arka uçlar imzalı eklenti mesajlarıyla haberleşir.
- Hızlı indirmeler için HTTP üzerinden paket barındırma, GitHub ve GitLab'a karşı güncelleme denetimi ve
  olaylarıyla bir geliştirici API'si.
- Lisans: [Twilight License](LICENSE), yani ek koşullarla birlikte PolyForm Noncommercial License 1.0.0:
  Twilight para kazananlar dahil her sunucuda veya ağda derlenip çalıştırılabilir; hangi adla olursa olsun
  satılması yasaktır; herhangi bir parçasını kopyalayan, alıntılayan veya uyarlayan herkes Twilight'ı kaynak
  olarak göstermelidir ([NOTICE](NOTICE)).
- 279 test geçer (243 Twilight, 36 proxy).
