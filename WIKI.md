<img src="docs/images/brand/logo.png" alt="Twilight logo" width="96" align="right">

# Twilight wiki

> Türkçe: [aşağıda](#türkçe)

Twilight converts the custom content of a Java server (ItemsAdder, Nexo, CraftEngine, Oraxen,
BetterModel, ModelEngine, CustomNameplates, BetterHUD, datapacks and RealisticSeasons) into a Bedrock
resource pack and Geyser mappings, and makes Bedrock players see it the way Java players do. The
project ships two plugins:

| Plugin | Runs on | Purpose |
|---|---|---|
| `Twilight.jar` | Paper, Folia, Spigot 1.21.4+ (backend servers) | Builds the Bedrock pack, deploys it to Geyser, lays out text, biomes and names at runtime |
| `TwilightProxy.jar` (twilight-proxy) | Velocity, BungeeCord/Waterfall (proxies) | Gives every backend server its own Bedrock pack through Geyser on the proxy |

This page is the reference for administrators and plugin developers. Measurements and screenshots
are in the [reports](docs/); limits per feature are in [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

## Contents

1. [Requirements](#requirements)
2. [Installation](#installation)
3. [How a build works](#how-a-build-works)
4. [Commands and permissions](#commands-and-permissions)
5. [Configuration reference: Twilight](#configuration-reference-twilight)
6. [twilight-proxy](#twilight-proxy-1)
7. [Bedrock network](#bedrock-network)
8. [Player heads](#player-heads)
9. [Custom blocks](#custom-blocks)
   - [Entity models](#entity-models)
10. [Animated textures](#animated-textures)
11. [Conflicts with other Bedrock content tools](#conflicts-with-other-bedrock-content-tools)
12. [Pack hosting](#pack-hosting)
13. [Updates](#updates)
14. [Files and folders](#files-and-folders)
15. [Developer API](#developer-api)
16. [Plugin-message protocol](#plugin-message-protocol)
17. [Security model](#security-model)
18. [Troubleshooting](#troubleshooting)
19. [Building from source](#building-from-source)

## Requirements

| Component | Version |
|---|---|
| Java | 21 or newer (Twilight is built with Java 25, release 21) |
| Backend server | Paper, Folia or Spigot 1.21.4 or newer; newest versions first (tested on Paper 26.3) |
| Geyser | 2.x with custom content enabled; the runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2. For model test coverage, see [Geyser deployment](docs/COMPATIBILITY.md#geyser-deployment) |
| Bedrock clients | The current release (tested with 26.71); older ones as far as Geyser supports them |
| Proxy (optional) | Velocity 3.x/4.x or BungeeCord/Waterfall with Geyser on the proxy (tested on Velocity 4.2.0 and BungeeCord 26.1) |

## Installation

### A single server

1. Put `Twilight.jar` in `plugins/` next to Geyser-Spigot and start the server.
2. Nothing has to be configured. After the server and the content plugins have loaded, Twilight
   finds their packs, builds the Bedrock pack and deploys it to Geyser.
3. Bedrock players receive the pack the next time they join; nobody is disconnected and Geyser is not
   reloaded. When custom items, blocks or player heads changed, the console asks for one restart,
   because Geyser registers them only at startup.

### A network with a proxy

1. Install `Twilight.jar` on every backend that has custom content; Geyser-Spigot on the backends
   is not needed.
2. Install Geyser and `TwilightProxy.jar` on the proxy.
3. Forward player data with Velocity's `modern` (or `bungeeguard`) forwarding or BungeeGuard. Both
   plugins then share that secret automatically. Without it, set the same `secret` in
   twilight-proxy's `config.yml` and `proxy.secret` in each backend's Twilight `config.yml`.
4. Each Bedrock player now loads the pack of the server they join; see [twilight-proxy](#twilight-proxy-1).
5. Custom items need no copying: twilight-proxy writes every server's Geyser item mappings into the
   proxy's Geyser ([item mappings on a proxy](#item-mappings-on-a-proxy)). Restart the proxy once after
   the first packs arrived, and after item changes when the log asks for it. Start the proxy's Java with
   `-Duser.language=en -Duser.country=US` when its system locale is Turkish or Azerbaijani.

Optional on both layouts: let Bedrock players download the packs over HTTP from the server that runs
Geyser instead of Geyser's slower in-game transfer, with the [pack host](#pack-hosting).

## How a build works

1. **Discovery.** Twilight reads the folders and generated packs of the installed providers. The
   pack a provider sends to Java players outranks its working folders, which fill gaps; a provider
   whose settings do not send its pack, or whose plugin is not installed, only fills gaps. World
   datapacks and `sources.additional` are added. Each provider can be limited with
   `sources.providers`. While ItemsAdder or CraftEngine has not generated its pack yet, the folders
   and ZIPs it is set to merge into it (`merge_other_plugins_resourcepacks_folders`,
   `merge-external-folders`, `merge-external-zip-files`) are read too; inside `plugins/` only.
2. **Runtime items.** Recipe results, online inventories and the providers' item registries are read
   through public APIs, so items that exist only at runtime are converted too. When ModelEngine's
   registry cannot be read, its bone items come from the pack it generates. ModelEngine and BetterModel
   bones only ever appear in item displays: they get a display model and no Bedrock item of their own,
   and without display models they are left out. An item's Java `consumable` and `food` components go into
   its Geyser mapping, so Bedrock eats and uses it as Java does.
3. **Compilation.** Item models, textures, fonts, sounds, translations, biome looks and UI files are
   converted. Content that Java itself shows broken (a missing texture or model, a screen-sized
   overlay glyph) is converted the way Java shows it and reported as a notice. Content that cannot be
   represented safely is a problem; with `generation.strict: true` a build with problems is not
   published, except for the very first pack of a server.
4. **Export and deployment.** The pack and Geyser mappings are written to
   `plugins/Twilight/export/` and deployed transactionally to Geyser (with snapshots for rollback).
5. **Runtime.** While players play, Twilight lays out Java text for Bedrock (titles, chat, action bar,
   boss bars, scoreboards, names, text displays), applies Java's name rules, maps custom biomes and
   forwards biome updates.

Builds run again automatically after provider reloads, provider pack commands and RealisticSeasons
season changes. Unchanged inputs are detected by a fingerprint and skipped.

## Commands and permissions

### Twilight (backend)

| Command | Description |
|---|---|
| `/twilight status` | Operation state, last scan, input fingerprint, Geyser folder, snapshots and update check |
| `/twilight scan` | Discover and inspect sources without building |
| `/twilight convert` (alias `build`) | Scan, build, export and deploy |
| `/twilight deploy` | Deploy the last build to Geyser again |
| `/twilight rollback [n]` | Restore the n-th newest Geyser snapshot (default 1) |
| `/twilight reload` | Reload and validate `config.yml` |
| `/twilight network` | The [Bedrock network](#bedrock-network) layer per Bedrock player: round trip, inputs per second, strain, hidden and waiting entities, updates merged away, zlib level |
| `/twilight menus [reset]` | The menus players opened since start, whatever plugin made them, and how Bedrock gets their titles: plain or laid out, offset tags a plugin left unreplaced, characters the pack has no image for, player heads and custom items. Writes `reports/menus.json`; `reset` starts over. Twilight's own menu is excluded. |
| `/twilight menu` (alias `gui`) | Players with `twilight.admin` can open an operator menu; the console continues to use subcommands and existing commands are unchanged. Status, Scan, Convert, Deploy, Roll back, Reload, Diagnose, Network and Sources run the corresponding command operations, with results in chat and long operations in the background; Roll back restores the previous Geyser snapshot. Sources shows the `sources.providers` mode and installed status for ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel, ModelEngine, CustomNameplates, BetterHud and RealisticSeasons; selecting one cycles auto, generated, contents, off. A switch controls world datapacks (`sources.datapacks`), and Convert and Back buttons are available. Each change writes only that value to `plugins/Twilight/config.yml`, preserving comments, other settings and layout, then reloads configuration; changes are refused during another Twilight operation. Run Convert to rebuild the pack with the new sources. Java players get a chest menu with protected items; Bedrock players using Geyser on the same server get a native form with the same buttons, while those behind a Velocity or BungeeCord proxy running Geyser get the chest menu shown by Geyser. |
| `/twilight diagnose` (alias `doctor`) | The capability probe and conflict report: which layers run and why the others do not, the conflict settings in force and every finding ([conflicts](#conflicts-with-other-bedrock-content-tools)). Saved to `reports/diagnostics.txt` |

Alias: `/tw`. Permission: `twilight.admin` (default: operators). Long operations run off the server
thread; only one runs at a time. Players with `twilight.update` (default: operators) are told about
new versions ([updates](#updates)).

### twilight-proxy

| Command | Description |
|---|---|
| `/twilightproxy` | Shared-secret state, Geyser presence, update check and the pack of every server |
| `/twilightproxy reload` | Reload `config.yml` and every pack |
| `/twilightproxy network` | The [Bedrock network](#bedrock-network) layer per Bedrock player on the proxy's Geyser |
| `/twilightproxy diagnose` | The same probe and conflict report for the proxy's Geyser ([conflicts](#conflicts-with-other-bedrock-content-tools)) |

Alias: `/twproxy`. Permission: `twilight.proxy.admin`. Players with `twilight.proxy.update` or
`twilight.proxy.admin` are told about new versions; proxies have no operators, so grant it with a
permission plugin (LuckPerms) or, on BungeeCord, in the `permissions` section of `config.yml`.

## Configuration reference: Twilight

`plugins/Twilight/config.yml`. Every key has a working default; the file only needs editing to
change behaviour.

### Updates and repairs of the file

Twilight keeps `config.yml` current at every start and `/twilight reload` (twilight-proxy does the same
with its `config.yml`), without touching what an administrator chose:

- **New settings** of a newer version are added with their default value and their explanation, at the
  place they have in the default file and indented like the file around them.
- **Invalid values** (a word where a number belongs, a number out of range, an unknown option) are set
  back to their default one by one, with a warning naming the old value. Values are only tried one by one
  when the file as a whole is refused, so a value that is fine together with the others is never changed.
- **A file that is not readable YAML** is replaced by the last version that worked (or the defaults when
  there is none), with the new settings added.

Before anything is written, a copy of the old file goes to `config-backups/` (the newest ten are kept);
the new file is written to a temporary file and moved into place. The result must be readable, pass every
check and stay the same in a second run, or nothing is written. A file Twilight wrote is never changed
again by it unless someone edits it or a newer version brings new settings, so repairs cannot loop.
Comments, order, quoting, line endings, unknown keys (reported as possible typos) and the lists that are
yours (`sources.providers`, the proxy's `packs.server` and `local-backends.server`) stay as they are.
Files that are symbolic links, not saved as UTF-8, larger than 1 MiB or written with YAML anchors or
flow mappings are only read and checked, never changed.

### Top level

| Key | Default | Meaning |
|---|---|---|
| `vanilla-override` | `false` | Allow the pack to replace vanilla Bedrock assets (sounds, glyphs) that Java packs change |

### `generation`

See the [datapack and custom content guide](docs/DATAPACK_DISCOVERY.md) for setup and limits.

Datapack discovery also reads Minecraft 26.x villager and wandering trader trade inputs and outputs from `data/<namespace>/villager_trade/...json`, applying `given_item_modifier` only to the given stack so trade-only custom results get Bedrock mappings; this is on by default within datapack discovery and only adds items.

| Key | Default | Meaning |
|---|---|---|
| `strict` | `true` | A build with problems is not published (the first pack of a server still is) |
| `vanilla-item-names` | `true` | Converted items without a Java name show their base item's name on Bedrock (in the player's language where Bedrock has one) instead of their Bedrock identifier. Names set on Java items still win. |
| `auto-build-on-startup` | `true` | Build after the server and providers have loaded |
| `sync-provider-changes` | `true` | Build again after provider reload/pack events and commands |
| `startup-delay-ticks` | `40` | Delay before automatic builds (1-72000) |
| `provider-command-delay-ticks` | `100` | Delay after a provider command, for its output to be written |
| `maximum-source-bytes` | `1073741824` | Byte limit per source directory or ZIP (minimum 1 MiB). For ZIPs, the limit applies to the file on disk and separately to the actual expanded bytes of entries Twilight reads. Each selected entry counts once and has a 128 MiB expanded ceiling. Entries outside `assets/` and `data/` are not decompressed |
| `maximum-archive-entries` | `100000` | Upper limit of entries per source archive |
| `download-vanilla-assets` | `true` | Download the version's client assets from Mojang (hash-verified) when a build needs them |
| `player-weapon-animations` | `false` | Convert player weapon animations. Downloads Mojang files (Minecraft EULA); see [Mojang material](#mojang-material). |
| `datapack-discovery` | `false` | Discovers custom items and display models from recognized static datapack commands, loot tables and macro placements before players meet them. Rebuild the pack after changing. |
| `datapack-static-analysis` | `false` | Requires `datapack-discovery`. Analyses functions, function tags, macros with literal arguments, storage-fed `with storage` calls, summon/setblock/fill/data NBT and structure files. Analysis is bounded; problems appear as build notices. Rebuild the pack after changing. |
| `multipart-blocks` | `false` | Converts multipart block models (for example chorus plants changed by a resource pack) for custom blocks; requires `geyser.custom-blocks`. Where Java picks one of several weighted models at random per position, Bedrock always shows the highest-weight one; at most 128 distinct multipart models per block, and unsupported states keep the vanilla look. Bedrock limits block geometry to 30 pixels, so larger models are scaled down (the build notices name them). Bedrock lights a model part that reaches into a neighbouring solid block like that block, so such a part can look dark (Java hides it inside the block). Rebuild the pack and restart Geyser when blocks change. |
| `biome-ambience` | `false` | Converts biome ambience for assigned custom biome slots; requires `world.bedrock-biome-matching` and available vanilla biome data. Rebuild the pack after changing. |
| `vanilla-biome-overrides` | `false` | Vanilla biomes that a datapack changes (for example new grass, foliage or water colours for `minecraft:plains`) look the same on Bedrock: their IDs are included in Bedrock's biome overrides. Local Geyser only; rebuild the pack and restart after changing. |
| `item-display-contexts` | `false` | Uses the item model's display contexts for items without custom model data or predicates: the inventory icon, the right-hand model and the item-frame model. The frame model is built for items Twilight has seen in an item frame (`geyser.item-display-variants: seen`), so it appears after the next rebuild. Rebuild the pack after changing. |
| `held-weapons` | `false` | Converts supported custom held weapons and their use poses: bows, crossbows, spears and tridents. Custom shields keep their static model; Bedrock draws its own blocking pose. Rebuild the pack after changing; the spear runtime bridge starts with local Geyser. |
| `trident-projectiles` | `false` | Shows supported custom trident models in flight using the thrown item's selector; predicate-based variants are excluded. Needs local Geyser and supported server-side projectile item lookup. Rebuild the pack and restart the server after changing. Java draws a thrown custom trident with the vanilla trident model; leave this off to match Java exactly. When on, Bedrock shows the custom model in flight and stuck, turned so its long axis and head point along the flight. |
| `animated-equipment` | `false` | Animates supported worn equipment textures, including wings; unsupported animations retain the first frame. Uses the `animated-textures` mode. Rebuild the pack after changing. |
| `wearable-rigs` | `false` | Uses authored wearable rigs for armour, excluding wings; invalid rigs keep native armour. The rig geometry is used as written: give head-sized cubes an `inflate` (vanilla helmets use 1.0) so the player's hat layer does not show through. Rebuild the pack after changing. |
| `provider-wearables` | `false` | Reads Oraxen and Nexo item files (`plugins/Oraxen/items`, `plugins/Nexo/items`) so their armour shows its own layers when worn: an icon named `<name>_<helmet/chestplate/leggings/boots>` with exactly one `<name>_armor_layer_1`/`_2` pair in the pack (leggings use layer 2), and items with the hat mechanic on the head. An item that matches no pair, or more than one, keeps its base armour. Rebuild the pack after changing. |
| `offhand-cosmetics` | `false` | Uses the authored first- and third-person offhand appearances of custom items, including hidden views, and draws 3D custom items in the offhand in first person, which Bedrock otherwise hides from their owner. Patches Mojang's player animation for that (see [Mojang material](#mojang-material)). Rebuild the pack after changing. |
| `emissive-items` | `false` | Makes the pixels of a matching `_e` or `_emissive` texture glow on ordinary held items (Bedrock's emissive material; they keep about 95% of their daylight brightness at night). Enchanted items keep their glint without the glow. Animated textures, held weapons and worn equipment are shown without glow, and the build notices name them. Rebuild the pack after changing. |
| `pack-texture-deduplication` | `false` | Reuses duplicate generated textures to reduce pack size; vanilla and font paths are excluded. Rebuild the pack after changing. |
| `placed-furniture` | `false` | Prioritizes and adds placed furniture models to item displays; item display support must be enabled. Rebuild the pack after changing. |
| `horse-armor-slots` | `false` | Allows up to 256 mapped custom horse armor items in the Bedrock mount armor slot; Java still validates equipment. Requires local Geyser and the Bedrock network layer. Rebuild the pack and restart the server after changing. The start-up log states how many custom horse armour items are allowed. |
| `dynamic-composite-items` | `false` | Layered item models whose layers change with the item's state (conditions, selects, ranges) follow Java on Bedrock as separate variants. When off, such layers show their default look and the build notices name the item. Rebuild the pack after changing. |
| `animation-sampling` | `false` | Animations with more frames than Bedrock can hold play sampled frames over the same cycle instead of freezing on the first frame. Rebuild the pack after changing. |
| `animated-textures` | `full` | How `.mcmeta` animated textures are exported (see [Animated textures](#animated-textures)): `full` the authored frames, times and interpolation within the limits; `simple` cheaper (blocks as in full; items and displays get at most 8 evenly sampled states and no pre-rendered interpolation); `off` the first frame only, the pack is as without animation support. A build after changing it is never skipped as a duplicate; a rebuild is needed |
| `max-animated-texture-frame` | `0` | Optional maximum animated model atlas frame size in pixels: `0` keeps the original resolution; otherwise use a whole number from `64` to `2048`. Inventory icons and glyphs are not resized. Rebuild the pack after changing. |

<a id="models-experimental"></a>

### `models`

| Key | Default | Description |
|---|---|---|
| `render` | `auto` on new installs | `auto` or `entity` uses Bedrock entities where supported. `display` uses item displays and is added to older configs missing this key. Rebuild after changing it. See [Entity models](#entity-models). |

### `sources`

| Key | Default | Meaning |
|---|---|---|
| `auto-discover` | `true` | Find providers and world datapacks on their own |
| `providers.<name>` | `auto` | Per provider (`itemsadder`, `nexo`, `craftengine`, `oraxen`, `bettermodel`, `modelengine`, `customnameplates`, `betterhud`, `realisticseasons`, `magic`): `auto` / `true`, `generated` (only the generated pack), `contents` (only working folders), `off` / `false` |
| `datapacks` | `true` | Read the worlds' datapacks |
| `additional` | `[]` | More packs or datapacks (folders or ZIPs), relative to the server folder |

### `geyser`

| Key | Default | Meaning |
|---|---|---|
| `directory` | `auto` | Geyser's data folder; `auto` finds `plugins/Geyser-*` |
| `deploy-after-build` | `true` | Deploy each successful build |
| `reload-after-deploy` | `true` | Only where Twilight cannot offer each joining Bedrock player the current pack (a Geyser without the session pack event): run `geyser reload` after deploying when no restart is required. Otherwise Geyser is never reloaded, as that disconnects every Bedrock player |
| `backups-to-keep` | `3` | Geyser snapshots kept for `/twilight rollback` (1-20) |
| `send-pack-to-bedrock` | `true` | Let Geyser send the pack; `false` when a proxy or another plugin sends `export/Twilight.mcpack` |
| `retire-stale-files` | `true` | Move Twilight files this server does not own (older versions, copies, sync tools) out of the local Geyser to `plugins/Twilight/retired/`, at start before Geyser loads them and after every deployment |
| `restart-for-item-changes` | `notify` | Geyser registers custom items and new or changed model definitions only at start. `notify`: tell the console and players with `twilight.admin`; `when-empty`: also restart once nobody is online (`spigot.yml` `settings.restart-script`; without one the server stops) |
| `runtime-refresh` | `auto` | `auto`: when the running Geyser offers a content refresh (`GeyserApi#refreshCustomContent()`), Twilight uses it after a deployment instead of asking for a restart. Geyser's official builds do not offer it: there nothing changes and `restart-for-item-changes` applies. `off`: never. Needs a restart to turn on; see [Content without a restart](#content-without-a-restart) |
| `runtime-refresh-players` | `notify` | After a refresh: `notify` tells connected Bedrock players once to reconnect, `reconnect` disconnects them with that message, `silent` does nothing. Until they reconnect they keep the content they joined with, so a model added since then is not visible to them |
| `loading-protection-seconds` | `300` | Keep a Bedrock player connected while its client is still loading the resource packs after joining: with Geyser's `forward-player-ping: true`, Java keep-alives and pings are answered for it until the client is in game, at most this long (0-1800; 0 only logs loading times). Without ping forwarding Geyser answers them itself and only the loading times are logged. Loads of 10 s or more are logged. Needs Geyser on this server; on a proxy network twilight-proxy does the same |
| `item-display-models` | `auto` | Bedrock models for custom items in Java item displays: furniture, ModelEngine and BetterModel models, and the mobs and NPCs built from them ([item displays](#item-displays)). `auto`: when Geyser runs on this server, or when the twilight-proxy in front of it says that it shows item displays; `on`; `off`. The pack is rebuilt by itself when that changes |
| `item-display-variants` | `seen` | Which items get those models. `seen`: the items this server has shown in item displays, and every model bone; `all`: every custom item (each client then builds a model for every item while loading) |
| `learn-inventory-items` | `false` | On join, pickup or inventory close, and half a second after an inventory click, drag or hand swap, check the player's inventory and cursor for items with an item model or custom model data obtained after the last build and schedule a build about a minute later; items already in that build never trigger one. This includes items a menu plugin gives itself after cancelling a click, but never the clicked menu icon. Items given later than half a second are noticed at the next close, pickup, join or quit. Stores at most 2048 items in `plugins/Twilight/inventory-items.txt` using Paper item serialization, including for offline players. Every pack build and every player quit also saves the items in online inventories, so a restart keeps them. Takes effect on restart; changed custom items require the restart described by `geyser.restart-for-item-changes`. |
| `visible-frame-models` | `true` | Show custom display models in visible item frames; takes effect on restart ([item displays](#item-displays)) |
| `player-heads` | `true` | Player heads show their skins on Bedrock instead of Steve's (menus, hands, armour stands, holograms); new heads need a restart ([player heads](#player-heads)) |
| `entity-textures` | `false` | Convert supported entity textures. Downloads Mojang files (Minecraft EULA); see [Mojang material](#mojang-material). |
| `entity-texture-variants` | `false` | Convert conditional entity textures; requires `entity-textures`. Downloads Mojang files (Minecraft EULA); see [Mojang material](#mojang-material). |
| `player-head-skins-of-players` | `1024` | Also register the skins of this many most recent players, for heads of players that menus show (`0`: none) |
| `custom-blocks` | `true` | Content plugins' custom blocks (ItemsAdder's and CraftEngine's ores and blocks on note blocks, mushroom blocks and tripwire) get their own Bedrock look instead of the vanilla block, and the items that place them show the block in 3D in the inventory and when dropped. Geyser registers blocks when it starts: a build that changes them needs a restart, like item changes ([custom blocks](#custom-blocks)) |
| `elytra-override` | `false` | Custom elytras on Bedrock. Other players' custom elytras are always drawn with their own wings, standing and gliding. A player's own custom elytra still looks vanilla to that player, because the Bedrock client only glides with the vanilla elytra. `true` redraws the vanilla elytra itself with the custom wings, for servers whose only elytra is one custom skin; it then changes every worn elytra on Bedrock, vanilla ones too, so leave it off on servers with vanilla elytras. Needs one distinct wings texture among the custom elytras |
| `elytra-per-player` | `false` | Experimental. Shows a player's own custom elytra with its wings to that player, and several different custom elytras at once: the vanilla elytra's attachable picks its wings texture from a `twilight:elytra` entity property of the wearer, which Twilight sets from the item each player wears (viewers keep their custom items, vanilla elytras stay vanilla). Takes precedence over `elytra-override`. Works with Geyser on the backend server and with Geyser on the proxy (twilight-proxy reads the wings table of the pack each Bedrock session loaded, so every backend keeps its own; set the option on the backends only, the proxy needs no setting). A session keeps the pack it loaded when it joined, so after switching servers without a transfer it still uses the first backend's wings table until it rejoins. Geyser registers entity properties when it starts, so the first build that contains custom elytras needs a Geyser restart |
| `frame-shadow-hitbox` | `true` | Invisible item frames that show a model cast no round shadow; a separate interaction box keeps them clickable. Set `false` to keep Geyser's own frame box. Restart after changing |
| `datapack-head-limit` | `0` | Maximum extra static datapack loot heads when `generation.datapack-discovery` is enabled, clamped to 0–4096. `0` keeps only active/configured and entity heads; `4096` enables eager discovery, which slows Geyser startup |

### Mojang material

Twilight contains no Mojang files. The optional switches below are off by default and can download Mojang's bedrock-samples files onto the server and use parts in the Bedrock pack; `generation.download-vanilla-assets` separately defaults to on and downloads hash-verified Java client assets for vanilla files referenced by the owner's packs. Mojang's files remain subject to the [Minecraft EULA](https://www.minecraft.net/eula) and usage guidelines, and the server owner is responsible for their use; Twilight is not associated with Mojang or Microsoft.

- `generation.player-weapon-animations`
- `generation.offhand-cosmetics` (when a 3D item is shown in the offhand)
- `geyser.entity-textures`
- `geyser.entity-texture-variants`

### `ui`

| Key | Default | Meaning |
|---|---|---|
| `java-container-layout` | `true` | Java's chest layout and title position in Bedrock chest screens |
| `java-text-layout` | `true` | Lay out text with Java font metrics (spaces, negative spaces, images). Works when at least one pack has custom font characters; without any, Bedrock's own text and boss bars stay, with Bedrock's colours and no notches |
| `scoreboard-numbers` | `shown` | `shown`, `hidden`, or `java` (hide for blank or fixed number formats); `java` needs `java-text-layout` and `java-text-surfaces` or falls back to `shown` with a notice. Changes need a rebuild |
| `sidebar-width` | `bedrock` | `bedrock` keeps the pack unchanged; `java` removes sidebar title and line cuts. Changes need a pack rebuild |
| `java-text-surfaces` | `true` | Apply the layout to chat, dialogs, action bar, titles, boss bars, scoreboards, names and text displays |
| `java-item-text` | `false` | Show pack images in item names and lore; requires `java-text-layout` and a restart |
| `java-tab-names` | `false` | Show Java tab list names in Bedrock's player list; requires `java-text-layout` and a restart |
| `java-chat-sprites` | `false` | Show Java chat block and item sprites inline; requires `java-text-layout` and a restart (Geyser-Spigot or Geyser on twilight-proxy) |
| `java-glyph-tint` | `true` | Darkened image copies for container titles without a colour, as Java draws them |
| `java-text-layers` | `true` | Text and images drawn back over earlier ones get one label per layer (up to four) in chest titles, the action bar, titles, subtitles and boss bars. Bedrock's title box stays for ordinary titles and is omitted for layered ones because Java draws no box. |
| `nametag-background` | `auto` | Bedrock's name tag box: `auto` (hidden when CustomNameplates' name tags are on and this server's Geyser shows text displays as name tags, 2.11), `hidden` (choose it when Geyser 2.11 runs on the proxy), `bedrock`. Hiding the box also makes coloured text display backgrounds look washed out on Geyser 2.12 and newer |
| `java-translations` | `true` | Use the resource packs' translations for Bedrock players |
| `pocket-container-layout` | `java` | Chest screens on Bedrock's pocket UI profile (the default on phones and tablets). `java`: the same Java layout as on desktop, so menu art fits its slots; `bedrock`: Bedrock's two-column pocket screens, where the title sits in a header bar and menu art ends up behind the slots. Needs `java-container-layout` and a rebuild |
| `max-glyph-cell` | `512` | Largest glyph cell in pixels (512, 256, 128, 64). A page is 16 cells wide and as large as its largest cell: a glyph that needs 512 makes its page 8192x8192 (256 MiB in the client), which the build names. With the text layout, glyphs of 256 and more go to pages of their own, so small glyphs stay on small pages. With 256, glyphs Java draws far above or below the line are moved vertically to fit, and menu art then no longer lines up with the slots. Needs a rebuild |




`ui.sidebar-width: java` replaces the sidebar body in the Twilight pack so long lines and wide custom-font titles show in full; Bedrock otherwise cuts titles at 170 pixels and lines at 100 pixels with `...`. The default `bedrock` keeps the pack unchanged. Rebuild the pack after changing it; it works wherever the pack is used, including Paper with Geyser-Spigot and setups behind twilight-proxy, where the backend builds it. Numbers follow `ui.scoreboard-numbers`. A wide image combined with negative spaces for a background panel may place text next to the image instead of over it; the sidebar background colour and tab list scoreboard are unchanged.

#### Java dialogs

Minecraft 1.21.6 and newer Java dialogs use chat's Java text layout when Geyser shows them as Bedrock forms: custom-font icons appear as pack images and Java translation keys resolve. Plain text, legacy colours and Turkish letters stay unchanged.

This covers titles, external titles (the button text for a nested dialog in a dialog list), body text, item descriptions, notice, confirmation, multi-action and exit button labels, input labels, single-option choice names and inline dialogs nested in a dialog list up to 8 levels. Dialogs that datapacks register and servers show by id (`namespace:id`, including pause-menu and quick-action dialogs) are laid out when the server sends the dialog registry, and the labels of custom server links in the server-links dialog get the same layout. Geyser does not show button tooltips. Typed text, default values, action ids, commands, URLs and option ids never change.

On Paper backends with Geyser-Spigot and twilight-proxy (Velocity and BungeeCord), this follows `ui.java-text-surfaces` (default `true`), with no new option or rebuild. It works with Geyser 2.11.3 to 2.12.2; on failure the dialog is shown exactly as Geyser shows it without Twilight.

#### Item names and lore

On Paper with Geyser-Spigot, opt in with `ui.java-item-text: true` and `ui.java-text-layout` enabled, then restart. On twilight-proxy (Velocity or BungeeCord), enable `bedrock.item-text` and `bedrock.text-layout` in `proxy-config.yml`. Item text defaults to `false`. When enabled, custom-font characters in custom names, item names and lore appear as pack images in inventories, chests and other containers, held item names and tooltips; otherwise they appear as plain letters.

Twilight changes only text Geyser sends to Bedrock, never server items. An unchanged anvil name stays as it is; an edited name reaches the server as plain letters as it does with the setting off. Bedrock's anvil field shows colour codes during editing. Translation keys stay as Geyser shows them; on failure items appear exactly as Geyser shows them without Twilight.

The setting is opt-in because it is new. Survival and creative inventories, hotbar, tooltips and unchanged and edited anvil names were tested live on Geyser 2.12.2; moving a named item in the creative inventory keeps the server's item unchanged. Geyser symbols were checked in 2.11.3 and 2.12.2 builds. When off, Bedrock players see exactly what earlier releases showed.

#### Tab list names

On Paper backends with Geyser-Spigot, enable `ui.java-tab-names` and `ui.java-text-layout`, then restart. On twilight-proxy (Velocity or BungeeCord), enable `bedrock.tab-names` and `bedrock.text-layout` in `proxy-config.yml`. The tab name settings default to `false`. When enabled, plugin-set Java tab list names, including text ranks, appear as Bedrock player-list names on the pause screen, including above the player's own character. They appear as plain text: Bedrock's player list writes colour codes out as letters and has no pack images, so colours and custom-font icons are left out. Otherwise Geyser ignores them and shows plain usernames.

Changes are resent; a cleared name returns to the username. On failure the list stays as Geyser shows it. The setting is opt-in because Bedrock also suggests player-list names when typing commands, so suggestions show tab names instead of usernames. Bedrock's player list has no header or footer; ping and names built only from scoreboard team prefixes and suffixes without a tab list name are not covered.

#### Chat sprites

On Paper backends with Geyser-Spigot, or behind twilight-proxy with Geyser on the proxy, enable `ui.java-chat-sprites` and `ui.java-text-layout` on the backend, then restart. The setting defaults to `false`; when off, no file or extra pack content is created and chat stays as before. Java 26.1+ chat can include block and item objects, for example `{"type":"object","atlas":"minecraft:blocks","sprite":"block/stone"}` in tellraw or plugin messages. Geyser shows a name such as `[block/stone]`.

Twilight remembers up to 1024 used sprites in `plugins/Twilight/chat-sprites.txt` and schedules a pack build about a minute after a new one appears. The next pack draws up to 512 sprites inline at Java size in Bedrock chat and other text surfaces using the text layout. Bedrock draws them with 8x8 pixels, so 16x16 textures show less detail than on Java. Until that pack is built and the player has it, sprites show as names. Textures come from server resource packs or official vanilla assets downloaded when `generation.download-vanilla-assets` is on (default); animated, non-square and missing textures are skipped and keep their names.

Player head objects (`"object":"player"`) are drawn the same way as an 8x8 face, with the hat layer when `hat` is on. Since 1.0.6-pre.17 the skin comes from the object's `textures` property, from players who joined the server, from the Mojang profile service (by name or UUID, when `generation.download-vanilla-assets` is on; results are cached in `plugins/Twilight/cache/chat-head-profiles.txt`) or else Java's default skin for that UUID or offline name, as Java chooses it. Chat click and hover events are not shown because Bedrock chat has no clickable text, and `fallback` is not used. Since 1.0.6-pre.17 servers whose packs have no custom fonts also learn sprites; before, the first sprite was only learned after a pack with a text layout existed. When Geyser runs on twilight-proxy, chat is laid out on the proxy: it reports the sprites it meets to the backend the player is on over the signed pack channel (about every 5 seconds), and that backend learns them as described above. This needs Twilight and twilight-proxy 1.0.6-pre.16 or newer and a working `proxy.secret` or forwarding secret.

### `world`

| Key | Default | Meaning |
|---|---|---|
| `bedrock-biome-matching` | `true` | Exact colours and climate for custom biomes in 25 redefined Bedrock biomes, the closest vanilla biome otherwise, and live biome updates |

### `proxy`

| Key | Default | Meaning |
|---|---|---|
| `share-pack` | `true` | Offer the exported pack to twilight-proxy over signed plugin messages |
| `secret` | `""` | Secret shared with twilight-proxy (16+ characters); empty uses Paper's Velocity secret or BungeeGuard tokens |

### `pack-host`

The [pack host](#pack-hosting): Bedrock players download Geyser's packs from this server over HTTP. It
runs only when Geyser is installed on this server. The keys are listed in the [pack host](#pack-hosting)
section; the proxy uses the same section.

### `bedrock-network`

The [Bedrock network](#bedrock-network) layer on this server's Geyser. Numbers accept `auto`, which follows
each player's connection.

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Run the layer (restart to apply) |
| `threads` | `auto` | Line-of-sight worker threads; `auto` = half of `netty-threads` in spigot.yml, 1-4 (restart to apply) |
| `culling` | `true` | Hold back entities outside the view |
| `cull-players` | `true` | Other players too, with 1.5 times the distances |
| `view-angle` | `auto` | Degrees of view counted as visible (90-360); `auto` = 220, wider with ping; 360 turns view culling off |
| `behind-distance` | `auto` | Entities closer than this always get every update; `auto` = 10-24 blocks by ping |
| `wall-culling` | `true` | Hold back entities behind walls |
| `wall-distance` | `auto` | Walls hide only from this distance on; `auto` = 16-32 blocks by ping |
| `wall-thickness` | `auto` | Solid, opaque blocks every line of sight must cross; `auto` = 3 |
| `far-distance` | `auto` | Visible entities beyond it get fewer movement updates; `auto` = 40 blocks |
| `hidden-update-ms` | `auto` | How often hidden entities are brought up to date anyway; `auto` = 1000-3000 ms by connection |
| `packets-per-second` | `auto` | Entity updates per player and second that may wait; `auto` = 2400 down to 600 |
| `adaptive-compression` | `true` | Up to two zlib levels more for struggling connections |

### `update-check`

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Look for a newer release shortly after start and every six hours ([updates](#updates)) |
| `notify-players` | `true` | Tell players with `twilight.update` when they join and when a version is found |

`integrations.conflicts` decisions apply on restart.

Changes to `ui` and `world` keys need a new build (`/twilight convert`); `proxy` and `pack-host` keys
and `geyser.send-pack-to-bedrock` take effect on restart; `update-check` and `bedrock-network` (except
`enabled` and `threads`) on `/twilight reload`.

## twilight-proxy

Bedrock loads resource packs once, when it connects. twilight-proxy therefore registers, for each
Bedrock session, the pack of the server the player is about to join (through Geyser's
`SessionLoadResourcePacksEvent`). When the player later moves to a server with another pack, the
client is transferred back to Geyser, loads that pack and is sent to the server it asked for. The
reconnect takes about five seconds when the client has the pack cached; otherwise Bedrock asks once
to download it. Servers with the same pack never cause a reconnect.

### Configuration

`plugins/twilight-proxy/config.yml`:

```yaml
packs:
  default: auto          # servers that are not listed
  server:
    lobby: auto                                  # pack built by Twilight on that backend
    smp: https://example.com/packs/smp.mcpack    # direct download link (cached, refreshed)
    survival: survival.zip                       # file in plugins/twilight-proxy/packs/
    hub: none                                    # no per-server pack
transfer-on-switch: true
transfer-address: ""     # empty = the address the player joined with
transfer-port: 0         # 0 = the port the player joined with
initial-server: ""       # empty = the proxy's first server
transfer-timeout-seconds: auto  # or 60-7200
login-servers: []        # e.g. [auth, limbo]
secret: ""               # empty = Velocity forwarding secret or BungeeGuard token
max-pack-size-mb: 256
download-timeout-seconds: 60
url-refresh-minutes: 60  # 0 = only at start and reload
pack-host:               # see "Pack hosting"
  enabled: false
  port: 8163
update-check:            # see "Updates"
  enabled: true
  notify-players: true
bedrock:                 # see "Bedrock runtime on the proxy"
  text-layout: true
  # Opt in to pack images in item names and lore.
  item-text: false
  # Opt in to Java tab list names on Bedrock.
  tab-names: false
  translations: true
  loading-protection-seconds: 300
  custom-blocks: true
item-mappings:           # see "Item mappings on a proxy"
  retire-stale-files: true
  restart: notify
  runtime-refresh: auto
  runtime-refresh-players: notify
```

| Key | Meaning |
|---|---|
| `packs.default` | Source for servers without an entry |
| `packs.server.<name>` | `auto`, `none`, a file name in `packs/`, or an `http(s)` link to a `.zip`/`.mcpack` |
| `transfer-on-switch` | Reconnect Bedrock players whose next server needs another pack |
| `transfer-address`, `transfer-port` | Where transferred players reconnect (useful behind a load balancer) |
| `initial-server` | Server whose pack a new session loads |
| `transfer-timeout-seconds` | How long a reconnect may take, from the transfer until the player reaches its server (download and login included). `auto`: three minutes plus the pack at 128 KiB/s, at most an hour (a 150 MiB pack: 23 minutes) |
| `login-servers` | Servers players pass through before playing (login, captcha, limbo): Bedrock players are never reconnected for them, and a reconnect in progress continues when the player moves on. The login servers in the configuration of LeaderOS Auth, AuthMeVelocity, AuthMeBungee, LibreLogin, JPremium and similar plugins are added automatically (only for plugins the proxy loaded; logged at start, shown by `/twilightproxy`), and login plugins that choose such a server are detected at run time as well |
| `secret` | Shared secret for `auto` packs |
| `max-pack-size-mb` | Largest accepted pack (1-2048) |
| `download-timeout-seconds` | A link download stops after this long without data, or when it is slower than 64 KiB/s overall (5-600) |
| `url-refresh-minutes` | How often links are checked for a new version with their ETag (0-10080) |
| `pack-host.*` | Serve the packs from the proxy over HTTP; see [pack host](#pack-hosting) |
| `update-check.enabled` | Look for a newer release shortly after start and every six hours ([updates](#updates)) |
| `update-check.notify-players` | Tell players with `twilight.proxy.update` or `twilight.proxy.admin` when they join and when a version is found |
| `bedrock.text-layout` | Lay out Java text with each server's fonts in the proxy's Geyser ([Bedrock runtime](#bedrock-runtime-on-the-proxy)) |
| `bedrock.translations` | Show the server packs' translations to Bedrock players |
| `bedrock.loading-protection-seconds` | Keep a Bedrock player connected while its client loads the resource packs, at most this long (0-1800, default 300) |
| `bedrock.custom-blocks` | Register the servers' custom blocks with the proxy's Geyser and show their items in 3D ([custom blocks](#custom-blocks)) |
| `bedrock.player-heads` | Register the player heads the servers' packs list with the proxy's Geyser, so they show their skins ([player heads](#player-heads)) |
| `bedrock.entity-models` | Enable entity models on the proxy's Geyser (default `true`). Takes effect on restart. See [Entity models](#entity-models). |
| `bedrock.item-displays` | Show Java item displays with the servers' models: furniture, ModelEngine and BetterModel models, the mobs and NPCs built from them ([item displays](#item-displays)); also applies Java's rule that a ridden mob shows no name |
| `bedrock.frame-shadow-hitbox` | Invisible item frames showing a model cast no round shadow; a separate interaction box keeps them clickable (default `true`) |
| `bedrock.visible-frame-models` | Show custom display models in visible item frames (default `true`); takes effect on restart. Backends also need `geyser.visible-frame-models` enabled |
| `bedrock-network.*` | The [Bedrock network](#bedrock-network) layer on the proxy's Geyser, with the same keys as on a backend; `threads: auto` = a quarter of the processors (1-4) |

Every pack is checked before use: it must be a ZIP below the size limit with `manifest.json` at its
root and no entry that could escape a folder. The proxy checks the manifest's actual expanded size against
its 1 MiB limit. A pack that fails the check, a failed download or an incomplete transfer keeps the previous
pack.

### Attaching to Geyser

twilight-proxy attaches to the proxy's Geyser when the proxy starts. On Velocity both start in the
same event and twilight-proxy runs last; a Geyser that is still loading is tried again every two
seconds for two minutes and then whenever a player joins. The log says which case applies:

| Log line | Meaning |
|---|---|
| "Attached to Geyser: Bedrock players get each server's pack." | Working |
| "Geyser is installed but not started yet; attaching when it is ready." | Followed by "Attached to Geyser after it started" |
| "Geyser is not installed on this proxy" | No Geyser plugin on this proxy |
| "Geyser-BungeeCord ... is installed, but its API is not visible to twilight-proxy" | The proxy (a fork that isolates plugins) hides Geyser's classes; retried like a Geyser that is still loading, and the reason is logged |
| "Could not attach to Geyser: ..." | Geyser's API refused the listeners; the reason, the full stack trace and the jars Geyser's event library came from follow. Update Geyser and twilight-proxy. |

`/twilightproxy` shows the state ("Geyser attached" or "Geyser not attached (reason)"), whether the
pack host runs, the item mappings and the login servers.

### Item mappings on a proxy

Geyser on the proxy translates the items of every backend, so it needs every backend's custom item
mappings. Twilight puts them into the pack it shares (`twilight/geyser_item_mappings.json`, ignored
by Bedrock); twilight-proxy takes them from `auto` packs and pack files in `packs/` (never from
download links), keeps only well-formed Twilight entries, merges them and writes
`custom_mappings/twilight-proxy_item_mappings.json` in Geyser's folder. Geyser reads that folder once,
when it starts:

- At proxy start the file is written before Geyser reads it: from the current builds of backends on
  the same machine ([local backends](#local-backends)), otherwise from the packs of the last run. On
  BungeeCord forks that start Geyser before enabling other plugins (FlameCord) this happens in the
  plugin load phase, with the server list read from the proxy's `config.yml`.
- When a server's items change later, the console and players with `twilight.proxy.admin` (when they
  join) are told to restart the proxy; until then those items show as their base item for Bedrock
  players. With `item-mappings.restart: when-empty` the proxy stops by itself a minute later once
  nobody is online, for hosts that start it again (panel auto-restart, a start script loop, systemd
  `Restart=always`). Geyser's official builds cannot register items without a restart; `geyser reload` does not
  ([content without a restart](#content-without-a-restart)).
- The same Java item (custom model data or item model) is the same Bedrock item on every backend,
  and each server's pack decides how it looks there. When two servers map the same selector to
  different Bedrock items (older Twilight versions, hand-made packs), the first server in name order
  wins and the log lists each conflict.
- Other Twilight files in the proxy's Geyser (`twilight*.json` under `custom_mappings`, and packs
  named `twilight*` or whose manifest is named "Twilight") are moved to
  `plugins/twilight-proxy/retired/<time>/` before Geyser loads them (`item-mappings.retire-stale-files`).
  They come from older versions, copies by hand or sync tools, and would register the same items with
  other Bedrock identifiers or send a second Twilight pack: broken icons. Stop such a tool as well.
- Geyser reads mapping types with the Java locale. On a proxy whose locale is Turkish or Azerbaijani
  it skips every item model mapping; the log warns and the fix is `-Duser.language=en
  -Duser.country=US` on the proxy's Java command.

### Local backends

Backends on the same machine as the proxy are read from their folders: twilight-proxy finds each proxy
server with a local address (`127.0.0.1`, `localhost` or an address of this machine) in the folder next
to the proxy's whose `server.properties` uses that port and which has Twilight installed, and reads
`plugins/Twilight/export/Twilight.mcpack` there. No player has to join a server first, the proxy's
Geyser starts with every server's current items, and a new build is picked up within seconds.
`/twilightproxy` lists them.

```yaml
local-backends:
  mode: auto          # off: plugin messages only
  search: []          # more folders that hold server folders, e.g. [/srv/minecraft]
  server:             # a folder per server when discovery cannot tell
    survival: ../survival
```

When two folders use the same port (backup copies), the most recently active one is used and the log
names both; set it under `server` to be sure. Only that one file in such a folder is read, symbolic
links are refused, and the pack is checked like every other. Backends on other machines keep using
plugin messages.

### Bedrock runtime on the proxy

On a single server, Twilight changes text in that server's Geyser before Bedrock gets it. On a network,
Geyser runs on the proxy, so twilight-proxy does the same there, with the pack each player loaded:

- **Text layout** (`bedrock.text-layout`): custom font images (chat prefixes, menu titles, HUD images),
  named fonts, spaces and negative spaces. It also covers images on characters outside the private-use
  area, such as ItemsAdder images on U+A840. Bedrock draws those characters with its own font, so the
  pack draws the image on another character and every message is changed to use it. Without this
  runtime, such a prefix shows as a plain Unicode character. Offset tags a plugin left unreplaced
  ([offset tags](#offset-tags)) move the text as on the backend.
- **Translations** (`bedrock.translations`): item and menu names from datapacks and plugins.
- **Loading protection** (`bedrock.loading-protection-seconds`): until the client reports that it is in
  game, the proxy answers Java keep-alives and pings for it when Geyser's `forward-player-ping` is `true`.
  Large packs take minutes on phones, and the proxy would otherwise drop the player ("read timed out").
  Without ping forwarding Geyser answers them itself. Loads of 10 s or more are logged:
  - "&lt;player&gt; finished loading its resource packs after N s; the connection was kept alive for it
    meanwhile."
  - "&lt;player&gt; left while its client was still loading the resource packs, after N s: &lt;reason&gt;"
- **Item displays** (`bedrock.item-displays`): furniture and the mobs and NPCs of ModelEngine, BetterModel
  and MythicMobs, including the ones plugins send only as packets ([item displays](#item-displays)).
- **Ridden mobs** keep no name, as on Java, so nameplate plugins do not show a second name.

Each player's layout and display models follow the pack it loaded and change when a reconnect loads
another pack.

### Offset tags

Menus place their background images with offsets: characters that move the text by some pixels (negative
and positive spaces of ItemsAdder, Nexo, Oraxen, CraftEngine and hand-made packs, `space` providers). The
layout measures those like Java. Some menus carry the offset as a tag that a content plugin replaces before
the text is sent:

| Tag | Plugin |
|---|---|
| `:offset_-8:`, `%img_offset_-8%` | ItemsAdder |
| `%nexo_shift_-8%`, `%oraxen_shift_-8%` | Nexo, Oraxen |
| `<shift:-8>` | CraftEngine, Nexo, Oraxen |

When a tag still reaches Bedrock players (a menu plugin that formats titles itself, an outdated content
plugin, a provider that handles Bedrock players differently), the layout moves by the tag's value instead
of drawing its letters, so the background after it sits where Java's offset would put it. Tags are read in
any case and up to 4096 units; anything else stays text. Java players see an unreplaced tag as text: then
the plugin that should replace it is missing or outdated.

### Item displays

Java shows furniture and the models of ModelEngine and BetterModel (and the MythicMobs mobs and NPCs that
use them) with item displays: entities that draw an item with a transformation. Bedrock has no such
entity. Twilight registers one with Geyser, on the server (Geyser-Spigot) or on the proxy
(twilight-proxy), and follows every display's item, transformation and interpolation from the Java
packets, so the models move exactly as on Java. Displays that plugins send only as packets are shown as
well.

- **Models in sheets.** A Bedrock client builds the model of every display variant while it loads the
  pack. One geometry per item made a pack with 3,413 variants load for 156 s. The variants are now
  merged into sheets of 64 items, with one texture per sheet, and the display's transform for each Java
  context comes from the server: the Survival pack with 5,533 variants (2,099 ModelEngine bones) loads in
  25 s instead of minutes, and in 11 s with `item-display-variants: seen`.
- **Only what is shown.** With `item-display-variants: seen` (the default), items get a display model
  once they appear in an item display: Twilight learns them as chunks load and as displays spawn, and
  twilight-proxy reports the ones its players saw that the pack could not show yet (displays sent only
  as packets never exist on the server). The next build, at most a minute later, adds them, and Bedrock
  players who join after it see them without a restart; the list is kept in `displayed-items.txt`. Until
  then a newly seen item shows nothing on Bedrock, and when the new model also needs a new Bedrock item
  (Twilight then logs that Bedrock custom items changed), it appears after the next server restart. Use
  `all` to have every custom item ready from the start. ModelEngine and BetterModel bones always get one.
- **Bones without items.** Model bones only appear in displays, so they get no Bedrock item, attachable
  or icon: the pack is smaller and Geyser registers fewer items.
- **Item frames.** Bedrock has item frames only as blocks and draws a custom 3D item in them turned by
  about 20-30 degrees and resized. With `geyser.visible-frame-models` on (the default), a visible item
  frame or glow item frame holding a custom item with a display model shows that model in Java's frame
  pose, 0.4375 block out from the wall, with the empty frame block behind it. Invisible frames are shown
  as models 0.5 block out whatever the switch says; an empty invisible frame is drawn as an ordinary frame,
  since Bedrock has no invisible frame block. Vanilla and flat items keep Bedrock's own drawing; set
  the switch to `false` to keep it for every visible frame. The model casts no shadow and the frame block
  takes the clicks: right-click inserts or rotates, left-click takes the item out and pick block picks the
  real item, as on Java. Each such frame costs one extra Bedrock entity, and each distinct custom item
  seen in a visible frame one display model in the pack. Items are learned as chunks load, as frames spawn
  and when a player puts an item into a frame; the next build adds them, as with
  `item-display-variants: seen`.
- **Crowds of models.** Every model bone is a display (about 25 per model) that moves several times a
  second. Geyser translates those updates on the player's own thread; Twilight keeps that work bounded
  with a queue per player: only the properties that changed are sent, updates of one display merge, displays
  within 16 blocks update every tick, up to 32 every 2nd, up to 64 every 4th and beyond every 8th (the
  interpolation is stretched to the gap, so motion stays continuous), and at most 300 updates go out per
  tick, nearest first (`-Dtwilight.display.budget=N` changes that). Without it a Bedrock player in a scene
  with 100 animated models could be kicked by ViaVersion's packet limiter ("You are sending too many
  packets!"). Models whose bones Geyser would not show anyway (entity mode, `models.render`) cost nothing.
- **Tint.** When an item definition tints a layer with `minecraft:dye` and the displayed stack has
  `dyed_color`, Bedrock matches Java's texture multiplied by the dye: white takes the dye colour, grey
  becomes darker and black stays black. The server remembers up to 16 displayed colours per item model
  in `displayed-items.txt`; the next pack build adds pre-coloured models. Until then and beyond 16 colours,
  the previous half-strength overlay is used. ModelEngine and BetterModel bone tints, damage flashes and
  custom model data colours still use that overlay because they change at run time.
- **On a proxy network.** Twilight on each backend learns from twilight-proxy that it shows item
  displays (a signed message whenever the server announces its pack or a player arrives) and builds the
  models then; it remembers that in `proxy-features.properties`. An older twilight-proxy does not say
  so, and the backend then leaves the models out as before.

What displays and holograms show (FancyHolograms, DecentHolograms, furniture plugins, display builds; also
when plugins send them only as packets):

| Java | On Bedrock |
|---|---|
| Item display of a custom item | Its model, 3D or as Java's one-pixel extrusion of a flat sprite |
| Item display of an item without custom data | The item's own model (from the server's packs or the vanilla client), tinted like Java (dyes, potions, grass) |
| Block display | The block state's model, rotated as its block state file says (stairs, logs, fences, furnaces) and tinted like Java without a world (grass, leaves, redstone) |
| Billboard (`fixed`, `vertical`, `horizontal`, `center`) | For text displays on Geyser 2.12.x, `vertical` and `horizontal` face the camera fully like `center` |
| Brightness override | The display ignores the world's light and is drawn at Java's light level |
| Translation, rotations, scale, interpolation | As Java (see above) |
| Dropped item (item entity) of a custom item with a 3D model | Its model in Java's ground pose, bobbing and spinning like Java; flat and vanilla items stay Bedrock's own dropped items |
| Text display | Geyser 2.12.x uses text entities; images that touch or overlap in one text (a nameplate made of tiles, text on a chat bubble) are drawn as up to six labels, and a display that rides an entity sits at Java's height. Left and right multiline alignment uses Java widths, with unknown-width lines centred. Shadows are absent, non-uniform scale appears uniform, and long lines wrap using Geyser's widths. Background colour, opacity, see-through, uniform scale and rotation match Java. Geyser 2.11.3 uses name tags. Follows `ui.java-text-surfaces` (default `true`). |
| Glow outline, shadow, glow colour | Not drawn (no Bedrock counterpart for a model) |

Items and block states get their models the same way custom items do: once a display shows them
(`item=` and `block=` keys in `displayed-items.txt`), the next build adds them, whatever
`item-display-variants` says. A dropped stack is drawn once, not as Java's pile of copies.

### Sources

- **auto**: Twilight on the backend announces its exported pack when a player joins and after each
  build. The proxy requests it if its copy differs and stores it in `cache/<server>.mcpack`. A 2.2 MiB
  pack arrives in about four seconds.
- **file**: read from `plugins/twilight-proxy/packs/` at start and reload.
- **link**: downloaded in the background over HTTP(S) to `cache/link-<hash>.mcpack`; redirects to
  plain HTTP are not followed.

Geyser reads a pack file again for every piece it sends, so each pack version is copied to
`cache/versions/<sha256>.mcpack` and Geyser reads only that copy: a pack rebuilt or replaced during a
long download never changes under it. A new pack is also hashed for Geyser (and copied for the pack
host) as soon as it arrives, so the first player who needs it does not wait for that during login.

### Reconnects, login plugins and protections

A reconnect goes through these steps, each written to the proxy log:

1. `Reconnecting <player> to load the Bedrock pack of <server> (<size>); waiting up to <n> min` - the
   client is transferred to `transfer-address`/`transfer-port` or the address it joined with. Packs of
   32 MiB or more also print how long Geyser needs for them and suggest the pack host.
2. `<player> reconnected after <n> s` - Geyser saw the client again and offers it the server's pack.
3. `<player> is back ... sending it to <server>` / `reached <server> <n> s after the transfer
   (reconnect, pack and login)` - the player is on the server it asked for.

Login plugins (AuthMe with AuthMeVelocity or AuthMeBungee, LibreLogin, nLogin, JPremium and similar)
keep the last word, because a reconnect is a new connection that may have to log in again:

| What the login plugin does | What twilight-proxy does |
|---|---|
| Sends the reconnected player to its login server first | Lets it; after the login, when the login plugin sends the player on (for example to the lobby), the player is sent to the server it reconnected for instead, through a new connection request that every plugin checks again |
| Refuses every other server before the login | Notices the refusal of the first server, lets the player join the proxy's first server and continues the same way after the login |
| Keeps a session (no new login after a reconnect) | Nothing to do: the player goes straight to its server |
| Changes the target after every other plugin (BungeeCord priority 127) | A reconnect only counts as arrived once the player is connected to its server, so a later change is noticed and handled like a login server |
| Sends the player back to the server it asked for after the login | Nothing to do: the player arrives there |

Tested with LeaderOS Auth Plus 1.1.1 on BungeeCord (with BungeeGuard, with and without Floodgate) and
on Velocity (LimboAPI login), and with a stand-in for the other behaviours above; see the
[login plugin test](docs/PROXY_AUTH_2026-10-09.md).

A reconnect never causes a second one by itself: when a plugin sends the reconnected player somewhere
else first, the player waits there with the pack it loaded. A fresh session whose first server is not
the one its pack was chosen for (BungeeCord sends players back to their last server, forced hosts,
hub balancers) is reconnected once, a few seconds after it is in game, for that server's pack; set
`initial-server` to the server players join first to avoid it. Each player is reconnected at most
four times in five minutes; after that it joins with the pack it has (logged as a warning). A
reconnect that is not finished by its deadline is abandoned (logged).

Forwarding stays as it is: Velocity modern forwarding, BungeeGuard and legacy forwarding see a
reconnected player like any other login. Protections in front of the network have to allow one
quick reconnect per server change:

- The client comes back about four seconds after the transfer. Velocity's `login-ratelimit` must not
  be longer than that (the default 3000 ms is fine; twilight-proxy warns when it is longer).
- UDP DDoS protection and anti-bot plugins (for example SafeNET, Sonar or EpicGuard) must not block or
  challenge a Bedrock client that reconnects right after leaving. If a player has not come back 60
  seconds after the transfer, the log says so and names the address it was sent to; Bedrock shows
  "Server not found" when it cannot reach that address.
- Large packs: Geyser sends at most about 1.2 MiB/s (a 150 MiB pack took 172 seconds in tests).
  The [pack host](#pack-hosting) lets Bedrock download them over HTTP instead.

### Recommended network settings

A pack reconnect is a new login on the proxy. Everything that treats new logins specially (login
plugins, anti-bot checks, connection limits) sees it, so these settings keep it short and safe.

**Geyser (on the proxy, `plugins/Geyser-*/config.yml`)**

| Setting | Value | Why |
|---|---|---|
| `auth-type` | `floodgate` with Floodgate installed, otherwise `online` | Bedrock players are verified by Xbox Live; with Floodgate they need no Java account |
| `validate-bedrock-login` | `true` | Never turn it off: it is what makes the Xbox identity (XUID) trustworthy |
| `use-haproxy-protocol` + `haproxy-protocol-whitelisted-ips` | only behind a UDP front that sends PROXY protocol | Otherwise every player appears to come from the front's address (sessions, IP limits and pack-host links break) |

**Floodgate (proxy and backends)**

| Setting | Value | Why |
|---|---|---|
| Installed on | the proxy, and on every backend when the proxy forwards Floodgate data | Backends then know a player is Bedrock (forms, skins, plugins that ask Floodgate) |
| `key.pem` | the same file on the proxy and every backend, never published | It signs the Floodgate data the proxy forwards |
| `send-floodgate-data` (proxy) | `true` when backends run Floodgate | |
| `username-prefix` | keep the default `.` | Bedrock names cannot collide with Java names |

**Proxy**

| Setting | Value |
|---|---|
| Velocity `player-info-forwarding-mode` | `modern` (or `bungeeguard`); BungeeCord: `ip_forward: true` with BungeeGuard |
| Velocity `login-ratelimit` | 3000 (default) or less; a reconnect logs in about four seconds after leaving |
| Velocity `accepts-transfers`, BungeeCord `reject_transfers` | leave as they are; Bedrock reconnects do not use Java transfers |
| Backends | reachable only from the proxy (firewall or bind address); `bukkit.yml` `connection-throttle: -1` |
| Proxy Java command | `-Duser.language=en -Duser.country=US` when the system locale is Turkish or Azerbaijani (Geyser item mappings) |

**twilight-proxy**

| Setting | Value |
|---|---|
| `transfer-address`, `transfer-port` | the public Bedrock address when players join through another one (DNS split, load balancer) |
| `login-servers` | the login server(s), e.g. `[auth_lobby]`; found automatically in the login plugins named above |
| `transfer-timeout-seconds` | `auto` |
| `pack-host` | enabled for packs above a few MiB |

**Login plugins**

- Enable IP sessions, long enough for a reconnect plus a large pack download (a few minutes). A
  reconnected player then logs in automatically instead of typing the password again.
- Prefer a plugin that returns the player to the server it asked for after the login, instead of a
  fixed "send after login" server; twilight-proxy also sends it on when the plugin moves it once.
- Logging Bedrock players in automatically because they are Floodgate players is safe only when the
  account is bound to that player's XUID (checked through the Floodgate API, never by name).
- If the plugin refuses a login while the same name is still online, a reconnect can be refused for a
  moment; the player then lands on the proxy's fallback server.

## Bedrock network

Bedrock clients pay for every entity update they receive, also for entities they cannot see: a crowded
farm behind the player, mobs behind a mountain, a hologram that animates in the next room. Twilight's
network layer sits in every Bedrock connection of the Geyser it runs on (a backend's own Geyser or the
proxy's) and holds back what the player cannot see (`bedrock-network`):

- **Behind the player.** Movement and data (names, poses, animations) of entities outside the view are
  held. Entities closer than `behind-distance` always get every update, wherever they are.
- **Behind walls.** An entity counts as hidden only when every line of sight to it (feet, middle, top
  and both sides) crosses at least `wall-thickness` solid, opaque blocks (3 by default). One wall, glass,
  leaves, fences, doorways and unloaded chunks never hide anything, and neither do entities with a name
  tag (Bedrock draws name tags through walls) or display entities (their model may sit away from them).
  Lines of sight are tested from a snapshot on a few shared worker threads (`threads`), at most 256
  entities per player and round, with a lookup budget; a result needs two rounds in a row to hide.
- **Far away.** Visible entities beyond `far-distance` get fewer movement updates the farther they are
  (up to 4 to 10 a second).
- **Budget.** Entity movement and data that may wait are limited per player and second
  (`packets-per-second`); the nearest go first and nothing waits longer than three refresh intervals.
- **Compression.** A struggling connection gets zlib compression up to two levels above Geyser's
  (`adaptive-compression`); a healthy one keeps Geyser's level.

Held updates are merged: the latest position, rotation and data win and a teleport stays a teleport. They
are sent as one update when the entity comes into view (a turn of 15 degrees or a few blocks of movement
checks at once, a clear line of sight within a round), every `hidden-update-ms` meanwhile, or when the
budget allows. The view counted is wider than the screen (220 degrees by default), so entities are brought
up to date shortly before they can appear. Spawns, removals, chunks, inventories, chat, sounds, effects
and entity motion always pass unchanged and in order, and a revealed entity always shows the server's
latest state. While a plugin moves the camera elsewhere (camera instructions), nothing is culled.

**Following the connection.** Every value set to `auto` follows each player: the round trip widens the
margins (a player with 300 ms ping is revealed earlier and with a wider view), and a client that does not
keep up (fewer than 20 inputs a second, or a full send buffer) gets fewer updates, a slower refresh of
hidden entities and stronger compression. Limits tighten at once and relax over a few seconds.
`/twilight network` (on a proxy `/twilightproxy network`) shows per player the round trip, the input rate,
the strain, how many entities are hidden or waiting, the share of updates merged away and the zlib level.

**Measured.** A test pipeline with Geyser's packets and 1200 mobs moving every tick around a turning
player behind walls spares 59 percent of the entity updates at about 1.5 microseconds per packet, and
afterwards the client agrees with the server about every entity. On a test server with 300 cows around a
Bedrock player and a wall, 37 percent of the updates were merged away; the server's tick time stayed at
1.7 ms. Random traffic (unknown ids, NaN and huge coordinates, removals, garbage input) is part of the tests.

If anything in the layer fails, it sends everything it held and passes all packets unchanged for the rest
of that session; a failure to read the world only turns off wall culling for that player.

## Player heads

Without help a Bedrock player head is Steve's: Geyser draws a head's skin only for skulls it registered as custom
blocks when it started. Twilight finds the heads a server shows and puts their skins into the pack, and Geyser on
the server and on the proxy registers them (`geyser.player-heads`, `bedrock.player-heads`):

- **Menus.** Every menu a player opens is read a moment after it opens and again two seconds later (menu plugins
  fill and refresh their items then), whatever plugin made it.
- **Configurations.** At start the plugins' configuration files are read for heads in every common form: Base64
  profiles (`basehead-...`, `texture: ...`), skin URLs and hashes (`texture-...`, `skin: ...`), user names
  (`head-Notch`, TrMenu's `head:Notch`, `skull-owner: Notch`) and HeadDatabase ids (`hdb-1234`, resolved through
  HeadDatabase when it is installed). Libraries, logs, generated resource packs and per-player data files are not
  read, and no plugin's folder takes more than 2500 files, so the scan stays short (a few seconds on a large
  server, off the main thread). Placeholders such as `head-%player_name%` are left to the menu scan, which sees
  the real head.
- **The players.** The skins of the players who join (`geyser.player-head-skins-of-players`, the 1024 most recent
  by default): menus often show a player's own head or other players' heads (profiles, top lists, friends,
  auction sellers), which no configuration names. Bedrock players' skins are read too, once Floodgate has them.
  A new player never starts a build or asks for a restart: the skins go into the next build and Geyser registers
  them at its next start; on a proxy, the players' skins of every server are taken in turn.
- **The world.** Armour stands, mobs, item frames, displays and dropped items, as their chunks load; heads in
  displays a plugin sends only as packets are reported by Geyser on the server or by twilight-proxy.

The heads are kept in `player-heads.txt` and the players' skins in `player-skins.txt` (a skin hash and the time
it was last seen; nothing else about the player). Geyser registers at most 4096 skulls; the heads the server shows
come first and the players' skins fill the rest. Geyser registers skulls when it starts, so a build with new
shown heads asks for a restart, like new items. A head in an item display is drawn with its skin as Java draws it
(the skin is downloaded once from Mojang's texture server into `cache/skins/`). Placed head blocks were already
drawn with their skins by Geyser.

## Custom blocks

Content plugins draw custom blocks through vanilla block states: ItemsAdder's `REAL_NOTE` blocks and
CraftEngine's blocks are note block, mushroom block or tripwire states whose model the pack replaces in
`assets/minecraft/blockstates`. Without conversion Bedrock shows the vanilla note block.

- Every such state with a custom model becomes a Bedrock block. Full cubes use Bedrock's block cube with a
  texture per face (and Java's x/y rotation); other shapes (plants on tripwire, decorations) get a block
  geometry. The blocks of every pack that defines states (ItemsAdder and CraftEngine side by side) are merged;
  where two packs define the same state, the effective pack's look is used, as on Java.
- The item that places a block (an item drawn with the same shape and art) shows the block in 3D in the
  inventory and when dropped, as on Java.
- Breaking, drops and placement stay Java's: the server decides them.
- Light: CraftEngine's `luminance` (a server setting, not part of the pack) is read when a build starts and the
  Bedrock block gives off the same light (0 to 15), so lit lamps and coils light their surroundings on Bedrock too.
  ItemsAdder, Oraxen and Nexo give their blocks light with invisible `minecraft:light` blocks around them, which
  Bedrock already shows, so nothing has to be read for them.
- Block names follow the Java state, so a proxy network's single Geyser registry gives a state the same Bedrock
  block on every backend and each server's pack draws it its own way. Where two servers give a state a
  different shape, the first server's shape is used and the proxy log says so.
- The registry is shared, the packs are not: a state that one server's content plugin turns into a block is a
  custom block for every Bedrock player of the proxy, but a server's pack only draws the states its own plugin
  defines. On a server whose pack lacks such a state (a natural huge mushroom, a sugar cane of age 1 to 7 or a
  sapling in stage 1 where another server's ItemsAdder or CraftEngine put a block), Bedrock shows its
  missing-texture cube or an invisible block, where Java shows the vanilla block. Keep the servers of a network on
  the same custom block states, or set `bedrock.custom-blocks: false` on the proxy when they cannot agree.
- Geyser registers blocks when it starts. twilight-proxy subscribes in the proxy's plugin load phase, so this
  also works on BungeeCord forks that start Geyser before enabling other plugins (FlameCord). After a build that changes blocks, the log and admins are told to
  restart (`restart-for-item-changes` and twilight-proxy's `item-mappings.restart` apply).
- Custom blocks may use note blocks, mushroom blocks, tripwire, cactus, sugar cane, oak saplings and oak leaves;
  chorus plants and other multipart models need `generation.multipart-blocks`. Not converted: other vanilla
  blocks (doors, trapdoors, stairs, slabs, anvils and pressure plates); block light of content plugins other than CraftEngine. Animated block textures play as
  flipbooks (see [Animated textures](#animated-textures)). Shapes that reach past Bedrock's block bounds (2 pixels less than Java on each side)
  are pulled in.

The build report counts them (`custom_blocks`, `block_items`); the server or proxy log says
"Registered N custom block(s) for Bedrock players" and "N custom item(s) show their block in 3D".

### Content without a restart

Geyser registers custom items, blocks, player heads and entities when it starts, so new ones normally need a restart. Some Geyser
builds offer a content refresh for plugins (`GeyserApi#refreshCustomContent()`); Geyser's official builds do not. When the running
Geyser offers it, Twilight uses it by itself after a deployment that changes items, blocks, heads, entity models, mob skins or
trident projectiles, on a server and on twilight-proxy (`item-mappings.runtime-refresh`, `item-mappings.runtime-refresh-players`):

- Bedrock players who join afterwards get the new content. Players who are connected keep the content they joined with until they
  reconnect; a model that changed for them is drawn from item displays meanwhile.
- When the refresh fails or takes longer than five minutes, Geyser keeps the old content and Twilight asks for a restart as without it.
- On a proxy, several changes within a few seconds use one refresh.
- `/twilight diagnose` and `/twilightproxy diagnose` show `Runtime content refresh`: not offered, off, ready, running or the last result.

A Geyser with this method is not an official Geyser build; Twilight does not ship or recommend one.

<a id="entity-models-experimental"></a>

## Entity models

Twilight converts compatible ModelEngine blueprints and BetterModel models into animated Bedrock entities
at pack build time. Each uses one texture atlas and plays its animations on the client. Twilight sends
changes in animations, bone visibility, tint, damage flash, scale, hitbox size and head or body rotation.
Java multiplies bone tints into the texture, while Bedrock mixes the tint as an overlay.

| `models.render` | Behaviour |
|---|---|
| `auto` | Default on new installs. Use entity mode where conversion and runtime checks pass. Report display fallbacks in the build summary. |
| `entity` | Same rendering rules as `auto`, with warnings for models left in display mode at build time. |
| `display` | Render models through the item-display bridge. Older configs missing the key get this value on upgrade. |

Twilight retains an existing value. Entity mode requires Geyser 2.11.3 or newer. With local Geyser, build and
deploy the pack before restarting the server. Geyser registers new or changed model definitions from the
published pack when it starts, just like item definitions. `geyser.restart-for-item-changes: when-empty`
covers both. Rebuild when changing modes or upgrading to display contract v3.

A Bedrock session gets a model entity only if its loaded pack contains the matching model. Twilight suppresses
that model's bone displays for that session when it can use the entity. A session that keeps its previous
backend's pack after a switch may see displays until it reconnects or transfers and loads the destination pack.

### Providers and fallbacks

- **ModelEngine R4.1.0 to R4.2.0.** Bedrock attacks and right clicks on bone displays, packet-only pivots and the
  base entity reach ModelEngine's hitbox in entity and display modes, including models restored after a
  restart. With twilight-proxy on Velocity or BungeeCord, the proxy and backend negotiate click routing
  support so older peers keep working. ModelEngine's death animation can continue until it removes the
  model. Twilight follows its visibility behaviour, including drawing groups hidden only by Blockbench's
  eye icon. On Folia, model discovery and tracking use Folia's entity and region schedulers.
- **BetterModel 3.3.x and 3.4.x.** Twilight uses the tracker’s base entity and follows the tracker's bone
  visibility, animation and scale. Dummies without a carrier and entities with multiple trackers use displays.
  Reloading rediscovers active models.
- Item bones, player limbs, sub-hitboxes, segments, IK and physics bones, meshes and expression keyframes
  can require display mode. Geometry, texture and property limits also apply, including an atlas limit of 4,096 pixels per side and up to 32 properties. Passenger seat markers are kept as metadata. A runtime state such as
  multiple active models or a manual animator can also trigger fallback.
- `inverse-kinematics`: the model has an IK chain that its plugin solves while it runs (BetterModel, ModelEngine R4.2.0
  or later). Bedrock cannot solve it, so the model is shown in display mode with the right pose. BetterModel models are
  listed in the build summary; for ModelEngine the reason appears in the console and in `/twilight diagnose`.

### Proxy setup

Run twilight-proxy and Geyser on Velocity or BungeeCord. Use `models.render: auto` or `entity` on the backends
and `bedrock.entity-models: true` in the proxy config. Publish the backend packs first, then restart the
proxy so Geyser registers their definitions. `item-mappings.restart: when-empty` covers these changes.
Backends send signed model updates, and the proxy scopes state to each backend and clears departed model
entities on a server switch.

### Reading diagnostics

`/twilight diagnose` starts the entity model section with one `Model provider` line each for ModelEngine and BetterModel: `not installed`, `disabled`, `<version>: attached`, `<version>: attached (incomplete, missing ActiveModel.getScale)` (ModelEngine only), or `<version>: API not reachable (<missing class or method>); its models stay in display mode`. The incomplete and unreachable cases are also logged once as warnings.

Start with the build summary or `build-report.json` for conversion reasons such as `expression-keyframes`.
In `/twilight diagnose`, `not-converted` points back to that report, and `ambiguous-model-source` indicates
more than one matching model source. `no-bedrock-definition` means Geyser lacks the registered definition.
`model-pack-pending-or-changed` indicates that the published pack and active definition do not yet match.
Check publication and restart the Geyser host when new definitions are pending.

In `/twilightproxy diagnose`, compare the number of registered definitions with the number known from
backend packs. `proxy-not-restarted` indicates that Geyser started without model definitions.
`needs-restart` means the proxy knows the model but Geyser has yet to register it. `unknown-model` means the
proxy has no matching definition in its current catalog. Check which pack the backend published. The state lines show
marked models, entities alive for Bedrock viewers, removed bone displays and message counters. Marked
models are candidates. The active session's pack still determines what each viewer can see.

## Animated textures

A texture with a `.png.mcmeta` file that has an `animation` object animates on Java. Twilight reads it like
Java's sprite loader: the frame size (`width`/`height`; without them the frames are squares of the shorter image
side, also non-square frames work), the frame order and repeats (`frames`), a time per frame (`frametime` and the
`time` of a frame), and `interpolate`. A frame that points outside the image or has a time below one is skipped, as
on Java; a frame size that does not divide the image makes Java draw its missing texture, and so does Twilight
(with a notice). A texture without an `animation` object is a plain texture, however tall the image is.

| Where | How it plays on Bedrock |
|---|---|
| Custom blocks (ItemsAdder, CraftEngine, Nexo and Oraxen blocks drawn through note, mushroom and tripwire states) | A Bedrock flipbook (`textures/flipbook_textures.json` and a strip of the frames). The authored order and times become one frame list in the common tick unit. A texture with `interpolate` and equal frame times uses Bedrock's own blending; interpolation Bedrock cannot blend (unequal frame times, several interpolated textures in one block model) shows the nearest frame and a notice says so. A cube face that shows only a non-square part of an animated texture stays on its first frame (Bedrock flipbooks need square frames). |
| Held items (first and third person, head) | A render controller picks one of the texture states by time. A flat item with an animated texture is drawn by an attachable (like items with a custom display transform) so that its held model can animate. |
| Item displays: furniture, BetterModel and ModelEngine bones, displayed items and blocks | Every animated texture gets its own display sheet and the display entity's render controller picks the state by time. |
| Inventory, hotbar and creative icons, armour layers, glyphs | The first frame. Bedrock cannot animate item icons. |

Entity textures have no frame blending, so an `interpolate` texture gets its blended frames as extra states.
Because every state is a copy of the whole texture the limits are: 64 states for a block flipbook (and a strip of
at most 8192 pixels), 32 states and 16 million pixels for an entity texture, a schedule of at most 1024 steps, a
combined cycle of at most 20 minutes and 48 animated display textures per pack. Textures that animate together in
one model are played over their common cycle; when a combination does not fit, the slowest texture stays on its
first frame and a notice names it. An animation never fails a build, not even in strict mode.

Pack size is the price of animation, so `generation.animated-textures` chooses how much is exported. Equal state
textures are shared (named by their content, so two items with the same states use one file), runs of equal
states are merged into longer steps, and states are stored as indexed PNGs when they have at most 256 colours.
Measured on a real ItemsAdder pack with 358 animated items (36.4 MB without animation): `full` 45.2 MB (it was
65.1 MB before these savings), `simple` 41.3 MB; a cold Bedrock join to the world took 69 s with `off`, 73 s with
`simple` and 82 s with `full` (client start and pack download included; one run each).

Java's animation clock is global; Bedrock entity textures follow the time since the entity (the player holding an
item, the furniture) appeared, so two furniture pieces placed at different times are in different phases.
## Conflicts with other Bedrock content tools

Other tools can show what Twilight shows, or send their own packs and mappings to the same Geyser. Twilight looks
for them at start (backend and proxy), resolves the cases it can without touching another tool's files, logs each
finding once with the setting that changes it, and lists everything with `/twilight diagnose`
(`/twilightproxy diagnose` on a proxy). The report is also saved to `reports/diagnostics.txt`. See the
[migration guide](docs/MIGRATION.md) for what to remove when you come from one of these tools.

Signals Twilight reads: the plugins of the server or proxy, the extensions in Geyser's `extensions/` folder (the
`id` and `name` in each jar's `extension.yml`), Geyser's `config.yml`, and the files in `custom_mappings/` and
`packs/`. Nothing is loaded from other tools' jars and nothing is sent anywhere.

| Found | Why it conflicts | What Twilight does by default |
|---|---|---|
| GeyserModelEngineExtension (with GeyserModelEngine and GeyserUtils) | It draws ModelEngine/BetterModel mobs as Bedrock entities; Twilight's item-display bridge draws the same models: players may see models twice. It can also draw nothing for a model (a model that was not exported for it, or a ModelEngine version it does not support), so Twilight does not yield by default | Twilight keeps drawing and logs one warning at every start with the fix: remove GeyserModelEngine, its extension and GeyserUtils ([migration guide](docs/MIGRATION.md)), or set `model-bones: other` to leave models to it (Twilight then shows and builds no bones); `model-bones: twilight` is the explicit "Twilight draws" choice (warning without the removal hint) |
| GeyserModelEngine plugin without its extension or GeyserUtils | It draws nothing | Warning; Twilight keeps showing the bones |
| GeyserDisplayEntity, ScaffoldingExtension | Geyser lets one translator own `item_display`; whichever loads first wins | Twilight's display bridge stays off (`display-entities: twilight` makes it register anyway, with a warning) |
| CraftEngine's Geyser extension (`craft-engine-geyser-extension`, CraftEngine 26.11 build 1130) | It also converts CraftEngine content and handles the shared Java menu/text layout | With usable data, `craftengine-extension: auto` leaves its content and the layout to it; without data Twilight keeps converting |
| Mapping files in `custom_mappings/` (java2bedrock.sh, Rainbow, hand-written) that map the same Java item (custom model data or item model) as Twilight | Geyser keeps the mapping it reads first (name order) and drops the other; players may get the other tool's item | Warning once per file (first `max-notices`, then one summary line); `foreign-mappings: retire` moves them to `retired/` |
| A pack in `packs/` with Twilight's pack id | Bedrock treats both as one pack | Warning |
| BedrockBundler, Rainbow plugins | A second pack sender | Warning |
| `enable-custom-content: false` in Geyser's `config.yml` | Custom items and blocks do not reach Bedrock | Warning in the report |
| Geyser on the backend and on the proxy both showing displays | Two Geysers | Information only |
| Twilight and twilight-proxy with different minor versions | New features may work on one side only | Warning (the backend learns the proxy's version from its capability message) |

The report also lists, for each runtime layer (item-display bridge, model bones, translations, text layout,
custom biomes, worn elytras, rider names, loading protection, custom blocks, network layer, pack hosting, proxy
pack sharing), whether it runs and why not: Geyser missing on this server, an option off, an API this Geyser build
lacks, or another extension owning the feature. It notes Floodgate, ViaVersion/ViaBackwards/ViaRewind, Folia and
Purpur, Leaf and Pufferfish forks.

### `integrations.conflicts`

The same keys are in `plugins/twilight-proxy/config.yml`. The section is optional; missing keys keep their
defaults. Model and display decisions are made at start (restart to apply); `/twilight reload` re-reads the
settings for the next check.

| Key | Default | Meaning |
|---|---|---|
| `mode` | `auto` | `auto` detects and resolves; `off` does no detection (the layer report of `diagnose` still works) |
| `model-bones` | `auto` | Who shows ModelEngine/BetterModel models: `auto` (Twilight keeps drawing them and warns when a GeyserModelEngine extension is installed), `twilight` (the same, as an explicit choice: the warning has no removal hint), `other` (Twilight never draws them, for GeyserModelEngine users) |
| `display-entities` | `auto` | Who registers Geyser's item and block display entities: `auto` (Twilight stays off when GeyserDisplayEntity or ScaffoldingExtension is installed), `twilight`, `other` |
| `craftengine-extension` | `auto` | `auto` yields when the extension has usable data; `twilight` always converts CraftEngine; `other` leaves its items and menu/text layout to the extension even without data |
| `foreign-mappings` | `report` | Other tools' overlapping mapping files: `report` (log, change nothing), `retire` (move to `retired/<time>/` before Geyser reads them, never delete), `off` |
| `max-notices` | `10` | Overlap notices per check (1-100); the rest is one summary line |

With `auto`, put the extension in Geyser's `extensions/` and generate `craftengine.cedata` with CraftEngine's
`generate_bedrock_pack` workflow step. Twilight leaves the items the extension converts (matched by base item and
item model), its mapped block states, furniture and display entities, and the shared Java menu/text layout to it.
Twilight builds no glyph pages, chest/HUD screen files or text layout then. Other providers, datapacks, biomes,
sounds, heads, entity models and hosting stay with Twilight. Other plugins' fonts and menus are not laid out by
Twilight while the extension owns the layout. The extension may not show other providers' content outside
CraftEngine's merged pack (`craftengine-extension-providers`, WARN). ModelEngine/BetterModel bones need
`bedrock.custom-entity.integrations` enabled in CraftEngine while it owns displays (`craftengine-extension-models`, WARN).

The identifiers below name findings; the log and diagnose print their messages, not these identifiers.
Without data the extension converts nothing: Twilight keeps converting and logs INFO `craftengine-extension-idle`
("CraftEngine's Geyser extension is installed but has no Bedrock data");
the extension still handles text display entities. Unusable data produces WARN `craftengine-extension-broken`;
Twilight keeps converting. Regenerate the data and restart Geyser. With `twilight`, an active extension produces
WARN `craftengine-extension-both`: expect duplicate items, two title/menu layouts and clashing UI and font files.
With `other` and no usable data, WARN `craftengine-extension-missing` says CraftEngine content is not shown to
Bedrock players; install generated data or use `auto`.

With Geyser on Velocity, put the extension in `plugins/Geyser-Velocity/extensions/` and the data copy in
`extensions/craftengine/data/` within that Geyser folder. twilight-proxy leaves the extension's items and block
states out of its registrations, keeps its text layout off, and informs the backends. They build without the
menu/text layout (INFO `craftengine-extension-proxy`) and rebuild when the decision changes.

### Diagnostics

`/twilight diagnose` (alias `doctor`) and `/twilightproxy diagnose` print the platform, the layers with the reason
each one is off, the conflict settings in force and every finding, and save the same lines to
`reports/diagnostics.txt` (`plugins/twilight-proxy/reports/diagnostics.txt` on a proxy).

On the server running Geyser, the ModelEngine interaction report shows whether the click-routing translator is
installed, linked bone counts by scope (local or per backend), routed and native click counts, counters for each
rejection reason, and up to eight recent click targets. With Geyser on a proxy, the backend reports its bone links
to the proxy and whether the proxy advertised interaction support.

Sample (a backend with GeyserModelEngine installed and another tool's mapping file; Leaf 1.21.11, Geyser 2.12):

```
[Twilight] Twilight 1.0.1 diagnostics
[Twilight]   platform: Leaf 1.21.11 (1.21.11-178-762f884 (MC: 1.21.11))
[Twilight]   Geyser: Geyser-Spigot 2.12.1-SNAPSHOT
[Twilight]   Floodgate: installed
[Twilight]   Via: installed (older Java clients see translated items; Bedrock content is not affected)
[Twilight]   fork: leaf (supported)
[Twilight] Layers:
[Twilight]   [on ] pack compiler - builds the Bedrock pack and Geyser mappings
[Twilight]   [on ] item-display bridge (furniture, model bones) - item/block displays show with the pack's models
[Twilight]   [on ] model bones (ModelEngine, BetterModel) - shown through the item-display bridge
[Twilight]   [off] pack hosting - off (pack-host.enabled: false) or Geyser absent
[Twilight]   ... (the other layers)
[Twilight] Conflict handling: auto (model-bones=auto, display-entities=auto, foreign-mappings=report, craftengine-extension=auto); Twilight shows model bones: true, registers displays: true; Twilight yields CraftEngine: false
[Twilight] Findings:
[Twilight]   [WARN] GeyserModelEngine is installed: Bedrock players may see models twice (Twilight shows ModelEngine/BetterModel models too). Remove GeyserModelEngine, its Geyser extension and GeyserUtils (see docs/MIGRATION.md), or set integrations.conflicts.model-bones: other to leave models to it.
[Twilight]   [WARN] custom_mappings/geyser_mappings.json maps 2 Java item selector(s) that Twilight maps too (for example minecraft:apple|cmd=10000, minecraft:apple|cmd=10001): Geyser keeps the one it reads first (files are read in name order) and logs "Not registering custom item definition" for the other, so Bedrock players may get the other tool's item instead of Twilight's. Remove the file, or set integrations.conflicts.foreign-mappings: retire to let Twilight move it out.
```

With `model-bones: other` the start log says `Conflict resolved: GeyserModelEngine renders ModelEngine/BetterModel models on Bedrock (integrations.conflicts.model-bones: other): Twilight's item-display bridge leaves their bones to it ...` and the diagnose layer line reads `[off] model bones (ModelEngine, BetterModel) - GeyserModelEngine renders them`; with `foreign-mappings: retire` it logs `Moved custom_mappings/geyser_mappings.json -> retired/<time>/custom_mappings/geyser_mappings.json: another tool's mapping file that overlapped Twilight's mappings.`

### HUD plugins

Tested at the same time on Paper 26.3 with Geyser 2.12.2: CustomNameplates, TAB,
AuraSkills, Magic and BetterHud, with their default configurations and with edited ones (longer text, another
background, another boss bar colour, Magic's GUI moved to the boss bar), through `/nameplates reload`,
`/tab reload`, `/skills reload` and server restarts. Notes for these plugins:
- CustomFishing 2.3.29 with its resource pack and EcoItems 2026.50 free edition with eco 2026.50 were tested on Paper 26.3, Geyser 2.12.2 and a Bedrock client: CustomFishing's minigame title and subtitle bars were at Java's positions; competition messages, items and the market menu were checked. EcoItems showed item names; its free edition has no custom textures to convert. Emoji missing from Bedrock's font, such as the fishing rod in CustomFishing's competition messages, show as a missing-character box.
- Magic keeps no resource pack on the server; it sends players a web address. Since 1.0.7 Twilight downloads the pack
  behind that address (or the one `server.properties` sends in its place) to `plugins/Twilight/cache/sent-packs/`, checks it for changes
  at every build and uses the last copy when the address cannot be reached. Restart once after the first build, as for any
  new items. On a server without internet access, add the file to `sources.additional`; `sources.providers.magic: off`
  stops the download.
- Magic sends its wand GUI only to players it knows have its pack. Twilight tells Magic so for Bedrock players a few seconds
  after they join. For Java players, when `server.properties` or another plugin sends the pack, set
  `assume_resource_pack_downloaded: true` in Magic's `config.yml`.
- After `/magic load`, boss bars that are added later do not show for Bedrock players, also without Twilight
  (Magic and Geyser behaviour). Set Magic's GUI in its configuration before the server starts.
- BetterHud's `config.yml` setting `disable-to-bedrock-player` defaults to `true`; with `false`, Twilight shows its HUD on Bedrock at Java's positions. Rebuild the Twilight pack with BetterHud's pack among the sources; no Twilight setting is needed. Twilight reads the core text shader, including its Minecraft 26.2 file name, to compile encoded-ascent glyphs with their real ascent and position, and adds HUD panels. Each screen position uses its own hidden boss bar, overlapping glyphs use separate layers in Java's order, and the rest of the line keeps the usual layout.
  Bedrock's eight boss bars are shared with other bars: other plugins' bars keep their places, and HUD parts that do not fit whole are omitted while those bars are shown. Where BetterHud's HUD overlaps another plugin's line on Java (its compass over CustomNameplates' info line), it overlaps the same way on Bedrock. BetterHud's `merge-boss-bar: true` draws another plugin's boss bar name with BetterHud's own font, so a name made of images (CustomNameplates) loses them; set it to `false` when you use both. With BetterHud's default nothing changes for these plugins.
- Bedrock can draw a whole line in its thinner, smaller second font when the line has a symbol its pixel font lacks; AuraSkills' default action bar therefore looks smaller than on Java. The text keeps its normal size when the plugin's message only uses common characters.

`-Dtwilight.textDump=<file>` on the server's Java command line records the text packets Twilight lays out (before
and after) for a support report; remove it afterwards.

### Custom tridents

On the Geyser-Spigot backend and twilight-proxy, when the Java server starts a Riptide spin for a Bedrock player holding a Geyser custom trident, Twilight sends a launch of 0.75 x (1 + level) blocks per tick along the look direction. Vanilla `minecraft:trident` is untouched because the client launches it. On Geyser 2.12.2, with `generation.held-weapons` on and off, a Bedrock player charged a custom trident with Riptide III in rain and was launched about as far as with the vanilla trident; custom tridents without Riptide are thrown as on Java. No setting or rebuild is needed.

## Pack hosting

Geyser normally sends a pack inside the game connection, in small chunks, which takes a while for
large packs. Like ItemsAdder's or CraftEngine's self-host, the pack host serves the packs over HTTP
from a TCP port of the server that runs Geyser: Bedrock downloads them directly, much faster. Unlike
those, it is not a public download: a pack can only be fetched with a link minted for one Bedrock
player who is connecting through Geyser at that moment.

Enable it where Geyser runs: in Twilight's `config.yml` on a single server (Geyser-Spigot on the
backend) or in twilight-proxy's `config.yml` when Geyser is on the proxy.

```yaml
pack-host:
  enabled: true
  port: 8163
```

1. Set `enabled: true`, choose a free TCP `port` and open it in the firewall (TCP, not UDP).
2. Restart. The console shows `Bedrock pack host listening on 0.0.0.0/0.0.0.0:8163`.
3. When a Bedrock player downloads a pack that is new to them, the console shows
   `Bedrock pack host: first download of pack <id> (<size> KiB) served to <address>` once per pack
   version, and every ten minutes a count of downloads.

### How it works

1. A Bedrock player connects to Geyser. After every other plugin has added its packs, the host
   takes each pack Geyser would send from a file (Twilight's, Geyser's own integrated pack and
   any other pack in Geyser's `packs/` folder or registered for the session) and announces it with
   a link instead: `http://<address>:<port>/twilight/<token>/<pack id>.zip`.
2. The token is 256 random bits made for this session only. The link works for `link-minutes`, for
   `downloads-per-link` downloads, and (by default) only from the IP address the player connected
   to Geyser from.
3. Bedrock downloads the pack from the link. It keeps packs it already has (same UUID and version),
   so a returning player downloads nothing.
4. If the download fails (port closed, wrong address, link refused), Bedrock asks Geyser for the
   pack and Geyser sends it in the game connection as before. Joining never depends on the host.

The host serves a copy of each pack named by its SHA-256 (`pack-host/<sha256>.zip`), checked
against the hash Geyser announces, so a pack rebuilt during a download never changes under it.
Pack options (priority, subpacks) and content keys are kept. Packs are hosted all together or
the client falls back to Geyser for all of them: Bedrock does not mix links and in-game packs.

### Settings

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `false` | Run the pack host |
| `port` | `8163` | TCP port to listen on (1-65535) |
| `bind-address` | `""` | Empty = all interfaces; otherwise an IP address of this machine |
| `public-address` | `auto` | Host in the links. `auto` = the address the player typed to join (`play.example.com`), with `port`. Or a fixed host name / IP, or `http(s)://host[:port]` when a reverse proxy or TLS terminator forwards to the port |
| `public-port` | `0` | Port in the links when the outside port differs (port forwarding, NAT); 0 = `port` |
| `require-player-address` | `true` | Bind links to the player's Geyser connection address. Set `false` for NAT or NetherNet setups where the download can come from a different address. The link keeps its short-lived access token. |
| `link-minutes` | `10` | How long a link works (1-120) |
| `downloads-per-link` | `3` | Downloads a link allows (1-20); a refused range or a `HEAD` request does not count |
| `max-connections` | `64` | Open connections in total (1-4096) |
| `max-connections-per-address` | `4` | Open connections per IP address (IPv6: per /64 network) (1-64) |
| `trusted-proxies` | `[]` | IP addresses of reverse proxies whose `X-Forwarded-For` header is believed, e.g. `[127.0.0.1]` |

### Network layouts

| Layout | Settings |
|---|---|
| Players join with a domain or IP that reaches this machine | Defaults (`public-address: auto`) |
| The TCP port is forwarded to another outside port | `public-port: <outside port>` |
| Players join through an address that does not reach this machine (load balancer, SRV-less DNS split) | `public-address: packs.example.com` (and `public-port` if needed) |
| HTTPS through a reverse proxy (nginx, Caddy) on the same machine | `public-address: https://packs.example.com`, `trusted-proxies: [127.0.0.1]`, `bind-address: 127.0.0.1`; the proxy forwards `/twilight/` to the port and sets `X-Forwarded-For` |
| UDP front without PROXY protocol (TCPShield, playit.gg, a DDoS filter) | Geyser sees the front's address, not the player's: enable Geyser's `use-proxy-protocol` if the front supports it, otherwise `require-player-address: false` (links stay secret, single-session and short-lived) |

Bedrock for Windows was tested with plain `http://` links on the proxy and on a backend. If a
platform refuses plain HTTP, its players fall back to Geyser's transfer; serving the port through
HTTPS (`public-address: https://...`) avoids that.

### When a link does not work

When a client asks Geyser for a pack it had a link for, the host remembers that player's address and
gives it no links for 30 minutes, so its next joins do not wait for a download that cannot work. The
log says why, once per address:

| Log | Meaning |
|---|---|
| `its link never reached the host` | The client could not open the link: port closed or filtered, wrong `public-address`, or a client that refuses plain HTTP. When this happens to five players in a row and nobody downloaded for 30 minutes, a warning asks to check the port |
| `its link was used from <address>` | The request came from another address than the game connection (NAT or a proxy in between): set `trusted-proxies`, or `require-player-address: false` |
| `its download did not finish` | The client started the download but used Geyser in the end |

After a download the host keeps the connection open until the client closes it (at least 15
seconds plus the pack at 128 KiB/s, at most ten minutes). Antivirus web shields scan downloads and
pass them on afterwards; closing earlier made them abort large packs in tests.

### What is refused

Every request outside a valid link gets the same empty `404`: unknown or expired tokens, a token
used up or used from another address, a wrong pack id, paths and query strings. Only `GET` and
`HEAD` with a request head of at most 8 KiB are read; a connection that does not send it within
five seconds is closed. Each address may make 60 requests a minute; 20 refused requests in ten
minutes block it for 15 minutes. A download must keep at least 64 KiB/s after a 30-second grace
period. Connections are limited in total and per address, and nothing is logged per request.

## Updates

Every change to Twilight or twilight-proxy is published as a new version; a published version's JAR
is never replaced. Releases are published on [GitHub](https://github.com/siberanka/twilight/releases)
and mirrored on [GitLab](https://gitlab.com/siberanka/twilight/-/releases) with the same files and
`SHA256SUMS`. Twilight and twilight-proxy share the version number and are released together; update
both on a network.

With `update-check.enabled` (default), each plugin reads the public release list about 20 seconds
after start and then every six hours, from GitHub, or from GitLab when GitHub cannot be reached or
refuses (rate limit). A newer version is written to the console once:

```text
[Twilight] Twilight 1.0.0-beta.2 is available (this server runs 1.0.0-beta.1): https://github.com/siberanka/twilight/releases/tag/v1.0.0-beta.2
```

Players with the update permission get the same line with a clickable link when they join and when
the version is found. A server running a prerelease (a beta, for example) also hears about newer
prereleases; one running a release only about releases. Stages follow the order alpha, pre, beta, rc,
release. Earlier development builds do not announce 1.0.0-beta.1: update them
by hand once. `/twilight status` and `/twilightproxy` show the result of the last check.

- Only `GET` requests over HTTPS to `api.github.com` and `gitlab.com`, with a user agent naming the
  plugin and its version. Nothing about the server, its players or its configuration is sent.
- Nothing is downloaded or installed: replacing the JAR stays the administrator's decision.
- Only version tags are read from the answer, and links are built from them, so the answer cannot
  inject text or links into the console or chat. Answers are limited to 2 MiB, connections to 5 s
  and requests to 10 s, on one background thread.
- A server without internet access, or one that blocks outgoing connections, logs one line ("Could
  not check for Twilight updates (...)") and tries again quietly. Turn the check off with
  `update-check.enabled: false`. Java honours the usual `https.proxyHost`/`https.proxyPort` system
  properties for networks that reach the internet through a proxy.

## Files and folders

### Backend: `plugins/Twilight/`

| Path | Content |
|---|---|
| `config.yml` | Settings ([reference](#configuration-reference-twilight)) |
| `config-backups/` | Copies of `config.yml` from before Twilight updated or repaired it (newest ten), the last version that worked and the record that prevents repair loops ([updates and repairs](#updates-and-repairs-of-the-file)) |
| `build/current/pack.zip` | The last built Bedrock pack |
| `build/current/custom_mappings/` | Geyser item and block mappings of that build |
| `build/current/build-report.json` | Counts, problems and notices of the build |
| `export/Twilight.mcpack` | The last successful pack, replaced atomically; for proxies and other plugins |
| `export/custom_mappings/twilight_*.json` | Geyser mappings matching the exported pack |
| `backups/geyser/<time>/` | Geyser snapshots for `/twilight rollback` |
| `cache/vanilla/<version>/` | Hash-verified Mojang client assets |
| `logs/<operation>-log-<time>.txt` | One log per operation (sources, fingerprint, results) |
| `reports/content-report.json` | The last scan's discovery report |
| `reports/menus.json` | The menus players opened and how Bedrock gets their titles (`/twilight menus`) |
| `deployment.properties` | Files Twilight owns in Geyser's folder, with hashes |
| `live-packs/` | The last three deployed packs, offered to Bedrock players who join after a build (Geyser keeps sending the pack it loaded at start otherwise) |
| `pack-host/<sha256>.zip` | Copies the [pack host](#pack-hosting) serves; cleared at start, removed when unused |
| `displayed-items.txt` | Items, blocks and heads this server showed in displays (one key per line, at most 20000) |
| `player-heads.txt` | Player head skins (hashes) and user names this server showed or its plugins name (at most 4096) |
| `player-skins.txt` | Skin hashes of the players who joined, with the time each was last seen (at most 20000) |
| `cache/sent-packs/` | The resource pack Magic sends players, downloaded from its web address |
| `cache/skins/` | Skins of heads shown in item displays, downloaded from Mojang's texture server |
| `proxy-features.properties` | What the twilight-proxy in front of this server last said it shows; expires after 30 days without a repeat |
| `reports/diagnostics.txt` | The last `/twilight diagnose` report |
| `retired/<time>/` | Files Twilight moved out of Geyser's folder (stale Twilight files, and other tools' overlapping mapping files with `foreign-mappings: retire`); move them back to undo |

In Geyser's folder Twilight owns `packs/twilight.zip`, `custom_mappings/twilight_*.json` and
`locales/overrides/`; nothing else is touched.

### Pack entries (inside `pack.zip`)

| Path | Content |
|---|---|
| `manifest.json` | Pack header with a stable UUID and a version derived from the content |
| `attachables/`, `models/entity/`, `animations/`, `render_controllers/`, `textures/` | Converted items and models |
| `font/glyph_XX.png` | Glyph pages for custom font images and their aliases |
| `ui/chest_screen.json`, `ui/hud_screen.json`, `ui/ui_common.json` | Chest layout and text layer labels |
| `biomes/<name>.client_biome.json`, `fogs/twilight_<name>.json` | Redefined Bedrock biomes for custom biome looks |
| `materials/ui3D.material` | Hidden name tag box (`ui.nametag-background`) |
| `textures/ui/twilight_boss_bar/` | Boss bar sprites a pack redraws, drawn by the HUD like Java |
| `texts/*.lang` | Pack translations for Bedrock UI keys |
| `sounds/sound_definitions.json`, `sounds/` | Converted sounds |
| `twilight/*.json` | Tables for Twilight's runtime bridges (text layout, biome slots, display variants); Bedrock ignores them |

### Proxy: `plugins/twilight-proxy/`

| Path | Content |
|---|---|
| `config.yml` | Settings ([reference](#twilight-proxy-1)) |
| `config-backups/` | Copies of `config.yml` from before twilight-proxy updated or repaired it, as on a backend |
| `packs/` | Pack files named in `config.yml` |
| `cache/<server>.mcpack` | Packs received from Twilight on the backends |
| `cache/link-<hash>.mcpack` (+ `.etag`) | Downloaded packs |
| `cache/versions/<sha256>.mcpack` | The copy of each pack version Geyser reads; replaced versions are removed after the longest reconnect |
| `pack-host/<sha256>.zip` | Copies the [pack host](#pack-hosting) serves; cleared at start, removed when unused |
| `plugins/Geyser-*/custom_mappings/twilight-proxy_item_mappings.json` | Every server's item mappings for the proxy's Geyser ([item mappings on a proxy](#item-mappings-on-a-proxy)) |

## Developer API

### Twilight (backend)

`com.siberanka.twilight.api.TwilightApi` is registered in Bukkit's services manager:

```java
TwilightApi twilight = Bukkit.getServicesManager().load(TwilightApi.class);
if (twilight != null && !twilight.isOperationRunning()) twilight.requestConvert();
```

| Method | Description |
|---|---|
| `boolean isOperationRunning()` | Whether a scan, build or deployment is running |
| `boolean requestScan()` | Start a scan; false while another operation runs |
| `boolean requestConvert()` | Start a build (scan, build, export, deploy) |
| `boolean requestDeploy()` | Deploy the last build again |
| `Optional<ContentReport> lastContentReport()` | The last scan's report |
| `Path dataDirectory()` | `plugins/Twilight`; the exported pack is `export/Twilight.mcpack` |

Events (package `com.siberanka.twilight.api.event`, fired on the server thread):

| Event | Data |
|---|---|
| `TwilightScanCompleteEvent` | `report()`: sources, item definitions, models, biomes |
| `TwilightBuildCompleteEvent` | `result()`: converted items, glyphs, sounds, problems, pack SHA-256 |
| `TwilightDeployCompleteEvent` | `result()`: deployed files, snapshot, whether a restart is required |
| `TwilightOperationFailedEvent` | `operation()`, `logFile()`, `failure()` |

### twilight-proxy

`com.siberanka.twilight.proxy.api.TwilightProxyApi`, available after twilight-proxy is enabled
(add it as a soft dependency):

```java
TwilightProxyApi packs = TwilightProxyApi.get();
packs.pack("survival").ifPresent(path -> { /* read-only .mcpack */ });
```

| Method | Description |
|---|---|
| `Optional<Path> pack(String server)` | The checked pack of a server |
| `Optional<String> packSha256(String server)` | Its SHA-256 (hex) |
| `boolean reload()` | Reload configuration and packs |

## Plugin-message protocol

Channel `twilight:proxy`. All values are big-endian; every message ends with an HMAC-SHA256 tag.

| Field | Size |
|---|---|
| Magic `TW` | 2 bytes |
| Version (1) | 1 byte |
| Type: 1 announce, 2 request, 3 chunk, 4 capabilities, 5 displayed | 1 byte |
| Body | see below |
| HMAC-SHA256 over everything before it | 32 bytes |

| Type | Direction | Body |
|---|---|---|
| Announce | backend → proxy | time (8), pack SHA-256 (32), size (8) |
| Request | proxy → backend | time (8), random nonce (16), wanted SHA-256 (32) |
| Chunk | backend → proxy | request nonce (16), index (4), total (4), length (2), data (up to 30000) |
| Capabilities | proxy → backend | time (8), flags (4; 1 = shows item displays) |
| Displayed | proxy → backend | time (8), count (2, at most 64), then per item: length (2, at most 400), printable ASCII key |

The key is `HMAC-SHA256(secret, "twilight-proxy-pack-v1")`. Times must be within 120 seconds of
the receiver's clock; messages larger than 30128 bytes are dropped unread.

## Security model

- **Secret first.** Without a shared secret twilight-proxy does not request packs and Twilight
  neither announces nor answers anything on the channel.
- **Unforgeable, unreadable by clients.** The proxy consumes every message on `twilight:proxy` in
  both directions: clients never receive pack data and cannot send messages to a backend. Messages
  carry an HMAC tag, a timestamp and (requests) a nonce that Twilight accepts only once, so a client
  connected straight to a backend cannot forge or replay a request.
- **Bounded work.** Twilight serves one transfer at a time, at most two chunks per tick, with a
  30-second pause before it sends the same pack again (a newer build goes out at once), and stops when the player leaves or the pack changes.
  The proxy accepts a transfer only for its own nonce, in order, of the announced size and SHA-256,
  runs at most four at once, drops idle ones after 30 seconds and deletes partial files.
- **Checked packs.** Size limit, ZIP structure, root `manifest.json` and safe entry names are checked
  before Geyser sees a pack. Configured file names cannot leave `packs/`; links must be http(s)
  without credentials.
- **Bounded transfers per player.** A Bedrock player is transferred at most four times in five
  minutes; a pending destination expires after ten minutes.
- **Display reports.** The capabilities and displayed messages are signed like the others. Keys are
  checked against a strict pattern on both sides; the proxy reports each key once per server and keeps at
  most 20000 per server, and the backend keeps at most 20000 and rebuilds at most once a minute for new
  ones. Display indexes read from packs are bounded (16 MiB) and checked (ordinals, identifiers, finite
  transforms within Java's limits) before use.
- **Text layout limits.** Text longer than 16384 characters or a move wider than 2^20 units is not
  laid out (it is sent unchanged), so crafted text cannot make the layout or its output grow without
  bound.
- **Builds.** Source sizes and archive entry counts are limited, symbolic links are refused, vanilla
  downloads are hash-verified, and deployment only replaces files Twilight owns.
- **Pack host.** Packs are only reachable through links made for a Bedrock session that is
  connecting through Geyser: 256-bit random tokens, short-lived, limited downloads, bound to the
  player's IP address by default, the same empty 404 for every refusal, strict request parsing with
  time limits, rate limits and temporary blocks for guessing, and immutable copies checked against
  Geyser's SHA-256. A refused download falls back to Geyser's in-game transfer.
- **Proxy reconnects.** A player is matched to its Bedrock session by its Java UUID; a name is used
  only for a session Geyser has not linked yet and only from the address that session plays from,
  so on offline-mode networks a Java player who takes a Bedrock player's name can neither steer nor
  trigger its reconnects. Transfers only name the configured address or a join address that is a
  plain host name or IP address, and only ever reach the player's own client. Sending a player on
  after a login is a new connection request that every plugin checks again; refusals by login,
  permission or protection plugins are respected. Reconnects are limited per player.
- **Proxy item mappings.** Only mappings in signed `auto` packs and in pack files the administrator
  put in `packs/` are used, never those in download links. Only Geyser's documented keys are kept;
  Java items, models, Bedrock identifiers (`twilight:` only) and icons must match strict patterns, and
  sizes and counts are limited. Clients can neither send nor change them.
- **Bedrock network layer.** It only reads what clients send (positions and rotations, checked for
  finite values within the world) and only holds back or merges entity updates the server sent; every
  other packet passes unchanged and in order. Its state per connection is bounded (16384 entities, 256
  line-of-sight tests a round with a lookup budget, a bounded worker queue) and confined to the
  connection's thread; a client can only change what it sees itself, and turning quickly triggers at
  most one reveal per tick. Any failure makes the connection a plain pass-through.
- **Update check.** Read-only HTTPS requests to GitHub and GitLab that send nothing about the server;
  only version tags are used from the answer, nothing is downloaded or installed, and the check can be
  turned off ([updates](#updates)).

## Troubleshooting

| Symptom | Check |
|---|---|
| Bedrock players see every ModelEngine or BetterModel model twice | GeyserModelEngine and Twilight both draw it: `/twilight diagnose`. Remove GeyserModelEngine, its extension and GeyserUtils ([migration guide](docs/MIGRATION.md)), or set `integrations.conflicts.model-bones: other` to leave models to it ([conflicts](#conflicts-with-other-bedrock-content-tools)) |
| Furniture or model bones are invisible although Twilight built them | `/twilight diagnose` shows "item-display bridge: off" with the reason: another display extension (GeyserDisplayEntity, ScaffoldingExtension) or `display-entities: other` |
| CraftEngine content or other providers' displays are missing, or menus clash | Check the CraftEngine extension findings in `/twilight diagnose`, the data and the ownership choices above |
| Some custom items show another tool's icon | Mapping files of java2bedrock.sh, Rainbow or by hand map the same item: the log and `/twilight diagnose` name them ([migration guide](docs/MIGRATION.md)) |
| Bedrock players get no pack | `/twilight status`; `plugins/Twilight/logs/`; `geyser.send-pack-to-bedrock` |
| Geyser shuts down at startup; Bedrock players cannot join | Geyser 2.12.2 needs `client.discovery.minecraft-services.net` and `authorization.franchise.minecraft-services.net` at startup. A firewall or JVM hosts file blocking them shuts Geyser down; this is Geyser's own requirement |
| "Restart the server to activate changed custom items, blocks or player heads" | Geyser registers them at startup; restart once. Other changes reach Bedrock players when they next join |
| A build is not published | `build/current/build-report.json` → `problems`; strict builds keep the last good pack |
| `auto` packs never arrive on the proxy | `/twilightproxy` shows "auto packs off": set the same `secret` on both sides or use modern forwarding |
| Backend: "Geyser is not on this server (normal when it runs on the proxy)" | Expected on a proxy network; it says whether the pack is shared with twilight-proxy. "pack sharing ... is off" means no shared secret was found: set `proxy.secret` (and `secret` on the proxy) or use BungeeGuard / Velocity forwarding |
| "Geyser not attached" although Geyser runs | Read the reason in `/twilightproxy` and the log ([attaching to Geyser](#attaching-to-geyser)) |
| Broken custom item icons after updating | Old Twilight mapping files or packs in Geyser (an older version or a sync tool) and a Geyser that has not restarted since the items changed. Twilight moves the stale files out automatically; restart once when the log or the admin message asks for it |
| A custom 3D item in the off hand is invisible to its owner on Bedrock in first person (flat items, torches and shields show; other players and third person show it) | Bedrock limitation: the first person view hides the left arm and the bone that holds off-hand models, and a pack cannot change that without replacing the player's own render controller, which would break other packs. Hold such items in the main hand |
| Custom ores and blocks show as note blocks (or mushroom blocks) on Bedrock; their drops are flat | Restart once, so Geyser registers the blocks; the log says "Registered N custom block(s)" ([custom blocks](#custom-blocks)) |
| Custom items show as their base item on a proxy network | Restart the proxy after the log line "Item mappings for Geyser changed"; check the locale warning and listed selector conflicts ([item mappings on a proxy](#item-mappings-on-a-proxy)) |
| Bedrock players reconnect on every server switch | Expected when servers use different packs; same packs never reconnect |
| Transferred players end up on the wrong server | `transfer-address`/`transfer-port` must reach the same proxy |
| "Server not found" after a server change | The client could not reach the transfer address: check the log line "has not come back ... after the transfer to <address>", `transfer-address`/`transfer-port`, and that UDP protection and anti-bot plugins allow a quick reconnect |
| After the pack download the player is on the login server again | Expected without login sessions; after logging in it is sent on to the server it chose. Enable sessions in the login plugin to skip the second login |
| Large packs take minutes | Geyser sends about 1.2 MiB/s; enable `pack-host` |
| Bedrock players are dropped while the packs load ("read timed out", "Timed out") | Twilight leaves out item display models where Geyser is not on the server, and the loading protection keeps the player for up to 5 minutes (`loading-protection-seconds`). The log says how long each load took |
| Menu art sits behind the slots or in a header bar on phones | Bedrock's pocket screens. Keep `ui.pocket-container-layout: java`; Bedrock players load the new pack on their next join |
| Images in chat or menus show as Unicode characters on a proxy network | Install twilight-proxy on the proxy and keep `bedrock.text-layout: true`: with Geyser on the proxy, the text runtime runs there |
| "glyph pages of 8192x8192 pixels ..." notice | Glyphs need 512-pixel cells. With the text layout they share pages of their own, so only one or two such pages remain; `ui.max-glyph-cell: 256` makes them smaller but moves menu art drawn far from the line |
| Entities slide into place or show late when a Bedrock player turns or steps around a corner | Raise `bedrock-network.behind-distance` or `view-angle`, set `wall-thickness` higher, or turn `culling` / `wall-culling` off; `/twilight network` shows the player's round trip and strain |
| "config.yml: ... is not accepted ...; set back to ..." | A value was invalid and is now its default; the old file is in `config-backups/`. Set a valid value ([reference](#configuration-reference-twilight)) |
| "config.yml was not updated: ..." | The file is only read (a link, not UTF-8, larger than 1 MiB, YAML anchors): add new settings by hand, or save it as UTF-8 without anchors |
| Bedrock players cannot join: "Connection failed. Please try again or contact an administrator." | A plugin that only lets connections in through its proxy refuses Geyser's own connection. With TCPShield, set `enable-geyser-support: true` in `plugins/TCPShield/config.yml` (Floodgate is required) and restart; Twilight warns about it at start |
| Custom items are invisible on Bedrock after updating Geyser to 2.12 | Geyser 2.12.0 builds before b1262 did not show custom items; update Geyser |
| A plain menu title is shifted or missing on a phone | Update to 1.0.0-beta.2: titles without images, offsets or shifts are sent unchanged and shown at Java's position by a label of their own; only titles that need it are laid out |
| Menu backgrounds are shifted on Bedrock and the menu title shows a tag such as `:offset_-8:` | Rebuild with the text layout on ([offset tags](#offset-tags)). If Java players see the tag too, update the plugin that should replace it |
| ModelEngine, BetterModel or MythicMobs mobs and NPCs are invisible on a proxy network | Needs the same Twilight version on the backends and on the proxy, Geyser on the proxy and `bedrock.item-displays: true`; restart the proxy once. The backend then builds the display models by itself ([item displays](#item-displays)) |
| "joined X, not the server its pack was chosen for" | The proxy picked another first server than twilight-proxy expected (last server, forced host): set `initial-server`, or BungeeCord `force_default_server: true` |
| Custom biomes look like vanilla ones | More than 25 distinct looks, or `world.bedrock-biome-matching: false` |
| Packs still download slowly with `pack-host` on | No "first download" line: the port is closed or unreachable; `http://<address>:<port>/` must answer an empty 404 from outside |
| "... is sent by Geyser: no host for links" | The join address cannot be used in a link: set `pack-host.public-address` |
| "... is sent by Geyser: it is not a pack file" or "Mixing pack codecs" | Another plugin registers packs that are not files; all packs then use Geyser's transfer |
| "Could not check for ... updates (... no connection)" | Outgoing HTTPS is blocked: allow `api.github.com` and `gitlab.com`, set Java's `https.proxyHost`, or set `update-check.enabled: false` |
| "... its certificate is not trusted by this Java (TLS inspection?)" | An antivirus or firewall inspects HTTPS with its own certificate, which Java does not trust: exclude Java, or start it with `-Djavax.net.ssl.trustStoreType=Windows-ROOT` on Windows |

## Building from source

```text
./gradlew :twilight:build :twilight-proxy:build --offline --no-configuration-cache
```

Outputs: `twilight/build/libs/Twilight.jar` and `twilight-proxy/build/libs/TwilightProxy.jar`. The
plugin-message protocol lives in `protocol/` and is compiled into both. Licensed under the
[Twilight License](LICENSE) (the PolyForm Noncommercial License 1.0.0 with additional terms, summary in
[NOTICE](NOTICE)): anyone may build and run it on their servers and networks, including ones that earn
money; selling it is not allowed, and copied or adapted parts must credit Twilight.

---

## Türkçe

### Twilight wiki

Twilight bir Java sunucusunun özel içeriğini (ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel,
ModelEngine, CustomNameplates, BetterHUD, datapack'ler ve RealisticSeasons) bir Bedrock kaynak paketine ve
Geyser eşlemelerine dönüştürür ve Bedrock oyuncularının onu Java oyuncularının gördüğü gibi görmesini sağlar.
Proje iki eklentiyle gelir:

| Eklenti | Çalıştığı yer | Amaç |
|---|---|---|
| `Twilight.jar` | Paper, Folia, Spigot 1.21.4+ (arka uç sunucular) | Bedrock paketini derler, Geyser'a dağıtır, çalışma zamanında yazıyı, biyomları ve adları yerleştirir |
| `TwilightProxy.jar` (twilight-proxy) | Velocity, BungeeCord/Waterfall (proxy'ler) | Proxy'deki Geyser üzerinden her arka uç sunucuya kendi Bedrock paketini verir |

Bu sayfa yöneticiler ve eklenti geliştiricileri için başvuru kaynağıdır. Ölçümler ve ekran görüntüleri
[raporlardadır](docs/); özellik başına sınırlar [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) içindedir.

#### İçindekiler

1. [Gereksinimler](#gereksinimler)
2. [Kurulum](#kurulum)
3. [Bir derleme nasıl çalışır](#bir-derleme-nasıl-çalışır)
4. [Komutlar ve izinler](#komutlar-ve-izinler)
5. [Yapılandırma başvurusu: Twilight](#yapılandırma-başvurusu-twilight)
6. [twilight-proxy](#twilight-proxy-4)
7. [Bedrock ağı](#bedrock-ağı)
8. [Oyuncu kafaları](#oyuncu-kafaları)
9. [Özel bloklar](#özel-bloklar)
   - [Varlık modelleri](#varlık-modelleri)
10. [Animasyonlu dokular](#animasyonlu-dokular)
11. [Diğer Bedrock içerik araçlarıyla çakışmalar](#diğer-bedrock-içerik-araçlarıyla-çakışmalar)
12. [Paket sunucusu](#paket-sunucusu)
13. [Güncellemeler](#güncellemeler)
14. [Dosyalar ve klasörler](#dosyalar-ve-klasörler)
15. [Geliştirici API'si](#geliştirici-apisi)
16. [Eklenti mesajı protokolü](#eklenti-mesajı-protokolü)
17. [Güvenlik modeli](#güvenlik-modeli)
18. [Sorun giderme](#sorun-giderme)
19. [Kaynaktan derleme](#kaynaktan-derleme)

#### Gereksinimler

| Bileşen | Sürüm |
|---|---|
| Java | 21 veya üstü (Twilight Java 25 ile, release 21 olarak derlenir) |
| Arka uç sunucu | Paper, Folia veya Spigot 1.21.4 veya üstü; önce en yeni sürümler (Paper 26.3 üzerinde test edildi) |
| Geyser | Özel içeriği açık 2.x; çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler. Model testlerinin kapsamı için [Geyser dağıtımına](docs/COMPATIBILITY.md#geyser-dağıtımı) bakın |
| Bedrock istemcileri | Güncel sürüm (26.71 ile test edildi); eskileri Geyser'ın desteklediği kadar |
| Proxy (isteğe bağlı) | Proxy'de Geyser bulunan Velocity 3.x/4.x veya BungeeCord/Waterfall (Velocity 4.2.0 ve BungeeCord 26.1 üzerinde test edildi) |

#### Kurulum

##### Tek sunucu

1. `Twilight.jar` dosyasını Geyser-Spigot'un yanına, `plugins/` içine koyun ve sunucuyu başlatın.
2. Hiçbir şeyin yapılandırılması gerekmez. Sunucu ve içerik eklentileri yüklendikten sonra Twilight
   paketlerini bulur, Bedrock paketini derler ve Geyser'a dağıtır.
3. Bedrock oyuncuları paketi bir sonraki katılışlarında alır; kimsenin bağlantısı kopmaz ve Geyser yeniden
   yüklenmez. Özel eşyalar, bloklar veya oyuncu kafaları değiştiyse konsol bir kez yeniden başlatma ister,
   çünkü Geyser bunları yalnızca açılışta kaydeder.

##### Proxy'li bir ağ

1. Özel içeriği olan her arka uca `Twilight.jar` kurun; arka uçlarda Geyser-Spigot gerekmez.
2. Proxy'ye Geyser ve `TwilightProxy.jar` kurun.
3. Oyuncu verisini Velocity'nin `modern` (veya `bungeeguard`) yönlendirmesiyle ya da BungeeGuard ile iletin.
   İki eklenti de bu gizli anahtarı kendiliğinden paylaşır. Bu yoksa twilight-proxy'nin `config.yml`
   dosyasında `secret` ve her arka ucun Twilight `config.yml` dosyasında `proxy.secret` için aynı değeri
   ayarlayın.
4. Artık her Bedrock oyuncusu katıldığı sunucunun paketini yükler; [twilight-proxy](#twilight-proxy-4)
   bölümüne bakın.
5. Özel eşyalar için kopyalama gerekmez: twilight-proxy her sunucunun Geyser eşya eşlemelerini proxy'deki
   Geyser'a yazar ([proxy'de eşya eşlemeleri](#proxyde-eşya-eşlemeleri)). İlk paketler geldikten sonra ve
   günlük istediğinde eşya değişikliklerinden sonra proxy'yi bir kez yeniden başlatın. Proxy'nin sistem dili
   Türkçe veya Azerice ise Java'yı `-Duser.language=en -Duser.country=US` ile başlatın.

İki düzende de isteğe bağlı: [paket sunucusu](#paket-sunucusu) ile Bedrock oyuncuları paketleri Geyser'ın
yavaş oyun içi aktarımı yerine Geyser'ı çalıştıran sunucudan HTTP ile indirir.

#### Bir derleme nasıl çalışır

1. **Keşif.** Twilight kurulu sağlayıcıların klasörlerini ve üretilmiş paketlerini okur. Bir sağlayıcının
   Java oyuncularına gönderdiği paket, boşlukları dolduran çalışma klasörlerinin önüne geçer; ayarları
   paketini göndermeyen veya eklentisi kurulu olmayan bir sağlayıcı yalnızca boşlukları doldurur. Dünya
   datapack'leri ve `sources.additional` eklenir. Her sağlayıcı `sources.providers` ile sınırlanabilir.
   ItemsAdder veya CraftEngine paketini henüz üretmediyse, pakete birleştirmek üzere ayarlandığı klasörler
   ve ZIP'ler (`merge_other_plugins_resourcepacks_folders`, `merge-external-folders`,
   `merge-external-zip-files`) da okunur; yalnızca `plugins/` içindekiler.
2. **Çalışma zamanı eşyaları.** Tarif sonuçları, çevrim içi envanterler ve sağlayıcıların eşya kayıtları
   genel API'ler üzerinden okunur; böylece yalnızca çalışma zamanında var olan eşyalar da dönüştürülür.
   ModelEngine'in kaydı okunamadığında kemik eşyaları ürettiği paketten gelir. ModelEngine ve BetterModel
   kemikleri yalnızca eşya görüntülerinde görünür: bir görüntü modeli alırlar, kendi Bedrock eşyaları
   olmaz; görüntü modelleri olmadan dışarıda bırakılırlar. Bir eşyanın Java `consumable` ve `food` bileşenleri
   Geyser eşlemesine yazılır; böylece Bedrock onu Java'daki gibi yer ve kullanır.
3. **Derleme.** Eşya modelleri, dokular, fontlar, sesler, çeviriler, biyom görünümleri ve arayüz dosyaları
   dönüştürülür. Java'nın kendisinin bozuk gösterdiği içerik (eksik bir doku veya model, ekran boyutunda bir
   kaplama glifi) Java'nın gösterdiği şekilde dönüştürülür ve bildirim olarak raporlanır. Güvenle temsil
   edilemeyen içerik bir sorundur; `generation.strict: true` ile sorunlu bir derleme, bir sunucunun ilk
   paketi dışında yayımlanmaz.
4. **Dışa aktarma ve dağıtım.** Paket ve Geyser eşlemeleri `plugins/Twilight/export/` dizinine yazılır ve
   Geyser'a işlemsel olarak dağıtılır (geri alma için anlık görüntülerle).
5. **Çalışma zamanı.** Oyuncular oynarken Twilight, Java yazısını Bedrock için yerleştirir (başlıklar,
   sohbet, aksiyon çubuğu, boss çubukları, skor tabloları, adlar, yazı görüntüleri), Java'nın ad kurallarını
   uygular, özel biyomları eşler ve biyom güncellemelerini iletir.

Derlemeler sağlayıcı yeniden yüklemelerinden, sağlayıcı paket komutlarından ve RealisticSeasons mevsim
değişikliklerinden sonra kendiliğinden yeniden çalışır. Değişmemiş girdiler bir parmak iziyle algılanır ve
atlanır.

#### Komutlar ve izinler

##### Twilight (arka uç)

| Komut | Açıklama |
|---|---|
| `/twilight status` | İşlem durumu, son tarama, girdi parmak izi, Geyser klasörü, anlık görüntüler ve güncelleme denetimi |
| `/twilight scan` | Derlemeden kaynakları keşfeder ve inceler |
| `/twilight convert` (takma ad `build`) | Tarar, derler, dışa aktarır ve dağıtır |
| `/twilight deploy` | Son derlemeyi Geyser'a yeniden dağıtır |
| `/twilight rollback [n]` | En yeni n'inci Geyser anlık görüntüsünü geri yükler (varsayılan 1) |
| `/twilight reload` | `config.yml` dosyasını yeniden yükler ve doğrular |
| `/twilight network` | Bedrock oyuncusu başına [Bedrock ağı](#bedrock-ağı) katmanı: gidiş-dönüş süresi, saniyedeki girdiler, zorlanma, gizli ve bekleyen varlıklar, birleştirilerek düşülen güncellemeler, zlib seviyesi |
| `/twilight menus [reset]` | Açılıştan beri oyuncuların açtığı menüler (hangi eklenti yapmış olursa olsun) ve Bedrock'un başlıklarını nasıl aldığı: düz mü yerleştirilmiş mi, bir eklentinin değiştirmeden bıraktığı offset etiketleri, paketin görseli olmayan karakterler, oyuncu kafaları ve özel eşyalar. `reports/menus.json` dosyasını yazar; `reset` baştan başlatır. Twilight'ın kendi menüsü rapora dahil edilmez. |
| `/twilight menu` (takma ad `gui`) | `twilight.admin` iznine sahip oyuncular operatör menüsünü açabilir; konsol alt komutları kullanmaya devam eder ve mevcut komutlar değişmez. Status, Scan, Convert, Deploy, Roll back, Reload, Diagnose, Network ve Sources ilgili komutların işlemlerini çalıştırır; sonuçlar sohbette görünür ve uzun işlemler arka planda çalışır. Roll back önceki Geyser anlık görüntüsünü geri yükler. Sources, ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel, ModelEngine, CustomNameplates, BetterHud ve RealisticSeasons için `sources.providers` modunu ve eklentinin kurulu olup olmadığını gösterir; seçim auto, generated, contents, off arasında sırayla geçiş yapar. Bir anahtar dünya veri paketlerini (`sources.datapacks`) kontrol eder; Convert ve Back düğmeleri bulunur. Her değişiklik `plugins/Twilight/config.yml` dosyasında yalnızca o değeri yazar, yorumları, diğer ayarları ve düzeni korur, ardından yapılandırmayı yeniden yükler; başka bir Twilight işlemi sırasında değişiklikler reddedilir. Paketi yeni kaynaklarla yeniden derlemek için Convert çalıştırın. Java oyuncuları eşyaları korunan bir sandık menüsü alır; aynı sunucudaki Geyser üzerinden gelen Bedrock oyuncuları aynı düğmeleri içeren yerel bir form, Geyser çalıştıran Velocity veya BungeeCord proxy arkasındakiler ise Geyser'ın gösterdiği sandık menüsünü alır. |
| `/twilight diagnose` (takma ad `doctor`) | Yetenek yoklaması ve çakışma raporu: hangi katmanlar çalışıyor, diğerleri neden çalışmıyor, geçerli çakışma ayarları ve her bulgu ([çakışmalar](#diğer-bedrock-içerik-araçlarıyla-çakışmalar)). `reports/diagnostics.txt` dosyasına kaydedilir |

Takma ad: `/tw`. İzin: `twilight.admin` (varsayılan: operatörler). Uzun işlemler sunucu iş parçacığı
dışında çalışır; aynı anda yalnızca biri çalışır. `twilight.update` iznine sahip oyunculara (varsayılan:
operatörler) yeni sürümler bildirilir ([güncellemeler](#güncellemeler)).

##### twilight-proxy

| Komut | Açıklama |
|---|---|
| `/twilightproxy` | Paylaşılan gizli anahtar durumu, Geyser varlığı, güncelleme denetimi ve her sunucunun paketi |
| `/twilightproxy reload` | `config.yml` dosyasını ve her paketi yeniden yükler |
| `/twilightproxy network` | Proxy'nin Geyser'ındaki Bedrock oyuncusu başına [Bedrock ağı](#bedrock-ağı) katmanı |
| `/twilightproxy diagnose` | Proxy'nin Geyser'ı için aynı yoklama ve çakışma raporu ([çakışmalar](#diğer-bedrock-içerik-araçlarıyla-çakışmalar)) |

Takma ad: `/twproxy`. İzin: `twilight.proxy.admin`. `twilight.proxy.update` veya `twilight.proxy.admin`
iznine sahip oyunculara yeni sürümler bildirilir; proxy'lerde operatör yoktur, bu yüzden izni bir izin
eklentisiyle (LuckPerms) veya BungeeCord'da `config.yml` içindeki `permissions` bölümünde verin.

#### Yapılandırma başvurusu: Twilight

`plugins/Twilight/config.yml`. Her anahtarın çalışan bir varsayılanı vardır; dosyanın yalnızca davranışı
değiştirmek için düzenlenmesi gerekir.

##### Dosyanın güncellenmesi ve onarılması

Twilight `config.yml` dosyasını her açılışta ve `/twilight reload` ile, bir yöneticinin seçtiklerine
dokunmadan güncel tutar (twilight-proxy kendi `config.yml` dosyası için aynısını yapar):

- Daha yeni bir sürümün **yeni ayarları** varsayılan değerleri ve açıklamalarıyla, varsayılan dosyadaki
  yerlerine ve çevrelerindeki dosya gibi girintilenerek eklenir.
- **Geçersiz değerler** (sayı olması gereken yerde bir kelime, aralık dışı bir sayı, bilinmeyen bir seçenek)
  tek tek varsayılanlarına döndürülür ve eski değeri belirten bir uyarı yazılır. Değerler yalnızca dosya bir
  bütün olarak reddedildiğinde tek tek denenir; böylece diğerleriyle birlikte geçerli olan bir değer asla
  değiştirilmez.
- **Okunabilir YAML olmayan bir dosya**, çalışan son sürümüyle (yoksa varsayılanlarla) değiştirilir ve yeni
  ayarlar eklenir.

Bir şey yazılmadan önce eski dosyanın bir kopyası `config-backups/` içine alınır (en yeni on tanesi
tutulur); yeni dosya geçici bir dosyaya yazılıp yerine taşınır. Sonuç okunabilir olmalı, her denetimi
geçmeli ve ikinci bir çalıştırmada aynı kalmalıdır; aksi halde hiçbir şey yazılmaz. Twilight'ın yazdığı bir
dosya, biri onu düzenlemedikçe veya daha yeni bir sürüm yeni ayarlar getirmedikçe Twilight tarafından bir
daha değiştirilmez; bu yüzden onarımlar döngüye giremez. Yorumlar, sıra, tırnaklar, satır sonları,
bilinmeyen anahtarlar (olası yazım hatası olarak bildirilir) ve size ait listeler (`sources.providers`,
proxy'nin `packs.server` ve `local-backends.server` bölümleri) olduğu gibi kalır. Sembolik bağlantı olan,
UTF-8 olarak kaydedilmemiş, 1 MiB'tan büyük veya YAML çapaları ya da akış eşlemeleriyle yazılmış dosyalar
yalnızca okunur ve denetlenir, asla değiştirilmez.

##### Üst düzey

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `vanilla-override` | `false` | Paketin Java paketlerinin değiştirdiği vanilla Bedrock varlıklarının (sesler, glifler) yerini almasına izin verir |

##### `generation`

Kurulum ve sınırlar için [veri paketi ve özel içerik rehberine](docs/DATAPACK_DISCOVERY.md) bakın.

Veri paketi keşfi Minecraft 26.x köylü ve gezgin tüccar ticaretlerinin girdilerini ve çıktılarını da `data/<namespace>/villager_trade/...json` içinden okur, `given_item_modifier` değiştiricisini yalnızca verilen yığına uygular; böylece yalnızca ticaret sonucu olan özel eşyalar Bedrock eşlemesi alır; bu, veri paketi keşfi kapsamında varsayılan olarak açıktır ve yalnızca eşya ekler.

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `strict` | `true` | Sorunlu bir derleme yayımlanmaz (bir sunucunun ilk paketi yine yayımlanır) |
| `vanilla-item-names` | `true` | Java adı olmayan dönüştürülmüş eşyalar, Bedrock tanımlayıcıları yerine temel eşyanın adını Bedrock'ta gösterir (Bedrock'ta varsa oyuncunun dilinde). Java eşyalarına verilen adlar öncelikli kalır. |
| `auto-build-on-startup` | `true` | Sunucu ve sağlayıcılar yüklendikten sonra derler |
| `sync-provider-changes` | `true` | Sağlayıcı yeniden yükleme/paket olaylarından ve komutlarından sonra yeniden derler |
| `startup-delay-ticks` | `40` | Otomatik derlemelerden önceki gecikme (1-72000) |
| `provider-command-delay-ticks` | `100` | Bir sağlayıcı komutundan sonra, çıktısının yazılması için gecikme |
| `maximum-source-bytes` | `1073741824` | Kaynak dizini veya ZIP başına bayt sınırı (en az 1 MiB). ZIP'lerde sınır hem diskteki dosyaya hem de Twilight'ın okuduğu girdilerin açılmış gerçek bayt toplamına ayrı ayrı uygulanır. Seçilen her girdi bir kez sayılır ve açıldığında en fazla 128 MiB olabilir. `assets/` ve `data/` dışındaki girdiler açılmaz |
| `maximum-archive-entries` | `100000` | Kaynak arşivi başına girdi üst sınırı |
| `download-vanilla-assets` | `true` | Bir derleme gerektirdiğinde sürümün istemci varlıklarını Mojang'dan indirir (karma doğrulamalı) |
| `player-weapon-animations` | `false` | Oyuncu silah animasyonlarını dönüştürür. Mojang dosyalarını indirir (Minecraft EULA); bkz. [Mojang materyali](#mojang-materyali). |
| `datapack-discovery` | `false` | Oyuncular karşılaşmadan önce tanınan statik veri paketi komutlarından, ganimet tablolarından ve makro yerleşimlerinden özel eşyaları ve gösterim modellerini bulur. Değişiklikten sonra paketi yeniden derleyin. |
| `datapack-static-analysis` | `false` | `datapack-discovery` gerektirir. İşlevleri, işlev etiketlerini, sabit argümanlı makroları, depodan beslenen `with storage` çağrılarını, summon/setblock/fill/data NBT verilerini ve yapı dosyalarını analiz eder. Analiz sınırlıdır; sorunlar derleme bildirimlerinde görünür. Değişiklikten sonra paketi yeniden derleyin. |
| `multipart-blocks` | `false` | Özel bloklar için multipart blok modellerini (örneğin bir kaynak paketinin değiştirdiği chorus bitkileri) dönüştürür; `geyser.custom-blocks` gerektirir. Java'nın her konumda ağırlıklı birkaç modelden birini rastgele seçtiği yerde Bedrock her zaman en yüksek ağırlıklı modeli gösterir; blok başına en fazla 128 farklı multipart model kullanılır ve desteklenmeyen durumlar vanilla görünümünü korur. Bedrock blok geometrisini 30 pikselle sınırlar, bu yüzden daha büyük modeller küçültülür (derleme bildirimleri adlarını verir). Bedrock, komşu katı bir bloğun içine uzanan model parçasını o blok gibi aydınlatır; bu parça koyu görünebilir (Java onu bloğun içinde gizler). Paketi yeniden derleyin ve bloklar değiştiğinde Geyser'ı yeniden başlatın. |
| `biome-ambience` | `false` | Atanan özel biyom yuvaları için biyom atmosferini dönüştürür; `world.bedrock-biome-matching` ve kullanılabilir vanilla biyom verileri gerektirir. Değişiklikten sonra paketi yeniden derleyin. |
| `vanilla-biome-overrides` | `false` | Bir veri paketinin değiştirdiği vanilla biyomlar (örneğin `minecraft:plains` için yeni çimen, yaprak veya su renkleri) Bedrock'ta da aynı görünür: kimlikleri Bedrock'ın biyom geçersiz kılmalarına eklenir. Yalnızca yerel Geyser ile çalışır; değişiklikten sonra paketi yeniden derleyin ve yeniden başlatın. |
| `item-display-contexts` | `false` | Özel model verisi veya koşulları olmayan eşyalar için eşya modelinin gösterim bağlamlarını kullanır: envanter simgesi, sağ el modeli ve eşya çerçevesi modeli. Çerçeve modeli, Twilight'ın bir eşya çerçevesinde gördüğü eşyalar için oluşturulur (`geyser.item-display-variants: seen`), bu yüzden sonraki derlemeden sonra görünür. Değişiklikten sonra paketi yeniden derleyin. |
| `held-weapons` | `false` | Desteklenen özel elde tutulan silahları ve kullanım duruşlarını dönüştürür: yaylar, arbaletler, mızraklar ve üç dişli mızraklar. Özel kalkanlar sabit modellerini korur; bloklama duruşunu Bedrock kendisi çizer. Değişiklikten sonra paketi yeniden derleyin; mızrak çalışma zamanı köprüsü yerel Geyser ile başlar. |
| `trident-projectiles` | `false` | Desteklenen özel üç dişli mızrak modellerini fırlatılan eşyanın seçicisiyle uçuşta gösterir; koşullu varyantlar desteklenmez. Yerel Geyser ve sunucu tarafında desteklenen mermi eşyası erişimi gerekir. Değişiklikten sonra paketi yeniden derleyin ve sunucuyu yeniden başlatın. Java, fırlatılan özel trident'i vanilla trident modeliyle çizer; Java ile birebir aynı görünüm için bunu kapalı bırakın. Açıkken Bedrock özel modeli uçuşta ve saplanmışken, uzun ekseni ve ucu uçuş yönüne bakacak şekilde döndürülmüş olarak gösterir. |
| `animated-equipment` | `false` | Kanatlar dahil desteklenen giyilmiş ekipman dokularını canlandırır; desteklenmeyen animasyonlarda ilk kare korunur. `animated-textures` modunu kullanır. Değişiklikten sonra paketi yeniden derleyin. |
| `wearable-rigs` | `false` | Kanatlar dışında zırhlar için hazırlanmış giyilebilir iskeletleri kullanır; geçersiz iskeletlerde normal zırh korunur. İskelet geometrisi yazıldığı gibi kullanılır: oyuncunun şapka katmanının görünmemesi için kafa boyutundaki küplere `inflate` verin (vanilla miğferler 1.0 kullanır). Değişiklikten sonra paketi yeniden derleyin. |
| `provider-wearables` | `false` | Oraxen ve Nexo eşya dosyalarını (`plugins/Oraxen/items`, `plugins/Nexo/items`) okur; böylece zırhları giyildiğinde kendi katmanlarıyla görünür: simgesi `<ad>_<helmet/chestplate/leggings/boots>` adlı olan ve pakette tam bir `<ad>_armor_layer_1`/`_2` çifti bulunan eşyalar (pantolon 2. katmanı kullanır) ve şapka mekaniği olan eşyalar başta. Hiçbir çifte ya da birden fazla çifte uyan eşya temel zırhını korur. Değişiklikten sonra paketi yeniden derleyin. |
| `offhand-cosmetics` | `false` | Özel eşyaların gizli görünümler dahil hazırlanmış birinci ve üçüncü şahıs sol el görünümlerini kullanır ve sol eldeki 3B özel eşyaları, Bedrock'un sahibinden gizlediği birinci şahıs görünümünde çizer. Bunun için Mojang'ın oyuncu animasyonunu yamalar (bkz. [Mojang materyali](#mojang-materyali)). Değişiklikten sonra paketi yeniden derleyin. |
| `emissive-items` | `false` | Eşleşen bir `_e` veya `_emissive` dokusunun piksellerini elde tutulan sıradan eşyalarda parlatır (Bedrock'ın ışık yayan materyali; geceleri gündüz parlaklıklarının yaklaşık %95'ini korurlar). Büyülü eşyalar parıltılarını ışıma olmadan korur. Animasyonlu dokular, elde tutulan silahlar ve giyilmiş ekipman ışıma olmadan gösterilir ve derleme bildirimlerinde adları belirtilir. Değişiklikten sonra paketi yeniden derleyin. |
| `pack-texture-deduplication` | `false` | Paket boyutunu azaltmak için üretilen yinelenen dokuları yeniden kullanır; vanilla ve yazı tipi yolları kapsam dışındadır. Değişiklikten sonra paketi yeniden derleyin. |
| `placed-furniture` | `false` | Yerleştirilmiş mobilya modellerine öncelik verir ve bunları eşya görüntülerine ekler; eşya görüntüsü desteği etkin olmalıdır. Değişiklikten sonra paketi yeniden derleyin. |
| `horse-armor-slots` | `false` | Bedrock binek zırhı yuvasında eşlenmiş en fazla 256 özel at zırhı eşyasına izin verir; ekipmanı Java doğrulamaya devam eder. Yerel Geyser ve Bedrock ağ katmanı gerekir. Değişiklikten sonra paketi yeniden derleyip sunucuyu yeniden başlatın. Açılış günlüğü kaç özel at zırhı eşyasına izin verildiğini belirtir. |
| `dynamic-composite-items` | `false` | Katmanları eşyanın durumuna göre değişen katmanlı eşya modelleri (koşullar, seçimler, aralıklar), Bedrock'ta ayrı varyantlar olarak Java'yı takip eder. Kapalıyken bu katmanlar varsayılan görünümlerini gösterir ve derleme bildirimlerinde eşyanın adı belirtilir. Değişiklikten sonra paketi yeniden derleyin. |
| `animation-sampling` | `false` | Bedrock'ın alabileceğinden daha fazla kare içeren animasyonlar, ilk karede donmak yerine aynı döngü süresinde örneklenmiş kareleri oynatır. Değişiklikten sonra paketi yeniden derleyin. |
| `animated-textures` | `full` | `.mcmeta` animasyonlu dokuların nasıl dışa aktarılacağı ([Animasyonlu dokular](#animasyonlu-dokular)): `full` yazarın kareleri, süreleri ve ara geçişi sınırlar içinde; `simple` daha ucuz (bloklar full gibi; eşyalar ve görüntüler en çok 8 eşit aralıklı durum alır, önceden çizilmiş ara geçiş yok); `off` yalnızca ilk kare, paket animasyon desteği olmayan gibidir. Değiştirdikten sonra yapılan derleme yinelenen sayılıp atlanmaz; yeniden derleme gerekir |
| `max-animated-texture-frame` | `0` | Animasyonlu model atlası karelerinin piksel cinsinden isteğe bağlı en büyük boyutu: `0` özgün çözünürlüğü korur; diğer durumda `64` ile `2048` arasında bir tam sayı kullanın. Envanter simgeleri ve glifler yeniden boyutlandırılmaz. Değişiklikten sonra paketi yeniden derleyin. |

<a id="models-deneysel"></a>

##### `models`

| Anahtar | Varsayılan | Açıklama |
|---|---|---|
| `render` | Yeni kurulumlarda `auto` | `auto` veya `entity`, desteklendiğinde Bedrock varlıklarını kullanır. `display` eşya görüntülerini kullanır ve bu anahtarın eksik olduğu eski yapılandırmalara eklenir. Değişiklikten sonra paketi yeniden derleyin. [Varlık modellerine](#varlık-modelleri) bakın. |

##### `sources`

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `auto-discover` | `true` | Sağlayıcıları ve dünya datapack'lerini kendiliğinden bulur |
| `providers.<ad>` | `auto` | Sağlayıcı başına (`itemsadder`, `nexo`, `craftengine`, `oraxen`, `bettermodel`, `modelengine`, `customnameplates`, `betterhud`, `realisticseasons`, `magic`): `auto` / `true`, `generated` (yalnızca üretilmiş paket), `contents` (yalnızca çalışma klasörleri), `off` / `false` |
| `datapacks` | `true` | Dünyaların datapack'lerini okur |
| `additional` | `[]` | Ek paketler veya datapack'ler (klasörler veya ZIP'ler), sunucu klasörüne göreli |

##### `geyser`

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `directory` | `auto` | Geyser'ın veri klasörü; `auto` `plugins/Geyser-*` klasörünü bulur |
| `deploy-after-build` | `true` | Her başarılı derlemeyi dağıtır |
| `reload-after-deploy` | `true` | Yalnızca Twilight'ın katılan her Bedrock oyuncusuna güncel paketi sunamadığı yerde (oturum paket olayı olmayan bir Geyser): yeniden başlatma gerekmediğinde dağıtımdan sonra `geyser reload` çalıştırır. Aksi hâlde Geyser hiç yeniden yüklenmez, çünkü bu tüm Bedrock oyuncularının bağlantısını koparır |
| `backups-to-keep` | `3` | `/twilight rollback` için saklanan Geyser anlık görüntüleri (1-20) |
| `send-pack-to-bedrock` | `true` | Paketi Geyser'ın göndermesine izin verir; bir proxy veya başka bir eklenti `export/Twilight.mcpack` dosyasını gönderiyorsa `false` |
| `retire-stale-files` | `true` | Bu sunucunun sahip olmadığı Twilight dosyalarını (eski sürümler, kopyalar, eşitleme araçları) açılışta Geyser onları yüklemeden önce ve her dağıtımdan sonra yerel Geyser'dan `plugins/Twilight/retired/` klasörüne taşır |
| `restart-for-item-changes` | `notify` | Geyser özel eşyaları ve yeni veya değişen model tanımlarını yalnızca açılışta kaydeder. `notify`: konsola ve `twilight.admin` iznine sahip oyunculara bildirir; `when-empty`: ayrıca kimse çevrimiçi değilken yeniden başlatır (`spigot.yml` `settings.restart-script`; yoksa sunucu durur) |
| `runtime-refresh` | `auto` | `auto`: çalışan Geyser içerik yenilemesi sunuyorsa (`GeyserApi#refreshCustomContent()`) Twilight, dağıtımdan sonra yeniden başlatma istemek yerine onu kullanır. Resmî Geyser derlemeleri bunu sunmaz: orada hiçbir şey değişmez ve `restart-for-item-changes` geçerlidir. `off`: hiç kullanılmaz. Açmak yeniden başlatma gerektirir; bkz. [Yeniden başlatmadan içerik](#yeniden-başlatmadan-içerik) |
| `runtime-refresh-players` | `notify` | Yenilemeden sonra: `notify` bağlı Bedrock oyuncularına bir kez yeniden bağlanmalarını söyler, `reconnect` onları bu iletiyle çıkarır, `silent` hiçbir şey yapmaz. Yeniden bağlanana kadar katıldıkları içeriği kullanırlar; bu yüzden sonradan eklenen bir modeli görmezler |
| `loading-protection-seconds` | `300` | Bir Bedrock oyuncusunu, istemcisi katıldıktan sonra kaynak paketlerini yüklerken bağlı tutar: Geyser'da `forward-player-ping: true` ise istemci oyuna girene kadar, en fazla bu süre boyunca Java keep-alive'ları ve ping'leri onun yerine yanıtlanır (0-1800; 0 yalnızca yükleme sürelerini günlüğe yazar). Ping yönlendirmesi olmadan Geyser bunları kendisi yanıtlar ve yalnızca yükleme süreleri günlüğe yazılır. 10 saniye veya daha uzun yüklemeler günlüğe yazılır. Bu sunucuda Geyser gerekir; proxy'li ağda aynı işi twilight-proxy yapar |
| `item-display-models` | `auto` | Java eşya görüntülerindeki özel eşyalar için Bedrock modelleri: mobilyalar, ModelEngine ve BetterModel modelleri ve onlardan yapılan moblar ve NPC'ler ([eşya görüntüleri](#eşya-görüntüleri)). `auto`: Geyser bu sunucuda çalışıyorsa veya önündeki twilight-proxy eşya görüntülerini gösterdiğini söylüyorsa; `on`; `off`. Bu değişince paket kendiliğinden yeniden derlenir |
| `item-display-variants` | `seen` | Bu modelleri hangi eşyaların alacağı. `seen`: bu sunucunun eşya görüntülerinde gösterdiği eşyalar ve her model kemiği; `all`: her özel eşya (her istemci yüklerken her eşya için bir model kurar) |
| `learn-inventory-items` | `false` | Katılma, eşya alma veya envanter kapatmada ve envanterde tıklama, sürükleme veya el değiştirmeden yarım saniye sonra oyuncunun envanterini ve imlecini son derlemeden sonra edinilen eşya modeli veya özel model verisi bulunan eşyalar için kontrol eder ve yaklaşık bir dakika sonrasına derleme planlar; son derlemede zaten bulunan eşyalar derleme başlatmaz. Menü eklentisinin tıklamayı iptal edip kendisinin verdiği eşyalar da buna dahildir, ancak tıklanan menü simgesi asla öğrenilmez. Yarım saniyeden sonra verilen eşyalar sonraki kapatma, eşya alma, katılma veya çıkışta fark edilir. Paper eşya serileştirmesiyle en fazla 2048 eşyayı, çevrimdışı oyuncular için de, `plugins/Twilight/inventory-items.txt` dosyasında saklar. Her paket derlemesi ve her oyuncu çıkışı da çevrimiçi envanterlerdeki eşyaları kaydeder, böylece yeniden başlatmada korunurlar. Yeniden başlatmada geçerli olur; değişen özel eşyalar için `geyser.restart-for-item-changes` ayarının açıkladığı yeniden başlatma gerekir. |
| `visible-frame-models` | `true` | Görünür eşya çerçevelerinde özel görüntü modellerini gösterir; yeniden başlatınca uygulanır ([eşya görüntüleri](#eşya-görüntüleri)) |
| `player-heads` | `true` | Oyuncu kafaları Bedrock'ta Steve'inki yerine kendi skinleriyle görünür (menüler, eller, zırh standları, hologramlar); yeni kafalar yeniden başlatma gerektirir ([oyuncu kafaları](#oyuncu-kafaları)) |
| `entity-textures` | `false` | Desteklenen varlık dokularını dönüştürür. Mojang dosyalarını indirir (Minecraft EULA); bkz. [Mojang materyali](#mojang-materyali). |
| `entity-texture-variants` | `false` | Koşullu varlık dokularını dönüştürür; `entity-textures` gerektirir. Mojang dosyalarını indirir (Minecraft EULA); bkz. [Mojang materyali](#mojang-materyali). |
| `player-head-skins-of-players` | `1024` | Menülerin gösterdiği oyuncu kafaları için en son bu kadar oyuncunun skinini de kaydeder (`0`: hiçbiri) |
| `custom-blocks` | `true` | İçerik eklentilerinin özel blokları (ItemsAdder'ın ve CraftEngine'in nota blokları, mantar blokları ve tuzak teli üzerindeki madenleri ve blokları) vanilla blok yerine kendi Bedrock görünümlerini alır; onları yerleştiren eşyalar bloğu envanterde ve yere düştüğünde 3B gösterir. Geyser blokları açılışta kaydeder: blokları değiştiren bir derleme, eşya değişiklikleri gibi yeniden başlatma gerektirir ([özel bloklar](#özel-bloklar)) |
| `elytra-override` | `false` | Bedrock'ta özel elytralar. Diğer oyuncuların özel elytraları her zaman kendi kanatlarıyla, dururken ve süzülürken çizilir. Bir oyuncunun kendi özel elytrası, Bedrock istemcisi yalnızca vanilla elytra ile süzülebildiği için o oyuncuya hâlâ vanilla görünür. `true` değeri vanilla elytrayı özel kanatlarla yeniden çizer; tek elytrası tek bir özel görünüm olan sunucular içindir ve Bedrock'ta giyilen her elytrayı, vanilla olanlar dahil, değiştirir; vanilla elytrası olan sunucularda kapalı bırakın. Özel elytralar arasında tek ve ayrı bir kanat dokusu gerekir |
| `elytra-per-player` | `false` | Deneysel. Bir oyuncunun kendi özel elytrasını o oyuncuya kanatlarıyla ve birden çok farklı özel elytrayı aynı anda gösterir: vanilla elytranın attachable'ı kanat dokusunu giyen oyuncunun `twilight:elytra` varlık özelliğinden seçer; Twilight bu özelliği her oyuncunun giydiği eşyadan ayarlar (izleyiciler özel eşyalarını korur, vanilla elytralar vanilla kalır). `elytra-override` üzerinde önceliklidir. Arka uç sunucudaki Geyser ile ve proxy'deki Geyser ile çalışır (twilight-proxy her Bedrock oturumunun yüklediği paketin kanat tablosunu okur, böylece her arka uç kendi tablosunu korur; seçeneği yalnızca arka uçlarda açın, proxy'de ayar gerekmez). Oturum, katıldığında yüklediği paketi korur; transfer olmadan sunucu değiştirilirse yeniden katılana kadar ilk arka ucun kanat tablosu kullanılır. Geyser varlık özelliklerini başlarken kaydeder; özel elytra içeren ilk derleme için Geyser yeniden başlatılmalıdır |
| `frame-shadow-hitbox` | `true` | Model gösteren görünmez eşya çerçeveleri yuvarlak gölge bırakmaz; ayrı bir etkileşim kutusu onları tıklanabilir tutar. Geyser'ın kendi çerçeve kutusu için `false` yapın. Değiştirdikten sonra yeniden başlatın |
| `datapack-head-limit` | `0` | `generation.datapack-discovery` etkinken ek statik veri paketi ganimet kafalarının üst sınırı; 0–4096 aralığına sınırlanır. `0` yalnızca etkin/yapılandırılmış ve varlık kafalarını tutar; `4096` Geyser'ın açılışını yavaşlatan kapsamlı keşfi açar |

##### Mojang materyali

Twilight Mojang'a ait hiçbir dosya içermez. Aşağıdaki isteğe bağlı anahtarlar varsayılan olarak kapalıdır; açıldıklarında Mojang'ın bedrock-samples dosyalarını Twilight'ı çalıştıran sunucuya indirebilir ve bunların bölümlerini Bedrock paketinde kullanabilir. `generation.download-vanilla-assets` ise ayrıca varsayılan olarak açıktır ve yalnızca sunucu sahibinin paketlerinin başvurduğu vanilla dosyalar için karması doğrulanmış Java istemci varlıklarını indirir. Mojang'ın dosyaları [Minecraft Son Kullanıcı Lisans Sözleşmesi](https://www.minecraft.net/eula) ve kullanım yönergelerine tabidir ve kullanımlarından sunucu sahibi sorumludur; Twilight, Mojang veya Microsoft ile ilişkili değildir.

- `generation.player-weapon-animations`
- `generation.offhand-cosmetics` (sol elde bir 3B eşya gösterildiğinde)
- `geyser.entity-textures`
- `geyser.entity-texture-variants`

##### `ui`

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `java-container-layout` | `true` | Bedrock sandık ekranlarında Java'nın sandık yerleşimi ve başlık konumu |
| `java-text-layout` | `true` | Yazıyı Java font ölçüleriyle yerleştirir (boşluklar, negatif boşluklar, görseller). En az bir pakette özel font karakteri varsa çalışır; hiç yoksa Bedrock'un kendi yazısı ve boss çubukları kalır; çubuklar Bedrock'un renkleriyle ve çentiksiz görünür |
| `scoreboard-numbers` | `shown` | `shown`, `hidden` veya `java` (boş ya da sabit sayı biçimlerinde gizle); `java`, `java-text-layout` ve `java-text-surfaces` gerektirir, yoksa bildirimle `shown` kullanır. Değişiklik yeniden derleme gerektirir |
| `sidebar-width` | `bedrock` | `bedrock` paketi değiştirmez; `java` yan tablo başlığı ve satırlarındaki kırpmaları kaldırır. Değişiklik paket yeniden derlemesi gerektirir |
| `java-text-surfaces` | `true` | Yerleşimi sohbete, diyaloglara, aksiyon çubuğuna, başlıklara, boss çubuklarına, skor tablolarına, adlara ve yazı görüntülerine uygular |
| `java-item-text` | `false` | Eşya adlarında ve açıklamalarında paket görsellerini gösterir; `java-text-layout` ve yeniden başlatma gerektirir |
| `java-tab-names` | `false` | Java sekme listesi adlarını Bedrock oyuncu listesinde gösterir; `java-text-layout` ve yeniden başlatma gerektirir |
| `java-chat-sprites` | `false` | Java sohbetindeki blok ve eşya sprite'larını satır içinde gösterir; `java-text-layout` ve yeniden başlatma gerektirir (Geyser-Spigot veya twilight-proxy'de Geyser) |
| `java-glyph-tint` | `true` | Renksiz konteyner başlıkları için Java'nın çizdiği gibi koyulaştırılmış görsel kopyaları |
| `java-text-layers` | `true` | Öncekilerin üzerine geri çizilen yazı ve görseller sandık başlıklarında, aksiyon çubuğunda, başlıklarda, alt başlıklarda ve boss çubuklarında katman başına bir etiket alır (en fazla dört). Bedrock'un başlık kutusu normal başlıklarda kalır, Java kutu çizmediği için katmanlılarda çıkarılır. |
| `nametag-background` | `auto` | Bedrock'un ad etiketi kutusu: `auto` (CustomNameplates'in ad etiketleri açıksa ve bu sunucunun Geyser'ı yazı görüntülerini ad etiketi olarak gösteriyorsa, 2.11, gizli), `hidden` (Geyser 2.11 proxy'de çalışıyorsa bunu seçin), `bedrock`. Kutuyu gizlemek, Geyser 2.12 ve sonrasında yazı görüntülerinin renkli arka planlarını da soluk gösterir |
| `java-translations` | `true` | Bedrock oyuncuları için kaynak paketlerinin çevirilerini kullanır |
| `pocket-container-layout` | `java` | Bedrock'un pocket arayüz profilindeki (telefon ve tabletlerde varsayılan) sandık ekranları. `java`: masaüstündekiyle aynı Java yerleşimi, menü görselleri yuvalarına oturur; `bedrock`: Bedrock'un iki sütunlu pocket ekranları, başlık bir başlık çubuğunda durur ve menü görselleri yuvaların arkasında kalır. `java-container-layout` ve yeniden derleme gerektirir |
| `max-glyph-cell` | `512` | Piksel olarak en büyük glif hücresi (512, 256, 128, 64). Bir sayfa 16 hücre genişliğinde ve en büyük hücresi kadar büyüktür: 512 gerektiren bir glif sayfasını 8192x8192 yapar (istemcide 256 MiB); derleme bu sayfaları adlarıyla bildirir. Yazı yerleşimiyle 256 ve daha büyük glifler kendi sayfalarına yerleşir; küçük glifler küçük sayfalarda kalır. 256 ile Java'nın satırın çok üstüne veya altına çizdiği glifler sığmaları için dikeyde kaydırılır ve menü görselleri artık yuvalarla hizalanmaz. Yeniden derleme gerektirir |




`ui.sidebar-width: java`, uzun satırların ve geniş özel font başlıklarının tam görünmesi için Twilight paketindeki yan tablo gövdesini değiştirir; Bedrock normalde başlıkları 170, satırları 100 pikselde kırpıp `...` ekler. Varsayılan `bedrock` paketi değiştirmez. Değişiklikten sonra paketi yeniden derleyin; Geyser-Spigot'lu Paper ve paketin arka uçta oluşturulduğu twilight-proxy arkasındaki kurulumlar dahil paketin kullanıldığı her yerde çalışır. Sayılar `ui.scoreboard-numbers` ayarını izler. Arka plan paneli için geniş görsel ve negatif boşluklar kullanıldığında yazı görselin üzerine değil yanına yerleşebilir; yan tablonun arka plan rengi ve sekme listesindeki skor tablosu değişmez.

###### Java diyalogları

Minecraft 1.21.6 ve yenisindeki Java diyalogları, Geyser bunları Bedrock formu olarak gösterdiğinde sohbetle aynı Java yazı yerleşimini kullanır: özel font simgeleri paket görselleri olarak görünür ve Java çeviri anahtarları çözülür. Düz yazı, eski renkler ve Türkçe harfler değişmez.

Başlıklar, dış başlıklar (diyalog listesindeki iç içe bir diyalog için düğme yazısı), gövde yazısı, eşya açıklamaları, bildirim, onay, çok eylemli ve çıkış düğmelerinin etiketleri, giriş etiketleri, tek seçenekli seçim adları ve diyalog listesinde satır içinde 8 seviyeye kadar iç içe diyaloglar kapsanır. Datapack'lerin kaydettiği ve sunucunun kimlikle gösterdiği diyaloglar (`namespace:id`, duraklatma menüsü ve hızlı eylem diyalogları dahil) sunucu diyalog kaydını gönderdiğinde yerleştirilir; sunucu bağlantıları diyaloğundaki özel bağlantı etiketleri de aynı yerleşimi alır. Geyser düğme ipuçlarını göstermez. Yazılan metin, varsayılan değerler, eylem kimlikleri, komutlar, URL'ler ve seçenek kimlikleri hiç değişmez.

Geyser-Spigot'lu Paper arka uçlarında ve twilight-proxy'de (Velocity ve BungeeCord) `ui.java-text-surfaces` (varsayılan `true`) izlenir; yeni seçenek veya yeniden derleme gerekmez. Geyser 2.11.3 ile 2.12.2 arasında çalışır; hata durumunda diyalog Geyser'in Twilight olmadan gösterdiğiyle tam olarak aynı gösterilir.

###### Eşya adları ve açıklamaları

Geyser-Spigot'lu Paper'da `ui.java-item-text: true` ayarlayıp `ui.java-text-layout` seçeneğini açın ve yeniden başlatın. twilight-proxy'de (Velocity veya BungeeCord) `proxy-config.yml` içinde `bedrock.item-text` ve `bedrock.text-layout` seçeneklerini açın. Eşya yazısı varsayılan olarak `false` değerindedir. Açıldığında özel adlardaki, eşya adlarındaki ve açıklamalardaki özel font karakterleri envanterlerde, sandıklarda ve diğer konteynerlerde, eldeki eşya adında ve ipuçlarında paket görselleri olarak görünür; aksi hâlde düz harfler olarak görünür.

Twilight sunucudaki eşyaları hiç değiştirmez, yalnızca Geyser'in Bedrock'a gönderdiği yazıyı değiştirir. Örste değiştirilmemiş ad olduğu gibi kalır; düzenlenen ad, ayar kapalıyken olduğu gibi sunucuya düz harfler olarak ulaşır. Bedrock'un örs alanı düzenleme sırasında renk kodlarını gösterir. Çeviri anahtarları Geyser'in gösterdiği gibi kalır; hata durumunda eşyalar Geyser'in Twilight olmadan gösterdiğiyle tam olarak aynı görünür.

Ayar yeni olduğu için isteğe bağlıdır. Survival ve yaratıcı mod envanterleri, hızlı erişim çubuğu, ipuçları ve örste değiştirilmemiş ve düzenlenmiş adlar Geyser 2.12.2 üzerinde canlı test edildi; yaratıcı mod envanterinde adlandırılmış bir eşyayı taşımak sunucudaki eşyayı değiştirmez. Geyser sembolleri 2.11.3 ve 2.12.2 derlemelerinde kontrol edildi. Ayar kapalıyken Bedrock oyuncuları önceki sürümlerde gördüklerinin tam olarak aynısını görür.

###### Sekme listesi adları

Geyser-Spigot'lu Paper arka uçlarında `ui.java-tab-names` ve `ui.java-text-layout` seçeneklerini açıp yeniden başlatın. twilight-proxy'de (Velocity veya BungeeCord) `proxy-config.yml` içinde `bedrock.tab-names` ve `bedrock.text-layout` seçeneklerini açın. Sekme adı ayarları varsayılan olarak `false` değerindedir. Açıldığında eklentilerin belirlediği, yazılı rütbeler de içerebilen Java sekme listesi adları, Bedrock'un duraklatma ekranında, oyuncunun kendi karakterinin üstünde de oyuncu listesi adı olarak görünür. Adlar düz yazıyla görünür: Bedrock'un oyuncu listesi renk kodlarını harf olarak yazar ve paket görsellerini çizmez; bu yüzden renkler ve özel font simgeleri çıkarılır. Aksi hâlde Geyser bunları yok sayar ve düz kullanıcı adlarını gösterir.

Değişiklikler yeniden gönderilir; temizlenen ad kullanıcı adına döner. Hata durumunda liste Geyser'in gösterdiği gibi kalır. Ayar isteğe bağlıdır, çünkü Bedrock komut yazarken oyuncu listesi adlarını da önerir; böylece öneriler kullanıcı adları yerine sekme adlarını gösterir. Bedrock oyuncu listesinde üst veya alt bilgi yoktur; ping ve sekme listesi adı olmadan yalnızca skor tablosu takım önekleri ve soneklerinden oluşan adlar kapsanmaz.

###### Sohbet sprite'ları

Geyser-Spigot'lu Paper arka uçlarında veya Geyser'in proxy'de çalıştığı twilight-proxy arkasında, arka uçta `ui.java-chat-sprites` ve `ui.java-text-layout` seçeneklerini açıp yeniden başlatın. Ayarın varsayılanı `false` değeridir; kapalıyken dosya veya ek paket içeriği oluşmaz ve sohbet eskisi gibi kalır. Java 26.1+ sohbeti, örneğin tellraw veya eklenti mesajlarında `{"type":"object","atlas":"minecraft:blocks","sprite":"block/stone"}` gibi blok ve eşya nesneleri içerebilir. Geyser bunları `[block/stone]` gibi adlarla gösterir.

Twilight kullanılan en fazla 1024 sprite'ı `plugins/Twilight/chat-sprites.txt` dosyasında hatırlar ve yeni bir sprite görüldükten yaklaşık bir dakika sonra paket oluşturmayı planlar. Sonraki paket en fazla 512 sprite'ı Bedrock sohbetinde ve yazı yerleşimini kullanan diğer yazı yüzeylerinde Java boyutunda satır içinde gösterir. Bedrock bunları 8x8 pikselle çizer; bu yüzden 16x16 dokular Java'dakinden daha az ayrıntı gösterir. Paket oluşturulup oyuncuya ulaşana kadar sprite'lar adlarıyla görünür. Dokular sunucu kaynak paketlerinden veya `generation.download-vanilla-assets` açıkken (varsayılan) indirilen resmî vanilla varlıklarından alınır; animasyonlu, kare olmayan ve eksik dokular atlanır ve adlarıyla görünmeye devam eder.

Oyuncu kafası nesneleri (`"object":"player"`) de aynı şekilde 8x8 yüz olarak, `hat` açıksa şapka katmanıyla çizilir. 1.0.6-pre.17'den beri skin nesnenin `textures` özelliğinden, sunucuya katılmış oyunculardan, Mojang profil hizmetinden (ada veya UUID'ye göre, `generation.download-vanilla-assets` açıkken; sonuçlar `plugins/Twilight/cache/chat-head-profiles.txt` dosyasında önbelleğe alınır) ya da bunlar yoksa Java'nın o UUID veya çevrimdışı ad için seçtiği varsayılan skin'den alınır. Bedrock sohbetinde tıklanabilir yazı olmadığından sohbetin tıklama ve üzerine gelme olayları gösterilmez ve `fallback` kullanılmaz. 1.0.6-pre.17'den beri paketinde özel font olmayan sunucular da sprite'ları öğrenir; önceden ilk sprite ancak yazı yerleşimli bir paket oluştuktan sonra öğreniliyordu. Geyser twilight-proxy üzerinde çalışırken sohbet proxy'de yerleştirilir: proxy karşılaştığı sprite'ları imzalı paket kanalı üzerinden oyuncunun bulunduğu arka uca bildirir (yaklaşık 5 saniyede bir) ve o arka uç bunları yukarıda anlatıldığı gibi öğrenir. Bunun için Twilight ve twilight-proxy 1.0.6-pre.16 veya daha yenisi ile çalışan bir `proxy.secret` ya da yönlendirme gizli anahtarı gerekir.

##### `world`

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `bedrock-biome-matching` | `true` | Yeniden tanımlanmış 25 Bedrock biyomunda özel biyomlar için birebir renkler ve iklim, aksi hâlde en yakın vanilla biyom ve canlı biyom güncellemeleri |

##### `proxy`

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `share-pack` | `true` | Dışa aktarılan paketi imzalı eklenti mesajlarıyla twilight-proxy'ye sunar |
| `secret` | `""` | twilight-proxy ile paylaşılan gizli anahtar (16+ karakter); boşsa Paper'ın Velocity gizli anahtarını veya BungeeGuard belirteçlerini kullanır |

##### `pack-host`

[Paket sunucusu](#paket-sunucusu): Bedrock oyuncuları Geyser'ın paketlerini bu sunucudan HTTP ile indirir.
Yalnızca Geyser bu sunucuda kuruluysa çalışır. Anahtarlar [paket sunucusu](#paket-sunucusu) bölümünde
listelenir; proxy aynı bölümü kullanır.

##### `bedrock-network`

Bu sunucunun Geyser'ındaki [Bedrock ağı](#bedrock-ağı) katmanı. Sayılar `auto` kabul eder; o zaman her
oyuncunun bağlantısını izler.

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `enabled` | `true` | Katmanı çalıştırır (yeniden başlatmada etkinleşir) |
| `threads` | `auto` | Görüş çizgisi iş parçacıkları; `auto` = spigot.yml'deki `netty-threads` değerinin yarısı, 1-4 (yeniden başlatmada etkinleşir) |
| `culling` | `true` | Görüş dışındaki varlıkları bekletir |
| `cull-players` | `true` | Diğer oyuncuları da, 1,5 kat mesafelerle |
| `view-angle` | `auto` | Görünür sayılan görüş açısı (90-360 derece); `auto` = 220, ping ile genişler; 360 görüş ayıklamasını kapatır |
| `behind-distance` | `auto` | Bundan yakın varlıklar her zaman her güncellemeyi alır; `auto` = ping'e göre 10-24 blok |
| `wall-culling` | `true` | Duvarların ardındaki varlıkları bekletir |
| `wall-distance` | `auto` | Duvarlar ancak bu mesafeden itibaren gizler; `auto` = ping'e göre 16-32 blok |
| `wall-thickness` | `auto` | Her görüş çizgisinin geçmesi gereken katı, opak blok sayısı; `auto` = 3 |
| `far-distance` | `auto` | Bunun ötesindeki görünür varlıklar daha az hareket güncellemesi alır; `auto` = 40 blok |
| `hidden-update-ms` | `auto` | Gizli varlıkların yine de ne sıklıkla güncelleneceği; `auto` = bağlantıya göre 1000-3000 ms |
| `packets-per-second` | `auto` | Oyuncu ve saniye başına bekleyebilen varlık güncellemeleri; `auto` = 2400'den 600'e kadar |
| `adaptive-compression` | `true` | Zorlanan bağlantılara en fazla iki zlib seviyesi fazlası |

##### `update-check`

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `enabled` | `true` | Açılıştan kısa süre sonra ve her altı saatte bir daha yeni bir sürüm arar ([güncellemeler](#güncellemeler)) |
| `notify-players` | `true` | `twilight.update` iznine sahip oyunculara katıldıklarında ve bir sürüm bulunduğunda bildirir |

`integrations.conflicts` kararları yeniden başlatmada uygulanır.

`ui` ve `world` anahtarlarındaki değişiklikler yeni bir derleme gerektirir (`/twilight convert`); `proxy` ve
`pack-host` anahtarları ile `geyser.send-pack-to-bedrock` yeniden başlatmada, `update-check` ve
`bedrock-network` (`enabled` ve `threads` dışında) ise `/twilight reload` ile etkinleşir.

#### twilight-proxy

Bedrock kaynak paketlerini bir kez, bağlanırken yükler. twilight-proxy bu yüzden her Bedrock oturumu için
oyuncunun katılmak üzere olduğu sunucunun paketini kaydeder (Geyser'ın `SessionLoadResourcePacksEvent`
olayıyla). Oyuncu daha sonra başka paketli bir sunucuya geçtiğinde istemci Geyser'a geri aktarılır, o paketi
yükler ve istediği sunucuya gönderilir. İstemci paketi önbellekte tutuyorsa yeniden bağlanma yaklaşık beş
saniye sürer; aksi hâlde Bedrock indirmek için bir kez sorar. Aynı paketi kullanan sunucular asla yeniden
bağlanmaya yol açmaz.

##### Yapılandırma

`plugins/twilight-proxy/config.yml`:

```yaml
packs:
  default: auto          # listelenmeyen sunucular
  server:
    lobby: auto                                  # o arka uçta Twilight'ın derlediği paket
    smp: https://example.com/packs/smp.mcpack    # doğrudan indirme bağlantısı (önbelleğe alınır, yenilenir)
    survival: survival.zip                       # plugins/twilight-proxy/packs/ içindeki dosya
    hub: none                                    # sunucuya özel paket yok
transfer-on-switch: true
transfer-address: ""     # boş = oyuncunun katıldığı adres
transfer-port: 0         # 0 = oyuncunun katıldığı port
initial-server: ""       # boş = proxy'nin ilk sunucusu
transfer-timeout-seconds: auto  # veya 60-7200
login-servers: []        # ör. [auth, limbo]
secret: ""               # boş = Velocity yönlendirme gizli anahtarı veya BungeeGuard belirteci
max-pack-size-mb: 256
download-timeout-seconds: 60
url-refresh-minutes: 60  # 0 = yalnızca açılışta ve yeniden yüklemede
pack-host:               # "Paket sunucusu" bölümüne bakın
  enabled: false
  port: 8163
update-check:            # "Güncellemeler" bölümüne bakın
  enabled: true
  notify-players: true
bedrock:                 # "Proxy'de Bedrock çalışma zamanı" bölümüne bakın
  text-layout: true
  # Eşya adlarında ve açıklamalarında paket görsellerini isteğe bağlı açın.
  item-text: false
  # Java sekme listesi adlarını Bedrock'ta isteğe bağlı açın.
  tab-names: false
  translations: true
  loading-protection-seconds: 300
  custom-blocks: true
item-mappings:           # "Proxy'de eşya eşlemeleri" bölümüne bakın
  retire-stale-files: true
  restart: notify
  runtime-refresh: auto
  runtime-refresh-players: notify
```

| Anahtar | Anlamı |
|---|---|
| `packs.default` | Girdisi olmayan sunucular için kaynak |
| `packs.server.<ad>` | `auto`, `none`, `packs/` içinde bir dosya adı veya bir `.zip`/`.mcpack` dosyasına `http(s)` bağlantısı |
| `transfer-on-switch` | Sonraki sunucusu başka bir paket gerektiren Bedrock oyuncularını yeniden bağlar |
| `transfer-address`, `transfer-port` | Aktarılan oyuncuların yeniden bağlandığı yer (yük dengeleyici arkasında yararlı) |
| `initial-server` | Yeni bir oturumun paketini yüklediği sunucu |
| `transfer-timeout-seconds` | Bir yeniden bağlanmanın aktarımdan oyuncu sunucusuna ulaşana kadar (indirme ve giriş dahil) ne kadar sürebileceği. `auto`: üç dakika artı paketin 128 KiB/s ile süresi, en fazla bir saat (150 MiB'lik paket: 23 dakika) |
| `login-servers` | Oyuncuların oynamadan önce geçtiği sunucular (giriş, captcha, limbo): Bedrock oyuncuları bunlar için asla yeniden bağlanmaz ve süren bir yeniden bağlanma oyuncu oradan ayrılınca devam eder. LeaderOS Auth, AuthMeVelocity, AuthMeBungee, LibreLogin, JPremium ve benzeri eklentilerin yapılandırmasındaki giriş sunucuları kendiliğinden eklenir (yalnızca proxy'nin yüklediği eklentiler için; açılışta günlüğe yazılır, `/twilightproxy` gösterir); böyle bir sunucuyu seçen giriş eklentileri çalışırken de algılanır |
| `secret` | `auto` paketler için paylaşılan gizli anahtar |
| `max-pack-size-mb` | Kabul edilen en büyük paket (1-2048) |
| `download-timeout-seconds` | Bir bağlantı indirmesi bu süre boyunca veri gelmezse veya toplamda 64 KiB/s'den yavaşsa durur (5-600) |
| `url-refresh-minutes` | Bağlantıların ETag ile yeni sürüm için ne sıklıkla denetlendiği (0-10080) |
| `pack-host.*` | Paketleri proxy'den HTTP ile sunar; [paket sunucusu](#paket-sunucusu) bölümüne bakın |
| `update-check.enabled` | Açılıştan kısa süre sonra ve her altı saatte bir daha yeni bir sürüm arar ([güncellemeler](#güncellemeler)) |
| `update-check.notify-players` | `twilight.proxy.update` veya `twilight.proxy.admin` iznine sahip oyunculara katıldıklarında ve bir sürüm bulunduğunda bildirir |
| `bedrock.text-layout` | Java yazısını proxy'deki Geyser'da her sunucunun fontlarıyla yerleştirir ([Bedrock çalışma zamanı](#proxyde-bedrock-çalışma-zamanı)) |
| `bedrock.translations` | Sunucu paketlerinin çevirilerini Bedrock oyuncularına gösterir |
| `bedrock.loading-protection-seconds` | Bir Bedrock oyuncusunu istemcisi kaynak paketlerini yüklerken en fazla bu süre bağlı tutar (0-1800, varsayılan 300) |
| `bedrock.custom-blocks` | Sunucuların özel bloklarını proxy'deki Geyser'a kaydeder ve eşyalarını 3B gösterir ([özel bloklar](#özel-bloklar)) |
| `bedrock.player-heads` | Sunucuların paketlerinin listelediği oyuncu kafalarını proxy'deki Geyser'a kaydeder; böylece kendi skinleriyle görünürler ([oyuncu kafaları](#oyuncu-kafaları)) |
| `bedrock.entity-models` | Proxy'deki Geyser'da varlık modellerini etkinleştirir (varsayılan `true`). Yeniden başlatınca uygulanır. [Varlık modellerine](#varlık-modelleri) bakın. |
| `bedrock.item-displays` | Java eşya görüntülerini sunucuların modelleriyle gösterir: mobilyalar, ModelEngine ve BetterModel modelleri, onlardan yapılan moblar ve NPC'ler ([eşya görüntüleri](#eşya-görüntüleri)); ayrıca binilen bir mobun ad göstermediği Java kuralını uygular |
| `bedrock.frame-shadow-hitbox` | Model gösteren görünmez eşya çerçeveleri yuvarlak gölge bırakmaz; ayrı bir etkileşim kutusu onları tıklanabilir tutar (varsayılan `true`) |
| `bedrock.visible-frame-models` | Görünür eşya çerçevelerinde özel görüntü modellerini gösterir (varsayılan `true`); yeniden başlatınca uygulanır. Arka uçlarda da `geyser.visible-frame-models` açık olmalıdır |
| `bedrock-network.*` | Proxy'nin Geyser'ındaki [Bedrock ağı](#bedrock-ağı) katmanı, arka uçtakiyle aynı anahtarlarla; `threads: auto` = işlemcilerin dörtte biri (1-4) |

Her paket kullanılmadan önce denetlenir: boyut sınırının altında, kökünde `manifest.json` bulunan ve hiçbir
girdisi klasör dışına çıkamayan bir ZIP olmalıdır. Proxy, manifestin açılmış gerçek boyutunu 1 MiB sınırına
göre denetler. Denetimi geçemeyen bir paket, başarısız bir indirme veya eksik bir aktarım önceki paketi korur.

##### Geyser'a bağlanma

twilight-proxy, proxy açılırken proxy'deki Geyser'a bağlanır. Velocity'de ikisi aynı olayda başlar ve
twilight-proxy en son çalışır; hâlâ yüklenen bir Geyser iki dakika boyunca iki saniyede bir, ardından her
oyuncu katıldığında yeniden denenir. Günlük hangi durumun geçerli olduğunu söyler:

| Günlük satırı | Anlamı |
|---|---|
| "Attached to Geyser: Bedrock players get each server's pack." | Çalışıyor |
| "Geyser is installed but not started yet; attaching when it is ready." | Ardından "Attached to Geyser after it started" gelir |
| "Geyser is not installed on this proxy" | Bu proxy'de Geyser eklentisi yok |
| "Geyser-BungeeCord ... is installed, but its API is not visible to twilight-proxy" | Proxy (eklentileri birbirinden yalıtan bir türev) Geyser'ın sınıflarını gizliyor; hâlâ yüklenen bir Geyser gibi yeniden denenir ve nedeni günlüğe yazılır |
| "Could not attach to Geyser: ..." | Geyser'ın API'si dinleyicileri reddetti; ardından neden, tam yığın izi ve Geyser'ın olay kütüphanesinin hangi JAR'lardan geldiği yazılır. Geyser'ı ve twilight-proxy'yi güncelleyin. |

`/twilightproxy` durumu ("Geyser attached" veya "Geyser not attached (neden)"), paket sunucusunun çalışıp
çalışmadığını, eşya eşlemelerini ve giriş sunucularını gösterir.

##### Proxy'de eşya eşlemeleri

Proxy'deki Geyser her arka ucun eşyalarını çevirir, bu yüzden her arka ucun özel eşya eşlemelerine ihtiyaç
duyar. Twilight bunları paylaştığı pakete koyar (`twilight/geyser_item_mappings.json`, Bedrock yok sayar);
twilight-proxy bunları `auto` paketlerden ve `packs/` içindeki paket dosyalarından alır (indirme
bağlantılarından asla), yalnızca düzgün biçimli Twilight girdilerini tutar, birleştirir ve Geyser'ın
klasörüne `custom_mappings/twilight-proxy_item_mappings.json` yazar. Geyser bu klasörü yalnızca açılışta
bir kez okur:

- Proxy açılırken dosya, Geyser okumadan önce yazılır: aynı makinedeki arka uçların güncel derlemelerinden
  ([yerel arka uçlar](#yerel-arka-uçlar)), yoksa son çalıştırmanın paketlerinden. Geyser'ı diğer
  eklentileri etkinleştirmeden önce başlatan BungeeCord türevlerinde (FlameCord) bu, eklenti yükleme
  aşamasında olur; sunucu listesi proxy'nin `config.yml` dosyasından okunur.
- Bir sunucunun eşyaları sonradan değişince konsola ve `twilight.proxy.admin` iznine sahip oyunculara
  (katıldıklarında) proxy'yi yeniden başlatmaları söylenir; o zamana kadar bu eşyalar Bedrock oyuncularına temel
  eşyaları olarak görünür. `item-mappings.restart: when-empty` ile proxy, kimse çevrimiçi değilken bir dakika
  sonra kendiliğinden durur; bu, onu yeniden başlatan sunucular içindir (panelin otomatik yeniden başlatması,
  döngülü bir başlatma betiği, systemd `Restart=always`). Resmî Geyser derlemeleri yeniden başlatma olmadan eşya
  kaydedemez; `geyser reload` bunu yapmaz ([yeniden başlatmadan içerik](#yeniden-başlatmadan-içerik)).
- Aynı Java eşyası (custom model data veya item model) her arka uçta aynı Bedrock eşyasıdır ve orada nasıl
  görüneceğine her sunucunun kendi paketi karar verir. İki sunucu aynı seçiciyi farklı Bedrock eşyalarına
  eşlerse (eski Twilight sürümleri, elle hazırlanmış paketler) ad sırasında ilk sunucu kazanır ve günlük her
  çakışmayı listeler.
- Proxy'deki Geyser'da bulunan diğer Twilight dosyaları (`custom_mappings` altındaki `twilight*.json` ile adı
  `twilight*` olan veya manifest adı "Twilight" olan paketler), Geyser onları yüklemeden önce
  `plugins/twilight-proxy/retired/<zaman>/` klasörüne taşınır (`item-mappings.retire-stale-files`). Bunlar eski
  sürümlerden, elle yapılmış kopyalardan veya eşitleme araçlarından gelir ve aynı eşyaları başka Bedrock
  kimlikleriyle kaydeder ya da ikinci bir Twilight paketi gönderirdi: bozuk simgeler. Böyle bir aracı da durdurun.
- Geyser eşleme türlerini Java'nın diliyle okur. Dili Türkçe veya Azerice olan bir proxy'de her item model
  eşlemesini atlar; günlük uyarır, çözüm proxy'nin Java komutuna `-Duser.language=en -Duser.country=US`
  eklemektir.

##### Yerel arka uçlar

Proxy ile aynı makinedeki arka uçlar klasörlerinden okunur: twilight-proxy, yerel adresli (`127.0.0.1`,
`localhost` veya bu makinenin bir adresi) her proxy sunucusunu, proxy klasörünün yanındaki ve
`server.properties` dosyası o portu kullanan, Twilight kurulu klasörde bulur ve oradaki
`plugins/Twilight/export/Twilight.mcpack` dosyasını okur. Hiçbir oyuncunun önce o sunucuya katılması gerekmez,
proxy'deki Geyser her sunucunun güncel eşyalarıyla başlar ve yeni bir derleme saniyeler içinde alınır.
`/twilightproxy` bunları listeler.

```yaml
local-backends:
  mode: auto          # off: yalnızca eklenti mesajları
  search: []          # sunucu klasörlerini içeren başka klasörler, ör. [/srv/minecraft]
  server:             # algılama karar veremediğinde sunucu başına klasör
    survival: ../survival
```

İki klasör aynı portu kullanırsa (yedek kopyalar) en son etkin olan kullanılır ve günlük ikisinin adını verir;
emin olmak için `server` altında ayarlayın. Böyle bir klasörde yalnızca o tek dosya okunur, sembolik bağlantılar
reddedilir ve paket diğerleri gibi denetlenir. Başka makinelerdeki arka uçlar eklenti mesajlarını kullanmaya
devam eder.

##### Proxy'de Bedrock çalışma zamanı

Tek bir sunucuda Twilight, yazıyı Bedrock'a ulaşmadan önce o sunucunun Geyser'ında değiştirir. Bir ağda
Geyser proxy'de çalıştığı için twilight-proxy aynı işi orada, her oyuncunun yüklediği paketle yapar:

- **Yazı yerleşimi** (`bedrock.text-layout`): özel font görselleri (sohbet önekleri, menü başlıkları, HUD
  görselleri), adlandırılmış fontlar, boşluklar ve negatif boşluklar. Özel kullanım alanı dışındaki
  karakterlerdeki görselleri de kapsar; örneğin U+A840 üzerindeki ItemsAdder görselleri. Bedrock bu
  karakterleri kendi fontuyla çizer; bu yüzden paket görseli başka bir karaktere çizer ve her mesaj o
  karakteri kullanacak şekilde değiştirilir. Bu çalışma zamanı olmadan böyle bir önek düz bir Unicode
  karakteri olarak görünür. Bir eklentinin değiştirmeden bıraktığı kaydırma etiketleri
  ([kaydırma etiketleri](#kaydırma-etiketleri)) yazıyı arka uçtaki gibi kaydırır.
- **Çeviriler** (`bedrock.translations`): veri paketlerinden ve eklentilerden gelen eşya ve menü adları.
- **Yükleme koruması** (`bedrock.loading-protection-seconds`): istemci oyunda olduğunu bildirene kadar proxy
  Geyser'da `forward-player-ping` `true` olduğunda Java keep-alive'larını ve ping'lerini onun yerine yanıtlar.
  Büyük paketler telefonlarda dakikalar sürer ve proxy aksi hâlde oyuncuyu atar ("read timed out"). Ping
  yönlendirmesi olmadan Geyser bunları kendisi yanıtlar. 10 saniye veya daha uzun yüklemeler günlüğe yazılır:
  - "&lt;oyuncu&gt; finished loading its resource packs after N s; the connection was kept alive for it
    meanwhile."
  - "&lt;oyuncu&gt; left while its client was still loading the resource packs, after N s: &lt;neden&gt;"
- **Eşya görüntüleri** (`bedrock.item-displays`): mobilyalar ve ModelEngine, BetterModel ve MythicMobs'un
  mobları ve NPC'leri; eklentilerin yalnızca paket olarak gönderdikleri de ([eşya görüntüleri](#eşya-görüntüleri)).
- **Binilen moblar** Java'daki gibi ad göstermez; böylece ad etiketi eklentileri ikinci bir ad göstermez.

Her oyuncunun yerleşimi ve görüntü modelleri yüklediği paketi izler ve bir yeniden bağlanma başka bir paket
yüklediğinde değişir.

##### Kaydırma etiketleri

Menüler arka plan görsellerini kaydırmalarla yerleştirir: yazıyı birkaç piksel kaydıran karakterler
(ItemsAdder, Nexo, Oraxen, CraftEngine ve elle hazırlanmış paketlerin negatif ve pozitif boşlukları, `space`
sağlayıcıları). Yerleşim bunları Java gibi ölçer. Bazı menüler kaydırmayı, bir içerik eklentisinin yazı
gönderilmeden önce değiştirdiği bir etiket olarak taşır:

| Etiket | Eklenti |
|---|---|
| `:offset_-8:`, `%img_offset_-8%` | ItemsAdder |
| `%nexo_shift_-8%`, `%oraxen_shift_-8%` | Nexo, Oraxen |
| `<shift:-8>` | CraftEngine, Nexo, Oraxen |

Bir etiket Bedrock oyuncularına yine de ulaşırsa (başlıkları kendisi biçimlendiren bir menü eklentisi, eski
bir içerik eklentisi, Bedrock oyuncularını farklı işleyen bir sağlayıcı), yerleşim etiketin harflerini
çizmek yerine değeri kadar kayar; böylece ondan sonraki arka plan Java'daki kaydırmanın koyacağı yerde durur.
Etiketler büyük/küçük harf fark etmeden ve 4096 birime kadar okunur; geri kalan her şey yazı olarak kalır.
Java oyuncuları değiştirilmemiş bir etiketi yazı olarak görür: o zaman onu değiştirmesi gereken eklenti eksik
veya eskidir.

##### Eşya görüntüleri

Java mobilyaları ve ModelEngine ile BetterModel modellerini (ve onları kullanan MythicMobs moblarını ve
NPC'leri) eşya görüntüleriyle gösterir: bir eşyayı bir dönüşümle çizen varlıklar. Bedrock'ta böyle bir varlık
yoktur. Twilight, Geyser'a sunucuda (Geyser-Spigot) veya proxy'de (twilight-proxy) bir tane kaydeder ve her
görüntünün eşyasını, dönüşümünü ve ara geçişini Java paketlerinden izler; böylece modeller Java'daki gibi
hareket eder. Eklentilerin yalnızca paket olarak gönderdiği görüntüler de gösterilir.

- **Sayfalara toplanmış modeller.** Bir Bedrock istemcisi paketi yüklerken her görüntü varyantının modelini
  kurar. Eşya başına bir geometri, 3.413 varyantlı bir paketin 156 saniyede yüklenmesine yol açıyordu.
  Varyantlar artık sayfa başına bir doku ile 64 eşyalık sayfalarda birleştirilir ve görüntünün her Java
  bağlamındaki dönüşümü sunucudan gelir: 5.533 varyantlı (2.099 ModelEngine kemiği) Survival paketi dakikalar
  yerine 25 saniyede, `item-display-variants: seen` ile 11 saniyede yüklenir.
- **Yalnızca gösterilen.** `item-display-variants: seen` (varsayılan) ile eşyalar bir eşya görüntüsünde
  göründükleri anda bir görüntü modeli alır: Twilight onları yığınlar yüklenirken ve görüntüler doğarken
  öğrenir, twilight-proxy da oyuncularının gördüğü ama paketin henüz gösteremediği eşyaları bildirir
  (yalnızca paket olarak gönderilen görüntüler sunucuda hiç var olmaz). En geç bir dakika sonraki derleme
  onları ekler ve ondan sonra giren Bedrock oyuncuları onları yeniden başlatma olmadan görür; liste
  `displayed-items.txt` içinde tutulur. O zamana kadar yeni görülen bir eşya Bedrock'ta hiçbir şey göstermez;
  yeni model yeni bir Bedrock eşyası da gerektiriyorsa (Twilight o zaman Bedrock özel eşyalarının değiştiğini
  günlüğe yazar) bir sonraki sunucu yeniden başlatmasından sonra görünür. Her özel eşyanın baştan hazır olması
  için `all` kullanın. ModelEngine ve BetterModel kemikleri her zaman bir model alır.
- **Eşyasız kemikler.** Model kemikleri yalnızca görüntülerde görünür; bu yüzden Bedrock eşyası, eklentisi
  (attachable) veya simgesi olmaz: paket küçülür ve Geyser daha az eşya kaydeder.
- **Eşya çerçeveleri.** Bedrock'ta eşya çerçeveleri yalnızca bloktur ve içlerindeki özel 3B eşyayı
  yaklaşık 20-30 derece dönmüş ve farklı boyutta çizer. `geyser.visible-frame-models` açıkken
  (varsayılan), görüntü modeli olan özel bir eşyayı tutan görünür eşya çerçevesi veya parlayan eşya
  çerçevesi o modeli Java'daki çerçeve duruşuyla, duvardan 0,4375 blok önde gösterir; boş çerçeve bloğu
  arkada kalır. Görünmez çerçeveler ayardan bağımsız olarak 0,5 blok önde model olarak gösterilir; Bedrock'ta
  görünmez çerçeve bloğu olmadığından boş bir görünmez çerçeve sıradan bir çerçeve olarak çizilir. Vanilla
  ve düz eşyalar Bedrock'un kendi çizimini korur; bütün görünür çerçevelerde onu korumak için ayarı
  `false` yapın. Modelin gölgesi yoktur ve tıklamaları çerçeve bloğu alır: Java'daki gibi sağ tık eşyayı
  koyar veya döndürür, sol tık eşyayı çıkarır, blok seçme gerçek eşyayı seçer. Her böyle çerçeve bir ek
  Bedrock varlığına, görünür bir çerçevede görülen her farklı özel eşya pakette bir görüntü modeline mal
  olur. Eşyalar yığınlar yüklenirken, çerçeveler doğarken ve bir oyuncu çerçeveye eşya koyduğunda
  öğrenilir; sonraki derleme onları `item-display-variants: seen` ile olduğu gibi ekler.
- **Kalabalık modeller.** Her model kemiği bir görüntüdür (model başına yaklaşık 25) ve saniyede birkaç kez
  hareket eder. Geyser bu güncellemeleri oyuncunun kendi iş parçacığında çevirir; Twilight bu işi oyuncu başına
  bir kuyrukla sınırlar: yalnızca değişen özellikler gönderilir, bir görüntünün güncellemeleri birleşir, 16
  blok içindeki görüntüler her tik, 32'ye kadar 2 tikte bir, 64'e kadar 4 tikte bir, ötesi 8 tikte bir güncellenir
  (hareket kesintisiz kalsın diye ara değerleme aralığa uzatılır) ve tik başına en fazla 300 güncelleme çıkar,
  en yakın önce (`-Dtwilight.display.budget=N` bunu değiştirir). Bu olmadan 100 animasyonlu modelli bir sahnedeki
  Bedrock oyuncusu ViaVersion'ın paket sınırlayıcısından atılabilirdi ("You are sending too many packets!").
- **Renk.** Bir eşya tanımı bir katmanı `minecraft:dye` ile renklendirdiğinde ve gösterilen eşya yığınında
  `dyed_color` olduğunda, Bedrock Java'nın boya rengiyle çarpılmış dokusuyla eşleşir: beyaz boya rengini alır,
  gri koyulaşır ve siyah siyah kalır. Sunucu gösterilen renklerden eşya modeli başına en fazla 16 tanesini
  `displayed-items.txt` içinde saklar; sonraki paket derlemesi önceden renklendirilmiş modelleri ekler. O zamana
  kadar ve 16 rengi aşınca önceki yarım güçlü kaplama kullanılır. ModelEngine ve BetterModel kemik renkleri, hasar
  parlamaları ve özel model verisi renkleri çalışma zamanında değiştikleri için aynı kaplamayı kullanmaya devam eder.
- **Proxy'li bir ağda.** Her arka uçtaki Twilight, twilight-proxy'den eşya görüntülerini gösterdiğini öğrenir
  (sunucu paketini duyurduğunda veya bir oyuncu geldiğinde imzalı bir mesajla) ve modelleri o zaman derler;
  bunu `proxy-features.properties` içinde hatırlar. Daha eski bir twilight-proxy bunu söylemez; arka uç
  da modelleri önceki gibi dışarıda bırakır.

Görüntülerin ve hologramların gösterdikleri (FancyHolograms, DecentHolograms, mobilya eklentileri, görüntü
yapıları; eklentiler onları yalnızca paket olarak gönderdiğinde de):

| Java | Bedrock'ta |
|---|---|
| Özel bir eşyanın eşya görüntüsü | Modeli; 3B ya da düz bir sprite için Java'nın bir piksellik kabartması olarak |
| Özel verisi olmayan bir eşyanın eşya görüntüsü | Eşyanın kendi modeli (sunucunun paketlerinden veya vanilla istemciden), Java gibi renklendirilmiş (boyalar, iksirler, çimen) |
| Blok görüntüsü | Blok durumunun modeli; blok durumu dosyasının dediği gibi döndürülmüş (merdivenler, kütükler, çitler, fırınlar) ve Java'nın dünyasız renkleriyle (çimen, yaprak, kızıltaş) |
| Billboard (`fixed`, `vertical`, `horizontal`, `center`) | Geyser 2.12.x üzerindeki yazı görüntülerinde `vertical` ve `horizontal`, `center` gibi tamamen kameraya döner |
| Parlaklık geçersiz kılma | Görüntü dünyanın ışığını yok sayar ve Java'nın ışık seviyesinde çizilir |
| Öteleme, döndürmeler, ölçek, ara geçiş | Java'daki gibi (yukarıya bakın) |
| 3B modeli olan özel bir eşyanın düşen eşyası (eşya varlığı) | Java'nın yer pozunda modeli; Java gibi zıplayıp döner. Düz ve vanilla eşyalar Bedrock'un kendi düşen eşyaları olarak kalır |
| Yazı görüntüsü | Geyser 2.12.x yazı varlıkları kullanır; tek yazıda birbirine değen veya üst üste binen görseller (parçalardan oluşan ad plakası, konuşma balonunun üstündeki yazı) en çok altı etiketle çizilir ve bir varlığa binen görüntü Java'nın yüksekliğinde durur. Sola ve sağa çok satırlı hizalamada Java genişlikleri kullanılır, genişliği bilinmeyen satırlar ortalı kalır. Gölge yoktur, eşit olmayan ölçek eşit görünür ve uzun satırlar Geyser'ın genişlikleriyle bölünür. Arka plan rengi, opaklık, içinden görünme, eşit ölçek ve döndürme Java ile eşleşir. Geyser 2.11.3 ad etiketleri kullanır. `ui.java-text-surfaces` ayarını (varsayılan `true`) izler. |
| Parlama çerçevesi, gölge, parlama rengi | Çizilmez (bir model için Bedrock karşılığı yok) |

Eşyalar ve blok durumları modellerini özel eşyalar gibi alır: bir görüntü onları gösterdiğinde
(`displayed-items.txt` içindeki `item=` ve `block=` anahtarları) sonraki derleme onları ekler;
`item-display-variants` ne derse desin. Düşen bir yığın Java'daki kopya yığını olarak değil, bir kez çizilir.

##### Kaynaklar

- **auto**: Arka uçtaki Twilight bir oyuncu katıldığında ve her derlemeden sonra dışa aktardığı paketi
  duyurur. Proxy kendi kopyası farklıysa paketi ister ve `cache/<sunucu>.mcpack` olarak saklar. 2,2 MiB'lik bir
  paket yaklaşık dört saniyede ulaşır.
- **dosya**: açılışta ve yeniden yüklemede `plugins/twilight-proxy/packs/` dizininden okunur.
- **bağlantı**: arka planda HTTP(S) üzerinden `cache/link-<karma>.mcpack` dosyasına indirilir; düz HTTP'ye
  yönlendirmeler izlenmez.

Geyser bir paket dosyasını gönderdiği her parça için yeniden okur; bu yüzden her paket sürümü
`cache/versions/<sha256>.mcpack` olarak kopyalanır ve Geyser yalnızca bu kopyayı okur: uzun bir indirme
sırasında yeniden derlenen veya değiştirilen bir paket indirmenin altında değişmez. Yeni bir paket geldiği anda
Geyser için karması da hesaplanır (ve paket sunucusu için kopyalanır); böylece ona ihtiyaç duyan ilk oyuncu
girişte bunu beklemez.

##### Yeniden bağlanmalar, giriş eklentileri ve korumalar

Bir yeniden bağlanma şu adımlardan geçer; her biri proxy günlüğüne yazılır:

1. `Reconnecting <oyuncu> to load the Bedrock pack of <sunucu> (<boyut>); waiting up to <n> min` - istemci
   `transfer-address`/`transfer-port` adresine veya katıldığı adrese aktarılır. 32 MiB veya daha büyük
   paketlerde Geyser'ın bunlar için ne kadar süreye ihtiyaç duyduğu da yazılır ve paket sunucusu önerilir.
2. `<oyuncu> reconnected after <n> s` - Geyser istemciyi yeniden gördü ve ona sunucunun paketini sunar.
3. `<oyuncu> is back ... sending it to <sunucu>` / `reached <sunucu> <n> s after the transfer (reconnect, pack
   and login)` - oyuncu istediği sunucudadır.

Giriş eklentileri (AuthMeVelocity veya AuthMeBungee ile AuthMe, LibreLogin, nLogin, JPremium ve benzerleri) son
sözü söyler, çünkü bir yeniden bağlanma yeniden giriş yapması gerekebilecek yeni bir bağlantıdır:

| Giriş eklentisinin yaptığı | twilight-proxy'nin yaptığı |
|---|---|
| Yeniden bağlanan oyuncuyu önce giriş sunucusuna gönderir | Buna izin verir; girişten sonra giriş eklentisi oyuncuyu ileri gönderdiğinde (ör. lobiye), oyuncu bunun yerine yeniden bağlandığı sunucuya gönderilir; bu, her eklentinin yeniden denetlediği yeni bir bağlantı isteğiyle yapılır |
| Girişten önce diğer her sunucuyu reddeder | İlk sunucunun reddedildiğini fark eder, oyuncuyu proxy'nin ilk sunucusuna alır ve girişten sonra aynı şekilde devam eder |
| Oturum tutar (yeniden bağlanmadan sonra yeni giriş yok) | Yapacak bir şey yok: oyuncu doğrudan sunucusuna gider |
| Hedefi diğer bütün eklentilerden sonra değiştirir (BungeeCord önceliği 127) | Bir yeniden bağlanma ancak oyuncu sunucusuna bağlandığında varmış sayılır; böylece sonraki bir değişiklik fark edilir ve giriş sunucusu gibi ele alınır |
| Girişten sonra oyuncuyu istediği sunucuya geri gönderir | Yapacak bir şey yok: oyuncu oraya varır |

BungeeCord üzerinde (BungeeGuard ile, Floodgate ile ve onsuz) ve Velocity üzerinde (LimboAPI girişi) LeaderOS
Auth Plus 1.1.1 ile, yukarıdaki diğer davranışlar için de yerine geçen bir eklentiyle test edildi;
[giriş eklentisi testine](docs/PROXY_AUTH_2026-10-09.md) bakın.

Bir yeniden bağlanma kendi başına ikincisine yol açmaz: bir eklenti yeniden bağlanan oyuncuyu önce başka yere
gönderdiğinde oyuncu yüklediği paketle orada bekler. İlk sunucusu paketinin seçildiği sunucu olmayan yeni bir
oturum (BungeeCord oyuncuları son sunucularına geri gönderir, zorunlu sunucular, hub dengeleyicileri), oyuna
girdikten birkaç saniye sonra o sunucunun paketi için bir kez yeniden bağlanır; bunu önlemek için `initial-server`
değerini oyuncuların ilk katıldığı sunucu yapın. Her oyuncu beş dakikada en fazla dört kez yeniden bağlanır;
sonrasında elindeki paketle katılır (uyarı olarak günlüğe yazılır). Süresi içinde bitmeyen bir yeniden bağlanma
bırakılır (günlüğe yazılır).

Yönlendirme olduğu gibi kalır: Velocity modern yönlendirmesi, BungeeGuard ve eski (legacy) yönlendirme yeniden
bağlanan oyuncuyu diğer her giriş gibi görür. Ağın önündeki korumalar sunucu değişikliği başına bir hızlı
yeniden bağlanmaya izin vermelidir:

- İstemci aktarımdan yaklaşık dört saniye sonra geri gelir. Velocity'nin `login-ratelimit` değeri bundan uzun
  olmamalıdır (varsayılan 3000 ms uygundur; twilight-proxy daha uzunsa uyarır).
- UDP DDoS koruması ve anti-bot eklentileri (ör. SafeNET, Sonar veya EpicGuard) ayrıldıktan hemen sonra
  yeniden bağlanan bir Bedrock istemcisini engellememeli veya doğrulamaya sokmamalıdır. Bir oyuncu aktarımdan
  60 saniye sonra geri gelmemişse günlük bunu söyler ve gönderildiği adresi yazar; Bedrock bu adrese
  ulaşamadığında "Sunucu bulunamadı" gösterir.
- Büyük paketler: Geyser en fazla yaklaşık 1,2 MiB/s gönderir (150 MiB'lik bir paket testlerde 172 saniye
  sürdü). [Paket sunucusu](#paket-sunucusu) Bedrock'un bunları HTTP ile indirmesini sağlar.

##### Önerilen ağ ayarları

Bir paket yeniden bağlanması proxy'de yeni bir giriştir. Yeni girişlere özel davranan her şey (giriş
eklentileri, anti-bot denetimleri, bağlantı sınırları) onu görür; bu ayarlar onu kısa ve güvenli tutar.

**Geyser (proxy'de, `plugins/Geyser-*/config.yml`)**

| Ayar | Değer | Neden |
|---|---|---|
| `auth-type` | Floodgate kuruluysa `floodgate`, değilse `online` | Bedrock oyuncuları Xbox Live ile doğrulanır; Floodgate ile Java hesabı gerekmez |
| `validate-bedrock-login` | `true` | Asla kapatmayın: Xbox kimliğini (XUID) güvenilir kılan budur |
| `use-haproxy-protocol` + `haproxy-protocol-whitelisted-ips` | yalnızca PROXY protokolü gönderen bir UDP önyüzünün arkasında | Aksi hâlde her oyuncu önyüzün adresinden geliyor görünür (oturumlar, IP sınırları ve paket sunucusu bağlantıları bozulur) |

**Floodgate (proxy ve arka uçlar)**

| Ayar | Değer | Neden |
|---|---|---|
| Kurulduğu yer | proxy ve proxy Floodgate verisini iletiyorsa her arka uç | Arka uçlar bir oyuncunun Bedrock olduğunu bilir (formlar, kostümler, Floodgate'e soran eklentiler) |
| `key.pem` | proxy'de ve her arka uçta aynı dosya, asla yayımlanmaz | Proxy'nin ilettiği Floodgate verisini imzalar |
| `send-floodgate-data` (proxy) | arka uçlarda Floodgate varsa `true` | |
| `username-prefix` | varsayılan `.` kalsın | Bedrock adları Java adlarıyla çakışmaz |

**Proxy**

| Ayar | Değer |
|---|---|
| Velocity `player-info-forwarding-mode` | `modern` (veya `bungeeguard`); BungeeCord: BungeeGuard ile `ip_forward: true` |
| Velocity `login-ratelimit` | 3000 (varsayılan) veya daha az; bir yeniden bağlanma ayrıldıktan yaklaşık dört saniye sonra giriş yapar |
| Velocity `accepts-transfers`, BungeeCord `reject_transfers` | olduğu gibi bırakın; Bedrock yeniden bağlanmaları Java aktarımlarını kullanmaz |
| Arka uçlar | yalnızca proxy'den erişilebilir (güvenlik duvarı veya bağlanma adresi); `bukkit.yml` `connection-throttle: -1` |
| Proxy'nin Java komutu | sistem dili Türkçe veya Azerice ise `-Duser.language=en -Duser.country=US` (Geyser eşya eşlemeleri) |

**twilight-proxy**

| Ayar | Değer |
|---|---|
| `transfer-address`, `transfer-port` | oyuncular başka bir adresle katılıyorsa (ayrık DNS, yük dengeleyici) herkese açık Bedrock adresi |
| `login-servers` | giriş sunucu(lar)ı, ör. `[auth_lobby]`; yukarıda adı geçen giriş eklentilerinde kendiliğinden bulunur |
| `transfer-timeout-seconds` | `auto` |
| `pack-host` | birkaç MiB'den büyük paketler için açık |

**Giriş eklentileri**

- IP oturumlarını, bir yeniden bağlanma ile büyük bir paket indirmesine yetecek kadar uzun (birkaç dakika)
  açın. Yeniden bağlanan oyuncu o zaman şifreyi yeniden yazmak yerine otomatik giriş yapar.
- Girişten sonra sabit bir "giriş sonrası gönder" sunucusu yerine oyuncuyu istediği sunucuya geri gönderen bir
  eklenti tercih edin; eklenti oyuncuyu bir kez taşıdığında twilight-proxy de onu ileri gönderir.
- Bedrock oyuncularını Floodgate oyuncusu oldukları için otomatik giriş yaptırmak, yalnızca hesap o oyuncunun
  XUID'sine bağlıysa güvenlidir (Floodgate API'siyle denetlenir, asla adla değil).
- Eklenti aynı ad hâlâ çevrimiçiyken bir girişi reddediyorsa, bir yeniden bağlanma bir anlığına reddedilebilir;
  oyuncu o zaman proxy'nin yedek sunucusuna düşer.

#### Bedrock ağı

Bedrock istemcileri aldıkları her varlık güncellemesinin bedelini öder; göremedikleri varlıklarınkini de:
oyuncunun arkasındaki kalabalık bir çiftlik, bir dağın ardındaki moblar, yan odada hareket eden bir hologram.
Twilight'ın ağ katmanı, çalıştığı Geyser'ın (bir arka ucun kendi Geyser'ı veya proxy'ninki) her Bedrock
bağlantısına yerleşir ve oyuncunun göremediklerini bekletir (`bedrock-network`):

- **Oyuncunun arkasında.** Görüş dışındaki varlıkların hareketi ve verileri (adlar, pozlar, animasyonlar)
  bekletilir. `behind-distance` mesafesinden yakın varlıklar nerede olursa olsun her güncellemeyi alır.
- **Duvarların arkasında.** Bir varlık ancak ona giden her görüş çizgisi (ayakları, ortası, tepesi ve iki
  yanı) en az `wall-thickness` kadar katı, opak bloktan (varsayılan 3) geçiyorsa gizli sayılır. Tek bir
  duvar, cam, yapraklar, çitler, kapı aralıkları ve yüklenmemiş yığınlar hiçbir şeyi gizlemez; ad etiketi
  olan varlıklar (Bedrock ad etiketlerini duvarların ardından çizer) ve görüntü varlıkları (modelleri
  kendilerinden uzakta durabilir) da gizlenmez. Görüş çizgileri birkaç ortak iş parçacığında (`threads`)
  bir anlık görüntüden sınanır; oyuncu ve tur başına en fazla 256 varlık, bir arama bütçesiyle. Gizlemek
  için art arda iki turun sonucu gerekir.
- **Uzakta.** `far-distance` ötesindeki görünür varlıklar uzaklaştıkça daha az hareket güncellemesi alır
  (saniyede 4 ila 10'a kadar).
- **Bütçe.** Bekleyebilen varlık hareketi ve verileri oyuncu ve saniye başına sınırlanır
  (`packets-per-second`); en yakınlar önce gider ve hiçbir şey üç yenileme aralığından uzun beklemez.
- **Sıkıştırma.** Zorlanan bir bağlantı Geyser'ınkinden en fazla iki seviye yüksek zlib sıkıştırması alır
  (`adaptive-compression`); sağlıklı bir bağlantı Geyser'ın seviyesinde kalır.

Bekletilen güncellemeler birleştirilir: en son konum, dönüş ve veri kazanır, bir ışınlanma ışınlanma olarak
kalır. Varlık görüşe girdiğinde (15 derecelik bir dönüş veya birkaç blokluk hareket hemen denetlenir, açılan
bir görüş çizgisi bir tur içinde), arada her `hidden-update-ms` sürede bir veya bütçe izin verdiğinde tek bir
güncelleme olarak gönderilir. Sayılan görüş ekrandan geniştir (varsayılan 220 derece); böylece varlıklar
görünebilmelerinden kısa süre önce güncellenir. Doğmalar, kaldırmalar, yığınlar, envanterler, sohbet,
sesler, efektler ve varlık hızı her zaman değişmeden ve sırasıyla geçer; görüşe giren bir varlık her zaman
sunucunun en son durumunu gösterir. Bir eklenti kamerayı başka bir yere taşırken (kamera talimatları)
hiçbir şey ayıklanmaz.

**Bağlantıyı izleme.** `auto` olan her değer her oyuncuyu izler: gidiş-dönüş süresi payları genişletir
(300 ms ping'i olan bir oyuncu daha erken ve daha geniş bir görüşle güncellenir), yetişemeyen bir istemci
(saniyede 20'den az girdi veya dolu bir gönderme arabelleği) daha az güncelleme, gizli varlıklar için daha
seyrek yenileme ve daha güçlü sıkıştırma alır. Sınırlar hemen sıkılaşır ve birkaç saniyede gevşer.
`/twilight network` (proxy'de `/twilightproxy network`) oyuncu başına gidiş-dönüş süresini, girdi hızını,
zorlanmayı, kaç varlığın gizli veya beklemede olduğunu, birleştirilerek düşülen güncellemelerin oranını ve
zlib seviyesini gösterir.

**Ölçümler.** Geyser'ın paketleriyle bir test hattında, dönen bir oyuncunun çevresinde duvarların ardında
her tikte hareket eden 1200 mob, varlık güncellemelerinin yüzde 59'unu paket başına yaklaşık 1,5
mikrosaniyeyle düşürür ve sonunda istemci her varlık için sunucuyla aynı fikirdedir. Bir Bedrock oyuncusunun
çevresinde 300 inek ve bir duvar bulunan bir test sunucusunda güncellemelerin yüzde 37'si birleştirilerek
düşüldü; sunucunun tik süresi 1,7 ms'de kaldı. Rastgele trafik (bilinmeyen kimlikler, NaN ve devasa
koordinatlar, kaldırmalar, bozuk girdiler) testlerin parçasıdır.

Katmanda herhangi bir şey başarısız olursa, beklettiği her şeyi gönderir ve o oturumun geri kalanında tüm
paketleri değiştirmeden geçirir; dünyanın okunamaması yalnızca o oyuncu için duvar ayıklamasını kapatır.

#### Oyuncu kafaları

Yardım olmadan bir Bedrock oyuncu kafası Steve'inkidir: Geyser bir kafanın skinini yalnızca açılırken özel blok
olarak kaydettiği kafalar için çizer. Twilight bir sunucunun gösterdiği kafaları bulur ve skinlerini pakete koyar;
sunucudaki ve proxy'deki Geyser da onları kaydeder (`geyser.player-heads`, `bedrock.player-heads`):

- **Menüler.** Bir oyuncunun açtığı her menü, hangi eklenti yapmış olursa olsun, açıldıktan biraz sonra ve iki
  saniye sonra tekrar okunur (menü eklentileri eşyalarını o zaman doldurur ve yeniler).
- **Yapılandırmalar.** Açılışta eklentilerin yapılandırma dosyaları her yaygın biçimdeki kafalar için okunur:
  Base64 profiller (`basehead-...`, `texture: ...`), skin URL'leri ve hash'leri (`texture-...`, `skin: ...`),
  kullanıcı adları (`head-Notch`, TrMenu'nün `head:Notch` biçimi, `skull-owner: Notch`) ve HeadDatabase kimlikleri
  (`hdb-1234`; HeadDatabase kuruluysa onun üzerinden çözülür). Kütüphaneler, günlükler, üretilmiş kaynak paketleri
  ve oyuncu başına veri dosyaları okunmaz ve hiçbir eklentinin klasörü 2500 dosyadan fazlasını almaz; böylece
  tarama kısa sürer (büyük bir sunucuda birkaç saniye, ana iş parçacığının dışında). `head-%player_name%` gibi yer
  tutucular, gerçek kafayı gören menü taramasına bırakılır.
- **Oyuncular.** Katılan oyuncuların skinleri (`geyser.player-head-skins-of-players`, varsayılan olarak en son
  1024 oyuncu): menüler sıkça oyuncunun kendi kafasını veya başka oyuncuların kafalarını gösterir (profiller,
  sıralama listeleri, arkadaşlar, açık artırma satıcıları) ve bunların adını hiçbir yapılandırma vermez. Bedrock
  oyuncularının skinleri de Floodgate onları aldığında okunur. Yeni bir oyuncu asla derleme başlatmaz veya
  yeniden başlatma istemez: skinler sonraki derlemeye girer ve Geyser onları bir sonraki açılışında kaydeder;
  proxy'de her sunucunun oyuncu skinleri sırayla alınır.
- **Dünya.** Zırh standları, moblar, eşya çerçeveleri, görüntüler ve düşen eşyalar, yığınları yüklenirken;
  eklentilerin yalnızca paket olarak gönderdiği görüntülerdeki kafaları sunucudaki Geyser veya twilight-proxy
  bildirir.

Kafalar `player-heads.txt`, oyuncuların skinleri `player-skins.txt` içinde tutulur (bir skin hash'i ve en son
görüldüğü zaman; oyuncu hakkında başka hiçbir şey yok). Geyser en fazla 4096 kafa kaydeder; önce sunucunun
gösterdiği kafalar gelir, kalanı oyuncuların skinleri doldurur. Geyser kafaları açılırken kaydeder; bu yüzden
yeni gösterilen kafalı bir derleme, yeni eşyalar gibi yeniden başlatma ister. Bir eşya görüntüsündeki kafa, Java'nın çizdiği gibi
kendi skiniyle çizilir (skin bir kez Mojang'ın doku sunucusundan `cache/skins/` içine indirilir). Yerleştirilmiş
kafa bloklarını Geyser zaten skinleriyle çiziyordu.

#### Özel bloklar

İçerik eklentileri özel blokları vanilla blok durumlarıyla çizer: ItemsAdder'ın `REAL_NOTE` blokları ve
CraftEngine'in blokları, modelini paketin `assets/minecraft/blockstates` içinde değiştirdiği nota bloğu, mantar
bloğu veya tuzak teli durumlarıdır. Dönüştürülmezlerse Bedrock vanilla nota bloğunu gösterir.

- Özel modeli olan her böyle durum bir Bedrock bloğu olur. Tam küpler, yüz başına bir doku ile (ve Java'nın x/y
  döndürmesiyle) Bedrock'un blok küpünü kullanır; diğer şekiller (tuzak teli üzerindeki bitkiler, süslemeler) bir
  blok geometrisi alır. Durum tanımlayan her paketin blokları (ItemsAdder ve CraftEngine yan yana) birleştirilir;
  iki paket aynı durumu tanımladığında, Java'daki gibi etkin paketin görünümü kullanılır.
- Bir bloğu yerleştiren eşya (aynı şekil ve görselle çizilen eşya), Java'daki gibi bloğu envanterde ve yere
  düştüğünde 3B gösterir.
- Kırma, düşen eşyalar ve yerleştirme Java'nın olarak kalır: bunlara sunucu karar verir.
- Işık: CraftEngine'in `luminance` ayarı (sunucu ayarıdır, paketin parçası değildir) derleme başlarken okunur ve
  Bedrock bloğu aynı ışığı (0 ile 15) yayar; böylece yanan lambalar ve bobinler Bedrock'ta da çevresini aydınlatır.
  ItemsAdder, Oraxen ve Nexo bloklarının ışığını çevresine koydukları görünmez `minecraft:light` blokları ile verir;
  Bedrock bunları zaten gösterir, bu yüzden onlar için okunacak bir şey yoktur.
- Blok adları Java durumunu izler; böylece proxy'li bir ağın tek Geyser kaydı bir duruma her arka uçta aynı Bedrock
  bloğunu verir ve her sunucunun paketi onu kendi şekilde çizer. İki sunucu bir duruma farklı şekil verdiğinde ilk
  sunucunun şekli kullanılır ve proxy günlüğü bunu söyler.
- Kayıt ortaktır, paketler ortak değildir: bir sunucunun içerik eklentisinin bloğa çevirdiği bir durum, proxy'nin her
  Bedrock oyuncusu için özel bloktur; ama bir sunucunun paketi yalnızca kendi eklentisinin tanımladığı durumları çizer.
  Paketinde böyle bir durum olmayan sunucuda (başka bir sunucunun ItemsAdder'ı veya CraftEngine'inin blok koyduğu
  doğal dev mantar, 1 ile 7 arası yaşta şeker kamışı ya da 1. evrede fidan) Bedrock eksik doku küpünü ya da görünmez
  bir blok gösterir; Java ise sade bloğu gösterir. Bir ağın sunucularını aynı özel blok durumlarında tutun;
  anlaşamıyorlarsa proxy'de `bedrock.custom-blocks: false` yapın.
- Geyser blokları açılışta kaydeder. twilight-proxy proxy'nin eklenti yükleme aşamasında abone olur; böylece
  Geyser'ı diğer eklentileri etkinleştirmeden önce başlatan BungeeCord türevlerinde (FlameCord) de çalışır. Blokları değiştiren bir derlemeden sonra günlük ve yöneticiler yeniden
  başlatmaları için bilgilendirilir (`restart-for-item-changes` ve twilight-proxy'nin `item-mappings.restart`
  ayarı geçerlidir).
- Özel bloklar nota bloğu, mantar bloğu, tuzak teli, kaktüs, şeker kamışı, meşe fidanı ve meşe yaprağı kullanabilir;
  chorus bitkileri ve diğer multipart modeller `generation.multipart-blocks` ister. Dönüştürülmeyenler: diğer vanilla
  bloklar (kapılar, tuzak kapıları, merdivenler, basamaklar, örsler ve basınç plakaları); CraftEngine dışındaki içerik eklentilerinin blok ışığı. Animasyonlu blok dokuları flipbook olarak oynar
  (bkz. [Animasyonlu dokular](#animasyonlu-dokular)). Bedrock'un blok sınırlarını aşan şekiller (Java'dan her yanda 2 piksel daha az) içeri çekilir.

Derleme raporu bunları sayar (`custom_blocks`, `block_items`); sunucu veya proxy günlüğü "Registered N
custom block(s) for Bedrock players" ve "N custom item(s) show their block in 3D" yazar.

#### Yeniden başlatmadan içerik

Geyser özel eşyaları, blokları, oyuncu kafalarını ve varlıkları açılışta kaydeder; bu yüzden yenileri normalde yeniden başlatma
gerektirir. Bazı Geyser derlemeleri eklentilere içerik yenilemesi sunar (`GeyserApi#refreshCustomContent()`); resmî Geyser derlemeleri
sunmaz. Çalışan Geyser bunu sunuyorsa Twilight; eşya, blok, kafa, varlık modeli, mob görünümü veya trident mermisi değiştiren bir
dağıtımdan sonra onu kendiliğinden kullanır; sunucuda da twilight-proxy'de de (`item-mappings.runtime-refresh`,
`item-mappings.runtime-refresh-players`):

- Sonradan katılan Bedrock oyuncuları yeni içeriği alır. Bağlı oyuncular yeniden bağlanana kadar katıldıkları içeriği kullanır;
  onlar için değişen bir model bu sırada eşya görüntülerinden çizilir.
- Yenileme başarısız olursa veya beş dakikadan uzun sürerse Geyser eski içeriği korur ve Twilight, yenileme yokmuş gibi yeniden
  başlatma ister.
- Proxy'de birkaç saniye içindeki değişiklikler tek yenileme kullanır.
- `/twilight diagnose` ve `/twilightproxy diagnose`, `Runtime content refresh` satırını gösterir: sunulmuyor, kapalı, hazır, sürüyor
  veya son sonuç.

Bu yöntemi içeren bir Geyser resmî bir Geyser derlemesi değildir; Twilight böyle bir derleme dağıtmaz veya önermez.

<a id="varlık-modelleri-deneysel"></a>

#### Varlık modelleri

Twilight, uyumlu ModelEngine planlarını ve BetterModel modellerini paket derlenirken animasyonlu Bedrock
varlıklarına dönüştürür. Her model tek bir doku atlası kullanır ve animasyonlarını istemcide oynatır.
Twilight; animasyon, kemik görünürlüğü, renk, hasar parlaması, ölçek, çarpışma kutusu boyutu ve baş ya da gövde
dönüşü değişikliklerini gönderir. Java kemik rengini dokuyla çarpar, Bedrock ise rengi dokuya karıştırır.

| `models.render` | Davranış |
|---|---|
| `auto` | Yeni kurulumların varsayılanı. Dönüşüm ve çalışma zamanı denetimleri başarılıysa varlık modunu kullanır. Görüntü moduna geçen modelleri derleme özetinde bildirir. |
| `entity` | `auto` ile aynı çizim kurallarını kullanır. Derleme sırasında görüntü modunda kalan modelleri uyarı olarak bildirir. |
| `display` | Modelleri eşya görüntüsü köprüsü üzerinden çizer. Yükseltmede anahtarın eksik olduğu eski yapılandırmalara bu değer eklenir. |

Twilight mevcut değeri korur. Varlık modu Geyser 2.11.3 veya üstünü gerektirir. Yerel Geyser kullanıyorsanız
sunucuyu yeniden başlatmadan önce paketi derleyip yayımlayın. Geyser, özel eşya tanımlarında olduğu gibi yeni
veya değişen model tanımlarını yayımlanmış paketten açılışta kaydeder. `geyser.restart-for-item-changes: when-empty`
ikisini de kapsar. Modu değiştirirken veya görüntü sözleşmesi v3'e yükseltirken paketi yeniden derleyin.

Bedrock oturumu, yalnızca yüklediği pakette eşleşen model varsa modeli varlık olarak alır. Twilight, varlığı
kullanabildiği oturumlarda o modelin kemik görüntülerini bastırır. Sunucu değiştirdikten sonra önceki arka
ucun paketini kullanmaya devam eden oturum, yeniden bağlanıp veya aktarılıp hedef paketi yükleyene kadar
modelleri görüntü modunda görebilir.

##### Sağlayıcılar ve görüntü moduna geçiş

- **ModelEngine R4.1.0 - R4.2.0.** Bedrock'ta kemik görüntülerine, yalnızca paketlerle gönderilen pivotlara ve temel
  varlığa yapılan saldırılar ve sağ tıklamalar, yeniden başlatmada geri yüklenen modeller dahil varlık ve
  görüntü modlarında ModelEngine'in çarpışma kutusuna ulaşır. Velocity veya BungeeCord üzerinde twilight-proxy
  kullanıldığında proxy ve arka uç yönlendirme desteğini karşılıklı bildirir, eski sürümler çalışmaya devam
  eder. ModelEngine modeli kaldırana kadar ölüm animasyonu oynayabilir. Twilight,
  yalnızca Blockbench'in göz simgesiyle gizlenen grupları çizmek dahil ModelEngine'in görünürlük davranışını
  izler. Folia'da model keşfi ve takibi, varlık ve bölge zamanlayıcılarını kullanır.
- **BetterModel 3.3.x ve 3.4.x.** Twilight, model takipçisinin temel varlığını kullanır ve takipçinin kemik
  görünürlüğünü, animasyonunu ve ölçeğini izler. Taşıyıcısı olmayan modeller ve birden fazla takipçisi olan
  varlıklar görüntü modunu kullanır. Yeniden yükleme etkin modelleri tekrar bulur.
- Eşya kemikleri, oyuncu uzuvları, ek çarpışma kutuları, segmentler, IK ve fizik kemikleri, ağ geometrisi ve
  ifade içeren animasyon kareleri görüntü modunu gerektirebilir. Geometri, doku ve özellik sınırları da
  geçerlidir. Atlasın bir kenarı en fazla 4.096 piksel, özellik sayısı en fazla 32 olabilir. Yolcu koltuğu işaretleri
  üstveri olarak saklanır. Birden fazla etkin model veya elle yönetilen bir animatör de çalışma sırasında
  görüntü moduna geçişe yol açabilir.
- `inverse-kinematics`: modelde, eklentisinin çalışırken çözdüğü bir IK zinciri var (BetterModel, ModelEngine R4.2.0
  veya üstü). Bedrock bunu çözemediği için model, doğru pozuyla görüntü modunda gösterilir. BetterModel modelleri
  derleme özetinde listelenir; ModelEngine için neden konsolda ve `/twilight diagnose` çıktısında görünür.

##### Proxy kurulumu

Velocity veya BungeeCord üzerinde twilight-proxy ve Geyser çalıştırın. Arka uçlarda `models.render: auto`
veya `entity`, proxy yapılandırmasında `bedrock.entity-models: true` kullanın. Önce arka uç paketlerini
yayımlayın, sonra Geyser'ın tanımları kaydetmesi için proxy'yi yeniden başlatın. `item-mappings.restart: when-empty`
bu değişiklikleri kapsar. Arka uçlar imzalı model güncellemeleri gönderir. Proxy her arka ucun durumunu ayrı
tutar ve sunucu değişiminde önceki arka ucun model varlıklarını temizler.

##### Tanılama çıktısını okuma

`/twilight diagnose`, varlık modeli bölümüne ModelEngine ve BetterModel için birer `Model provider` satırıyla başlar: `not installed`, `disabled`, `<version>: attached`, `<version>: attached (incomplete, missing ActiveModel.getScale)` (yalnızca ModelEngine) veya `<version>: API not reachable (<missing class or method>); its models stay in display mode`. Eksik ve erişilemeyen API durumları birer kez uyarı olarak da günlüğe yazılır.

`expression-keyframes` gibi dönüşüm nedenleri için derleme özetine veya `build-report.json` dosyasına bakın.
`/twilight diagnose` çıktısında `not-converted` bu rapora işaret eder. `ambiguous-model-source` birden fazla
eşleşen model kaynağı bulunduğunu, `no-bedrock-definition` Geyser'da kayıtlı tanım bulunmadığını,
`model-pack-pending-or-changed` ise yayımlanan paketle etkin tanımın henüz eşleşmediğini gösterir. Paket
yayımını kontrol edin ve yeni tanımlar bekliyorsa Geyser'ın çalıştığı sunucuyu veya proxy'yi yeniden başlatın.

`/twilightproxy diagnose` çıktısında kayıtlı tanım sayısını arka uç paketlerinden bilinen tanım sayısıyla
karşılaştırın. `proxy-not-restarted` Geyser'ın model tanımları olmadan açıldığını, `needs-restart` proxy'nin
modeli bildiğini ancak Geyser'ın henüz kaydetmediğini gösterir. `unknown-model`, proxy'nin güncel kataloğunda
eşleşen tanım bulunmadığını belirtir. Arka ucun yayımladığı paketi kontrol edin. Durum satırlarında işaretlenen modeller,
Bedrock oyuncularına gösterilen varlıklar, kaldırılan kemik görüntüleri ve mesaj sayaçları bulunur.
İşaretlenen modeller birer adaydır. Her oyuncunun ne göreceğini etkin oturum paketi belirler.

#### Animasyonlu dokular

Java'da `animation` nesnesi olan bir `.png.mcmeta` dosyasına sahip doku animasyon oynar. Twilight bunu Java'nın
sprite yükleyicisi gibi okur: kare boyutu (`width`/`height`; yoksa kareler görüntünün kısa kenarı kadar karedir,
kare olmayan kareler de çalışır), kare sırası ve tekrarları (`frames`), kare başına süre (`frametime` ve bir
karenin `time` değeri) ve `interpolate`. Görüntünün dışını gösteren veya süresi birin altında olan kare Java'daki
gibi atlanır; kare boyutu görüntüyü bölmüyorsa Java eksik dokusunu çizer, Twilight da öyle yapar (bildirimle).
`animation` nesnesi olmayan doku, görüntü ne kadar uzun olursa olsun düz bir dokudur.

| Nerede | Bedrock'ta nasıl oynar |
|---|---|
| Özel bloklar (nota, mantar ve tuzak teli durumlarıyla çizilen ItemsAdder, CraftEngine, Nexo ve Oraxen blokları) | Bir Bedrock flipbook'u (`textures/flipbook_textures.json` ve karelerin şeridi). Yazarın sırası ve süreleri ortak tik biriminde tek bir kare listesine dönüşür. `interpolate` olan ve kare süreleri eşit bir doku Bedrock'un kendi harmanlamasını kullanır; Bedrock'un harmanlayamadığı ara geçiş (eşit olmayan kare süreleri, bir blok modelinde birden çok ara geçişli doku) en yakın kareyi gösterir ve bir bildirim söyler. Animasyonlu dokunun yalnızca kare olmayan bir parçasını gösteren küp yüzü ilk karesinde kalır (Bedrock flipbook'ları kare kareler ister). |
| Elde tutulan eşyalar (birinci ve üçüncü şahıs, baş) | Bir çizim denetleyicisi doku durumlarından birini zamana göre seçer. Animasyonlu dokulu düz bir eşya, elde tutulan modeli oynayabilsin diye (özel görüntü dönüşümlü eşyalar gibi) bir attachable ile çizilir. |
| Eşya görüntüleri: mobilya, BetterModel ve ModelEngine kemikleri, gösterilen eşya ve bloklar | Her animasyonlu doku kendi görüntü sayfasını alır ve görüntü varlığının çizim denetleyicisi durumu zamana göre seçer. |
| Envanter, hızlı çubuk ve yaratıcı mod simgeleri, zırh katmanları, glifler | İlk kare. Bedrock eşya simgelerini oynatamaz. |

Varlık dokularında kare harmanlama yoktur; bu yüzden `interpolate` olan dokunun harmanlanmış kareleri ek durum olarak
üretilir. Her durum dokunun tam bir kopyası olduğundan sınırlar şunlardır: blok flipbook'u için 64 durum (ve en çok
8192 piksellik şerit), varlık dokusu için 32 durum ve 16 milyon piksel, en çok 1024 adımlık program, en çok 20
dakikalık birleşik döngü ve pakette 48 animasyonlu görüntü dokusu. Bir modelde birlikte oynayan dokular ortak
döngülerinde oynatılır; bir birleşim sığmazsa en yavaş doku ilk karesinde kalır ve bir bildirim onu adıyla söyler.
Animasyon derlemeyi asla başarısız kılmaz, sıkı modda da.

Paket boyutu animasyonun bedelidir; bu yüzden `generation.animated-textures` ne kadarının dışa aktarılacağını seçer.
Eşit durum dokuları paylaşılır (içeriğiyle adlandırılır, böylece aynı durumlara sahip iki eşya tek dosya kullanır),
eşit durum dizileri daha uzun adımlara birleştirilir ve en çok 256 renkli durumlar indeksli PNG olarak saklanır.
358 animasyonlu eşyası olan gerçek bir ItemsAdder paketinde ölçüldü (animasyonsuz 36,4 MB): `full` 45,2 MB (bu
tasarruflardan önce 65,1 MB idi), `simple` 41,3 MB; Bedrock'un soğuk önbellekle dünyaya katılması `off` ile 69 sn,
`simple` ile 73 sn, `full` ile 82 sn sürdü (istemci başlatma ve paket indirme dahil; her biri bir ölçüm).

Java'nın animasyon saati geneldir; Bedrock varlık dokuları varlığın (eşyayı tutan oyuncu, mobilya) göründüğünden
beri geçen zamanı izler, bu yüzden farklı zamanlarda yerleştirilen iki mobilya farklı evrelerdedir.
#### Diğer Bedrock içerik araçlarıyla çakışmalar

Başka araçlar Twilight'ın gösterdiğini gösterebilir ya da aynı Geyser'a kendi paketlerini ve eşlemelerini
gönderebilir. Twilight başlangıçta (arka uç ve proxy) onları arar, başka bir aracın dosyalarına dokunmadan
çözebildiği durumları çözer, her bulguyu değiştiren ayarla birlikte bir kez günlüğe yazar ve her şeyi
`/twilight diagnose` ile (proxy'de `/twilightproxy diagnose`) listeler. Rapor ayrıca `reports/diagnostics.txt`
dosyasına kaydedilir. Bu araçlardan birinden geliyorsanız neyi kaldıracağınız için [geçiş
rehberine](docs/MIGRATION.md) bakın.

Twilight'ın okuduğu işaretler: sunucunun ya da proxy'nin eklentileri, Geyser'ın `extensions/` klasöründeki
uzantılar (her jar'ın `extension.yml` dosyasındaki `id` ve `name`), Geyser'ın `config.yml` dosyası ve
`custom_mappings/` ile `packs/` içindeki dosyalar. Başka araçların jar'larından hiçbir şey yüklenmez ve hiçbir
yere bir şey gönderilmez.

| Bulunan | Neden çakışır | Twilight varsayılan olarak ne yapar |
|---|---|---|
| GeyserModelEngineExtension (GeyserModelEngine ve GeyserUtils ile) | ModelEngine/BetterModel moblarını Bedrock varlıkları olarak çizer; Twilight'ın eşya görüntüsü köprüsü aynı modelleri çizer: oyuncular modelleri iki kez görebilir. Bir model için hiçbir şey çizmeyebilir de (ona göre dışa aktarılmamış model ya da desteklemediği ModelEngine sürümü); bu yüzden Twilight varsayılan olarak yol vermez | Twilight çizmeye devam eder ve her başlangıçta çözümle birlikte tek uyarı yazar: GeyserModelEngine'i, uzantısını ve GeyserUtils'i kaldırın ([geçiş rehberi](docs/MIGRATION.md)) ya da modelleri ona bırakmak için `model-bones: other` yapın (Twilight o zaman kemik göstermez ve derlemez); `model-bones: twilight` "Twilight çizer" seçiminin açık halidir (kaldırma ipucu olmayan uyarı) |
| Uzantısı ya da GeyserUtils olmayan GeyserModelEngine eklentisi | Hiçbir şey çizmez | Uyarı; Twilight kemikleri göstermeye devam eder |
| GeyserDisplayEntity, ScaffoldingExtension | Geyser `item_display` için tek çevirmene izin verir; önce yüklenen kazanır | Twilight'ın görüntü köprüsü kapalı kalır (`display-entities: twilight` yine de kaydettirir, uyarıyla) |
| CraftEngine'in Geyser uzantısı (`craft-engine-geyser-extension`, CraftEngine 26.11 derleme 1130) | CraftEngine içeriğini de dönüştürür ve ortak Java menü/yazı yerleşimini yönetir | Kullanılabilir veriyle `craftengine-extension: auto` uzantının içeriğini ve yerleşimi ona bırakır; veri yoksa Twilight dönüştürmeye devam eder |
| `custom_mappings/` içinde Twilight ile aynı Java eşyayı (özel model verisi ya da eşya modeli) eşleyen dosyalar (java2bedrock.sh, Rainbow, elle yazılmış) | Geyser önce okuduğu eşlemeyi tutar (ad sırası) ve ötekini atar; oyuncular öteki aracın eşyasını alabilir | Dosya başına bir kez uyarı (ilk `max-notices`, sonra tek özet satırı); `foreign-mappings: retire` onları `retired/` içine taşır |
| `packs/` içinde Twilight'ın paket kimliğini taşıyan paket | Bedrock ikisini tek paket sayar | Uyarı |
| BedrockBundler, Rainbow eklentileri | İkinci bir paket gönderici | Uyarı |
| Geyser'ın `config.yml` dosyasında `enable-custom-content: false` | Özel eşyalar ve bloklar Bedrock'a ulaşmaz | Raporda uyarı |
| Arka uçta ve proxy'de Geyser, ikisi de görüntü gösteriyor | İki Geyser | Yalnızca bilgi |
| Küçük sürümü farklı Twilight ve twilight-proxy | Yeni özellikler yalnızca bir tarafta çalışabilir | Uyarı (arka uç proxy'nin sürümünü yetenek mesajından öğrenir) |

Rapor ayrıca her çalışma zamanı katmanı için (eşya görüntüsü köprüsü, model kemikleri, çeviriler, metin düzeni,
özel biyomlar, giyilen elytra'lar, binici adları, yükleme koruması, özel bloklar, ağ katmanı, paket sunucusu,
proxy paket paylaşımı) çalışıp çalışmadığını ve çalışmıyorsa nedenini listeler: bu sunucuda Geyser yok, bir
seçenek kapalı, bu Geyser sürümünde bir API yok ya da özelliği başka bir uzantı üstleniyor. Floodgate,
ViaVersion/ViaBackwards/ViaRewind, Folia ile Purpur, Leaf ve Pufferfish fork'larını da not eder.

##### `integrations.conflicts`

Aynı anahtarlar `plugins/twilight-proxy/config.yml` içindedir. Bölüm isteğe bağlıdır; eksik anahtarlar
varsayılanlarını korur. Model ve görüntü kararları başlangıçta verilir (uygulamak için yeniden başlatın);
`/twilight reload` ayarları sonraki denetim için yeniden okur.

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `mode` | `auto` | `auto` algılar ve çözer; `off` algılama yapmaz (`diagnose` katman raporu yine çalışır) |
| `model-bones` | `auto` | ModelEngine/BetterModel modellerini kim gösterir: `auto` (Twilight çizmeye devam eder; GeyserModelEngine uzantısı kuruluysa uyarır), `twilight` (aynısı, açık seçim olarak: uyarıda kaldırma ipucu yoktur), `other` (Twilight hiç çizmez; GeyserModelEngine kullanıcıları için) |
| `display-entities` | `auto` | Geyser'ın eşya ve blok görüntü varlıklarını kim kaydeder: `auto` (GeyserDisplayEntity ya da ScaffoldingExtension kuruluysa Twilight kapalı kalır), `twilight`, `other` |
| `craftengine-extension` | `auto` | `auto` uzantının kullanılabilir verisi varsa ona bırakır; `twilight` CraftEngine'i her zaman dönüştürür; `other` veri olmasa bile eşyalarını ve menü/yazı yerleşimini uzantıya bırakır |
| `foreign-mappings` | `report` | Diğer araçların çakışan eşleme dosyaları: `report` (günlüğe yaz, değiştirme), `retire` (Geyser okumadan önce `retired/<zaman>/` içine taşı, asla silme), `off` |
| `max-notices` | `10` | Denetim başına çakışma bildirimi sayısı (1-100); kalanı tek özet satırıdır |

`auto` için uzantıyı Geyser'ın `extensions/` klasörüne koyun ve CraftEngine'in `generate_bedrock_pack` iş akışı
adımıyla `craftengine.cedata` üretin. Twilight, uzantının dönüştürdüğü eşyaları (temel eşya ve eşya modeliyle
eşlenir), eşlediği blok durumlarını, mobilyaları ve görüntü varlıklarını ve ortak Java menü/yazı yerleşimini ona
bırakır. Twilight o zaman glif sayfaları, sandık/HUD ekran dosyaları veya yazı yerleşimi üretmez. Diğer
sağlayıcılar, datapack'ler, biyomlar, sesler, kafalar, varlık modelleri ve paket sunumu Twilight'ta kalır. Uzantı
yerleşimi üstlenirken Twilight diğer eklentilerin fontlarını ve menülerini yerleştirmez. Uzantı, CraftEngine'in
birleştirilmiş paketi dışındaki diğer sağlayıcı içeriklerini göstermeyebilir (`craftengine-extension-providers`, WARN).
Görüntüler uzantıdayken ModelEngine/BetterModel kemikleri için CraftEngine'de `bedrock.custom-entity.integrations`
açılmalıdır (`craftengine-extension-models`, WARN).

Aşağıdaki kimlikler bulguları adlandırır; günlük ve tanılama bu kimlikleri değil, ileti metinlerini yazdırır.
Veri yoksa uzantı hiçbir şey dönüştürmez: Twilight dönüştürmeye devam eder ve INFO `craftengine-extension-idle`
("CraftEngine's Geyser extension is installed but has no Bedrock data") yazar; uzantı metin görüntüsü varlıklarını
yönetmeye devam eder. Kullanılamayan veri WARN
`craftengine-extension-broken` üretir; Twilight dönüştürmeye devam eder. Veriyi yeniden üretip Geyser'ı yeniden
başlatın. `twilight` ile etkin uzantı WARN `craftengine-extension-both` üretir: yinelenen eşyalar, iki başlık/menü
yerleşimi ve çakışan arayüz ve font dosyaları beklenir. `other` ile kullanılabilir veri yoksa WARN
`craftengine-extension-missing`, CraftEngine içeriğinin Bedrock oyuncularına gösterilmediğini söyler; üretilmiş
veriyi kurun veya `auto` kullanın.

Geyser Velocity'deyse uzantıyı `plugins/Geyser-Velocity/extensions/` içine, veri kopyasını aynı Geyser
klasöründeki `extensions/craftengine/data/` içine koyun. twilight-proxy uzantının eşyalarını ve blok durumlarını
kayıtlarının dışında tutar, kendi yazı yerleşimini kapatır ve arka uçlara bildirir. Arka uçlar menü/yazı yerleşimi
olmadan derler (INFO `craftengine-extension-proxy`) ve karar değiştiğinde yeniden derler.

##### Tanılama

`/twilight diagnose` (takma ad `doctor`) ve `/twilightproxy diagnose`, platformu, her katmanı (kapalıysa nedeniyle),
geçerli çakışma ayarlarını ve her bulguyu yazdırır, aynı satırları `reports/diagnostics.txt` dosyasına
(proxy'de `plugins/twilight-proxy/reports/diagnostics.txt`) kaydeder.

Geyser'ın çalıştığı sunucuda ModelEngine etkileşim raporu, tıklama yönlendiricisinin kurulu olup olmadığını,
kapsam başına (yerel veya arka uç başına) bağlı kemik sayılarını, yönlendirilen ve doğrudan işlenen tıklamaların
sayılarını, her ret nedeninin sayacını ve en fazla son sekiz tıklama hedefini gösterir. Geyser proxy'deyse arka uç,
proxy'ye gönderdiği kemik bağlantılarını ve proxy'nin etkileşim desteği bildirip bildirmediğini raporlar.

Örnek (GeyserModelEngine kurulu ve başka bir aracın eşleme dosyası olan bir arka uç; Leaf 1.21.11, Geyser 2.12): günlük satırları aynıdır (yukarıdaki İngilizce örneğe bakın; ileti metinleri İngilizcedir). Çakışma yönetimi satırı `craftengine-extension=<ayar>` değerini de gösterir.

`model-bones: other` ile başlangıç günlüğü `Conflict resolved: GeyserModelEngine renders ModelEngine/BetterModel models on Bedrock (integrations.conflicts.model-bones: other): Twilight's item-display bridge leaves their bones to it ...` der ve tanılama katman satırı `[off] model bones (ModelEngine, BetterModel) - GeyserModelEngine renders them` olur; `foreign-mappings: retire` ile `Moved custom_mappings/geyser_mappings.json -> retired/<zaman>/custom_mappings/geyser_mappings.json: another tool's mapping file that overlapped Twilight's mappings.` yazar.

##### HUD eklentileri

Paper 26.3 ve Geyser 2.12.2 üzerinde aynı anda test edildi: CustomNameplates,
TAB, AuraSkills, Magic ve BetterHud; varsayılan ve düzenlenmiş yapılandırmalarla (daha uzun yazı, başka arka plan,
başka boss çubuğu rengi, Magic arayüzünün boss çubuğuna taşınması), `/nameplates reload`, `/tab reload`,
`/skills reload` ve sunucu yeniden başlatmalarıyla. Bu eklentiler için notlar:
- CustomFishing 2.3.29 kaynak paketiyle ve EcoItems 2026.50 ücretsiz sürümü eco 2026.50 ile Paper 26.3, Geyser 2.12.2 ve bir Bedrock istemcisinde test edildi: CustomFishing mini oyun başlık ve alt başlık çubukları Java'daki konumlarındaydı; yarışma mesajları, eşyalar ve pazar menüsü kontrol edildi. EcoItems eşya adlarını gösterdi; ücretsiz sürümünde dönüştürülecek özel doku yoktur. Bedrock fontunda bulunmayan emojiler, örneğin CustomFishing yarışma mesajlarındaki olta, eksik karakter kutusu olarak görünür.
- Magic sunucuda kaynak paketi tutmaz; oyunculara bir web adresi gönderir. 1.0.7'den beri Twilight bu adresteki paketi
  (ya da onun yerine `server.properties` ile gönderileni) `plugins/Twilight/cache/sent-packs/` içine indirir, her derlemede
  değişip değişmediğine bakar ve adrese ulaşılamadığında son kopyayı kullanır. Her yeni eşyada olduğu gibi ilk derlemeden
  sonra sunucuyu bir kez yeniden başlatın. İnternet erişimi olmayan bir sunucuda dosyayı `sources.additional` ayarına
  ekleyin; `sources.providers.magic: off` indirmeyi durdurur.
- Magic asa arayüzünü yalnızca paketine sahip olduğunu bildiği oyunculara gönderir. Twilight bunu Bedrock oyuncuları için
  girişlerinden birkaç saniye sonra Magic'e bildirir. Paketi `server.properties` ya da başka bir eklenti gönderiyorsa Java
  oyuncuları için Magic'in `config.yml` dosyasında `assume_resource_pack_downloaded: true` ayarlayın.
- `/magic load` sonrasında eklenen boss çubukları Bedrock oyuncularına görünmez; bu Twilight olmadan da olur (Magic
  ve Geyser davranışı). Magic arayüzünü sunucu başlamadan önce yapılandırmada ayarlayın.
- BetterHud'ın `config.yml` dosyasındaki `disable-to-bedrock-player` ayarı varsayılan olarak `true` değerindedir; `false` ile Twilight HUD'u Bedrock'ta Java'daki konumlarında gösterir. Kaynaklar arasında BetterHud paketiyle Twilight paketini yeniden derleyin; Twilight ayarı gerekmez. Twilight, kodlanmış yükselimli glifleri gerçek yükselim ve konumlarıyla derlemek için çekirdek yazı shader'ını Minecraft 26.2 dosya adı dahil okur ve HUD panelleri ekler. Her ekran konumu kendi gizli boss çubuğunu kullanır, üst üste gelen glifler Java sırasındaki ayrı katmanları kullanır ve satırın kalanı normal yerleşimi korur.
  Bedrock'un sekiz boss çubuğu diğer çubuklarla paylaşılır: diğer eklentilerin çubukları yerlerini korur ve tamamı sığmayan HUD parçaları bu çubuklar gösterilirken çıkarılır. BetterHud'ın HUD'u Java'da başka bir eklentinin satırıyla çakıştığında (pusulası CustomNameplates'in bilgi satırının üstünde), Bedrock'ta da aynı şekilde çakışır. BetterHud'ın `merge-boss-bar: true` ayarı başka bir eklentinin boss çubuğu adını BetterHud'ın kendi fontuyla çizer; bu yüzden görsellerden oluşan bir ad (CustomNameplates) görsellerini kaybeder; ikisini birlikte kullanıyorsanız `false` yapın. BetterHud'ın varsayılanıyla bu eklentiler için hiçbir şey değişmez.
- Bedrock, içinde kendi piksel fontunda bulunmayan bir sembol olan satırın tamamını daha ince ve küçük ikinci fontuyla çizebilir; AuraSkills'in varsayılan aksiyon çubuğu bu yüzden Java'dakinden küçük görünür. Eklentinin metninde yalnızca bilinen semboller kullanılırsa yazı normal boyutta kalır.

Sunucunun Java komut satırındaki `-Dtwilight.textDump=<dosya>`, destek bildirimi için Twilight'ın yerleştirdiği yazı
paketlerini (önce ve sonra) kaydeder; sonra kaldırın.

##### Özel üç dişli mızraklar

Geyser-Spigot arka ucunda ve twilight-proxy'de Java sunucusu Geyser özel mızrağı tutan bir Bedrock oyuncusu için Riptide dönüşünü başlattığında Twilight bakış yönünde tick başına 0,75 x (1 + seviye) blokluk fırlatma gönderir. Vanilla `minecraft:trident` istemcinin kendisi tarafından fırlatıldığı için değiştirilmez. Geyser 2.12.2 üzerinde, `generation.held-weapons` açıkken de kapalıyken de bir Bedrock oyuncusu yağmurda Riptide III büyülü özel mızrağı doldurdu ve vanilla mızraktakine yakın bir mesafeye fırlatıldı; Riptide'sız özel mızraklar Java'daki gibi fırlatılır. Ayar veya yeniden derleme gerekmez.

#### Paket sunucusu

Geyser bir paketi normalde oyun bağlantısının içinde, küçük parçalar hâlinde gönderir; bu büyük paketlerde
zaman alır. ItemsAdder'ın veya CraftEngine'in self-host özelliği gibi paket sunucusu da paketleri Geyser'ı
çalıştıran sunucunun bir TCP portundan HTTP ile sunar: Bedrock onları doğrudan, çok daha hızlı indirir.
Onlardan farklı olarak herkese açık bir indirme değildir: bir paket yalnızca o anda Geyser üzerinden bağlanan
bir Bedrock oyuncusu için üretilmiş bir bağlantıyla alınabilir.

Geyser nerede çalışıyorsa orada açın: tek sunucuda Twilight'ın `config.yml` dosyasında (arka uçta
Geyser-Spigot) veya Geyser proxy'deyse twilight-proxy'nin `config.yml` dosyasında.

```yaml
pack-host:
  enabled: true
  port: 8163
```

1. `enabled: true` yapın, boş bir TCP `port` seçin ve güvenlik duvarında açın (UDP değil, TCP).
2. Yeniden başlatın. Konsol `Bedrock pack host listening on 0.0.0.0/0.0.0.0:8163` gösterir.
3. Bir Bedrock oyuncusu kendisi için yeni olan bir paketi indirdiğinde konsol, her paket sürümü için bir kez
   `Bedrock pack host: first download of pack <kimlik> (<boyut> KiB) served to <adres>` ve her on dakikada
   indirme sayısını gösterir.

##### Nasıl çalışır

1. Bir Bedrock oyuncusu Geyser'a bağlanır. Diğer bütün eklentiler paketlerini ekledikten sonra sunucu,
   Geyser'ın bir dosyadan göndereceği her paketi (Twilight'ınki, Geyser'ın kendi tümleşik paketi ve Geyser'ın
   `packs/` klasöründeki ya da oturum için kaydedilen diğer paketler) bunun yerine bir bağlantıyla duyurur:
   `http://<adres>:<port>/twilight/<belirteç>/<paket kimliği>.zip`.
2. Belirteç yalnızca bu oturum için üretilmiş 256 rastgele bittir. Bağlantı `link-minutes` boyunca,
   `downloads-per-link` indirme için ve (varsayılan olarak) yalnızca oyuncunun Geyser'a bağlandığı IP
   adresinden çalışır.
3. Bedrock paketi bağlantıdan indirir. Zaten sahip olduğu paketleri (aynı UUID ve sürüm) korur; bu yüzden geri
   gelen bir oyuncu hiçbir şey indirmez.
4. İndirme başarısız olursa (port kapalı, yanlış adres, reddedilen bağlantı) Bedrock paketi Geyser'dan ister ve
   Geyser onu eskisi gibi oyun bağlantısında gönderir. Katılmak asla bu sunucuya bağlı değildir.

Sunucu her paketin SHA-256 ile adlandırılmış bir kopyasını (`pack-host/<sha256>.zip`) Geyser'ın duyurduğu
karmayla denetleyerek sunar; böylece bir indirme sırasında yeniden derlenen bir paket indirmenin altında
değişmez. Paket seçenekleri (öncelik, alt paketler) ve içerik anahtarları korunur. Paketler ya hep birlikte
sunulur ya da istemci hepsi için Geyser'a döner: Bedrock bağlantıları ve oyun içi paketleri karıştırmaz.

##### Ayarlar

| Anahtar | Varsayılan | Anlamı |
|---|---|---|
| `enabled` | `false` | Paket sunucusunu çalıştırır |
| `port` | `8163` | Dinlenecek TCP portu (1-65535) |
| `bind-address` | `""` | Boş = bütün arayüzler; aksi hâlde bu makinenin bir IP adresi |
| `public-address` | `auto` | Bağlantılardaki sunucu. `auto` = oyuncunun katılmak için yazdığı adres (`play.example.com`), `port` ile. Ya da sabit bir alan adı / IP veya bir ters proxy ya da TLS sonlandırıcı porta yönlendiriyorsa `http(s)://sunucu[:port]` |
| `public-port` | `0` | Dış port farklıysa (port yönlendirme, NAT) bağlantılardaki port; 0 = `port` |
| `require-player-address` | `true` | Bağlantıyı oyuncunun Geyser'a bağlandığı adrese bağlar. İndirme isteğinin farklı bir adresten gelebildiği NAT veya NetherNet kurulumlarında `false` yapın. Bağlantı kısa ömürlü erişim belirtecini korur. |
| `link-minutes` | `10` | Bir bağlantının ne kadar süre çalıştığı (1-120) |
| `downloads-per-link` | `3` | Bir bağlantının izin verdiği indirme sayısı (1-20); reddedilen bir aralık veya `HEAD` isteği sayılmaz |
| `max-connections` | `64` | Toplam açık bağlantı (1-4096) |
| `max-connections-per-address` | `4` | IP adresi başına açık bağlantı (IPv6: /64 ağı başına) (1-64) |
| `trusted-proxies` | `[]` | `X-Forwarded-For` başlığına güvenilen ters proxy'lerin IP adresleri, ör. `[127.0.0.1]` |

##### Ağ düzenleri

| Düzen | Ayarlar |
|---|---|
| Oyuncular bu makineye ulaşan bir alan adı veya IP ile katılıyor | Varsayılanlar (`public-address: auto`) |
| TCP portu başka bir dış porta yönlendiriliyor | `public-port: <dış port>` |
| Oyuncular bu makineye ulaşmayan bir adresle katılıyor (yük dengeleyici, ayrık DNS) | `public-address: packs.example.com` (gerekirse `public-port`) |
| Aynı makinede bir ters proxy (nginx, Caddy) üzerinden HTTPS | `public-address: https://packs.example.com`, `trusted-proxies: [127.0.0.1]`, `bind-address: 127.0.0.1`; proxy `/twilight/` yolunu porta yönlendirir ve `X-Forwarded-For` ayarlar |
| PROXY protokolü olmayan UDP önyüzü (TCPShield, playit.gg, bir DDoS filtresi) | Geyser oyuncunun değil önyüzün adresini görür: önyüz destekliyorsa Geyser'ın `use-proxy-protocol` ayarını açın, aksi hâlde `require-player-address: false` (bağlantılar gizli, tek oturumluk ve kısa ömürlü kalır) |

Windows için Bedrock düz `http://` bağlantılarla proxy'de ve bir arka uçta test edildi. Bir platform düz HTTP'yi
reddederse oyuncuları Geyser'ın aktarımına döner; portu HTTPS üzerinden sunmak (`public-address: https://...`)
bunu önler.

##### Bir bağlantı çalışmadığında

Bir istemci bağlantısı olan bir paketi Geyser'dan istediğinde sunucu o oyuncunun adresini hatırlar ve ona 30
dakika boyunca bağlantı vermez; böylece sonraki katılışları çalışamayacak bir indirmeyi beklemez. Günlük
nedenini adres başına bir kez yazar:

| Günlük | Anlamı |
|---|---|
| `its link never reached the host` | İstemci bağlantıyı açamadı: port kapalı veya filtreli, yanlış `public-address` veya düz HTTP'yi reddeden bir istemci. Bu art arda beş oyuncuda olur ve 30 dakikadır kimse indirmediyse bir uyarı portu denetlemenizi ister |
| `its link was used from <adres>` | İstek oyun bağlantısından farklı bir adresten geldi (arada NAT veya bir proxy): `trusted-proxies` ayarlayın veya `require-player-address: false` |
| `its download did not finish` | İstemci indirmeye başladı ama sonunda Geyser'ı kullandı |

Bir indirmeden sonra sunucu bağlantıyı istemci kapatana kadar açık tutar (en az 15 saniye artı paketin 128
KiB/s ile süresi, en fazla on dakika). Antivirüs web kalkanları indirmeleri tarar ve sonra iletir; daha erken
kapatmak testlerde büyük paketleri yarıda kestirdi.

##### Neler reddedilir

Geçerli bir bağlantı dışındaki her istek aynı boş `404` yanıtını alır: bilinmeyen veya süresi dolmuş
belirteçler, tükenmiş ya da başka bir adresten kullanılan bir belirteç, yanlış bir paket kimliği, yollar ve
sorgu dizgeleri. Yalnızca en fazla 8 KiB'lik istek başlığına sahip `GET` ve `HEAD` okunur; bunu beş saniye
içinde göndermeyen bir bağlantı kapatılır. Her adres dakikada 60 istek yapabilir; on dakikada reddedilen 20
istek adresi 15 dakika engeller. Bir indirme 30 saniyelik bir süreden sonra en az 64 KiB/s hızı korumalıdır.
Bağlantılar toplamda ve adres başına sınırlıdır ve istek başına hiçbir şey günlüğe yazılmaz.

#### Güncellemeler

Twilight veya twilight-proxy'deki her değişiklik yeni bir sürüm olarak yayımlanır; yayımlanmış bir sürümün
JAR dosyası asla değiştirilmez. Sürümler [GitHub](https://github.com/siberanka/twilight/releases) üzerinde
yayımlanır ve aynı dosyalar ile `SHA256SUMS` ile [GitLab](https://gitlab.com/siberanka/twilight/-/releases)
üzerine yansıtılır. Twilight ve twilight-proxy aynı sürüm numarasını paylaşır ve birlikte yayımlanır; bir ağda
ikisini birlikte güncelleyin.

`update-check.enabled` açıkken (varsayılan) her eklenti, açılıştan yaklaşık 20 saniye sonra ve ardından her
altı saatte bir herkese açık sürüm listesini GitHub'dan, GitHub'a ulaşılamadığında veya reddettiğinde (istek
sınırı) GitLab'dan okur. Daha yeni bir sürüm konsola bir kez yazılır:

```text
[Twilight] Twilight 1.0.0-beta.2 is available (this server runs 1.0.0-beta.1): https://github.com/siberanka/twilight/releases/tag/v1.0.0-beta.2
```

Güncelleme iznine sahip oyuncular aynı satırı tıklanabilir bir bağlantıyla, katıldıklarında ve sürüm
bulunduğunda alır. Ön sürüm (örneğin bir beta) çalıştıran bir sunucu daha yeni ön sürümleri de öğrenir; kararlı
sürüm çalıştıran bir sunucu yalnızca kararlı sürümleri. Aşamalar alpha, pre, beta, rc, kararlı sürüm sırasını
izler. Önceki geliştirme derlemeleri 1.0.0-beta.1'i duyurmaz: onları bir kez elle güncelleyin. `/twilight status` ve `/twilightproxy` son denetimin sonucunu gösterir.

- Yalnızca `api.github.com` ve `gitlab.com` adreslerine HTTPS üzerinden, eklentiyi ve sürümünü belirten bir
  kullanıcı aracısıyla `GET` istekleri yapılır. Sunucu, oyuncuları veya yapılandırması hakkında hiçbir şey
  gönderilmez.
- Hiçbir şey indirilmez veya kurulmaz: JAR dosyasını değiştirmek yöneticinin kararı olarak kalır.
- Yanıttan yalnızca sürüm etiketleri okunur ve bağlantılar bunlardan oluşturulur; böylece yanıt konsola veya
  sohbete metin ya da bağlantı enjekte edemez. Yanıtlar 2 MiB, bağlantılar 5 sn ve istekler 10 sn ile
  sınırlıdır ve tek bir arka plan iş parçacığında çalışır.
- İnternet erişimi olmayan veya giden bağlantıları engelleyen bir sunucu tek bir satır yazar ("Could not check
  for Twilight updates (...)") ve sessizce yeniden dener. Denetimi `update-check.enabled: false` ile kapatın.
  Java, internete bir proxy üzerinden çıkan ağlar için bilinen `https.proxyHost`/`https.proxyPort` sistem
  özelliklerini dikkate alır.

#### Dosyalar ve klasörler

##### Arka uç: `plugins/Twilight/`

| Yol | İçerik |
|---|---|
| `config.yml` | Ayarlar ([başvuru](#yapılandırma-başvurusu-twilight)) |
| `config-backups/` | Twilight'ın güncellemeden veya onarmadan önceki `config.yml` kopyaları (en yeni on tane), çalışan son sürüm ve onarım döngülerini önleyen kayıt ([güncellenmesi ve onarılması](#dosyanın-güncellenmesi-ve-onarılması)) |
| `build/current/pack.zip` | Son derlenen Bedrock paketi |
| `build/current/custom_mappings/` | O derlemenin Geyser eşya ve blok eşlemeleri |
| `build/current/build-report.json` | Derlemenin sayıları, sorunları ve bildirimleri |
| `export/Twilight.mcpack` | Son başarılı paket, atomik olarak değiştirilir; proxy'ler ve diğer eklentiler için |
| `export/custom_mappings/twilight_*.json` | Dışa aktarılan pakete uyan Geyser eşlemeleri |
| `backups/geyser/<zaman>/` | `/twilight rollback` için Geyser anlık görüntüleri |
| `cache/vanilla/<sürüm>/` | Karma doğrulamalı Mojang istemci varlıkları |
| `logs/<işlem>-log-<zaman>.txt` | İşlem başına bir günlük (kaynaklar, parmak izi, sonuçlar) |
| `reports/content-report.json` | Son taramanın keşif raporu |
| `reports/menus.json` | Oyuncuların açtığı menüler ve Bedrock'un başlıklarını nasıl aldığı (`/twilight menus`) |
| `deployment.properties` | Twilight'ın Geyser klasöründe sahip olduğu dosyalar, karmalarıyla |
| `live-packs/` | Dağıtılan son üç paket; bir derlemeden sonra giren Bedrock oyuncularına sunulur (aksi hâlde Geyser açılışta yüklediği paketi göndermeye devam eder) |
| `pack-host/<sha256>.zip` | [Paket sunucusunun](#paket-sunucusu) sunduğu kopyalar; açılışta temizlenir, kullanılmayınca silinir |
| `displayed-items.txt` | Bu sunucunun görüntülerde gösterdiği eşyalar, bloklar ve kafalar (satır başına bir anahtar, en fazla 20000) |
| `player-heads.txt` | Bu sunucunun gösterdiği veya eklentilerinin adını verdiği oyuncu kafası skinleri (hash'ler) ve kullanıcı adları (en fazla 4096) |
| `player-skins.txt` | Katılan oyuncuların skin hash'leri ve her birinin en son görüldüğü zaman (en fazla 20000) |
| `cache/sent-packs/` | Magic'in oyunculara gönderdiği, web adresinden indirilen kaynak paketi |
| `cache/skins/` | Eşya görüntülerinde gösterilen kafaların Mojang'ın doku sunucusundan indirilen skinleri |
| `proxy-features.properties` | Bu sunucunun önündeki twilight-proxy'nin en son neyi gösterdiğini söylediği; 30 gün tekrarlanmazsa geçersizleşir |
| `reports/diagnostics.txt` | Son `/twilight diagnose` raporu |
| `retired/<zaman>/` | Twilight'ın Geyser klasöründen taşıdığı dosyalar (eski Twilight dosyaları ve `foreign-mappings: retire` ile diğer araçların çakışan eşleme dosyaları); geri almak için geri taşıyın |

Geyser klasöründe Twilight yalnızca `packs/twilight.zip`, `custom_mappings/twilight_*.json` ve
`locales/overrides/` öğelerinin sahibidir; başka hiçbir şeye dokunulmaz.

##### Paket girdileri (`pack.zip` içinde)

| Yol | İçerik |
|---|---|
| `manifest.json` | Kararlı bir UUID'ye ve içerikten türetilen bir sürüme sahip paket başlığı |
| `attachables/`, `models/entity/`, `animations/`, `render_controllers/`, `textures/` | Dönüştürülmüş eşyalar ve modeller |
| `font/glyph_XX.png` | Özel font görselleri ve takma adları için glif sayfaları |
| `ui/chest_screen.json`, `ui/hud_screen.json`, `ui/ui_common.json` | Sandık yerleşimi ve yazı katmanı etiketleri |
| `biomes/<ad>.client_biome.json`, `fogs/twilight_<ad>.json` | Özel biyom görünümleri için yeniden tanımlanmış Bedrock biyomları |
| `materials/ui3D.material` | Gizli ad etiketi kutusu (`ui.nametag-background`) |
| `textures/ui/twilight_boss_bar/` | Bir paketin yeniden çizdiği boss çubuğu sprite'ları; HUD bunları Java gibi çizer |
| `texts/*.lang` | Bedrock arayüz anahtarları için paket çevirileri |
| `sounds/sound_definitions.json`, `sounds/` | Dönüştürülmüş sesler |
| `twilight/*.json` | Twilight'ın çalışma zamanı köprüleri için tablolar (yazı yerleşimi, biyom yuvaları, görüntü çeşitleri); Bedrock bunları yok sayar |

##### Proxy: `plugins/twilight-proxy/`

| Yol | İçerik |
|---|---|
| `config.yml` | Ayarlar ([başvuru](#twilight-proxy-4)) |
| `config-backups/` | twilight-proxy'nin güncellemeden veya onarmadan önceki `config.yml` kopyaları, arka uçtaki gibi |
| `packs/` | `config.yml` içinde adı geçen paket dosyaları |
| `cache/<sunucu>.mcpack` | Arka uçlardaki Twilight'tan alınan paketler |
| `cache/link-<karma>.mcpack` (+ `.etag`) | İndirilen paketler |
| `cache/versions/<sha256>.mcpack` | Geyser'ın okuduğu her paket sürümünün kopyası; değiştirilen sürümler en uzun yeniden bağlanmadan sonra silinir |
| `pack-host/<sha256>.zip` | [Paket sunucusunun](#paket-sunucusu) sunduğu kopyalar; açılışta temizlenir, kullanılmayınca silinir |
| `plugins/Geyser-*/custom_mappings/twilight-proxy_item_mappings.json` | Proxy'deki Geyser için her sunucunun eşya eşlemeleri ([proxy'de eşya eşlemeleri](#proxyde-eşya-eşlemeleri)) |

#### Geliştirici API'si

##### Twilight (arka uç)

`com.siberanka.twilight.api.TwilightApi` Bukkit'in hizmet yöneticisine kaydedilir:

```java
TwilightApi twilight = Bukkit.getServicesManager().load(TwilightApi.class);
if (twilight != null && !twilight.isOperationRunning()) twilight.requestConvert();
```

| Yöntem | Açıklama |
|---|---|
| `boolean isOperationRunning()` | Bir tarama, derleme veya dağıtımın çalışıp çalışmadığı |
| `boolean requestScan()` | Bir tarama başlatır; başka bir işlem çalışırken false |
| `boolean requestConvert()` | Bir derleme başlatır (tarama, derleme, dışa aktarma, dağıtım) |
| `boolean requestDeploy()` | Son derlemeyi yeniden dağıtır |
| `Optional<ContentReport> lastContentReport()` | Son taramanın raporu |
| `Path dataDirectory()` | `plugins/Twilight`; dışa aktarılan paket `export/Twilight.mcpack` |

Olaylar (`com.siberanka.twilight.api.event` paketi, sunucu iş parçacığında tetiklenir):

| Olay | Veri |
|---|---|
| `TwilightScanCompleteEvent` | `report()`: kaynaklar, eşya tanımları, modeller, biyomlar |
| `TwilightBuildCompleteEvent` | `result()`: dönüştürülen eşyalar, glifler, sesler, sorunlar, paket SHA-256 |
| `TwilightDeployCompleteEvent` | `result()`: dağıtılan dosyalar, anlık görüntü, yeniden başlatma gerekip gerekmediği |
| `TwilightOperationFailedEvent` | `operation()`, `logFile()`, `failure()` |

##### twilight-proxy

`com.siberanka.twilight.proxy.api.TwilightProxyApi`, twilight-proxy etkinleştirildikten sonra kullanılabilir
(yumuşak bağımlılık olarak ekleyin):

```java
TwilightProxyApi packs = TwilightProxyApi.get();
packs.pack("survival").ifPresent(path -> { /* salt okunur .mcpack */ });
```

| Yöntem | Açıklama |
|---|---|
| `Optional<Path> pack(String server)` | Bir sunucunun denetlenmiş paketi |
| `Optional<String> packSha256(String server)` | Onun SHA-256 değeri (hex) |
| `boolean reload()` | Yapılandırmayı ve paketleri yeniden yükler |

#### Eklenti mesajı protokolü

Kanal `twilight:proxy`. Tüm değerler big-endian'dır; her mesaj bir HMAC-SHA256 etiketiyle biter.

| Alan | Boyut |
|---|---|
| Sihirli değer `TW` | 2 bayt |
| Sürüm (1) | 1 bayt |
| Tür: 1 duyuru, 2 istek, 3 parça, 4 yetenekler, 5 görülenler | 1 bayt |
| Gövde | aşağıya bakın |
| Önceki her şey üzerinden HMAC-SHA256 | 32 bayt |

| Tür | Yön | Gövde |
|---|---|---|
| Duyuru | arka uç → proxy | zaman (8), paket SHA-256 (32), boyut (8) |
| İstek | proxy → arka uç | zaman (8), rastgele nonce (16), istenen SHA-256 (32) |
| Parça | arka uç → proxy | istek nonce'u (16), sıra (4), toplam (4), uzunluk (2), veri (en fazla 30000) |
| Yetenekler | proxy → arka uç | zaman (8), bayraklar (4; 1 = eşya görüntülerini gösterir) |
| Görülenler | proxy → arka uç | zaman (8), sayı (2, en fazla 64), ardından eşya başına: uzunluk (2, en fazla 400), yazdırılabilir ASCII anahtar |

Anahtar `HMAC-SHA256(secret, "twilight-proxy-pack-v1")` değeridir. Zamanlar alıcının saatine göre 120 saniye
içinde olmalıdır; 30128 bayttan büyük mesajlar okunmadan atılır.

#### Güvenlik modeli

- **Önce gizli anahtar.** Paylaşılan bir gizli anahtar olmadan twilight-proxy paket istemez ve Twilight
  kanalda hiçbir şey duyurmaz veya yanıtlamaz.
- **Sahtelenemez, istemcilerce okunamaz.** Proxy `twilight:proxy` üzerindeki her mesajı iki yönde de
  tüketir: istemciler asla paket verisi almaz ve bir arka uca mesaj gönderemez. Mesajlar bir HMAC etiketi,
  bir zaman damgası ve (isteklerde) Twilight'ın yalnızca bir kez kabul ettiği bir nonce taşır; bu yüzden
  doğrudan bir arka uca bağlanan bir istemci bir isteği sahteleyemez veya yeniden oynatamaz.
- **Sınırlı iş.** Twilight aynı anda bir aktarıma hizmet eder, tick başına en fazla iki parça gönderir, aynı
  paketi yeniden göndermeden önce 30 saniye bekler (yeni bir derleme hemen gönderilir) ve oyuncu ayrıldığında veya paket değiştiğinde durur. Proxy bir
  aktarımı yalnızca kendi nonce'u için, sırayla, duyurulan boyut ve SHA-256 ile kabul eder, aynı anda en
  fazla dördünü yürütür, boşta kalanları 30 saniye sonra bırakır ve kısmi dosyaları siler.
- **Görüntü bildirimleri.** Yetenekler ve görülenler mesajları diğerleri gibi imzalıdır. Anahtarlar iki tarafta
  da katı bir kalıpla denetlenir; proxy her anahtarı sunucu başına bir kez bildirir ve sunucu başına en fazla
  20000 tutar, arka uç en fazla 20000 tutar ve yeniler için en fazla dakikada bir yeniden derler. Paketlerden
  okunan görüntü dizinleri sınırlıdır (16 MiB) ve kullanılmadan önce denetlenir (sıra numaraları, adlar, Java
  sınırlarındaki sonlu dönüşümler).
- **Denetlenen paketler.** Boyut sınırı, ZIP yapısı, kökteki `manifest.json` ve güvenli girdi adları Geyser
  bir paketi görmeden önce denetlenir. Yapılandırılmış dosya adları `packs/` dışına çıkamaz; bağlantılar
  kimlik bilgisi içermeyen http(s) olmalıdır.
- **Oyuncu başına sınırlı aktarım.** Bir Bedrock oyuncusu beş dakikada en fazla dört kez aktarılır; bekleyen
  bir hedef on dakika sonra sona erer.
- **Yazı yerleşimi sınırları.** 16384 karakterden uzun yazı veya 2^20 birimden geniş bir kaydırma
  yerleştirilmez (değişmeden gönderilir); böylece özel hazırlanmış yazı yerleşimi veya çıktısını sınırsız
  büyütemez.
- **Derlemeler.** Kaynak boyutları ve arşiv girdi sayıları sınırlıdır, sembolik bağlantılar reddedilir,
  vanilla indirmeleri karma ile doğrulanır ve dağıtım yalnızca Twilight'ın sahip olduğu dosyaları değiştirir.
- **Paket sunucusu.** Paketlere yalnızca Geyser üzerinden bağlanan bir Bedrock oturumu için üretilmiş
  bağlantılarla ulaşılır: 256 bitlik rastgele belirteçler, kısa ömür, sınırlı indirme, varsayılan olarak
  oyuncunun IP adresine bağlılık, her ret durumunda aynı boş 404, zaman sınırlı katı istek ayrıştırma, hız sınırları ve
  tahmin denemelerine geçici engeller ve Geyser'ın SHA-256 değeriyle denetlenen değişmez kopyalar. Reddedilen
  bir indirme Geyser'ın oyun içi aktarımına döner.
- **Proxy yeniden bağlanmaları.** Bir oyuncu Bedrock oturumuyla Java UUID'si üzerinden eşleştirilir; ad yalnızca
  Geyser'ın henüz bağlamadığı bir oturum için ve yalnızca o oturumun oynadığı adresten kullanılır; böylece
  çevrimdışı (offline-mode) ağlarda bir Bedrock oyuncusunun adını alan bir Java oyuncusu onun yeniden
  bağlanmalarını ne yönlendirebilir ne de tetikleyebilir. Aktarımlar yalnızca yapılandırılmış adresi veya düz bir
  alan adı ya da IP adresi olan bir katılma adresini içerir ve yalnızca oyuncunun kendi istemcisine ulaşır. Bir
  oyuncunun girişten sonra ileri gönderilmesi, her eklentinin yeniden denetlediği yeni bir bağlantı isteğidir;
  giriş, izin ve koruma eklentilerinin retleri dikkate alınır. Yeniden bağlanmalar oyuncu başına sınırlıdır.
- **Proxy eşya eşlemeleri.** Yalnızca imzalı `auto` paketlerdeki ve yöneticinin `packs/` içine koyduğu paket
  dosyalarındaki eşlemeler kullanılır, indirme bağlantılarındakiler asla. Yalnızca Geyser'ın belgelenmiş
  anahtarları tutulur; Java eşyaları, modeller, Bedrock kimlikleri (yalnızca `twilight:`) ve simgeler sıkı
  kalıplara uymalıdır, boyut ve sayılar sınırlıdır. İstemciler bunları ne gönderebilir ne değiştirebilir.
- **Bedrock ağı katmanı.** Yalnızca istemcilerin gönderdiklerini okur (dünya içinde sonlu değerler olarak
  denetlenen konumlar ve dönüşler) ve yalnızca sunucunun gönderdiği varlık güncellemelerini bekletir veya
  birleştirir; diğer her paket değişmeden ve sırasıyla geçer. Bağlantı başına durumu sınırlıdır (16384
  varlık, arama bütçesiyle tur başına 256 görüş çizgisi sınaması, sınırlı bir iş kuyruğu) ve bağlantının
  iş parçacığına bağlıdır; bir istemci yalnızca kendi gördüğünü değiştirebilir ve hızlı dönmek tik başına
  en fazla bir yeniden göstermeyi tetikler. Herhangi bir hata bağlantıyı düz bir geçişe çevirir.
- **Güncelleme denetimi.** GitHub ve GitLab'a, sunucu hakkında hiçbir şey göndermeyen salt okunur HTTPS
  istekleri; yanıttan yalnızca sürüm etiketleri kullanılır, hiçbir şey indirilmez veya kurulmaz ve denetim
  kapatılabilir ([güncellemeler](#güncellemeler)).

#### Sorun giderme

| Belirti | Denetim |
|---|---|
| Bedrock oyuncuları her ModelEngine ya da BetterModel modelini iki kez görüyor | GeyserModelEngine ve Twilight ikisi de çiziyor: `/twilight diagnose`. GeyserModelEngine'i, uzantısını ve GeyserUtils'i kaldırın ([geçiş rehberi](docs/MIGRATION.md)) ya da modelleri ona bırakmak için `integrations.conflicts.model-bones: other` yapın ([çakışmalar](#diğer-bedrock-içerik-araçlarıyla-çakışmalar)) |
| Twilight derlemiş olsa da mobilya ya da model kemikleri görünmüyor | `/twilight diagnose` "item-display bridge: off" ve nedenini gösterir: başka bir görüntü uzantısı (GeyserDisplayEntity, ScaffoldingExtension) ya da `display-entities: other` |
| CraftEngine içeriği veya diğer sağlayıcıların görüntüleri eksik ya da menüler çakışıyor | `/twilight diagnose` içindeki CraftEngine uzantısı bulgularını, veriyi ve yukarıdaki sahiplik seçeneklerini denetleyin |
| Bazı özel eşyalar başka bir aracın simgesini gösteriyor | java2bedrock.sh, Rainbow ya da elle yazılmış eşleme dosyaları aynı eşyayı eşliyor: günlük ve `/twilight diagnose` onları adıyla söyler ([geçiş rehberi](docs/MIGRATION.md)) |
| Bedrock oyuncuları paket almıyor | `/twilight status`; `plugins/Twilight/logs/`; `geyser.send-pack-to-bedrock` |
| Geyser açılışta kapanıyor; Bedrock oyuncuları katılamıyor | Geyser 2.12.2 açılışta `client.discovery.minecraft-services.net` ve `authorization.franchise.minecraft-services.net` adreslerine ihtiyaç duyar. Güvenlik duvarı veya JVM hosts dosyası bunları engellerse Geyser kapanır; bu Geyser'ın kendi gereksinimidir |
| "Restart the server to activate changed custom items, blocks or player heads" | Geyser bunları açılışta kaydeder; bir kez yeniden başlatın. Diğer değişiklikler Bedrock oyuncularına bir sonraki girişlerinde ulaşır |
| Bir derleme yayımlanmıyor | `build/current/build-report.json` → `problems`; katı derlemeler son iyi paketi korur |
| `auto` paketler proxy'ye hiç ulaşmıyor | `/twilightproxy` "auto packs off" gösteriyor: iki tarafta aynı `secret` değerini ayarlayın veya modern yönlendirme kullanın |
| Arka uç: "Geyser is not on this server (normal when it runs on the proxy)" | Proxy'li ağda beklenir; paketin twilight-proxy ile paylaşılıp paylaşılmadığını söyler. "pack sharing ... is off" paylaşılan bir gizli anahtar bulunmadığı anlamına gelir: `proxy.secret` (ve proxy'de `secret`) ayarlayın veya BungeeGuard / Velocity yönlendirmesi kullanın |
| Geyser çalıştığı hâlde "Geyser not attached" | Nedeni `/twilightproxy` ve günlükte okuyun ([Geyser'a bağlanma](#geysera-bağlanma)) |
| Güncellemeden sonra bozuk özel eşya simgeleri | Geyser'da eski Twilight eşleme dosyaları veya paketleri (eski bir sürüm ya da eşitleme aracı) ve eşyalar değiştiğinden beri yeniden başlamamış bir Geyser. Twilight eski dosyaları kendiliğinden taşır; günlük veya yönetici mesajı istediğinde bir kez yeniden başlatın |
| Bedrock'ta ikinci elde tutulan özel 3B eşya sahibine birinci şahıs görünümde görünmüyor (düz eşyalar, meşaleler ve kalkanlar görünür; diğer oyuncular ve üçüncü şahıs görünümü gösterir) | Bedrock sınırlaması: birinci şahıs görünümü sol kolu ve ikinci el modellerini tutan kemiği gizler; bunu değiştirmek oyuncunun kendi render denetleyicisini değiştirmeyi gerektirir ve diğer paketleri bozar. Bu eşyaları ana elde tutun |
| Özel cevherler ve bloklar Bedrock'ta nota bloğu (veya mantar bloğu) olarak görünüyor, düşürdükleri düz | Geyser'ın blokları kaydetmesi için bir kez yeniden başlatın; günlük "Registered N custom block(s)" yazar ([özel bloklar](#özel-bloklar)) |
| Proxy'li ağda özel eşyalar temel eşya olarak görünüyor | "Item mappings for Geyser changed" satırından sonra proxy'yi yeniden başlatın; dil uyarısını ve listelenen seçici çakışmalarını denetleyin ([proxy'de eşya eşlemeleri](#proxyde-eşya-eşlemeleri)) |
| Bedrock oyuncuları her sunucu geçişinde yeniden bağlanıyor | Sunucular farklı paketler kullandığında beklenir; aynı paketler asla yeniden bağlanmaz |
| Aktarılan oyuncular yanlış sunucuya düşüyor | `transfer-address`/`transfer-port` aynı proxy'ye ulaşmalı |
| Sunucu değişikliğinden sonra "Sunucu bulunamadı" | İstemci aktarım adresine ulaşamadı: günlükteki "has not come back ... after the transfer to <adres>" satırını, `transfer-address`/`transfer-port` değerlerini ve UDP korumasıyla anti-bot eklentilerinin hızlı yeniden bağlanmaya izin verdiğini denetleyin |
| Paket indirildikten sonra oyuncu yine giriş sunucusunda | Giriş oturumları olmadan beklenir; giriş yaptıktan sonra seçtiği sunucuya gönderilir. İkinci girişi atlamak için giriş eklentisinde oturumları açın |
| Büyük paketler dakikalar sürüyor | Geyser yaklaşık 1,2 MiB/s gönderir; `pack-host`u açın |
| Bedrock oyuncuları paketler yüklenirken atılıyor ("read timed out", "Timed out") | Twilight, Geyser'ın sunucuda olmadığı yerlerde eşya görüntüsü modellerini çıkarır ve yükleme koruması oyuncuyu 5 dakikaya kadar tutar (`loading-protection-seconds`). Günlük her yüklemenin ne kadar sürdüğünü yazar |
| Telefonlarda menü görselleri yuvaların arkasında veya bir başlık çubuğunda | Bedrock'un pocket ekranları. `ui.pocket-container-layout: java` bırakın; Bedrock oyuncuları yeni paketi bir sonraki girişlerinde yükler |
| Proxy'li ağda sohbetteki veya menülerdeki görseller Unicode karakteri olarak görünüyor | twilight-proxy'yi proxy'ye kurun ve `bedrock.text-layout: true` bırakın: Geyser proxy'deyken yazı çalışma zamanı orada çalışır |
| "glyph pages of 8192x8192 pixels ..." bildirimi | Glifler 512 piksellik hücre gerektiriyor. Yazı yerleşimiyle kendi sayfalarını paylaşırlar; böyle yalnızca bir iki sayfa kalır. `ui.max-glyph-cell: 256` onları küçültür ama satırdan uzağa çizilen menü görsellerini kaydırır |
| Bir Bedrock oyuncusu dönünce veya bir köşeyi dönünce varlıklar kayarak yerine geliyor veya geç görünüyor | `bedrock-network.behind-distance` veya `view-angle` değerini yükseltin, `wall-thickness` değerini artırın ya da `culling` / `wall-culling` kapatın; `/twilight network` oyuncunun gidiş-dönüş süresini ve zorlanmasını gösterir |
| "config.yml: ... is not accepted ...; set back to ..." | Bir değer geçersizdi ve artık varsayılanı; eski dosya `config-backups/` içinde. Geçerli bir değer girin ([başvuru](#yapılandırma-başvurusu-twilight)) |
| "config.yml was not updated: ..." | Dosya yalnızca okunuyor (bağlantı, UTF-8 değil, 1 MiB'tan büyük, YAML çapaları): yeni ayarları elle ekleyin veya dosyayı çapasız UTF-8 olarak kaydedin |
| Bedrock oyuncuları katılamıyor: "Connection failed. Please try again or contact an administrator." | Bağlantıları yalnızca kendi proxy'si üzerinden kabul eden bir eklenti Geyser'ın kendi bağlantısını reddediyor. TCPShield'da `plugins/TCPShield/config.yml` içinde `enable-geyser-support: true` yapın (Floodgate gerekir) ve yeniden başlatın; Twilight açılışta bunu uyarır |
| Geyser 2.12'ye güncelledikten sonra özel eşyalar Bedrock'ta görünmüyor | b1262'den önceki Geyser 2.12.0 derlemeleri özel eşyaları göstermiyordu; Geyser'ı güncelleyin |
| Düz bir menü başlığı telefonda kaymış veya görünmüyor | 1.0.0-beta.2'e güncelleyin: görsel, offset veya kaydırma içermeyen başlıklar değiştirilmeden gönderilir ve Java'nın konumunda kendi etiketinde gösterilir; yalnızca gereken başlıklar yerleştirilir |
| Menü arka planları Bedrock'ta kaymış ve menü başlığında `:offset_-8:` gibi bir etiket görünüyor | Yazı yerleşimi açıkken yeniden derleyin ([kaydırma etiketleri](#kaydırma-etiketleri)). Java oyuncuları da etiketi görüyorsa onu değiştirmesi gereken eklentiyi güncelleyin |
| Proxy'li ağda ModelEngine, BetterModel veya MythicMobs mobları ve NPC'leri görünmüyor | Arka uçlarda ve proxy'de aynı Twilight sürümü, proxy'de Geyser ve `bedrock.item-displays: true` gerekir; proxy'yi bir kez yeniden başlatın. Arka uç görüntü modellerini sonra kendiliğinden derler ([eşya görüntüleri](#eşya-görüntüleri)) |
| "joined X, not the server its pack was chosen for" | Proxy, twilight-proxy'nin beklediğinden başka bir ilk sunucu seçti (son sunucu, zorunlu sunucu): `initial-server` ayarlayın veya BungeeCord'da `force_default_server: true` |
| Özel biyomlar vanilla gibi görünüyor | 25'ten fazla farklı görünüm veya `world.bedrock-biome-matching: false` |
| `pack-host` açıkken paketler hâlâ yavaş iniyor | "first download" satırı yok: port kapalı veya erişilemiyor; `http://<adres>:<port>/` dışarıdan boş bir 404 döndürmeli |
| "... is sent by Geyser: no host for links" | Katılma adresi bir bağlantıda kullanılamıyor: `pack-host.public-address` ayarlayın |
| "... is sent by Geyser: it is not a pack file" veya "Mixing pack codecs" | Başka bir eklenti dosya olmayan paketler kaydediyor; o zaman bütün paketler Geyser'ın aktarımını kullanır |
| "Could not check for ... updates (... no connection)" | Giden HTTPS engelli: `api.github.com` ve `gitlab.com` adreslerine izin verin, Java'nın `https.proxyHost` özelliğini ayarlayın veya `update-check.enabled: false` yapın |
| "... its certificate is not trusted by this Java (TLS inspection?)" | Bir antivirüs veya güvenlik duvarı HTTPS'i kendi sertifikasıyla inceliyor ve Java buna güvenmiyor: Java'yı hariç tutun veya Windows'ta `-Djavax.net.ssl.trustStoreType=Windows-ROOT` ile başlatın |

#### Kaynaktan derleme

```text
./gradlew :twilight:build :twilight-proxy:build --offline --no-configuration-cache
```

Çıktılar: `twilight/build/libs/Twilight.jar` ve `twilight-proxy/build/libs/TwilightProxy.jar`. Eklenti
mesajı protokolü `protocol/` içindedir ve ikisine de derlenir. [Twilight License](LICENSE) ile (ek
koşullarla birlikte PolyForm Noncommercial License 1.0.0, özeti [NOTICE](NOTICE) içinde) lisanslanmıştır:
herkes onu para kazananlar dahil kendi sunucularında ve ağlarında derleyip çalıştırabilir; satılması
yasaktır ve kopyalanan veya uyarlanan parçalar Twilight'ı kaynak olarak göstermelidir.
