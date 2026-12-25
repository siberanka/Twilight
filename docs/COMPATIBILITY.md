# Twilight compatibility contract

> Türkçe: [aşağıda](#türkçe)

Some optional features that download Mojang files are off by default. Vanilla asset downloads are enabled by
default; see [NOTICE](../NOTICE) and the wiki's Mojang material section.

This document separates implemented behavior from planned compatibility. A provider is supported only when its public API or generated standard assets pass the same conversion and validation pipeline; directory recognition alone is discovery support.

The [3 October review](COMPATIBILITY_REVIEW_2026-10-03.md) and
[acceptance catalog](acceptance/catalog.json) define the broader required test
surface. Planned scenarios do not change the support statuses below.

## Runtime platforms

| Platform | Status | Notes |
|---|---|---|
| Paper 1.21.4+ | Implemented | Primary compile and runtime target. |
| Folia 1.21.4+ | Implemented | Global scheduler adapter and a dedicated conversion worker. ModelEngine entity mode uses entity and region scheduling. Bedrock tested live on Folia 1.21.11 with Geyser-Spigot 2.12.1 and ViaVersion (required by that Geyser version on 1.21.11). BetterModel 3.3.0 passed entity rendering, animation, near and far viewing, reloads, melee and bow checks. ModelEngine R4.1.0 passed entity rendering, animation, tint, reload, hit and right-click checks. Its own save cache can log `main thread check` errors on Folia. |
| Spigot 1.21.4+ | Implemented core | Bukkit scheduler fallback; no Paper-only hard link at runtime. |
| Fabric client | Unsupported | Retired. Twilight is server-only. |

Java 21 is the minimum bytecode level. Local builds use Java 25.

## Proxies (twilight-proxy)

| Platform | Status |
|---|---|
| Velocity 4.2.0 with Geyser 2.11.3 | Tested live: `auto`, file and switching packs, modern forwarding secret |
| Paper 26.3 with Geyser-Spigot 2.12.0, Floodgate and CraftEngine 26.9.2 | Tested live: items, tools, bows, crossbows, rods, spears, custom blocks and ores, block items, furniture, dropped items, first and third person (Geyser 2.12.0 builds before b1262 did not show custom items) |
| BungeeCord 26.1 with Geyser 2.11.3 | Tested live: `auto`, file and switching packs, explicit secret |
| Waterfall 1.21 (build 615) with Floodgate loaded first | Tested live: Geyser attach, item mappings, stale-file retirement, and the start of the proxy's text runtime |
| FlameCord | Reported from a production network (Geyser attach and item mappings); not tested locally |
| Velocity 3.x, older BungeeCord | Uses only long-standing API (`order` subscriptions, `ServerConnectEvent` with a fallback for proxies without `Reason`); not tested live |
| Download links | Implemented and unit-checked; not tested against a live host |
| Login plugins (AuthMe with AuthMeVelocity/AuthMeBungee, LibreLogin, nLogin, JPremium) | Tested on Velocity with a stand-in that forces a login server and refuses other servers before the login: the reconnected player logs in once and reaches its server; the real plugins were not installed |
| LeaderOS Auth Plus 1.1.1 | Tested live on BungeeCord (with BungeeGuard 1.4, with and without Floodgate 2.2.5) and Velocity (LimboAPI 1.1.27 dev build): one reconnect per server change with and without a session; on Velocity with Minecraft 26.2 the LimboAPI login command was not received from Bedrock (session login worked) |
| BungeeGuard 1.4, Floodgate 2.2.5, Velocity modern forwarding | Tested live; nothing to configure for twilight-proxy |
| Sonar 2.1.52 | Ran on Velocity without effect on reconnects; did not start on the test BungeeCord build |
| Packs up to 152 MiB and 6,000 entries | Tested live through Geyser (172 s) and through the pack host (123 s) |

Per-server packs need a reconnect when the pack changes, because Bedrock loads packs only when it
connects. twilight-proxy runs the text layout (custom glyphs, moved characters,
named fonts, spacing), the packs' translations and the loading protection in the proxy's Geyser, with
each player's pack ([field report](FIELD_REPORT_2026-10-10.md)). It also shows item
displays (furniture, ModelEngine, BetterModel and MythicMobs mobs and NPCs, also when plugins send them
only as packets) and applies the rule that hides the name of ridden entities. Custom biome colours
work there too. See the [proxy test](PROXY_2026-10-05.md).

## Pack hosting

| Case | Status |
|---|---|
| Bedrock for Windows (1.26.5203), Geyser-Spigot on Paper 26.2 | Tested live: Twilight's and Geyser's packs downloaded over `http://` links |
| Bedrock for Windows through Velocity 4.2.0 with Geyser on the proxy | Tested live: the server's `auto` pack (2.2 MiB) downloaded from twilight-proxy's host |
| Failed download (links to a closed port) | Tested live: Bedrock falls back to Geyser's transfer and loads the new pack |
| Other Bedrock platforms (mobile, consoles) | Not tested; if one refuses plain HTTP its players fall back to Geyser's transfer, and an HTTPS `public-address` avoids it |
| Packs another plugin registers without a file | Not hosted; the session then falls back to Geyser's transfer for all packs (Geyser logs "Mixing pack codecs") |
| Antivirus web shields between client and host (tested with one on Windows) | 40 and 152 MiB downloads complete over HTTP since the host keeps the connection open until the client closes it |

## Source discovery

Every provider is read automatically (`sources.providers.<name>: auto`); `generated` limits a provider
to the pack it generates, `contents` to its working folders and `false` turns it off. World datapacks
follow `sources.datapacks`. Each build is also exported to `plugins/Twilight/export` (`Twilight.mcpack`
and Geyser item mappings) for a proxy Geyser or another plugin that sends the pack
(`geyser.send-pack-to-bedrock: false`).

Datapack discovery reads Minecraft 26.x villager and wandering trader trade inputs and outputs and applies `given_item_modifier` only to the given stack, adding trade-only custom results to Bedrock mappings by default within discovery.

| Source | Discovery | Conversion |
|---|---|---|
| ItemsAdder contents/data/cache/generated packs/API | Implemented | The generated output pack (what Java players download) outranks authored roots and data/cache, which fill gaps. A leftover folder without the plugin, or a pack the settings do not send while another provider sends one, only fills gaps. First-load, load-data, and pack-compressed events are observed. Incorrect ZIP entry sizes in `output/generated.zip` are tolerated within the actual expanded-byte limits. |
| CraftEngine resources/cache/generated packs/API | Implemented | `generated/resource_pack.zip` (which also merges CustomNameplates and BetterModel output) outranks the working folders when CraftEngine sends it. `loadedItems`, reload, and pack-generation events are supported; richer component mapping remains in progress. |
| Magic | Implemented | The pack Magic sends players is downloaded from its web address and converted: wands and other items, spell icons, sounds (`sources.providers.magic`). |
| CustomNameplates and BetterHUD packs | Implemented | Discovered as resource packs; their font images take part in the text layout. Layered boss bar backgrounds and shifted text match Java; ridden players hide their own Bedrock name and the name tag box is hidden (`ui.nametag-background: auto`). Hex colours use Bedrock's 28 text colours. When BetterHud sends its HUD to Bedrock, Twilight shows it at Java's positions after a rebuild with BetterHud's pack among the sources. Bedrock's eight boss bars are shared with other bars, so HUD layers that do not fit are omitted while other plugins' bars keep their places. |
| CustomFishing and EcoItems | Tested live | Paper 26.3, Geyser 2.12.2 and Bedrock: CustomFishing 2.3.29 with its pack showed minigame title and subtitle bars at Java's positions; competition messages, items and market menu were checked. EcoItems 2026.50 free with eco 2026.50 showed item names and has no custom textures to convert. Emoji absent from Bedrock's font show as missing-character boxes. |
| Nexo/Oraxen packs/API | Implemented | Standard item assets implemented; Nexo's vanilla asset cache is ignored and its delivery settings are read. Oraxen array registries and item-load/pack events are supported, while version-specific API failures fall back to files and are logged. Nexo was verified from files; no test server runs the plugin. Oraxen 1.220 is verified live on Leaf 26.3 and 1.21.4: items, display-entity furniture, custom blocks and worn equipment. |
| BetterModel/ModelEngine generated packs | Partial | Models follow every Java item display (pose, interpolation, display context) on a backend's Geyser and on the proxy's Geyser, including models sent only as packets. Bones get display models without Bedrock items. Verified live with BetterModel and ModelEngine MythicMobs mobs through Velocity; phone performance with many animated models is not measured. |
| Standalone `.bbmodel` sources | Discovered | Source discovery does not imply independent rig/animation conversion; generated Java item assets are currently required. |
| Animated `.png.mcmeta` textures | Partial | Custom blocks play as Bedrock flipbooks; held items and item displays (furniture, model bones, displayed vanilla items and blocks) play through timed texture frames. Frame order, per-frame time, non-square frames and interpolation follow Java within Bedrock's limits; long cycles, many states or huge textures freeze the slowest texture on its first frame with a notice. Inventory icons, armour layers and glyphs show the first frame (Bedrock cannot animate them). Entity textures are not synchronised with the Java clock: each entity starts its own cycle. See the [wiki](../WIKI.md#animated-textures). |
| RealisticSeasons pack layers and seasons | Implemented | Pack is indexed as a seasonal layer. Its seasonal biomes are read from the server registry; the current season's looks get exact Bedrock biome slots first, a season change rebuilds the pack, and biome updates reach Bedrock players without a rejoin. RealisticSeasons' data and packets are not changed. |
| World datapacks | Implemented | `server.properties` `level-name`, Bukkit worlds, dimensions, ZIP/folder datapacks. Custom biomes keep their exact colours and climate in 25 redefined Bedrock biomes; further looks use the closest vanilla biome or slot (`world.bedrock-biome-matching`). With Geyser on a proxy, twilight-proxy maps each Bedrock session's custom biomes with the tables of the pack that session loaded, so every backend keeps its own biomes; biome-only chunk updates (seasons, `fillbiome`) are not resent there. |
| MythicMobs mobs with ModelEngine or BetterModel | Implemented | Model rendering follows the provider. Eligible models use entity mode. The item-display bridge supplies the fallback. See [conflict handling](../WIKI.md#conflicts-with-other-bedrock-content-tools) for GeyserModelEngine setups. |
| ModelEngine R4.1.0 to R4.2.0 and BetterModel 3.3.x, 3.4.x and 3.8.0 as Bedrock entities | Supported | Requires Geyser 2.11.3 or newer. Runs with local Geyser or with twilight-proxy on Velocity and BungeeCord. New installs use `models.render: auto`. On the proxy, keep `bedrock.entity-models: true`. New or changed definitions require a restart after publication. Each viewer's pack must contain the model. See [Entity models](../WIKI.md#entity-models). |
| GeyserModelEngine (with GeyserUtils) | Detected, warned | Draws ModelEngine/BetterModel models as Bedrock custom entities. Both tools drawing the model means players may see it twice, but GeyserModelEngine can also draw nothing (verified live: 1.0.9 created no entity on ModelEngine R4.1.0), so Twilight keeps drawing by default and warns with the fix (remove GeyserModelEngine, its extension and GeyserUtils). `integrations.conflicts.model-bones: other` leaves the models to it. The plugin without its extension, or without GeyserUtils, is reported. |
| GeyserDisplayEntity, ScaffoldingExtension (Nexo) | Detected, resolved automatically | Geyser lets one translator own `item_display`; with such an extension in Geyser's folder Twilight's display bridge stays off (`integrations.conflicts.display-entities: auto`) and says so. |
| CraftEngine's Geyser extension (CraftEngine 26.11 build 1130) | Detected; ownership controlled by `craftengine-extension` | With `auto` and usable data Twilight yields the extension's CraftEngine items, block states, displays and shared menu/text layout. Without data Twilight keeps converting. See [conflicts](../WIKI.md#conflicts-with-other-bedrock-content-tools) for choices and limits. |
| Oraxen 1.222.1 | Tested live with Bedrock, 2026-12-12/13 | On Paper 26.4-64 behind Velocity 4.3.1 with Geyser-Velocity 2.12.2 b1333 and backend ViaVersion/ViaBackwards 5.13.0, 3D and 2D items, custom block placement and breaking, furniture after rejoin, and a worn helmet were correct. On Leaf 26.3, 3D tools and a 2D item were correct. |
| BetterModel 3.8.0 | Tested live with Bedrock, 2026-12-12/13 | Models were textured and animated on Paper 26.2 and 26.3 with Geyser 2.12.2 b1333. |
| CraftEngine 26.12-SNAPSHOT; BetterModel 3.9.0-SNAPSHOT-560 | Provider limitation | Neither enables on Paper 26.4-64 because server internals changed. Twilight cannot convert content that the provider does not load. |
| Packs and mappings of java2bedrock.sh, Rainbow, hand-written mappings | Overlaps reported | Mapping files that map the same Java item (custom model data or item model) as Twilight are reported once each; `integrations.conflicts.foreign-mappings: retire` moves them out of Geyser. A copy of Twilight's pack under another name (same pack id) is reported. See the [migration guide](MIGRATION.md). |
| Additional configured sources | Implemented | Path containment, link, size, entry, and archive safety checks apply. |

Twilight does not extract protected assets or reproduce paid plugin internals. Integrations use public APIs, documented file formats, and assets available to the server operator.

## Item conversion

Opt-in `geyser.learn-inventory-items` schedules a build about a minute after noticing a new custom item on join, pickup or inventory close, or in the player's inventory or cursor half a second after an inventory click, drag or hand swap. This includes items a menu plugin gives itself after cancelling a click, but never the clicked menu icon. Items given later than half a second wait for the next inventory close, pickup, join or quit. Loot functions changing only counts, names, lore or enchantments are not evaluated, and backend biome changes alone do not trigger a build.

Implemented:

- Geyser custom item mapping format v2.
- Modern Java item model roots and Geyser-compatible condition, range, and select predicates.
- Static composites retain separate child geometry and authored display poses
  in item displays, attachables and static inventory previews; generated sprite
  children are retained alongside cuboids. Composites whose layers depend on the item's
  state are exported as variants with `generation.dynamic-composite-items`.
- Legacy numeric custom model data.
- Layered 2D PNG composition and deterministic item atlas entries.
- Java cuboids, default and explicit per-face UVs, face UV rotations, element rotations, texture atlases, Bedrock geometry and attachables.
- First-person right/left, third-person right/left, and head display transforms; authored hand translation, rotation, and scale are preserved without implicit fitting.
- Model-parent-derived handheld presentation, independent of the mapping's vanilla base item.
- Native Bedrock bow/crossbow pose and pull controllers for single-layer texture-only replacements.
- Runtime-selected Java geometry and per-state display transforms for volumetric legacy bow/crossbow pull stages; arrow and rocket charge types remain distinct.
- Generated Bedrock resource paths remain below Geyser's 80-character portability boundary, including runtime state animations.
- Legacy fishing-rod idle/cast variants through Geyser's `fishing_rod_cast` predicate.
- Strict conversion mode and stable pack UUIDs.

Open release gates:

- Full current Java item node/property matrix, including nested dynamic composites and native special renderers.
- Exact GUI rendering for complex 3D models rather than source-texture fallback icons.
- Animated `.mcmeta` textures on inventory icons, armour layers and glyphs (Bedrock cannot animate item icons; blocks, held items and displays animate, see the [wiki](../WIKI.md#animated-textures)).
- Full visual hand-pose parity, especially first-person framing and complex provider models; see the [real-content review](REAL_CONTENT_REVIEW.md).
- Live acceptance of every provider/version state matrix, including fishing lines, 3D bow/crossbow state transitions, shields, tridents/spears and elytra (worn armour is verified with ItemsAdder, CraftEngine and Oraxen on 26.3 and 1.21.4).
- Component-rich runtime definitions and creative/recipe presentation for every provider version.

## Other custom content

Supported bitmap providers reachable from `minecraft:default` use adaptive 16-to-512-pixel cells with measured Java height/ascent placement. Each page grows to contain its largest glyph while retaining every glyph's authored display dimensions and baseline. No image is shrunk to fit a smaller cell. Visible overflow beyond these bounds and custom space advances fail strict compilation; diagnostic builds report omissions. See the [wide glyph regression](WIDE_GLYPHS_2026-10-02.md) for native calibration, pixel comparisons and memory costs. Representable negative ascents are supported. Unreadable generated layers can fall back to a valid lower-priority source asset. Collision-free BMP private-use glyphs from named fonts can join the global Bedrock atlas.

When `vanilla-override` is disabled, normal Unicode cells from the Java default font never replace Bedrock's vanilla glyphs. With the text layout enabled (default), such characters, differing named-font images that reuse one code point and named glyphs outside the private-use range receive private-use aliases that the runtime layout substitutes per font. Characters drawn from Java's own font sheets (`ascii.png`, `accented.png`, `nonlatin_european.png`, unicode pages), as in vertically shifted text fonts, remain ordinary Bedrock text. Without the layout, contextual characters are rejected by strict publication.

Explicit `minecraft:` texture references absent from the custom pack are resolved from the running server version's Mojang client JAR. Twilight accepts only official HTTPS hosts and verifies version metadata, advertised size, and SHA-1 before caching the archive. `generation.download-vanilla-assets` can disable network retrieval; an existing verified cache remains usable.

Apart from pack links configured in twilight-proxy, the only other outgoing connections are the update check's read-only HTTPS requests for the public release list on `api.github.com` (and `gitlab.com` when GitHub fails), at start and every six hours. They send nothing about the server, download nothing, and are turned off with `update-check.enabled: false`; without internet access the plugins work unchanged.

Layered Java `sounds.json` files are merged with `replace` semantics and converted to `sounds/sound_definitions.json`. File and event references, OGG assets, weight, volume, pitch, streaming, and compatible attenuation distances are preserved. Unqualified Java file references correctly resolve through `minecraft`; emitted paths retain a namespace segment to avoid Bedrock file collisions. Explicit vanilla sound dependencies are fetched through the version's SHA-1-verified Mojang asset index. With `vanilla-override` disabled, definitions identical to vanilla are skipped and changed vanilla events reject strict publication.

Desktop chest screens use a generated Java container layout by default (`ui.java-container-layout`). Titles are unwrapped and unclipped, title and inventory labels use Java's positions and drawing order, and chest, player-inventory and hotbar rows keep Java's spacing for 1 to 6 chest rows. Partial UI definitions are merged into Bedrock's vanilla UI. The pocket UI profile (phones, tablets) uses the same layout (`ui.pocket-container-layout: java`); Bedrock's own pocket screens put the title in a header bar and menu art behind the slots. Measured with the pocket profile on Windows: two real Survival menus land exactly on Java's position, and chat, action bar, boss bars, sidebar, titles and nameplates match as on desktop. Other containers keep the vanilla Bedrock layout. See the [container layout review](CONTAINER_LAYOUT_2026-10-03.md).

Text is laid out for Bedrock players with Java font metrics by default (`ui.java-text-layout`). Font definitions from all packs are combined like Java; space providers, negative-height bitmaps, off-screen spacing bitmaps and empty TrueType glyphs become exact advances through invisible spacer glyphs; glyph bearings are corrected; characters that Java remaps in `minecraft:default` or named fonts receive private-use aliases instead of replacing Bedrock's glyphs. Chest titles use the Java container origin (see the [text layout review](TEXT_LAYOUT_2026-10-03.md)). With `ui.java-text-surfaces` (default), chat, the action bar, titles, boss bars, scoreboards, entity names, text displays and other container titles are laid out too: left-aligned lines keep Java's relative positions, centred lines are padded to Java's integer centring. Measured offsets were zero on every tested surface; see the [text surface review](TEXT_SURFACES_2026-10-04.md). With opt-in `ui.java-item-text` or proxy `bedrock.item-text`, custom-font characters in item names and lore show as pack images; Twilight changes only text sent by Geyser and never server items. On Geyser 2.12.x, vertical and horizontal text display billboards face the camera fully, and left or right multiline alignment uses Java widths where known. Container titles without a colour use pre-darkened glyph copies, because Java draws them at `0x404040` and Bedrock never tints resource-pack glyphs (`ui.java-glyph-tint`). In other places an image that Java colours with its text colour keeps the texture's own colour, for example Magic's spell bar in the colour of the wand. Resource-pack translations are merged like Java and used for Java text and Bedrock's inventory label (`ui.java-translations`). Text and images moved back over earlier ones are drawn with one label per layer (up to four) in chest titles, the action bar and boss bars (`ui.java-text-layers`); see [stacked images, nameplates and exact biomes](LAYERS_BIOMES_2026-10-04.md). A glyph directly after text differs by a unit. See the [UI campaign](UI_CAMPAIGN_2026-10-04.md): 104 real menus, every window and 97 title bands exact. Boss bars whose sprites a pack redraws (`boss_bar/<colour>_background`, `_progress`, `notched_*`) are drawn with those sprites in Java's order; long boss bar names that are not layered are shown whole, and CustomNameplates' default boss bar fits Bedrock's 256-character name limit (see [custom boss bars, CustomNameplates' boss bar and an animated model](BOSSBARS_MODELS_2026-10-05.md)). Several boss bars stack about one unit further apart per bar on Bedrock. Bedrock draws a whole line in its smaller Unicode font when the line contains one character its main font lacks, such as `✦`, `❤`, `★` or Chinese, Japanese and Korean letters; the letters beside it are then smaller than on Java.

With `ui.sidebar-width: java` and a rebuilt Twilight pack, long sidebar lines and wide titles show in full wherever the pack is used, while the default `bedrock` keeps the pack unchanged; wide image and negative-space background panels may misplace text, and sidebar background colour and the tab list scoreboard are unchanged.

With opt-in `ui.java-tab-names` or proxy `bedrock.tab-names`, plugin-set Java tab list names appear in Bedrock's player list; headers, footers, ping and names built only from scoreboard team prefixes and suffixes without a tab list name are not covered.

On Paper with Geyser-Spigot or behind twilight-proxy with Geyser on the proxy, opt-in `ui.java-chat-sprites` draws Java 26.1+ chat block and item sprites and player heads inline at Java size in the next pack; click and hover events are not shown, and `fallback` is unused; with Geyser on twilight-proxy, the proxy reports the sprites it lays out to the player's backend.

Java dialogs use chat's text layout, pack images for custom-font icons and resolved translation keys, while plain text, legacy colours and Turkish letters remain unchanged; dialogs that datapacks register and servers show by id, and custom server link labels, are laid out too; Geyser does not show button tooltips, and typed text, defaults, action ids, commands, URLs and option ids never change.

Offset tags that a content plugin left unreplaced in laid-out text (ItemsAdder's `:offset_N:` and `%img_offset_N%`, Nexo's and Oraxen's `%nexo_shift_N%` / `%oraxen_shift_N%`, the `<shift:N>` of CraftEngine, Nexo and Oraxen) move the layout by N units like the offset characters they stand for. With the layout, glyphs that need cells of 256 pixels or more share pages of their own, so a large menu image no longer makes the page of the small glyphs around it 8192 square (a large survival server's font textures fell from about 1.9 GiB to about 0.7 GiB).

Compiler diagnostics reject supplementary-plane code points without the layout, out-of-cell baseline controls and corrupt source PNG data. Protected packs whose PNG chunk or zlib checksums are broken are decoded like Java. Content Java rejects or shows broken (malformed font files, unreadable TrueType fonts, sound files, textures or models present in no pack, screen-sized overlay glyphs, vanilla sound events changed without `vanilla-override`) is converted the way Java shows it and reported as a notice in `build-report.json`; it does not stop a strict build. Complete builds of seven production servers passed strict publication with the default configuration. Runtime font limitations are separate: Bedrock does not tint bitmap glyphs with the text colour (titles without a colour use darkened copies; other explicit colours keep the image undarkened), and high-resolution or fractionally scaled glyph textures are reduced to GUI units. Item names and lore keep their raw characters by default. The latest paired tests cover six metric probes, 36 real glyphs and six additional UI/HUD images. Large images rendering in chat do not establish interactive menu or dynamic HUD parity. Atlas pages can reach 8192 square (256 MiB raw RGBA per page); constrained-device acceptance remains unverified.

Custom blocks on note blocks, mushroom blocks, tripwire, cactus, sugar cane, saplings and oak leaves (ItemsAdder's `REAL_NOTE` blocks, CraftEngine's
blocks) are converted: each Java state with a custom model becomes a Bedrock block (full cubes
with a texture per face and Java's rotation, other shapes with a block geometry), registered with Geyser at
start, and the items drawn like a block show it in 3D in the inventory and when dropped. Tested live on Paper
26.2 with Geyser-Spigot and Survival's ItemsAdder and CraftEngine content: ores, rotated CraftEngine drawers,
mushroom-block decorations and tripwire plants render, and an ore item drops as a 3D block on both clients. See
the [wiki](../WIKI.md#custom-blocks).

Discovery counters also cover sounds, blockstates, `.bbmodel` files, and datapack biome definitions. Production conversion remains gated until each remaining subsystem has structural tests and real Java/Bedrock acceptance evidence:

- shader menus and dynamic HUD state;
- furniture, mobs, bones, animations, hitboxes, and equipment;
- custom blocks beyond those vanilla states and `generation.multipart-blocks` (doors, trapdoors, stairs, slabs, anvils and pressure plates);
- live Bedrock playback acceptance for provider-triggered custom sound events;
- more than 25 distinct custom biome looks at once (the rest share the closest look);
- waypoint icons.

## Vanilla preservation

`vanilla-override` defaults to `false`. Twilight maps only detected custom item definitions or legacy override values. It does not emit a mapping for an untouched vanilla stack. Simple custom items may reuse vanilla Bedrock presentation semantics; complex custom shapes keep dedicated geometry and transforms.

## Geyser deployment

For 1.0.2 entity models, Geyser 2.11.3 and 2.12.0 were checked for startup and model definition registration
only because the available Bedrock client could not join those versions. Live Bedrock rendering for BetterModel
and ModelEngine was checked on Geyser 2.12.1 directly and through Velocity and BungeeCord. The 57-model ModelEngine
scene was also tested live on all three connection types, and ModelEngine hits directly, through Velocity and on Folia. Choose a Geyser build that
supports your players' Bedrock protocol.

The runtime bridges also target Geyser 2.12.2 (build 1332): its Geyser symbols were checked, and item models,
item displays and item frames were tested live. Geyser 2.12.2 contacts `client.discovery.minecraft-services.net`
and `authorization.franchise.minecraft-services.net` at startup; if a firewall or JVM hosts file blocks them,
Geyser shuts down and Bedrock players cannot join, as required by Geyser itself.


Twilight owns only `packs/twilight.zip`, `custom_mappings/twilight_*`, and explicitly generated locale override files recorded in its deployment manifest. Deployment stages and hashes all files, snapshots the previous owned set, publishes with atomic replacement where supported, rolls back on failure, and retains three snapshots by default. Deploy and rollback compare mappings with the startup snapshot: a difference reports a required server restart and suppresses the ineffective Geyser reload. Configuration reload preserves that state. Unchanged mappings permit a controlled resource reload. Unrelated Geyser files are never removed.

Provider reload/pack commands and supported completion events are debounced. Twilight hashes the actual source bytes and live item descriptors before rebuilding, skips duplicate deploys when content is unchanged, and performs a delayed settle check for providers that finish writing after their command returns.

---

## Türkçe

Mojang dosyalarını indiren bazı isteğe bağlı özellikler varsayılan olarak kapalıdır. Vanilla varlık indirmeleri
varsayılan olarak açıktır; [NOTICE](../NOTICE) dosyasına ve wiki'deki Mojang materyali bölümüne bakın.

### Twilight uyumluluk sözleşmesi

Bu belge uygulanmış davranışı planlanan uyumluluktan ayırır. Bir sağlayıcı yalnızca genel API'si veya
ürettiği standart varlıklar aynı dönüşüm ve doğrulama hattından geçtiğinde desteklenir; yalnızca dizinin
tanınması keşif desteğidir.

[3 Ekim incelemesi](COMPATIBILITY_REVIEW_2026-10-03.md) ve [kabul katalogu](acceptance/catalog.json) daha
geniş gerekli test yüzeyini tanımlar. Planlanan senaryolar aşağıdaki destek durumlarını değiştirmez.

#### Çalışma zamanı platformları

| Platform | Durum | Notlar |
|---|---|---|
| Paper 1.21.4+ | Uygulandı | Birincil derleme ve çalışma zamanı hedefi. |
| Folia 1.21.4+ | Uygulandı | Genel zamanlayıcı bağdaştırıcısı ve ayrı dönüşüm iş parçacığı. ModelEngine varlık modu, varlık ve bölge zamanlayıcılarını kullanır. Bedrock, Folia 1.21.11 üzerinde Geyser-Spigot 2.12.1 ve ViaVersion (bu Geyser sürümünün 1.21.11'deki gereksinimi) ile canlı test edildi. BetterModel 3.3.0 için varlık çizimi, animasyon, yakın ve uzak mesafeden görünüm, yeniden yükleme, yakın dövüş ve yay çalıştı. ModelEngine R4.1.0 için varlık çizimi, animasyon, renk tonu, yeniden yükleme, vuruş ve sağ tıklama çalıştı. ModelEngine'in kendi kayıt önbelleği Folia'da `main thread check` hataları yazabilir. |
| Spigot 1.21.4+ | Çekirdek uygulandı | Bukkit zamanlayıcı yedeği; çalışma zamanında Paper'a özgü sabit bağlantı yok. |
| Fabric istemcisi | Desteklenmiyor | Kaldırıldı. Twilight yalnızca sunucu tarafındadır. |

En düşük bytecode düzeyi Java 21'dir. Yerel derlemeler Java 25 kullanır.

#### Proxy'ler (twilight-proxy)

| Platform | Durum |
|---|---|
| Geyser 2.11.3 ile Velocity 4.2.0 | Canlı test edildi: `auto`, dosya ve paket geçişi, modern yönlendirme gizli anahtarı |
| Geyser-Spigot 2.12.0, Floodgate ve CraftEngine 26.9.2 ile Paper 26.3 | Canlı test edildi: eşyalar, aletler, yaylar, arbaletler, oltalar, mızraklar, özel bloklar ve madenler, blok eşyaları, mobilyalar, düşen eşyalar, birinci ve üçüncü şahıs (b1262'den önceki Geyser 2.12.0 derlemeleri özel eşyaları göstermiyordu) |
| Geyser 2.11.3 ile BungeeCord 26.1 | Canlı test edildi: `auto`, dosya ve paket geçişi, açık gizli anahtar |
| Önce Floodgate'i yükleyen Waterfall 1.21 (derleme 615) | Canlı test edildi: Geyser'a bağlanma, eşya eşlemeleri, eski dosyaların taşınması ve proxy'deki yazı çalışma zamanının başlaması |
| FlameCord | Bir üretim ağından bildirildi (Geyser'a bağlanma ve eşya eşlemeleri); yerelde test edilmedi |
| Velocity 3.x, eski BungeeCord | Yalnızca uzun süredir var olan API'yi kullanır (`order` abonelikleri, `Reason` olmayan proxy'ler için yedekli `ServerConnectEvent`); canlı test edilmedi |
| İndirme bağlantıları | Uygulandı ve birim testlerle denetlendi; canlı bir sunucuya karşı test edilmedi |
| Giriş eklentileri (AuthMeVelocity/AuthMeBungee ile AuthMe, LibreLogin, nLogin, JPremium) | Velocity'de bir giriş sunucusunu zorlayan ve girişten önce diğer sunucuları reddeden bir yerine geçen eklentiyle test edildi: yeniden bağlanan oyuncu bir kez giriş yapar ve sunucusuna ulaşır; gerçek eklentiler kurulmadı |
| LeaderOS Auth Plus 1.1.1 | BungeeCord'da (BungeeGuard 1.4 ile, Floodgate 2.2.5 ile ve onsuz) ve Velocity'de (LimboAPI 1.1.27 geliştirme derlemesi) canlı test edildi: oturumla ve oturumsuz sunucu değişikliği başına tek yeniden bağlanma; Velocity'de Minecraft 26.2 ile LimboAPI giriş komutu Bedrock'tan alınmadı (oturumlu giriş çalıştı) |
| BungeeGuard 1.4, Floodgate 2.2.5, Velocity modern yönlendirmesi | Canlı test edildi; twilight-proxy için ayarlanacak bir şey yok |
| Sonar 2.1.52 | Velocity'de yeniden bağlanmaları etkilemeden çalıştı; test BungeeCord derlemesinde başlamadı |
| 152 MiB'e ve 6.000 girdiye kadar paketler | Geyser üzerinden (172 sn) ve paket sunucusu üzerinden (123 sn) canlı test edildi |

Sunucu başına paketler, paket değiştiğinde yeniden bağlanma gerektirir, çünkü Bedrock paketleri yalnızca
bağlanırken yükler. twilight-proxy yazı yerleşimini (özel glifler, taşınan karakterler,
adlandırılmış fontlar, boşluklar), paketlerin çevirilerini ve yükleme korumasını proxy'deki Geyser'da, her
oyuncunun paketiyle çalıştırır ([saha raporu](FIELD_REPORT_2026-10-10.md)). Eşya
görüntülerini de gösterir (mobilyalar, ModelEngine, BetterModel ve MythicMobs mobları ve NPC'leri; eklentiler
onları yalnızca paket olarak gönderse de) ve binilen varlıkların adını gizleyen kuralı uygular. Özel biyom
renkleri de orada çalışır. [Proxy testine](PROXY_2026-10-05.md) bakın.

#### Paket sunucusu

| Durum | Sonuç |
|---|---|
| Windows için Bedrock (1.26.5203), Paper 26.2 üzerinde Geyser-Spigot | Canlı test edildi: Twilight'ın ve Geyser'ın paketleri `http://` bağlantılarından indirildi |
| Proxy'de Geyser bulunan Velocity 4.2.0 üzerinden Windows için Bedrock | Canlı test edildi: sunucunun `auto` paketi (2,2 MiB) twilight-proxy'nin sunucusundan indirildi |
| Başarısız indirme (kapalı bir porta giden bağlantılar) | Canlı test edildi: Bedrock Geyser'ın aktarımına döner ve yeni paketi yükler |
| Diğer Bedrock platformları (mobil, konsollar) | Test edilmedi; biri düz HTTP'yi reddederse oyuncuları Geyser'ın aktarımına döner, HTTPS bir `public-address` bunu önler |
| Başka bir eklentinin dosyasız kaydettiği paketler | Sunulmaz; oturum o zaman bütün paketler için Geyser'ın aktarımına döner (Geyser "Mixing pack codecs" yazar) |
| İstemciyle sunucu arasındaki antivirüs web kalkanları (Windows'ta biriyle test edildi) | Sunucu bağlantıyı istemci kapatana kadar açık tuttuğundan 40 ve 152 MiB'lik indirmeler HTTP ile tamamlanır |

#### Kaynak keşfi

Her sağlayıcı kendiliğinden okunur (`sources.providers.<ad>: auto`); `generated` sağlayıcıyı ürettiği
pakete, `contents` çalışma klasörlerine sınırlar, `false` ise kapatır. Dünya datapack'leri
`sources.datapacks` ayarını izler. Her derleme ayrıca bir proxy Geyser'ı veya paketi gönderen başka bir
eklenti için (`geyser.send-pack-to-bedrock: false`) `plugins/Twilight/export` dizinine (`Twilight.mcpack` ve
Geyser eşya eşlemeleri) dışa aktarılır.

Veri paketi keşfi Minecraft 26.x köylü ve gezgin tüccar ticaretlerinin girdilerini ve çıktılarını okur ve `given_item_modifier` değiştiricisini yalnızca verilen yığına uygular; keşif kapsamında varsayılan olarak yalnızca ticaret sonucu olan özel eşyaları Bedrock eşlemelerine ekler.

| Kaynak | Keşif | Dönüşüm |
|---|---|---|
| ItemsAdder contents/data/cache/üretilmiş paketler/API | Uygulandı | Üretilen çıktı paketi (Java oyuncularının indirdiği) yazarın kök dizinlerinin ve data/cache'in önüne geçer; onlar boşlukları doldurur. Eklentisi olmayan kalıntı bir klasör veya başka bir sağlayıcı paket gönderirken ayarların göndermediği bir paket yalnızca boşlukları doldurur. İlk yükleme, veri yükleme ve paket sıkıştırma olayları izlenir. `output/generated.zip` dosyasındaki yanlış ZIP girdi boyutları, açılan gerçek bayt sayısı sınırlar içinde kaldığında derlemeyi durdurmaz. |
| CraftEngine resources/cache/üretilmiş paketler/API | Uygulandı | CraftEngine gönderdiğinde `generated/resource_pack.zip` (CustomNameplates ve BetterModel çıktısını da birleştirir) çalışma klasörlerinin önüne geçer. `loadedItems`, yeniden yükleme ve paket üretim olayları desteklenir; daha zengin bileşen eşlemesi sürüyor. |
| Magic | Uygulandı | Magic'in oyunculara gönderdiği paket web adresinden indirilir ve dönüştürülür: asalar ve diğer eşyalar, büyü simgeleri, sesler (`sources.providers.magic`). |
| CustomNameplates ve BetterHUD paketleri | Uygulandı | Kaynak paketi olarak keşfedilir; font görselleri yazı yerleşimine katılır. Katmanlı boss çubuğu arka planları ve kaydırılmış yazı Java ile eşleşir; binilen oyuncular kendi Bedrock adlarını gizler ve ad etiketi kutusu gizlenir (`ui.nametag-background: auto`). Hex renkler Bedrock'un 28 yazı rengini kullanır. BetterHud HUD'unu Bedrock'a gönderdiğinde Twilight, kaynaklar arasında BetterHud paketiyle yeniden derlemeden sonra onu Java'daki konumlarında gösterir. Bedrock'un sekiz boss çubuğu diğer çubuklarla paylaşılır; bu yüzden diğer eklentilerin çubukları yerlerini korurken sığmayan HUD katmanları çıkarılır. |
| CustomFishing ve EcoItems | Canlı test edildi | Paper 26.3, Geyser 2.12.2 ve Bedrock'ta kaynak paketiyle CustomFishing 2.3.29 mini oyun başlık ve alt başlık çubuklarını Java'daki konumlarında gösterdi; yarışma mesajları, eşyalar ve pazar menüsü kontrol edildi. EcoItems 2026.50 ücretsiz sürümü eco 2026.50 ile eşya adlarını gösterdi ve dönüştürülecek özel dokusu yoktur. Bedrock fontunda bulunmayan emojiler eksik karakter kutusu olarak görünür. |
| Nexo/Oraxen paketleri/API | Uygulandı | Standart eşya varlıkları uygulandı; Nexo'nun vanilla varlık önbelleği yok sayılır ve teslim ayarları okunur. Oraxen dizi kayıtları ve eşya yükleme/paket olayları desteklenir; sürüme özgü API hataları dosyalara geri düşer ve günlüğe yazılır. Nexo dosyalardan doğrulandı; hiçbir test sunucusu eklentiyi çalıştırmıyor. Oraxen 1.220, Leaf 26.3 ve 1.21.4 üzerinde canlı doğrulandı: eşyalar, görüntü varlığı mobilyalar, özel bloklar ve giyilen ekipman. |
| BetterModel/ModelEngine üretilmiş paketleri | Kısmi | Modeller her Java eşya görüntüsünü (poz, ara geçiş, görüntü bağlamı) arka ucun Geyser'ında ve proxy'nin Geyser'ında izler; yalnızca paket olarak gönderilen modeller de dahil. Kemikler Bedrock eşyası olmadan görüntü modeli alır. BetterModel ve ModelEngine MythicMobs moblarıyla Velocity üzerinden canlı doğrulandı; çok sayıda animasyonlu modelle telefon başarımı ölçülmedi. |
| Bağımsız `.bbmodel` kaynakları | Keşfedildi | Kaynak keşfi bağımsız iskelet/animasyon dönüşümü anlamına gelmez; şu an üretilmiş Java eşya varlıkları gereklidir. |
| Animasyonlu `.png.mcmeta` dokuları | Kısmi | Özel bloklar Bedrock flipbook'u olarak oynar; elde tutulan eşyalar ve eşya görüntüleri (mobilya, model kemikleri, görüntülenen vanilla eşya ve bloklar) zamanlı doku kareleriyle oynar. Kare sırası, kare başına süre, kare olmayan kareler ve ara geçiş Bedrock'un sınırları içinde Java'yı izler; uzun döngüler, çok sayıda durum veya çok büyük dokular en yavaş dokuyu bildirimle ilk karesinde dondurur. Envanter simgeleri, zırh katmanları ve glifler ilk kareyi gösterir (Bedrock bunları oynatamaz). Varlık dokuları Java saatiyle eşzamanlı değildir: her varlık kendi döngüsünü başlatır. Bkz. [wiki](../WIKI.md#animated-textures). |
| RealisticSeasons paket katmanları ve mevsimler | Uygulandı | Paket mevsimsel katman olarak dizinlenir. Mevsimsel biyomları sunucu kayıt defterinden okunur; geçerli mevsimin görünümleri önce birebir Bedrock biyom yuvaları alır, mevsim değişikliği paketi yeniden derler ve biyom güncellemeleri Bedrock oyuncularına yeniden katılmadan ulaşır. RealisticSeasons'ın verileri ve paketleri değiştirilmez. |
| Dünya datapack'leri | Uygulandı | `server.properties` `level-name`, Bukkit dünyaları, boyutlar, ZIP/klasör datapack'leri. Özel biyomlar birebir renklerini ve iklimlerini yeniden tanımlanmış 25 Bedrock biyomunda korur; fazlası en yakın vanilla biyomu veya yuvayı kullanır (`world.bedrock-biome-matching`). Geyser vekil sunucudaysa twilight-proxy her Bedrock oturumunun özel biyomlarını o oturumun yüklediği paketin tablolarıyla eşler; böylece her arka uç kendi biyomlarını korur; yalnızca biyom değişimi içeren chunk güncellemeleri (mevsimler, `fillbiome`) orada yeniden gönderilmez. |
| ModelEngine veya BetterModel kullanan MythicMobs mobları | Uygulandı | Modelin çizimi sağlayıcıya bağlıdır. Uygun modeller varlık modunu kullanır. Gerektiğinde eşya görüntüsü köprüsü devreye girer. GeyserModelEngine kurulumları için [çakışma yönetimine](../WIKI.md#diğer-bedrock-içerik-araçlarıyla-çakışmalar) bakın. |
| Bedrock varlığı olarak ModelEngine R4.1.0 - R4.2.0 ve BetterModel 3.3.x, 3.4.x ve 3.8.0 | Desteklenir | Geyser 2.11.3 veya üstü gerekir. Yerel Geyser ile ya da Velocity ve BungeeCord üzerinde twilight-proxy ile çalışır. Yeni kurulumlar `models.render: auto` kullanır. Proxy'de `bedrock.entity-models: true` ayarını koruyun. Yeni veya değişen tanımlar paket yayımlandıktan sonra yeniden başlatma gerektirir. Model her oyuncunun kendi paketinde bulunmalıdır. Bkz. [Varlık modelleri](../WIKI.md#varlık-modelleri). |
| GeyserModelEngine (GeyserUtils ile) | Algılanır, uyarılır | ModelEngine/BetterModel modellerini Bedrock özel varlıkları olarak çizer. İki aracın da modeli çizmesi oyuncuların onu iki kez görebilmesi demektir; ama GeyserModelEngine hiçbir şey de çizmeyebilir (canlı doğrulandı: 1.0.9, ModelEngine R4.1.0 üzerinde varlık oluşturmadı), bu yüzden Twilight varsayılan olarak çizmeye devam eder ve çözümle uyarır (GeyserModelEngine'i, uzantısını ve GeyserUtils'i kaldırın). `integrations.conflicts.model-bones: other` modelleri ona bırakır. Uzantısı ya da GeyserUtils olmayan eklenti bildirilir. |
| GeyserDisplayEntity, ScaffoldingExtension (Nexo) | Algılanır, otomatik çözülür | Geyser `item_display` için tek çevirmene izin verir; Geyser klasöründe böyle bir uzantı varsa Twilight'ın görüntü köprüsü kapalı kalır (`integrations.conflicts.display-entities: auto`) ve bunu söyler. |
| CraftEngine'in Geyser uzantısı (CraftEngine 26.11 derleme 1130) | Algılanır; sahiplik `craftengine-extension` ile yönetilir | `auto` ve kullanılabilir veriyle Twilight uzantının CraftEngine eşyalarını, blok durumlarını, görüntülerini ve ortak menü/yazı yerleşimini ona bırakır. Veri yoksa Twilight dönüştürmeye devam eder. Seçenekler ve sınırlar için [çakışmalara](../WIKI.md#diğer-bedrock-içerik-araçlarıyla-çakışmalar) bakın. |
| Oraxen 1.222.1 | Bedrock ile canlı test edildi, 2026-12-12/13 | Geyser-Velocity 2.12.2 b1333 bulunan Velocity 4.3.1 arkasındaki Paper 26.4-64 üzerinde, arka uçta ViaVersion/ViaBackwards 5.13.0 ile 3B ve 2B eşya, özel blok yerleştirme ve kırma, yeniden katılma sonrası mobilya ve giyilen kask doğruydu. Leaf 26.3'te 3B aletler ve bir 2B eşya doğruydu. |
| BetterModel 3.8.0 | Bedrock ile canlı test edildi, 2026-12-12/13 | Geyser 2.12.2 b1333 ile Paper 26.2 ve 26.3'te modeller dokulu ve animasyonluydu. |
| CraftEngine 26.12-SNAPSHOT; BetterModel 3.9.0-SNAPSHOT-560 | Sağlayıcı sınırı | Sunucu iç yapıları değiştiğinden ikisi de Paper 26.4-64 üzerinde etkinleşmez. Twilight sağlayıcının yüklemediği içeriği dönüştüremez. |
| java2bedrock.sh, Rainbow paketleri ve elle yazılmış eşlemeler | Çakışmalar bildirilir | Twilight ile aynı Java eşyayı (özel model verisi ya da eşya modeli) eşleyen eşleme dosyaları birer kez bildirilir; `integrations.conflicts.foreign-mappings: retire` onları Geyser'ın dışına taşır. Başka adla duran Twilight paketi kopyası (aynı paket kimliği) bildirilir. [Geçiş rehberine](MIGRATION.md) bakın. |
| Ek yapılandırılmış kaynaklar | Uygulandı | Yol sınırlama, bağlantı, boyut, girdi ve arşiv güvenlik denetimleri uygulanır. |

Twilight korumalı varlıkları çıkarmaz veya ücretli eklentilerin iç yapısını yeniden üretmez. Entegrasyonlar
genel API'leri, belgelenmiş dosya biçimlerini ve sunucu işletmecisinin erişebildiği varlıkları kullanır.

#### Eşya dönüşümü

İsteğe bağlı `geyser.learn-inventory-items`, katılma, eşya alma veya envanter kapatmada ya da envanterde tıklama, sürükleme veya el değiştirmeden yarım saniye sonra oyuncunun envanterinde veya imlecinde yeni bir özel eşya fark ettikten yaklaşık bir dakika sonrasına derleme planlar. Menü eklentisinin tıklamayı iptal edip kendisinin verdiği eşyalar da buna dahildir, ancak tıklanan menü simgesi asla öğrenilmez. Yarım saniyeden sonra verilen eşyalar sonraki envanter kapatma, eşya alma, katılma veya çıkışı bekler. Yalnızca sayı, ad, açıklama veya büyü değiştiren ganimet işlevleri değerlendirilmez ve yalnızca arka uç biyomlarının değişmesi derleme başlatmaz.

Uygulananlar:

- Geyser özel eşya eşleme biçimi v2.
- Modern Java eşya modeli kökleri ve Geyser uyumlu koşul, aralık ve seçim belirteçleri.
- Durağan bileşikler eşya görüntülerinde, eklentilerde (attachable) ve durağan envanter önizlemelerinde ayrı
  alt geometriyi ve yazarın verdiği görüntü pozlarını korur; üretilmiş sprite alt modelleri küboidlerle
  birlikte korunur. Katmanları eşyanın durumuna bağlı bileşikler
  `generation.dynamic-composite-items` ile varyant olarak üretilir.
- Eski sayısal custom model data.
- Katmanlı 2B PNG birleştirme ve belirlenimci eşya atlası girdileri.
- Java küboidleri, varsayılan ve açık yüz başına UV'ler, yüz UV dönüşleri, öğe dönüşleri, doku atlasları,
  Bedrock geometrisi ve eklentiler.
- Birinci şahıs sağ/sol, üçüncü şahıs sağ/sol ve kafa görüntü dönüşümleri; yazarın verdiği el ötelemesi,
  dönüşü ve ölçeği örtük sığdırma olmadan korunur.
- Eşlemenin vanilla temel eşyasından bağımsız, model üst öğesinden türetilen elde tutma sunumu.
- Tek katmanlı yalnızca doku değiştirmeleri için yerel Bedrock yay/arbalet pozu ve gerilme denetleyicileri.
- Hacimli eski yay/arbalet gerilme aşamaları için çalışma zamanında seçilen Java geometrisi ve durum başına
  görüntü dönüşümleri; ok ve roket yükleme türleri ayrı kalır.
- Üretilen Bedrock kaynak yolları, çalışma zamanı durum animasyonları dahil Geyser'ın 80 karakterlik
  taşınabilirlik sınırının altında kalır.
- Geyser'ın `fishing_rod_cast` belirteciyle eski olta bekleme/atma çeşitleri.
- Katı dönüşüm modu ve kararlı paket UUID'leri.

Açık sürüm kapıları:

- İç içe dinamik bileşikler ve yerel özel çiziciler dahil tam güncel Java eşya düğümü/özelliği matrisi.
- Karmaşık 3B modeller için kaynak dokusu yedek simgeleri yerine birebir arayüz çizimi.
- Envanter simgeleri, zırh katmanları ve glifler üzerinde animasyonlu `.mcmeta` dokuları (Bedrock eşya simgelerini
  oynatamaz; bloklar, elde tutulan eşyalar ve görüntüler oynar, bkz. [wiki](../WIKI.md#animated-textures)).
- Özellikle birinci şahıs çerçeveleme ve karmaşık sağlayıcı modellerinde tam görsel el pozu eşdeğerliği;
  [gerçek içerik incelemesine](REAL_CONTENT_REVIEW.md) bakın.
- Olta ipleri, 3B yay/arbalet durum geçişleri, kalkanlar, üç dişli mızraklar/mızraklar ve elytra dahil her
  sağlayıcı/sürüm durum matrisinin canlı kabulü (giyilen zırhlar ItemsAdder, CraftEngine ve Oraxen ile 26.3 ve
  1.21.4 üzerinde doğrulandı).
- Her sağlayıcı sürümü için bileşen zengini çalışma zamanı tanımları ve yaratıcı/tarif sunumu.

#### Diğer özel içerik

`minecraft:default` üzerinden erişilen desteklenen bitmap sağlayıcıları, ölçülmüş Java yükseklik/ascent
yerleşimiyle 16 ile 512 piksel arası uyarlanır hücreler kullanır. Her sayfa, her glifin yazarın verdiği
görüntü boyutlarını ve taban çizgisini korurken en büyük glifini içerecek şekilde büyür. Hiçbir görsel daha
küçük bir hücreye sığması için küçültülmez. Bu sınırların ötesindeki görünür taşma ve özel boşluk
ilerlemeleri katı derlemeyi başarısız kılar; tanı derlemeleri atlamaları raporlar. Yerel kalibrasyon,
piksel karşılaştırmaları ve bellek maliyetleri için [geniş glif regresyonuna](WIDE_GLYPHS_2026-10-02.md)
bakın. Temsil edilebilir negatif ascent'ler desteklenir. Okunamayan üretilmiş katmanlar geçerli, daha
düşük öncelikli bir kaynak varlığına geri düşebilir. Adlandırılmış fontlardaki çakışmasız BMP özel kullanım
glifleri genel Bedrock atlasına katılabilir.

`vanilla-override` kapalıyken Java varsayılan fontundaki olağan Unicode hücreleri Bedrock'un vanilla
gliflerinin yerini asla almaz. Yazı yerleşimi açıkken (varsayılan) bu karakterler, bir kod noktasını
yeniden kullanan farklı adlandırılmış font görselleri ve özel kullanım aralığı dışındaki adlandırılmış
glifler, çalışma zamanı yerleşiminin font başına yerine koyduğu özel kullanım takma adları alır. Dikey
kaydırılmış yazı fontlarında olduğu gibi Java'nın kendi font sayfalarından (`ascii.png`, `accented.png`,
`nonlatin_european.png`, unicode sayfaları) çizilen karakterler olağan Bedrock yazısı kalır. Yerleşim
olmadan bağlama bağlı karakterler katı yayında reddedilir.

Özel pakette bulunmayan açık `minecraft:` doku referansları çalışan sunucu sürümünün Mojang istemci
JAR'ından çözülür. Twilight yalnızca resmî HTTPS sunucularını kabul eder ve arşivi önbelleğe almadan önce
sürüm meta verisini, bildirilen boyutu ve SHA-1'i doğrular. `generation.download-vanilla-assets` ağdan
indirmeyi kapatabilir; mevcut doğrulanmış önbellek kullanılabilir kalır.

twilight-proxy'de yapılandırılan paket bağlantıları dışında diğer tek giden bağlantılar, güncelleme denetiminin açılışta ve her altı saatte bir `api.github.com` (GitHub
başarısız olursa `gitlab.com`) üzerindeki herkese açık sürüm listesi için yaptığı salt okunur HTTPS istekleridir.
Sunucu hakkında hiçbir şey göndermez, hiçbir şey indirmez ve `update-check.enabled: false` ile kapatılır; internet
erişimi olmadan eklentiler değişmeden çalışır.

Katmanlı Java `sounds.json` dosyaları `replace` anlamıyla birleştirilir ve `sounds/sound_definitions.json`
dosyasına dönüştürülür. Dosya ve olay referansları, OGG varlıkları, ağırlık, ses düzeyi, perde, akış ve
uyumlu zayıflama mesafeleri korunur. Nitelenmemiş Java dosya referansları `minecraft` üzerinden doğru
çözülür; üretilen yollar Bedrock dosya çakışmalarını önlemek için bir ad alanı parçası korur. Açık vanilla
ses bağımlılıkları sürümün SHA-1 doğrulamalı Mojang varlık dizini üzerinden alınır. `vanilla-override`
kapalıyken vanilla ile özdeş tanımlar atlanır ve değiştirilmiş vanilla olaylar raporlanır.

Masaüstü sandık ekranları varsayılan olarak üretilmiş bir Java konteyner yerleşimi kullanır
(`ui.java-container-layout`). Başlıklar kaydırılmaz ve kırpılmaz, başlık ve envanter etiketleri Java'nın
konumlarını ve çizim sırasını kullanır, sandık, oyuncu envanteri ve kısayol çubuğu satırları 1 ile 6 sandık
satırı için Java'nın aralığını korur. Kısmi arayüz tanımları Bedrock'un vanilla arayüzüyle birleştirilir.
Pocket arayüz profili (telefonlar, tabletler) aynı yerleşimi kullanır
(`ui.pocket-container-layout: java`); Bedrock'un kendi pocket ekranları başlığı bir başlık çubuğuna, menü
görsellerini yuvaların arkasına koyar. Windows'ta pocket profiliyle ölçüldü: iki gerçek Survival menüsü tam Java'nın
konumuna oturur; sohbet, aksiyon çubuğu, boss çubukları, yan panel, başlıklar ve isim plakaları masaüstündeki gibi
eşleşir. Diğer konteynerler vanilla Bedrock yerleşimini korur.
[Konteyner yerleşimi incelemesine](CONTAINER_LAYOUT_2026-10-03.md) bakın.

Yazı, Bedrock oyuncuları için varsayılan olarak Java font ölçüleriyle yerleştirilir (`ui.java-text-layout`).
Tüm paketlerin font tanımları Java gibi birleştirilir; boşluk sağlayıcıları, negatif yükseklikli bitmap'ler,
ekran dışı aralık bitmap'leri ve boş TrueType glifleri görünmez aralık glifleriyle birebir ilerlemelere
dönüşür; glif kenar payları düzeltilir; Java'nın `minecraft:default` veya adlandırılmış fontlarda yeniden
eşlediği karakterler Bedrock'un gliflerinin yerini almak yerine özel kullanım takma adları alır. Sandık
başlıkları Java konteyner başlangıcını kullanır ([yazı yerleşimi incelemesine](TEXT_LAYOUT_2026-10-03.md)
bakın). `ui.java-text-surfaces` (varsayılan) ile sohbet, aksiyon çubuğu, başlıklar, boss çubukları, skor
tabloları, varlık adları, yazı görüntüleri ve diğer konteyner başlıkları da yerleştirilir: sola hizalı
satırlar Java'nın göreli konumlarını korur, ortalı satırlar Java'nın tam sayı ortalamasına göre doldurulur.
Ölçülen kaymalar test edilen her yüzeyde sıfırdı; [yazı yüzeyi incelemesine](TEXT_SURFACES_2026-10-04.md)
bakın. İsteğe bağlı `ui.java-item-text` veya proxy'de `bedrock.item-text` açıldığında eşya adları ve açıklamalarındaki özel font karakterleri paket görselleri olarak görünür; Twilight yalnızca Geyser'in gönderdiği yazıyı değiştirir, sunucu eşyalarını hiç değiştirmez. Geyser 2.12.x üzerinde dikey ve yatay yazı görüntüsü billboard'ları tamamen kameraya döner; sola veya sağa çok satırlı hizalamada bilinen Java genişlikleri kullanılır. Renksiz konteyner başlıkları önceden koyulaştırılmış glif kopyaları
kullanır, çünkü Java onları `0x404040` ile çizer ve Bedrock kaynak paketi gliflerini asla renklendirmez
(`ui.java-glyph-tint`). Başka yerlerde Java'nın yazı rengiyle boyadığı bir görsel, dokusunun kendi rengini
korur; örneğin Magic'in asanın rengindeki büyü çubuğu. Kaynak paketi çevirileri Java gibi birleştirilir ve Java yazısı ile Bedrock'un
envanter etiketi için kullanılır (`ui.java-translations`). Öncekilerin üzerine geri alınan yazı ve görseller
sandık başlıklarında, aksiyon çubuğunda ve boss çubuklarında katman başına bir etiketle (en fazla dört)
çizilir (`ui.java-text-layers`); [üst üste görseller, ad etiketleri ve birebir biyomlar](LAYERS_BIOMES_2026-10-04.md)
belgesine bakın. Yazının hemen ardından gelen bir glif bir birim farklıdır. [Arayüz kampanyasına](UI_CAMPAIGN_2026-10-04.md)
bakın: 104 gerçek menü, her pencere ve 97 başlık bandı birebir. Sprite'larını bir paketin yeniden çizdiği boss
çubukları (`boss_bar/<renk>_background`, `_progress`, `notched_*`) bu sprite'larla Java'nın sırasıyla çizilir;
katmanlı olmayan uzun boss çubuğu adları tamamen gösterilir ve CustomNameplates'in varsayılan boss çubuğu
Bedrock'un 256 karakterlik ad sınırına sığar ([özel boss çubukları, CustomNameplates boss çubuğu ve animasyonlu
bir model](BOSSBARS_MODELS_2026-10-05.md) belgesine bakın). Birden çok boss çubuğu Bedrock'ta çubuk başına yaklaşık
bir birim daha aralıklı dizilir. Bir satırda ana fontunda bulunmayan tek bir karakter varsa (`✦`, `❤`, `★` veya Çince, Japonca ve Korece harfler gibi) Bedrock satırın tamamını daha küçük Unicode fontuyla çizer; yanındaki harfler o zaman Java'dakinden küçüktür. İsteğe bağlı `ui.java-tab-names` veya proxy'de `bedrock.tab-names` açıldığında eklentilerin belirlediği Java sekme listesi adları Bedrock oyuncu listesinde görünür; üst ve alt bilgiler, ping ve sekme listesi adı olmadan yalnızca skor tablosu takım önekleri ve soneklerinden oluşan adlar kapsanmaz. Geyser-Spigot'lu Paper'da veya Geyser'in proxy'de çalıştığı twilight-proxy arkasında isteğe bağlı `ui.java-chat-sprites` Java 26.1+ sohbetindeki blok ve eşya sprite'larını ve oyuncu kafalarını sonraki pakette Java boyutunda satır içinde gösterir; tıklama ve üzerine gelme olayları gösterilmez, `fallback` kullanılmaz; Geyser twilight-proxy'deyken proxy yerleştirdiği sprite'ları oyuncunun arka uç sunucusuna bildirir. Java diyalogları sohbetin yazı yerleşimini, özel font simgeleri için paket görsellerini ve çözümlenmiş çeviri anahtarlarını kullanır; düz yazı, eski renkler ve Türkçe harfler değişmez, datapack'lerin kaydettiği ve sunucunun kimlikle gösterdiği diyaloglar ile özel sunucu bağlantısı etiketleri de yerleştirilir; Geyser düğme ipuçlarını göstermez ve yazılan metin, varsayılanlar, eylem kimlikleri, komutlar, URL'ler ve seçenek kimlikleri hiç değişmez.

`ui.sidebar-width: java` ve yeniden derlenmiş Twilight paketiyle uzun yan tablo satırları ve geniş başlıklar paketin kullanıldığı her yerde tam görünür; varsayılan `bedrock` paketi değiştirmez, geniş görsel ve negatif boşluklarla yapılan arka plan panelleri yazıyı yanlış yerleştirebilir ve yan tablonun arka plan rengi ile sekme listesindeki skor tablosu değişmez.

Bir içerik eklentisinin yerleştirilen yazıda değiştirmeden bıraktığı kaydırma etiketleri (ItemsAdder'ın
`:offset_N:` ve `%img_offset_N%`, Nexo'nun ve Oraxen'in `%nexo_shift_N%` / `%oraxen_shift_N%` etiketleri,
CraftEngine, Nexo ve Oraxen'in `<shift:N>` etiketi) yerleşimi, temsil ettikleri kaydırma karakterleri gibi N
birim kaydırır. Yerleşimle 256 piksel veya daha büyük hücre gerektiren glifler kendi
sayfalarını paylaşır; böylece büyük bir menü görseli çevresindeki küçük gliflerin sayfasını artık 8192 kare
yapmaz (büyük bir survival sunucusunun font dokuları yaklaşık 1,9 GiB'tan yaklaşık
0,7 GiB'a indi).

Derleyici tanıları yerleşim olmadan tamamlayıcı düzlem kod noktalarını, hücre dışı taban çizgisi
denetimlerini ve bozuk kaynak PNG verisini reddeder. PNG parça veya zlib sağlama toplamları bozuk korumalı
paketler Java gibi çözülür. Java'nın reddettiği veya bozuk gösterdiği içerik (bozuk font dosyaları,
okunamayan TrueType fontlar, hiçbir pakette bulunmayan ses dosyaları, dokular veya modeller, ekran
boyutunda kaplama glifleri, `vanilla-override` olmadan değiştirilmiş vanilla ses olayları) Java'nın
gösterdiği şekilde dönüştürülür ve `build-report.json` içinde bildirim olarak raporlanır; katı derlemeyi
durdurmaz. Yedi üretim sunucusunun tam derlemeleri varsayılan yapılandırmayla katı yayını geçti. Çalışma
zamanı font sınırlamaları ayrıdır: Bedrock bitmap glifleri yazı rengiyle renklendirmez (renksiz başlıklar
koyulaştırılmış kopyalar kullanır; diğer açık renkler görseli koyulaştırmadan korur) ve yüksek çözünürlüklü
veya kesirli ölçekli glif dokuları arayüz birimlerine indirgenir. Eşya adları ve açıklamaları varsayılan olarak ham
karakterlerini korur. En son eşlenmiş testler altı ölçü denemesini, 36 gerçek glifi ve altı ek arayüz/HUD
görselini kapsar. Sohbette çizilen büyük görseller etkileşimli menü veya dinamik HUD eşdeğerliğini
kanıtlamaz. Atlas sayfaları 8192 kareye (sayfa başına 256 MiB ham RGBA) ulaşabilir; kısıtlı cihaz kabulü
doğrulanmadı.

Nota bloğu, mantar bloğu ve tuzak teli üzerindeki özel bloklar (ItemsAdder'ın `REAL_NOTE` blokları, CraftEngine'in
blokları) dönüştürülür: özel modeli olan her Java durumu bir Bedrock bloğu olur (yüz başına
doku ve Java döndürmesiyle tam küpler, diğer şekiller blok geometrisiyle), açılışta Geyser'a kaydedilir ve bir blok
gibi çizilen eşyalar onu envanterde ve yere düştüğünde 3B gösterir. Paper 26.2 ve Geyser-Spigot üzerinde Survival'ın
ItemsAdder ve CraftEngine içeriğiyle canlı test edildi: madenler, döndürülmüş CraftEngine çekmeceleri, mantar bloğu
süslemeleri ve tuzak teli bitkileri çizilir; bir maden eşyası iki istemcide de 3B blok olarak düşer.
[Wiki'ye](../WIKI.md#özel-bloklar) bakın.

Keşif sayaçları sesleri, blok durumlarını, `.bbmodel` dosyalarını ve datapack biyom tanımlarını da kapsar.
Üretim dönüşümü, kalan her alt sistem yapısal testlere ve gerçek Java/Bedrock kabul kanıtına sahip olana
kadar kapılı kalır:

- shader menüleri ve dinamik HUD durumu;
- mobilya, moblar, kemikler, animasyonlar, çarpışma kutuları ve ekipman;
- bu vanilla durumlar ve `generation.multipart-blocks` dışındaki özel bloklar (kapılar, tuzak kapıları, merdivenler, basamaklar, örsler ve basınç plakaları);
- sağlayıcının tetiklediği özel ses olayları için canlı Bedrock oynatım kabulü;
- aynı anda 25'ten fazla farklı özel biyom görünümü (geri kalanlar en yakın görünümü paylaşır);
- yol noktası simgeleri.

#### Vanilla koruma

`vanilla-override` varsayılan olarak `false`. Twilight yalnızca algılanan özel eşya tanımlarını veya eski
override değerlerini eşler. Dokunulmamış vanilla bir eşya yığını için eşleme üretmez. Basit özel eşyalar
vanilla Bedrock sunum anlamını yeniden kullanabilir; karmaşık özel şekiller kendi geometrilerini ve
dönüşümlerini korur.

#### Geyser dağıtımı

Kullanılabilen Bedrock istemcisi Geyser 2.11.3 ve 2.12.0'a bağlanamadığı için 1.0.2 varlık modelleriyle bu
sürümlerde yalnızca açılış ve model tanımı kaydı kontrol edildi. BetterModel ve ModelEngine için Bedrock'ta
canlı çizim Geyser 2.12.1 ile doğrudan, Velocity üzerinden ve BungeeCord üzerinden kontrol edildi.
57 modelli ModelEngine sahnesi de üç bağlantı türünde, ModelEngine vuruşları doğrudan, Velocity üzerinden ve
Folia'da canlı test edildi. Oyuncularınızın Bedrock
protokolünü destekleyen bir Geyser derlemesi seçin.

Çalışma zamanı köprüleri Geyser 2.12.2'yi (derleme 1332) de hedefler: Geyser sembolleri kontrol edildi, eşya
modelleri, eşya görüntüleri ve eşya çerçeveleri canlı test edildi. Geyser 2.12.2 açılışta
`client.discovery.minecraft-services.net` ve `authorization.franchise.minecraft-services.net` adreslerine bağlanır;
güvenlik duvarı veya JVM hosts dosyası bunları engellerse Geyser kapanır ve Bedrock oyuncuları katılamaz;
bu Geyser'ın kendi gereksinimidir.


Twilight yalnızca `packs/twilight.zip`, `custom_mappings/twilight_*` ve dağıtım manifestine kaydedilmiş,
açıkça üretilmiş dil geçersiz kılma dosyalarının sahibidir. Dağıtım tüm dosyaları hazırlar ve karmasını
alır, önceki sahip olunan kümenin anlık görüntüsünü alır, desteklenen yerlerde atomik değiştirmeyle yayımlar,
hata durumunda geri alır ve varsayılan olarak üç anlık görüntü saklar. Dağıtım ve geri alma eşlemeleri
açılış anlık görüntüsüyle karşılaştırır: bir fark gerekli bir sunucu yeniden başlatmasını raporlar ve etkisiz
Geyser yeniden yüklemesini bastırır. Yapılandırma yeniden yüklemesi bu durumu korur. Değişmemiş eşlemeler
denetimli bir kaynak yeniden yüklemesine izin verir. İlgisiz Geyser dosyaları asla kaldırılmaz.

Sağlayıcı yeniden yükleme/paket komutları ve desteklenen tamamlanma olayları geciktirilerek birleştirilir.
Twilight yeniden derlemeden önce gerçek kaynak baytlarının ve canlı eşya tanımlayıcılarının karmasını alır,
içerik değişmediğinde yinelenen dağıtımları atlar ve komutları döndükten sonra yazmayı bitiren sağlayıcılar
için gecikmeli bir yerleşme denetimi yapar.
