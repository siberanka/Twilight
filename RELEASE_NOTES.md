# Twilight 1.0.7 - stable

> Türkçe: [aşağıda](#türkçe)

2026-12-25.

Twilight 1.0.7 collects the four 1.0.7 prereleases and corrects how name plates and boss bars look on Bedrock. Existing configurations keep working.

**Name plates and speech bubbles.** Plates built from several images (CustomNameplates) keep Java's layout on Bedrock: the parts touch, the text sits on the plate, coloured backgrounds keep their colour, and a bubble's or plate's text is no longer hidden behind its image. Text displays that ride a player, villager, animal or mob float at Java's height, also when they get on it after they were shown.

**Boss bars.** Bars keep Java's order; before, Bedrock players could see them in a different order after joining or changing worlds. They no longer disappear now and then after a world change. With packs that replace the boss bar sprites, such as BetterHud's, titles no longer stay about four times too long, and a BetterHud bar's fill stays in its frame next to other plugins' bars. Layered bars stay layered with more colours and with percent signs, and `80%` no longer reads `80%%`.

**ModelEngine and BetterModel.** With `models.render: auto`, animations of models saved with Blockbench 4.x or older play in the right direction, ModelEngine models stay on their seat and on the ground, models that ride a mob sit at Java's height, and models with inverse kinematics use display mode. `/twilight diagnose` shows whether each model plugin is attached.

**Networks.** twilight-proxy no longer stays on an older pack when a server builds twice within 30 seconds, and furniture or model bones are no longer missing after a player joined while the proxy's Geyser was still starting.

**New content without a restart, where Geyser supports it.** If the running Geyser offers a content refresh for plugins, new items, blocks, heads, models and mob skins reach players who join afterwards. **Geyser's official builds do not offer it**; with them new content still needs a restart.

**Magic.** Magic's pack is converted without any setup. Magic only sends players a web address, so before, its wands and icons were missing on Bedrock unless the file was added by hand. Its wand GUI shows for Bedrock players too, with Magic's own default settings. After the first build, restart once.

**Builds.** `/oraxen reload all` and `/nexo reload` no longer publish an incomplete pack in between, a datapack `item_model` without a namespace no longer stops the build, and items a menu gives are learned right after the click with `geyser.learn-inventory-items`.

**Known.** Bedrock draws a whole line in its smaller Unicode font when the line contains one character its main font lacks, such as `✦`, `❤`, `★` or Chinese, Japanese and Korean letters. It shows at most eight boss bars and does not tint pack images with the text colour.

**Upgrade.** Replace both JARs with 1.0.7 and restart. After the next build, restart once more so Geyser loads the corrected models. If automatic builds are off, run `/twilight build` first.

**Credit.** Provider diagnostics ([#6](https://github.com/siberanka/Twilight/pull/6)), inventory learning after clicks ([#7](https://github.com/siberanka/Twilight/pull/7)) and the runtime refresh ([#8](https://github.com/siberanka/Twilight/issues/8)) were proposed by [ege-kilavuz](https://github.com/ege-kilavuz). siberanka designed and wrote them independently.

**Tested.** 1467 automated tests passed. Restarts, pack updates, rejoining and server switches passed on Paper 1.21.4, 26.3 and 26.4, Folia, and behind Velocity and BungeeCord. CustomNameplates, TAB, AuraSkills, Magic and BetterHud were compared side by side on Java 26.3 and the current Bedrock client, each alone, in pairs and all together with edited configurations, and all together with the default ones. BetterModel, ModelEngine and the opt-in text settings were checked on real clients too.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled; for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer. The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

The notes below describe the 1.0.7 prereleases and earlier releases.

---

## Twilight 1.0.7-pre.4 - prerelease

2026-12-24.

**Fixed.** twilight-proxy no longer stays on an older pack when a server builds twice within 30 seconds. The server ignored the request for the second pack, and the proxy received it only when another player joined or the pack was built again. A newer pack is now transferred at once, and a request that cannot be served yet is followed by a new offer 45 seconds later. Proxies that read the pack from the server's folder on the same machine were not affected.

A player who joined through twilight-proxy before its Geyser had finished starting made the server build once without and once with the models of item displays, and furniture or model bones could be missing on Bedrock until the next join. The proxy now waits until Geyser knows its display entity before it tells the server what it shows.

The pack transfer fix is in Twilight on the servers and the display fix in twilight-proxy: replace both JARs and restart. A single server without a proxy gains nothing over 1.0.7-pre.3.

**Tested.** 1425 tests passed. With two builds a few seconds apart, the newest pack reached the proxy on Velocity and BungeeCord; with 1.0.7-pre.3 it did not on Velocity. The platform matrix (Paper 1.21.4, 26.3 and 26.4, Folia) and the proxy matrix (Velocity with Paper 1.21.4 and 26.4, BungeeCord) passed. The runtime refresh, tested with a build of Geyser that offers it, published new content on Paper, Folia, Velocity and, for the first time, BungeeCord; after a refresh that failed, the next one published the waiting changes on Paper and Folia. In a game on Bedrock, the HUD, CustomFishing, dyed item, weapon, menu, chat head and seat stages looked the same as in earlier releases, and models of ModelEngine R4.1.0, R4.1.1 and R4.2.0 and BetterModel 3.8.0 matched between `auto` and `display`.

The notes below describe 1.0.7-pre.3 and earlier releases.

---

## Twilight 1.0.7-pre.3 - prerelease

2026-12-23.

**New content without a restart, where Geyser supports it.** Some Geyser builds offer a content refresh for plugins (`GeyserApi#refreshCustomContent()`). When the running Geyser has it, Twilight uses it after a deployment: new and changed items, blocks, player heads, entity models, mob skins and trident projectiles reach Bedrock players who join afterwards, on a server and on twilight-proxy. **Geyser's official builds do not offer it; with them nothing changes** and new content still needs a restart. Twilight does not ship or recommend such a build.

Connected players keep the content they joined with, so they do not see a model added since then. They are told once to reconnect; `geyser.runtime-refresh-players` can disconnect them instead or do nothing. When a refresh fails or takes longer than five minutes, the log names the cause and Twilight asks for a restart as before. `geyser.runtime-refresh: off` turns it off; the proxy has the same keys under `item-mappings`.

**Fixed.** Item displays that ride a mob sit at Java's height on Bedrock. BetterModel models in display mode were too low, by 0.55 block on a zombie and 0.19 block on a pig.

**Credit.** The runtime refresh was proposed by [ege-kilavuz](https://github.com/ege-kilavuz) in [#8](https://github.com/siberanka/Twilight/issues/8). siberanka designed and wrote Twilight's side independently.

**Tested.** 1421 tests passed. With official Geyser, the platform matrix (Paper 1.21.4, 26.3 and 26.4, Folia) and the proxy matrix (Velocity with Paper 1.21.4 and 26.4, BungeeCord) passed. With a test build of Geyser that offers the refresh, new content was published without a restart on Paper 26.3, Folia 26.3 and Velocity; a refresh that Geyser rejected kept the restart notice, and the next successful one published the waiting changes. On Bedrock, on Paper 26.3, an item, a block, a conditional mob skin, a trident projectile and a BetterModel model added while the server ran showed after a reconnect, and a player who stayed connected kept the earlier content; a new item was also checked through Velocity. A runtime refresh was not tested on BungeeCord. In display mode, BetterModel models on a pig, a cow and an iron golem stand at the same height as in `auto`.

The notes below describe 1.0.7-pre.2 and earlier releases.

---

## Twilight 1.0.7-pre.2 - prerelease

2026-12-23.

**Fixed.** ModelEngine and BetterModel models saved with Blockbench 4.x or older now play their animations on Bedrock in the right direction with `models.render: auto`. Their X and Y rotations and sideways movement were mirrored, so arms, wings, necks or whole bodies could bend the wrong way, while `render: display` was correct. Models saved with Blockbench 5 were not affected.

With `models.render: auto`, ModelEngine models no longer move away from their seat as they turn. When a model's root bone was not centred in Blockbench, the body turned around that bone instead of the model's origin, so a rider looked misplaced: about 0.28 block for a root bone 2.25 pixels off centre, and twice that at scale 2. This happened with every ModelEngine version.

With `models.render: auto`, ModelEngine models stand on the ground instead of 0.125 block below it.

Models that use inverse kinematics are now shown in display mode, with the reason `inverse-kinematics`, because Bedrock cannot solve the chain. Before, the affected limbs silently kept the wrong pose. This covers BetterModel models with an IK target and ModelEngine R4.2.0 or later, including chains added by other plugins; older ModelEngine versions ignore IK, so their models are unchanged.

Replace the JAR and restart; after the next build, restart once more so Geyser loads the corrected models. If automatic builds are off, run `/twilight build` first.

**Tested.** 1382 tests passed. In a game on Bedrock, 1.0.6, this version and `render: display` were compared side by side with ModelEngine R4.1.0 (Paper 1.21.4), R4.1.1 and R4.2.0 (Paper 26.3) and BetterModel 3.8.0: standing, turning, scaled, walking, ridden, removed and after a rejoin. With ModelEngine, `auto` now matches `display` within a few pixels. 244 real models converted by 1.0.6 and by this version differ only where the fixes above apply. The platform matrix (Paper 1.21.4, 26.3 and 26.4, Folia), the proxy matrix (Velocity with Paper 1.21.4 and 26.4, BungeeCord) and the HUD, CustomFishing, dyed item, weapon, menu, chat head, reload and crash stages of 1.0.6 gave the same results as 1.0.6.

**Known.** In display mode, BetterModel models that ride a mob are too low on Bedrock (0.19 block on a pig, more on taller mobs), as in every earlier version. The next prerelease corrects this.

The notes below describe 1.0.7-pre.1 and earlier releases.

---

## Twilight 1.0.7-pre.1 - prerelease

2026-12-22.

`/twilight diagnose` starts its entity model section with a `Model provider` line for each of ModelEngine and BetterModel: `not installed`, `disabled`, `<version>: attached`, `<version>: attached (incomplete, missing ActiveModel.getScale)` (ModelEngine only), or `<version>: API not reachable (<missing class or method>); its models stay in display mode`. The incomplete and unreachable cases were previously silent and are now also logged once as warnings.

With `geyser.learn-inventory-items` on, the player's inventory and cursor are checked half a second after an inventory click or drag, including when a menu plugin cancels a click and gives the item itself, and after a hand swap. Previously these items waited for inventory close, pickup, join or quit. Items given later than half a second still wait for the next of those events; the clicked menu icon is never learned.

Both ideas came from [ege-kilavuz](https://github.com/ege-kilavuz): provider diagnostics ([#6](https://github.com/siberanka/Twilight/pull/6)) and inventory learning ([#7](https://github.com/siberanka/Twilight/pull/7)). siberanka reimplemented and extended both with independent code and tests.

**Tested.** 1360 tests passed. Live on Paper 26.3 with Geyser 2.12.2: ModelEngine R4.1.1 is reported as attached, and a plugin named ModelEngine without its API gives one warning and the same line in the diagnostics. A Bedrock player riding a test model sat in the same place with `models.render` set to `auto` and `display`. An item given by a menu that cancels its clicks was learned while the menu was still open, and its icon was not; with the setting off nothing was stored.

The notes below describe 1.0.6 and earlier releases.

---

## Twilight 1.0.6 - stable

2026-12-19.

Twilight 1.0.6 collects the eighteen 1.0.6 prereleases into one stable release. Everything new is either on by default because it only matches Java more closely, or opt-in where it changes what Bedrock players see.

**HUDs and text as on Java.** Action bar, boss bar and title HUDs built from overlapping glyphs keep their Java layout on Bedrock: CustomNameplates, TAB, AuraSkills, Magic, BetterHud (when it sends its HUD to Bedrock) and CustomFishing's minigame bars, alone or together. Boss bars use Java's colours, legacy unicode characters keep their Java widths, and overlay chat is shown like the action bar. Java dialogs (1.21.6+) show custom-font icons and translations in Bedrock forms, including dialogs that datapacks register and servers show by id and custom server link labels. Text displays with vertical or horizontal billboards or left/right alignment face and line up as on Java.

**Opt-in Java text in more places.** `ui.java-item-text` (proxy: `bedrock.item-text`) shows pack images in item names and lore. `ui.java-tab-names` (proxy: `bedrock.tab-names`) shows plugin-set tab list names in the Bedrock player list. `ui.sidebar-width: java` shows long sidebar titles and lines in full. `ui.scoreboard-numbers` hides sidebar numbers or follows Java's number formats. `ui.java-chat-sprites` draws Java 26.1+ chat block and item sprites and player heads inline, with Geyser on the backend or on twilight-proxy.

**Items and models.** Items defined in Java 1.21.4+ item definitions (for example Magic's wands) become Bedrock custom items. Datapack villager and wandering trader trades get Bedrock mappings. With `geyser.learn-inventory-items`, custom items players receive after a build are learned for the next automatic build and kept up to date. With `generation.held-weapons`, custom bows and crossbows switch their pull models at Java's times. Dyed items in item displays (furniture, decorations) use Java's exact colours. Custom tridents get the Riptide launch. Player skins are cleaned up as Java does, so legacy skins such as Notch's no longer show a black square.

**Operator menu.** `/twilight menu` (alias `gui`, permission `twilight.admin`) opens a menu for Twilight's operations and source switches: a chest on Java, a native form for Bedrock players with Geyser on the same server.

**Upgrade.** Replace both JARs with 1.0.6 and restart. The next build may change item mappings; restart the server or proxy running Geyser when Twilight's log asks for it. Existing configurations keep working; new settings get their defaults. Opt-in features stay off until enabled. Skins cached by earlier versions are reused.

**Tested.** 1349 tests passed. Before the release every stage of a repeated campaign passed on the release candidate: the platform matrix (Paper 26.4, 26.3 and 1.21.4 with two Geyser builds, Folia 26.3: fresh install, restarts, commands, every generation switch, a broken source archive, reload and build storms) and the proxy matrix (Velocity with Paper 1.21.4 and 26.4, BungeeCord). On Paper 1.21.4 and Folia 26.3, a missing configuration, CRLF line endings, a corrupt learned file, reloads, kills and stops during builds and deploys, Geyser reloads and rollbacks kept the last good pack; on Paper, 20 Java bots joined during a build. A Windows Bedrock client checked the HUD plugin set (CustomNameplates, TAB, AuraSkills, Magic, BetterHud), CustomFishing and EcoItems, dyed item displays, weapons (bow and crossbow pull times, trident, Riptide, shield, sword, elytra, furniture), learned items after a restart, the operator menu, datapack dialogs, chat sprites and player heads (also with Geyser on Velocity) and item text in survival and creative inventories.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled; for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer. The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

The notes below describe the 1.0.6 prereleases and earlier releases.

---

## Twilight 1.0.6-pre.18 - prerelease
2026-12-19.

**Fixed.** A server stopped within seconds of starting no longer logs a warning with a stack trace from the background scan of plugin configurations for player heads; the scan now ends quietly when Twilight is disabled.

**Tested.** With `ui.java-item-text`, a named item with a pack icon kept its icon in the Bedrock hotbar, and moving it in the creative inventory left the server's item unchanged (the icon character is still in its name). On Geyser 2.12.2, with `generation.held-weapons` on and off, a custom trident with Riptide III launched the Bedrock player in rain in every attempt, about as far as the vanilla trident; a custom trident without Riptide was thrown. The wiki no longer says that the client does not charge custom tridents. The proxy matrix, Stage C restarts and reloads, HUD, CustomFishing and dye checks passed again on 1.0.6-pre.17.

---

## Twilight 1.0.6-pre.17 - prerelease
2026-12-19.

**Player heads in chat.** With `ui.java-chat-sprites` on, Java 26.1+ player head objects (`"object":"player"`) are now drawn inline as 8x8 faces at Java size, with the hat layer when the object asks for it, instead of text such as `[Notch head]`. The skin comes from the object's own textures, from players who joined the server, from the Mojang profile service by name or UUID (when `generation.download-vanilla-assets` is on, cached in `plugins/Twilight/cache/chat-head-profiles.txt`) or else from Java's default skin for that player, as Java picks it. Heads work with Geyser on the backend and on twilight-proxy.

**Fixed.** Servers whose packs have no custom fonts now learn chat sprites and heads. Before, nothing was learned until a pack with a text layout existed, so the opt-in sprites of 1.0.6-pre.7 never appeared on such servers. Player skins are cleaned up as Java does: a legacy 64x32 skin's hat layer that has no see-through pixel is ignored, so heads such as Notch's no longer show a black square, in chat or on head models. Skins cached by earlier versions are reused without downloading them again.

**Tested.** On Paper 26.3 with Geyser and no custom fonts, a Bedrock client first saw head names; the server learned the heads, built the pack and after rejoining drew Notch's and jeb_'s faces from Mojang, the client's own Floodgate skin and Java's default skin for an unknown offline name. On Velocity with Geyser on the proxy and Paper 1.21.11 behind it, a head and a block sprite were learned from the proxy and drawn after the rejoin.

---

## Twilight 1.0.6-pre.16 - prerelease
2026-12-19.

**Chat sprites behind twilight-proxy.** With Geyser on twilight-proxy, the proxy now reports the Java chat block and item sprites it lays out to the backend the player is on, over the signed pack channel. With `ui.java-chat-sprites` on that backend, they are drawn inline after its next build, as with Geyser on the backend. Update Twilight and twilight-proxy together.

**Dialogs shown by id.** Dialogs that datapacks register and servers show by id (`namespace:id`, including pause-menu and quick-action dialogs) now get the Java text layout and custom-font icons on Bedrock, like inline dialogs. Custom server link labels in the server-links dialog get the same layout.

**Fixed.** A newly seen chat sprite now always starts a pack build. Before, the automatic build was skipped when nothing else had changed, so a new sprite appeared only after another change or `/twilight convert`.

**Note.** The 1.0.6-pre.11 notes listed emoji missing from Bedrock's font as a limit. Neither Minecraft's fonts nor CustomFishing's pack draw its fishing rod emoji, so Java shows the same missing-character box.

**Tested.** On Velocity with Geyser and Floodgate on the proxy and Paper 1.21.11 behind it, a Bedrock client saw a diamond block sprite as a name; the backend learned it from the proxy within seconds and built the pack, and after rejoining the sprite was drawn inline in chat. On Paper 26.3 with Geyser, a datapack dialog shown by id showed its icons in the title, body and button, where 1.0.6-pre.15 showed plain letters; inline dialogs were unchanged.

---

## Twilight 1.0.6-pre.15 - prerelease
2026-12-19.

**Learned items stay current.** With `geyser.learn-inventory-items`, a learned item whose components change while its model stays the same, for example an elytra given new wings, is updated at the next pack build. Before, the first saved form came back after a restart, and a custom elytra could lose its wings on Bedrock.

**Tested.** On Paper 1.21.4 with Geyser and a Bedrock client, a custom elytra kept its wings after a restart with `elytra-override`, standing and gliding; with `elytra-per-player` the wearer saw the custom wings and a vanilla elytra stayed vanilla. Bow and crossbow pull models, the operator menu, HUD plugins, CustomFishing and dyed item displays were checked again, and unusual situations (missing or CRLF config, damaged learned-item file, reload or stop during a build, `geyser reload`, 20 players joining during a build, rollback) passed. 1235 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.14 - prerelease
2026-12-19.

**Bow and crossbow pull models.** With `generation.held-weapons`, custom bows now switch their pull models on Bedrock at Java's draw times (0.65 and 0.9 seconds). Custom crossbows show their three charging models at Java's times (0.725 and 1.25 seconds without Quick Charge). On current Bedrock clients the bow stayed on its idle model while drawing, and the crossbow stayed on its first charging model until loaded. Bows in older packs that list pull models with `pulling` and `pull` predicates get the bow fix in the default configuration as well.

**Inventory item learning keeps items across restarts.** With `geyser.learn-inventory-items`, items a player received by command or from a plugin are now saved at every pack build and when the player leaves. Before, a restart before that player opened an inventory or joined again dropped those items from the Bedrock pack until another build and restart.

**Upgrade.** Rebuild the pack and restart the server so Geyser loads the new bow and crossbow files.

**Tested.** On Paper 1.21.4 with Geyser and a Bedrock client, measured from the moment of the click: the bow showed its first pull model at 0.2 and 0.44 seconds, the second at 0.68 and the third from 0.92 seconds. The crossbow showed its first charging model up to 0.59 seconds, the second at 0.87 and 1.16, the third at 1.44 and its loaded model afterwards. Custom tridents, shields and swords, the offhand item during a bow draw in third person, furniture and elytra were checked in the default configuration and with every generation option on. Learned items stayed in the build after a restart. 1235 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.13 - prerelease
2026-12-19.

**Dyed item displays.** When an item definition tints a layer with `minecraft:dye` and the displayed stack has `dyed_color`, dyed items in Java item displays, including furniture and decorations, now match Java's colour on Bedrock. The texture is multiplied by the dye: white becomes the dye colour, grey a darker shade and black stays black, instead of the lighter half-strength overlay.

**Pack builds and limits.** The server remembers each displayed dye colour in `displayed-items.txt`, up to 16 colours per item model. The next pack build adds a pre-coloured model for each remembered colour, which Bedrock players then receive. Until that build and for colours beyond 16, the previous overlay is used. ModelEngine and BetterModel bone tints, damage flashes and custom model data colours still use the half-strength overlay because they change at run time.

**Upgrade.** Nothing needs configuring; colours appear after the next pack build once the dyed items have been shown.

**Tested.** On Paper 1.21.4 with Geyser 2.12.2 and a Bedrock client, red, green, blue, white and undyed cubes matched Java's multiplied colours. The Velocity and BungeeCord proxy matrix passed. 1234 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.12 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-19.

**Operator menu.** `/twilight menu` (alias `gui`, permission `twilight.admin`) opens an in-game menu for players. The console continues to use subcommands; existing commands are unchanged. Status, Scan, Convert, Deploy, Roll back, Reload, Diagnose, Network and Sources run their corresponding command operations. Results appear in chat and long operations run in the background. Roll back restores the previous Geyser snapshot, like `/twilight rollback`.

**Sources.** The page shows the `sources.providers` mode and installed status of ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel, ModelEngine, CustomNameplates, BetterHud and RealisticSeasons. Selecting a provider cycles its mode through auto, generated, contents and off; a switch controls world datapacks (`sources.datapacks`). Each change writes only that value to `plugins/Twilight/config.yml`, preserving comments, other settings and layout, then reloads the configuration. Changes are refused while another Twilight operation runs. Use Convert to rebuild the pack with the new sources; Back returns to the main page.

**Player menus.** Java players get a chest menu whose items cannot be taken. Bedrock players joining through Geyser on the same server get a native form with the same buttons; those behind a Velocity or BungeeCord proxy running Geyser get the chest menu shown by Geyser. `/twilight menus` excludes Twilight's own menu from its report.

**Upgrade.** Nothing needs configuring.

**Tested.** On Paper 1.21.4 with Geyser 2.12.2, a Java test client checked every chest button, mode switches, item protection and closing the menu on permission loss; a Bedrock client checked the form, status, sources, mode switch and back. On Folia 26.3, a Bedrock client checked the form, sources and mode switch. After switching every mode back, `config.yml` was byte-for-byte the original. 1229 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.11 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-19.

**Layered titles and subtitles.** With `ui.java-text-surfaces` and `ui.java-text-layers` (both default), images and text drawn over each other use one label per layer, up to four, as the action bar already did. This includes CustomFishing's minigame bar, target area and pointer. Ordinary titles and subtitles look as before; Bedrock's title box remains for ordinary titles and is omitted for layered ones because Java draws no box.

**Note.** Emoji that no font provides, such as the fishing rod in CustomFishing competition messages, show as a missing-character box on Java and on Bedrock alike; neither Minecraft's fonts nor CustomFishing's pack draw it.

**Upgrade.** Nothing needs configuring; the next pack build applies the change.

**Tested.** On Paper 26.3 with Geyser 2.12.2 and a Bedrock client, CustomFishing 2.3.29 with its resource pack showed its minigame subtitle bar, composed as CustomFishing composes it and sent as a title, with the target area and pointer where Java's font widths place them; competition messages, items and the market menu were checked. EcoItems 2026.50 free edition with eco 2026.50 showed item names; the free edition has no custom textures to convert. CustomNameplates, TAB, AuraSkills, Magic and BetterHud together looked as in 1.0.6-pre.10. 1217 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.10 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-19.

**BetterHud on Bedrock.** BetterHud's `config.yml` setting `disable-to-bedrock-player` decides whether it sends its HUD to Bedrock players; its default is `true`. With `false`, Twilight shows that HUD where Java draws it. Twilight reads the pack's core text shader, including its Minecraft 26.2 file name, which moves HUD glyphs to screen positions through an encoded ascent; it compiles the glyphs with their real ascent and screen position and adds HUD panels to the Bedrock HUD screen. Each part of the boss bar line belonging to one screen position has its own hidden boss bar at Java's position. Glyphs drawn over each other, such as fills over frames or a second row under the first, use separate layers in Java's drawing order. The rest of the line, including other plugins' boss bar lines merged by BetterHud, keeps the usual boss bar layout. A rebuild with BetterHud's pack among the sources is required; there is no Twilight setting. With BetterHud's default nothing changes.

**Known limits.** Bedrock draws at most eight boss bars, shared by the HUD and other boss bars. Other plugins' bars keep their places; HUD layers that no longer fit, such as a fill over a frame, are left out while those bars are shown. Where BetterHud's HUD overlaps another plugin's line on Java (its compass over CustomNameplates' info line), it overlaps the same way on Bedrock.

**Upgrade.** Set `disable-to-bedrock-player: false` in BetterHud's `config.yml`, then rebuild the Twilight pack with BetterHud's pack among the sources.

**Tested.** On Paper 26.3 with Geyser 2.12.2 and a Bedrock client, using an edited BetterHud configuration that sends its HUD to Bedrock, the compass and health, armour, food and air bars sat at Java's positions when idle, after damage, with a Magic wand and with other boss bars added. CustomNameplates, TAB, AuraSkills, Magic and BetterHud (default, Java only) together looked as in 1.0.6-pre.9; with BetterHud's Bedrock HUD on, all of these plugins were shown as well. 1215 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.9 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-18.

**Datapack trades.** Minecraft 26.x defines villager and wandering trader trades in `data/<namespace>/villager_trade/...json`. Datapack discovery reads the stacks trades give and want and applies `given_item_modifier` only to the given stack, giving trade-only custom results Bedrock mappings. This is on by default within datapack discovery and only adds items.

**Inventory items.** Opt-in `geyser.learn-inventory-items` (default `false`) notices items with an item model or custom model data obtained after the last pack build, such as plugin rewards or datapack loot, on join, pickup or inventory close. It remembers at most 2048 items in `plugins/Twilight/inventory-items.txt` using Paper item serialization and schedules an automatic build about a minute later, even if the player is offline by then. Items already in the last build never trigger a build; no `/twilight convert` is needed.

**Known limits.** Items placed directly in an inventory are noticed at the next inventory close, pickup or join, not instantly. Loot functions that only change counts, names, lore or enchantments are not evaluated; they do not change an item's appearance. Backend biome changes alone do not trigger a build.

**Upgrade.** Trade reading is part of datapack discovery. To learn inventory items, set `geyser.learn-inventory-items: true` in the geyser section and restart. As with any custom item change, Geyser needs the restart described by `geyser.restart-for-item-changes`.

**Tested.** On Paper 26.3 with Geyser 2.12.2, a stick with a pack item model given after the build was learned and mapped by the automatic build (3 custom items instead of 2); with the setting off no build happened. 1197 backend tests (1 skipped) and 92 proxy tests passed.

## Twilight 1.0.6-pre.8 - prerelease

2026-12-18.

**Sidebar width.** Bedrock cuts objective titles at 170 pixels and lines at 100 pixels, ending them with `...`; Java grows the sidebar instead. `ui.sidebar-width: java` replaces the sidebar body in the Twilight pack with its own layout without these cuts, showing long lines and wide custom-font titles such as logos in full. Score numbers still follow `ui.scoreboard-numbers`. This works wherever the Twilight pack is used, including Paper backends with Geyser-Spigot and setups behind twilight-proxy, because the backend builds the pack.

**Known limits.** Titles combining a wide image with negative spaces for a background panel are not yet placed like on Java: text can land next to the image instead of over it. The sidebar background colour and tab list scoreboard are unchanged.

**Upgrade.** Set `ui.sidebar-width: java` and rebuild the pack. The default is `bedrock`; leaving it there keeps the pack exactly as before.

**Tested.** On Paper 26.3 with Geyser 2.12.2, a 64-pixel logo title, icon lines and an 83-character line appeared in full with `java`; with `bedrock` the long line was cut as before. 1193 backend tests (1 skipped) and 92 proxy tests passed.

## Twilight 1.0.6-pre.7 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-18.

**Chat sprites.** Java 26.1+ chat can contain block or item object components, for example `{"type":"object","atlas":"minecraft:blocks","sprite":"block/stone"}` in tellraw or plugin messages. Geyser shows a name such as `[block/stone]`. When enabled on Paper with Geyser-Spigot, Twilight remembers up to 1024 used sprites in `plugins/Twilight/chat-sprites.txt` and schedules a pack build about a minute after a new one appears. The next pack draws them inline at Java size in Bedrock chat and other text surfaces using the text layout.

**Known limits.** Until the new pack is built and the player has it, sprites show as names. Up to 512 sprites enter a pack; textures come from server resource packs or official vanilla assets downloaded when `generation.download-vanilla-assets` is on (default). Animated, non-square and missing textures are skipped and keep their names. Player head objects (`"object":"player"`) remain text such as `[Notch head]`; click and hover events are not shown because Bedrock chat has no clickable text, and `fallback` is not used. Sprites are not learned with Geyser on twilight-proxy, where chat is laid out on the proxy.

**Upgrade.** On Paper backends with Geyser-Spigot, set `ui.java-chat-sprites: true`, enable `ui.java-text-layout` and restart. The setting defaults to `false`; when off, no file or extra pack content is created and chat stays as before.

**Tested.** On Paper 26.3 with Geyser 2.12.2, a stone block sprite, a diamond item sprite and a sprite between coloured text appeared inline after one restart; with the setting off chat looked as before. 1190 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.6 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-18.

**Tab list names.** When enabled, names set by plugins for the Java tab list, including text ranks, become Bedrock player-list names shown on the pause screen, including above the player's own character. They appear as plain text: Bedrock's player list writes colour codes out as letters and has no pack images, so colours and custom-font icons are left out. Geyser otherwise ignores Java tab list names and shows plain usernames. Changes are resent, cleared names return to usernames, and on failure the list remains as Geyser shows it.

**Known limits.** The setting is opt-in because Bedrock also offers player-list names as command suggestions, so suggestions show tab names instead of usernames. Bedrock's player list has no header or footer; ping and names built only from scoreboard team prefixes and suffixes without a tab list name are not covered.

**Upgrade.** On Paper backends with Geyser-Spigot, set `ui.java-tab-names: true` and enable `ui.java-text-layout`, then restart. On twilight-proxy (Velocity or BungeeCord), set `bedrock.tab-names: true` and enable `bedrock.text-layout` in `proxy-config.yml`. Both settings default to `false`; leaving them off changes nothing.

**Tested.** On Paper 26.3 with Geyser 2.12.2 and TAB 6.2.1, a rank prefix with a custom-font icon, a colour and a suffix appeared on Bedrock, including after `/tab reload`; with the setting off the plain username appeared. 1180 backend tests (1 skipped) and 92 proxy tests passed.

---

## Twilight 1.0.6-pre.5 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-18.

**Item names and lore.** The new opt-in item text setting shows custom-font characters as pack images in custom names, item names and lore for Bedrock players, including inventories, chests and other containers, held item names and tooltips. Otherwise they remain plain letters. Twilight changes only text sent by Geyser, never server items. An unchanged anvil name stays as it is; an edited name reaches the server as plain letters, just as with the setting off. Bedrock's anvil field displays colour codes while editing. Translation keys remain as Geyser shows them; on failure items appear exactly as Geyser shows them without Twilight.

**Text displays.** On Geyser 2.12.x, previously invisible `vertical` and `horizontal` billboards now face the camera fully like `center`. Left- and right-aligned multiline displays use Java font widths for padding; lines with unknown widths, including bold text and characters without known widths, remain centred. Text shadow is not drawn, non-uniform scale appears uniform, and Geyser wraps long lines using its own character widths. Background colour, text opacity, see-through, uniform scale and rotation already match Java. Geyser 2.11.3 still shows text displays as name tags.

**Upgrade.** On Paper backends with Geyser-Spigot, set `ui.java-item-text: true` and enable `ui.java-text-layout`; restart for the setting to take effect. On twilight-proxy (Velocity or BungeeCord), set `bedrock.item-text: true` in `proxy-config.yml` and enable `bedrock.text-layout`. Both item text settings default to `false`; when off, Bedrock players see exactly what earlier releases showed. Text display changes need no new option and follow `ui.java-text-surfaces` (default `true`).

**Tested.** 1174 backend tests (1 skipped) and 92 proxy tests passed. The item setting is opt-in because it is new: survival inventory, hotbar, tooltips and unchanged and edited anvil names were tested live on Geyser 2.12.2; its Geyser symbols were checked in 2.11.3 and 2.12.2 builds. Creative inventories have not yet been tested live.

---

## Twilight 1.0.6-pre.4 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-18.

**Java dialogs.** Java dialogs in Minecraft 1.21.6 and newer are shown by Geyser as Bedrock forms and now use the same Java text layout as chat. Custom-font characters appear as the pack's images and Java translation keys are resolved. Plain text, legacy colours and Turkish letters stay as before.

The layout covers titles, external titles (the button text for a nested dialog in a dialog list), body text, item descriptions, notice, confirmation, multi-action and exit button labels, input labels, single-option choice names and inline dialogs nested in a dialog list up to 8 levels.

**Not covered.** Dialogs named only by registry id, such as datapack dialogs referenced as `namespace:id`, and the server-links dialog retain Geyser's text. Geyser does not show button tooltips. Player-typed text, default values, action ids, commands, URLs and option ids are never changed.

**Upgrade.** On Paper backends with Geyser-Spigot and twilight-proxy (Velocity or BungeeCord), dialogs follow `ui.java-text-surfaces` (default `true`). There is no new option to configure and no rebuild is needed. If anything fails, the dialog is shown exactly as Geyser shows it without Twilight. Geyser 2.11.3 to 2.12.2 is supported.

**Tested.** 1154 backend tests (1 skipped) and 92 proxy tests passed. Live on Bedrock with a Paper 26.3 backend, notice, confirmation, inputs (text, toggle, single option and number range) and a dialog list with a nested dialog were checked with a test font containing two icons: icons, colours and Turkish letters appeared as on Java, with no errors. Proxy test servers run Minecraft 1.21.4, which has no dialogs, so proxy dialogs were checked by unit tests only. Chat, titles, boss bars, scoreboards and the five HUD plugins were checked again live for regressions.

---

## Twilight 1.0.6-pre.3 - prerelease

> Türkçe: [aşağıda](#türkçe)

2026-12-18.



**Scoreboard numbers.** `ui.scoreboard-numbers` is `shown` by default; `hidden` always hides the red sidebar numbers, and `java` hides them where Java does, for blank or fixed objective number formats such as those set by TAB. `java` needs Java text layout and falls back to `shown` with a notice when it is unavailable.

**Custom tridents.** On the Geyser-Spigot backend and twilight-proxy, when the Java server starts a Riptide spin for a Bedrock player holding a Geyser custom trident, Twilight sends a launch of 0.75 x (1 + level) blocks per tick along the look direction. Vanilla `minecraft:trident` is untouched because the client launches it. With Twilight's item mappings on Geyser 2.12.2, the Bedrock client does not charge the custom trident, so the spin never starts; the bridge applies where the client can use it, observed in rain on Geyser 2.12.1. Making custom tridents usable on Bedrock is planned separately. No setting or rebuild is needed for the bridge.

**Not included.** GeyserFontFixer is GPL-3.0; Bedrock's own font already draws almost every Java character, with 80 rare differences. Flat glass panes compares fixed Bedrock item IDs that change with the client version and custom items, so it could draw the wrong item. No Red Scoreboard Numbers has no licence and is replaced by the scoreboard option. BetterHud remains Java only, as in pre.2.

**Upgrade.** Replace both JARs with 1.0.6-pre.3; no configuration changes are needed. Scoreboard numbers default to `shown`. Changing this needs a rebuild.

**Tested.** 1261 tests passed (1169 backend with 1 skipped, 92 proxy). Live on Paper 26.3 with Geyser 2.12.2 and a Bedrock client: CustomNameplates, TAB, AuraSkills, Magic and BetterHud together; the proxy regression matrix on Velocity and BungeeCord with Paper 1.21.4 and 26.4 backends.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry
`LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

**Credits.** The ideas for scoreboard numbers (bundled packs in [#7](https://github.com/engrkarlo/Twilight/pull/7)) and custom trident Riptide ([#8](https://github.com/engrkarlo/Twilight/pull/8)) came from Karlo_W ([engrkarlo](https://github.com/engrkarlo)) in the [fork](https://github.com/engrkarlo/Twilight). siberanka reimplemented them with independent code and tests and extended them with Java-exact scoreboard mode.

---

## Twilight 1.0.6-pre.2 - prerelease

> Türkçe: [aşağıda](#türkçe)

**HUD plugins on Bedrock.** This prerelease makes CustomNameplates, TAB, AuraSkills and Magic look on Bedrock as
they do on Java, also together and after configuration edits:
- CustomNameplates' action bar and boss bar HUDs keep their layout with long or edited text, greetings with CJK
  text sit on their backgrounds, and HUDs that embed another plugin's GUI (Magic's wand GUI) keep every icon in place.
  The action bar now uses up to 8 layers.
- Boss bars of every colour use the pack's or Java's own sprites.
- Magic's wands, defined in vanilla item definitions of its 1.21.4+ pack, are Bedrock custom items instead of sticks.
- Overlay system chat looks like the action bar, as on Java.

**HUD plugins together.** Tested at the same time on Paper 26.3 with Geyser 2.12.2: CustomNameplates, TAB,
AuraSkills, Magic and BetterHud, with their default configurations and with edited ones (longer text, another
background, another boss bar colour, Magic's GUI moved to the boss bar), through `/nameplates reload`,
`/tab reload`, `/skills reload` and server restarts, and with boss bars added, renamed (coloured and Turkish text),
recoloured, restyled, refilled and removed while players watch. Notes for these plugins:
- Magic sends its wand GUI only to players it knows have its pack. When `server.properties` or another plugin sends
  the pack, set `assume_resource_pack_downloaded: true` in Magic's `config.yml`.
- After `/magic load`, boss bars that are added later do not show for Bedrock players, also without Twilight
  (Magic and Geyser behaviour). Set Magic's GUI in its configuration before the server starts.
- BetterHud does not send its HUD to Bedrock players by default (`disable-to-bedrock-player: true`); with that
  default it works for Java players and does not disturb Bedrock players. Its HUD uses code points and a line length
  Bedrock's boss bar cannot show, so Twilight does not draw it on Bedrock yet.
- TAB's default configuration takes over `/bossbar` as its toggle command; use `/minecraft:bossbar` for vanilla
  boss bars while it is set.

**Upgrade.** Replace both JARs with 1.0.6-pre.2. The next build writes the new text layout and HUD screen. No
configuration changes are needed.

**Tested.** 1229 tests passed (1137 backend, 92 proxy). Live on Paper 26.3 with Geyser 2.12.2, a Bedrock client and a Java 26.3 client as
the reference, for each plugin alone, in pairs and all five together.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry
`LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

---

## Twilight 1.0.6-pre.1 - prerelease

**Overlapping action bar HUDs.** Plugins that draw an action bar HUD from glyphs on top of each other, such as
the spell hotbar of Magic, need more stacked text layers than Bedrock's action bar had. The layout then fell back
to drawing the glyphs side by side, so the spell icons appeared next to their frames instead of inside them. The
action bar now gets up to 6 layers (chest titles and boss bars keep 4), and where no exact placement exists a glyph
may move one pixel to the right into empty space. Reported in [issue #4](https://github.com/siberanka/Twilight/issues/4).

**Upgrade.** Replace both JARs with 1.0.6-pre.1. The next build writes the new text layout; packs built by earlier
versions keep 4 action bar layers until then. No configuration changes are needed.

**Tested.** 1206 tests passed (1114 backend, 92 proxy). On Paper 26.3 with Geyser 2.12.2 and a Bedrock client,
Magic's hotbar lines for one spell, three spells and a spell on cooldown showed every icon inside its frame;
1.0.5 split them as in the report. Mounts are unchanged in this prerelease.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry
`LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

---

## Twilight 1.0.5 - stable

**CraftEngine's Geyser extension.** CraftEngine 26.11 ships its own Geyser extension. When it is installed and
has generated its `craftengine.cedata`, Twilight now leaves the CraftEngine items and block states the extension
registers, its display entities and the Java menu/text layout to it, and converts everything else. Before, both
registered the same items and Geyser rejected the duplicates (94 item variants in our test). The new setting
`integrations.conflicts.craftengine-extension` (`auto`, `twilight` or `other`, default `auto`) exists on the
backend and on twilight-proxy; `/twilight diagnose` shows the decision. With Geyser on a proxy, twilight-proxy
leaves the extension's items and block states out of its registrations and tells the backends.

**Usable items from content plugins.** Items from ItemsAdder, Nexo, Oraxen, CraftEngine and other plugins that
carry Java's `consumable` or `food` component now get it in their Geyser mapping, as datapack items already did.
Before, a Bedrock tap with such an item could leave the Java "using" state running for seconds, so right-click
items fired repeatedly.

**Item frame shadows.** `frame-shadow-hitbox` is now on by default: invisible item frames that show a model cast
no round shadow on Bedrock and still take hits and clicks.

**Upgrade.** Replace both JARs with 1.0.5. The next build changes the item mappings of consumable items; restart
the server or proxy running Geyser when Twilight's log asks for it. Configurations written by 1.0.3 or 1.0.4 keep
`frame-shadow-hitbox: false` (backend `geyser.`, proxy `bedrock.`); set it to `true` by hand. With CraftEngine's
extension installed nothing else is needed: `auto` decides by the extension's data.

**Tested.** 1197 tests across 166 suites passed. The final regression on the release candidate passed on Paper 26.4, 26.3 and 1.21.4
and Folia 26.3 (start, builds, reloads, restarts), on Velocity and BungeeCord with Geyser on the proxy,
with Bedrock 26.70 joins, the pocket UI check and the Stellarity/Terralith datapack check. Velocity's Java join
check failed once on a test-bot timeout and passed in three reruns. CraftEngine 26.11 with its extension on Leaf
26.3: Geyser rejected none of CraftEngine's item variants (94 before), with Geyser on the server and on Velocity,
where the backend learned the proxy's decision after a Bedrock join and rebuilt. Invisible item frames showed no
shadow with the new default and kept hits, rotation and maps. Two plugin-style consumable items on Paper 26.3 with Geyser 2.12.2: a Bedrock tap now ends the Java use after
2 ticks (before: still running after 6 seconds), a 2-second hold counts 40 ticks, and the edible item was eaten
after its 1.6 seconds (food 0 to 2), as on Java.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry
`LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

---

## Twilight 1.0.4 - stable

**Invisible item frames.** Plain vanilla items and player heads in invisible item frames, as Stellarity and
furniture datapacks use them, are now learned by display discovery and shown on Bedrock as floating display
models, as Java draws them. Before, only custom items in invisible frames were learned, so these showed as a
frame with a small icon on servers running Geyser. Visible frames still show only custom items as display models,
and frames holding a filled map keep Geyser's frame so map art shows its contents.

**Upgrade.** Replace both JARs with 1.0.4. Items already in invisible frames are learned when their chunks load;
the next build adds their display models. Restart the server running Geyser when Twilight's log asks for it.
Settings and their defaults are unchanged from 1.0.3.

**Tested.** 1170 tests across 162 suites passed. On Paper 26.3 with Geyser 2.12.2 and a Bedrock 26.70 client,
the same scene was set up with 1.0.3 and 1.0.4: 1.0.4 learned the stone, diamond sword and More Heads head placed
in invisible frames (1.0.3 learned none of them), learned no key for the filled map or the item in a visible frame,
and Bedrock showed the invisible frames' items as floating models while the map and the visible frame kept their
frames. No new error or warning appeared in the server log.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry
`LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

**Credits.** The invisible-frame fix follows a branch by Karlo_W ([engrkarlo](https://github.com/engrkarlo)) in
the [fork](https://github.com/engrkarlo/Twilight). siberanka reimplemented it with independent code and tests and
added the filled-map guard.

---

## Twilight 1.0.3 - stable

**Datapacks and custom content.** Datapack content such as Stellarity and Terralith, custom equipment, item
displays and mob textures reach Bedrock through new settings. Server-shown player heads are learned for the next
build, skull item names follow the player's locale, pocket container screens use the Java layout, and item displays
use Java tint. Duplicate sound definitions are written once; startup logs report catalogued custom horse armour.

**New settings.** Settings default to off unless stated; see the [wiki](WIKI.md) for details and limits.
Datapack discovery and analysis use `generation.datapack-discovery`, `generation.datapack-static-analysis` and
`geyser.datapack-head-limit` (default `0`). Items and displays gain `generation.vanilla-item-names` (default `true`),
`generation.max-animated-texture-frame` (default `0`), `generation.item-display-contexts`,
`generation.emissive-items`, `generation.pack-texture-deduplication`, `generation.placed-furniture`,
`generation.dynamic-composite-items`, `generation.animation-sampling`, `generation.multipart-blocks`,
`generation.held-weapons`, `generation.player-weapon-animations` and `generation.trident-projectiles`.

Worn equipment gains `generation.animated-equipment`, `generation.wearable-rigs`, `generation.horse-armor-slots`,
`generation.provider-wearables` and `generation.offhand-cosmetics`. Biomes use `generation.biome-ambience` and
`generation.vanilla-biome-overrides`; entity textures use `geyser.entity-textures` and
`geyser.entity-texture-variants`. `geyser.visible-frame-models` and proxy `bedrock.visible-frame-models` default
to `true`; `geyser.frame-shadow-hitbox` (proxy: `bedrock.frame-shadow-hitbox`) reduces frame shadows.

**Fixes.** Broken item definitions and unreadable archives no longer stop other content from building; dynamic
composites use their default look when off. Damageable items, incomplete Mojang downloads, unregistered custom
armour and proxy pack builds and transfers are corrected. Crafted datapack NBT/SNBT with deep nesting, huge numbers,
truncated arrays or very long paths is rejected with a notice.

**Upgrade.** New settings are added without resetting configuration. After changing generation settings, rebuild
with `/twilight convert`; restart the server running Geyser when block or entity registrations change. Update both
JARs to the same version and restart once after the first build.

**Tested.** 1164 tests across 162 suites passed. Each new setting was tested in a game on Bedrock 26.70 with
Geyser 2.12.2 on Paper 1.21.11. Startup, build, reload and restart checks passed on Paper 1.21.4, 26.3 and 26.4
and Folia 26.3. Bedrock joins passed on Paper 1.21.4 and 26.3, Folia 26.3, and through Velocity and BungeeCord
on Paper 1.21.4. Proxy checks (pack transfer, restarts, reload) passed on Velocity and BungeeCord. On Paper 26.4,
Twilight starts and builds packs, but Geyser 2.12.2 does not start there and cannot join a 26.4 backend through
a proxy yet; Bedrock players on 26.4 need a Geyser release that supports it.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25. Both JARs carry
`LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0, 2.12.1 and 2.12.2; other Geyser core versions require validation.

**Credits.** This release builds on work by Karlo_W ([engrkarlo](https://github.com/engrkarlo)) in the
[fork](https://github.com/engrkarlo/Twilight), including [PR #1](https://github.com/engrkarlo/Twilight/pull/1).
siberanka reimplemented and extended the work with independent code and tests. The work covers datapack discovery
and static analysis, multipart blocks, mob textures and variants, biome ambience, vanilla biome overrides, held
weapons, player weapon animations, trident projectiles, animated equipment and wearable rigs, provider wearables,
offhand cosmetics, emissive items, texture deduplication and the animated-frame cap, placed furniture and horse
armour slots.

---

## Twilight 1.0.2 - stable

**Entity models.** With Geyser 2.11.3 or newer, compatible ModelEngine R4.1.0 and BetterModel 3.3.x/3.4.x
models render as animated Bedrock entities. New installs use `models.render: auto`. Existing values are kept,
and older configs missing the key get `display`. Each player needs the model in their session's pack. Entity
mode also works with twilight-proxy on Velocity and BungeeCord (`bedrock.entity-models: true` by default).

**Since the prerelease.** Entity models and faster item displays reduce the cost of heavy scenes. In Bedrock
tests, leaving a world with 57 BetterModel models took about 13–18 seconds in entity mode, and leaving a world
with 2,000 item displays took 18–20 seconds. Both previously took minutes. This release adds Folia scheduling
for ModelEngine models and hardens the signed model channel, pack host and resource ingestion. It also fixes
model rotation, dismount hints, reload handling and HTTP pack links for differing game and download addresses.
Bedrock attacks and right clicks on ModelEngine bone displays, pivots or the base entity now reach the hitbox
in entity and display modes. ItemsAdder packs with incorrect ZIP entry sizes in their headers build within the
actual expanded-byte limits. Animated textures and conflict detection from the prerelease are included.

**Upgrade.** Rebuild the pack for display contract v3. After publishing packs with new or changed model
definitions, restart the server running Geyser, or restart the proxy once it has received the backend packs.
Geyser registers entity models at startup, like custom items.

**Tested.** Live Bedrock rendering used Geyser 2.12.1. ModelEngine rendering and the 57-model scene
were tested directly and through Velocity and BungeeCord. ModelEngine clicks were tested directly, through
Velocity and on Folia: hits from 0.5 to 3 blocks with low aim, right clicks, bows and mounting. Geyser 2.11.3 and 2.12.0 were checked for startup and model
definition registration only because the available Bedrock client could not join those versions.

On Folia 1.21.11 with Geyser-Spigot 2.12.1 and ViaVersion (required by that Geyser version on 1.21.11),
Bedrock tests covered BetterModel 3.3.0 entity rendering, animation, near and far viewing, reloads, melee
and bows. ModelEngine R4.1.0 tests covered entity rendering, animation, tint, reload, hits and right clicks.
ModelEngine R4.1.0 can log `main thread check` errors from its own save cache on Folia. See the
[changelog](CHANGELOG.md), [model setup](WIKI.md#entity-models) and
[compatibility matrix](docs/COMPATIBILITY.md).

Update both JARs to the same version and restart once after the first build.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 739 tests
across 111 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. Entity models need Geyser 2.11.3 or newer.
The runtime bridges target Geyser 2.11.3, 2.12.0 and 2.12.1; other Geyser core versions require validation.

---

## Twilight 1.0.2-pre.1 - prerelease

The first 1.0.2 prerelease.

**Animated textures on Bedrock.** Java `.mcmeta` animations now play on Bedrock where Bedrock can show them:
custom blocks as Bedrock flipbooks, held items (3D and flat) and item displays (furniture, model bones,
displayed items and blocks) through texture frames picked by time. Frame order, per-frame times, non-square
frames and interpolation are read like Java. Inventory icons, armour layers and glyphs keep the first frame,
because Bedrock cannot animate them. Limits never fail a build: an animation that is too long or too large
freezes on its first frame with a notice.

**`generation.animated-textures`.** `full` (default), `simple` (blocks as in `full`; held items and displays
with at most 8 states) or `off` (first frame only). Identical frames are shared, so a real ItemsAdder pack with
358 animated items is 45.2 MB with `full` (36.4 MB with `off`).

**Conflicts with other Bedrock content tools.** Twilight detects GeyserModelEngine, GeyserDisplayEntity,
ScaffoldingExtension, other tools' mapping files and pack copies at start, on the server and on the proxy, and
resolves them automatically (`integrations.conflicts`). With GeyserModelEngine installed, Twilight keeps drawing
ModelEngine and BetterModel models and warns at every start how to remove it or hand the models to it
(`model-bones: other`); a missing model is worse than a doubled one. Overlapping mapping files are reported, and
`foreign-mappings: retire` moves them out of Geyser.

**Diagnostics.** `/twilight diagnose` and `/twilightproxy diagnose` list which layers run and why the others do
not, and every conflict finding; the report is also saved to `reports/diagnostics.txt`. A backend warns when
twilight-proxy's version differs.

**Migration guide.** [docs/MIGRATION.md](docs/MIGRATION.md) explains moving from java2bedrock.sh, Rainbow,
Scaffolding, GeyserModelEngine or hand-written mappings.

**Tested** on copies of production servers (Leaf 1.21.11, ItemsAdder 4.0.18, BetterModel 3.4.2, ModelEngine
R4.1.0, FancyHolograms) with Geyser 2.12.1 (build 1298) and Floodgate on the server: animated blocks, held items
in first and third person and item displays on Bedrock 26.6x, furniture and holograms after relogs, the
conflict handling with GeyserModelEngine 1.0.9 and a java2bedrock-style mapping file, and the diagnose report.
The proxy side of the conflict handling is covered by unit tests.

Update both JARs and restart once after the build.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 493 tests
across 78 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3, 2.12.0 and 2.12.1; other Geyser core versions require validation.

## Twilight 1.0.1

1.0.1 is the first stable release after the 1.0.0 betas. It collects the three 1.0.1 prereleases and two fixes
found while checking them against copies of production servers, with Geyser on the server, on Velocity and on
BungeeCord.

**New since 1.0.1-pre.3**

- **BetterModel 3.3 models show on Bedrock.** BetterModel 3.3 writes every bone into one item definition that
  dispatches on custom model data, and Twilight found no display model for those bones, so the models stayed
  invisible on Bedrock. They now get display models like the bones of BetterModel 3.4 and ModelEngine. Item
  definitions that dispatch on a number (`range_dispatch`) also pick the highest threshold a value reaches, as on
  Java; the first entry used to win.
- **A stray trailing comma in a font file no longer stops the conversion.** Java reads it as a missing provider
  and drops that pack's definition of the font; Twilight now does the same with a notice instead of rejecting the
  whole build in strict mode.

**Since 1.0.0-beta.6** (details in the prerelease notes below and in the [changelog](CHANGELOG.md))

- Geyser 2.12.1 build 1298, which current Bedrock clients need, is supported. Update Twilight before Geyser:
  1.0.0-beta.6 cannot start its display bridge on build 1298 or newer, so furniture models would disappear.
- Invisible item frames are drawn in every facing; ItemsAdder crates and other frame furniture no longer turn
  about 90 degrees when a player comes close.
- Custom datapack biomes show through the proxy (issue #3), per server and across server switches.
- Bedrock players see other players' custom elytras; `geyser.elytra-override` and the experimental
  `geyser.elytra-per-player` (also with Geyser on the proxy) cover a player's own elytra.
- Lit CraftEngine blocks give their light, and CraftEngine blocks built on cactus, sugar cane, sapling and leaves
  states show their own look.
- Large 3D handhelds have Java's first person size; single-model custom bows and crossbows move while drawn.
- Identical content builds a byte-identical pack, so players are not asked to download an unchanged pack again.

**Tested** on copies of production servers (1.21.11 with ItemsAdder 4.0.18, CraftEngine 26.7, BetterModel 3.3.0
and 3.4.2, MythicMobs, FancyHolograms and CrazyCrates) with Geyser 2.12.1 (build 1298) and Floodgate on the
server, on Velocity 4.2.0 and on BungeeCord 26.1. Java 1.21.4 and Bedrock 26.6x captures were compared for items
in hand, blocks, furniture, glyphs in chat and titles, animated model entities, holograms, near and far views
(5 to 96 blocks and back from 400), relogs, server switches with transfers, and server and proxy restarts.

**Known limits**

- A proxy network registers the custom blocks of all its servers once, while each server's pack draws only its
  own states: keep the servers on the same custom block states, or set `bedrock.custom-blocks: false` on the proxy
  (the wiki's Custom blocks section explains it).
- 3D items held in the off hand are not drawn in Bedrock's first person view (a Bedrock client limit).
- Phones and consoles were not tested live; large packs load slowly on phones.

Test server: `oyna.twilightnw.com`.

Update both JARs (Twilight before Geyser) and restart the server and the proxy once after the build; new custom
blocks, items and player heads appear after that restart, as Geyser registers them when it starts.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 436 tests
across 73 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3, 2.12.0 and 2.12.1; other Geyser core versions require validation.

The notes below describe the prereleases that led to 1.0.1.

## Twilight 1.0.1-pre.3 - prerelease

**Light from lit CraftEngine blocks.** Lamps, the lit copper coil and other CraftEngine blocks with a `luminance`
setting now light their surroundings on Bedrock as on Java. CraftEngine keeps the light level in its server
settings, not in the resource pack, so Twilight reads it from CraftEngine when a build starts and the Bedrock block
emits the same level, also with Geyser on the proxy. Restart Geyser once after the build that adds the light, as
for other block changes. The block light of other content plugins is not read yet.

**Custom bows and crossbows drawn in first person.** Custom bows and crossbows with a single model (no pull states)
stayed still on Bedrock while drawn. They now swing to the middle of the view with Java's own drawing pose,
combined with the model's first person transform. Weapons with pull states, which already matched Java, and
vanilla bows and crossbows are unchanged.

**Per-player elytras through the proxy.** The experimental option `geyser.elytra-per-player` now also works with
Geyser on Velocity or BungeeCord: twilight-proxy reads the wings table of the pack each Bedrock player loaded, so
every backend keeps its own elytras. Set the option on the backends; the proxy needs no setting. A player who
switches servers without a transfer keeps the first server's wings table until rejoining.

**Production checks.** ItemsAdder crates and other furniture built from invisible item frames turned about 90
degrees on Bedrock when a player came close in 1.0.0-beta.6; this has been fixed since 1.0.1-pre.2 and was checked
again from every side, after relogs and restarts. Servers still on 1.0.0-beta.6 should update Twilight before
Geyser: beta.6 cannot start its display bridge on Geyser 2.12.1 build 1298 or newer, so furniture models would
disappear. Custom datapack biomes through the proxy (issue #3) were confirmed with a real Bedrock client, including
server switches and reconnects. 3D items held in the off hand are not drawn in Bedrock's first person view, which
is a limit of the Bedrock client (the wiki's troubleshooting section explains it); third person is unaffected.

**Tested** on Leaf 1.21.4 with CraftEngine, Geyser 2.12.1 (build 1298) and Floodgate, comparing Java 1.21.4 and
Bedrock 26.6x captures of lit blocks at night, bows and crossbows while drawing, shields, gliding with custom
elytras (own view and seen by others), furniture seats, item frames in all facings and the new foliage blocks.
Through Velocity with Geyser 2.12.1 (build 1298), custom biomes and per-player elytras were checked with a real
Bedrock client against Geyser on the backend, also across server switches and reconnects.

Test server: `oyna.twilightnw.com`.

Update both JARs and restart the server and the proxy once after the build; new custom blocks, items and player
heads appear after that restart, as Geyser registers them when it starts.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 429 tests
across 72 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3, 2.12.0 and 2.12.1; other Geyser core versions require validation.

## Twilight 1.0.1-pre.2 - prerelease

**Invisible item frames.** Furniture and 3D items in invisible item frames facing north are drawn again, and
frames facing east, west, up and down are no longer about one block out of place. Newer Geyser builds turn the
frame entity by its facing after spawning it, and Twilight's display followed that turn; only south was right
before. Checked live in all six facings against Java; visible frames are unchanged.

**Custom datapack biomes through the proxy** (GitHub issue #3). With Geyser on Velocity or BungeeCord, custom
biomes showed as ocean on Bedrock, without custom grass, foliage, water, fog or sky colours. twilight-proxy now
maps each Bedrock player's custom biomes with the tables of the pack that player loaded, so several backends with
different custom biomes keep their own looks, also after server switches and reconnects; a biome name shared by
two servers with different looks no longer borrows the other server's look. Backends without Twilight, or with
`world.bedrock-biome-matching: false`, are unchanged, and Geyser on a backend behaves as before. Both JARs need
the update. Biome-only changes while a player is online (seasons plugins, `/fillbiome`) are not resent through
the proxy; they show when the chunks are sent again.

**CraftEngine blocks on more vanilla states.** Blocks built on cactus, sugar cane, sapling and oak leaves states
(for example copper coil, reeds, flowers, saplings and palm leaves) now show their own look on Bedrock instead of
the vanilla block, with Java's collision and outline. Leaves and cane-based blocks get Java's plains foliage and
grass colour baked in. Natural cactus, sugar cane, saplings and leaves stay vanilla unless the pack reskins those
exact states on Java too. Block models taller or wider than Bedrock allows (30 pixels per axis) are trimmed by
their outermost pixels with a notice, and parts without volume are skipped, because a single invalid block makes
Bedrock drop every custom block.

**Area effect clouds.** Clouds with a radius of 0 no longer show Geyser's particle swirl on Bedrock, as Java draws
none. Entities riding them (the seats of furniture and model plugins) stay seated.

**Experimental per-player elytras.** The new option `geyser.elytra-per-player` (default `false`) lets a Bedrock
player also see their own custom elytra, standing and gliding, while vanilla elytras stay vanilla. It takes
precedence over `elytra-override`. It works with Geyser on the backend server, not yet with Geyser on the proxy,
and needs a Geyser restart after the first build that contains custom elytras.

**Identical packs across restarts.** The same content now always builds a byte-identical pack: the texture order
of multi-texture block models depended on the JVM run. Bedrock players are no longer asked to download an
unchanged pack again.

Thanks to JamDoggie for the detailed report of issue #3.

**Tested** on Leaf 1.21.4 with CraftEngine, Geyser 2.12.1 (build 1298) and Floodgate, comparing Java 1.21.4 and
Bedrock 26.6x captures of item frames in all facings, the new blocks, clouds, custom elytras including gliding,
furniture, displays, first person 3D handhelds and armour. Packs built from CraftEngine, Oraxen and ItemsAdder
content were compared offline: only the intended changes, and no block outside Bedrock's geometry limits. The
proxy biomes were verified on Velocity with Geyser 2.12.1 (builds 1277, 1298 and 1310) and Leaf 26.3 and 1.21.4
backends, checking the biome ids and definitions on the Bedrock side.

Test server: `oyna.twilightnw.com`.

Update both JARs and restart the server and the proxy once after the build; new custom blocks, items and player
heads appear after that restart, as Geyser registers them when it starts.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 420 tests
across 70 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3, 2.12.0 and 2.12.1; other Geyser core versions require validation.

The notes below describe previous prereleases.

## Twilight 1.0.1-pre.1 - prerelease

**Geyser 2.12.1 (build 1298).** Geyser removed the Java entity type registry that Twilight used, so on that build
item and block displays, furniture, dropped 3D items and point-cloud adaptation stopped working and an error
appeared at start. Twilight now finds the registry on each build, and earlier Geyser 2.11 and 2.12 builds keep
working. The menu and text layout also reads Geyser's client UI profile on the builds that changed it and falls
back to the classic profile.

**Custom elytras on Bedrock.** Bedrock viewers now see other players' custom elytras (CraftEngine, ItemsAdder,
Oraxen and Nexo elytra items) with their own wings, standing and gliding, also when Geyser runs on the proxy
(twilight-proxy). Before, every glider showed as the vanilla elytra. A Bedrock player's own custom elytra still
looks vanilla to that player, because the Bedrock client only glides with the vanilla elytra item. The new option
`geyser.elytra-override` (default `false`) redraws the vanilla elytra itself with the custom wings, for servers
whose only elytra is one custom skin; it changes every worn elytra on Bedrock, vanilla ones included, so leave it
off on servers with vanilla elytras.

**Large 3D handhelds in first person.** Bedrock showed 3D tools and weapons (axes, tridents, pickaxes, shields)
1.3 to 1.8 times smaller than Java in first person. They are now scaled and placed like Java's first person
view: the measured silhouette area went from 0.29-0.50 of Java's to 0.80-0.95. Flat items, bows and crossbows are
unchanged, and so is the third person view.

**Models and blocks.** Models whose faces name their texture under a non-standard key (seen in an ItemsAdder
pack, where the key was the texture path and the value `#0`) are repaired during conversion, so strict mode no
longer rejects the whole conversion. A `model-repaired` notice names the model and says that Java clients may
show it as missing and that the source model should be fixed. Ambiguous faces still fail strict mode, now with
the element and face in the message. Custom blocks keep Java's ambient occlusion and face shading: a block model
with `"ambientocclusion": false` or elements with `"shade": false` turn off Bedrock's `ambient_occlusion` and
`face_dimming` for those materials, so glowing or flat-lit blocks are no longer darkened. Other blocks are
unchanged.

**Resource pack host.** A client that is banned for misbehaving is now recorded as banned before the refusal is
sent, so a reconnect that races the response cannot slip through.

Thanks to yorik100 for the ideas behind the block shading, the pack host ban ordering and the first person scale
observation (pull request #2).

**Known limitations.** A Bedrock player's own custom elytra looks vanilla to that player. A custom item in an
invisible item frame facing north may not render on Bedrock; this is under investigation.

**Tested** on Leaf 1.21.4 with CraftEngine and Oraxen, Geyser 2.12.1 (build 1298) and Floodgate, comparing Java
1.21.4 and Bedrock 26.6x captures of items, 3D handhelds in first person, furniture, displays, custom elytras
standing and gliding, and blocks. Server start was also checked on Geyser 2.12.0 (build 1263). Converting the
CraftEngine and Oraxen test packs produced the same packs as beta.6 apart from the intended changes.

Test server: `oyna.twilightnw.com`.

Update both JARs and restart the server and the proxy once.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 400 tests
across 68 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3, 2.12.0 and 2.12.1; other Geyser core versions require validation.

## Twilight 1.0.0-beta.6

**Worn armour and Java's poses.** Custom armour now shows on Bedrock players, armour stands and mobs: equipment
assets of CraftEngine, Oraxen and 1.21.2+ packs, ItemsAdder's leather-coloured armour and dyed equipment. Hats,
wings and other wearable items can be equipped by Bedrock players too. Asymmetric models no longer show their
east and west faces swapped, items worn on the head face forward, held 3D models keep Java's first person pose,
models with inverted elements (CraftEngine's globe) draw the right faces and furniture in invisible item frames
stands upright.

**Blocks and textures.** CraftEngine and ItemsAdder blocks built on mushroom block states show their own look
instead of a vanilla mushroom, and grayscale textures keep their shade.

**Fewer restarts.** A new build reaches Bedrock players who join afterwards without a restart and without
`geyser reload` (which disconnected every Bedrock player): new textures and models, and the models of furniture
seen for the first time. New custom items, blocks and player heads still need one restart, as Geyser registers
them only when it starts. Oraxen and Nexo servers are no longer asked to restart after every restart.

**Tested** on Leaf 26.3 and Leaf 1.21.4 with ItemsAdder 5.0.0-beta-2, CraftEngine 26.9 and Oraxen 1.220, Geyser
2.12 and Floodgate, comparing Java 1.21.4 and Bedrock captures of items, tools, armour, blocks, ores and furniture
in first and third person, and with 300 item displays and 300 dropped 3D items around the players.

Test server: `oyna.twilightnw.com`.

Update both JARs and restart the server and the proxy once.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 365 tests
across 63 suites passed. Both JARs carry `LICENSE` and `NOTICE` in `META-INF`. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3 and 2.12.0; other Geyser core versions require validation.

The notes below describe the previous beta.

## Twilight 1.0.0-beta.5

**Geyser 2.12 and CraftEngine.** Twilight now runs on Geyser 2.12 as well as 2.11: item and block displays,
dropped 3D items and the network layer work on both. CraftEngine's content converts like ItemsAdder's: bows,
crossbows, fishing rods and spears whose definitions use properties Geyser cannot read now show their model
instead of the base item, custom block items whose models are named without a namespace show their block, and
trimmed custom armour gets its trim colours. Tested live on Paper 26.3 with Geyser 2.12, Floodgate and
CraftEngine 26.9.2: items, tools, custom blocks and ores, furniture and dropped items, in first and third person.

**Fewer restarts and no overflow.** The same content always builds the same pack, so servers whose provider
lists its items in another order on every start (CraftEngine) are no longer asked to restart again and again.
After a Geyser reload, Twilight's packet translators no longer call each other in a loop.

**TCPShield.** When TCPShield would refuse Geyser's own connection, Twilight says so at start: set
`enable-geyser-support: true` in TCPShield's configuration, otherwise Bedrock players see "Connection failed.
Please try again or contact an administrator". Geyser 2.12.0 builds before b1262 did not show custom items:
update Geyser as well.

Update both JARs and restart the server and the proxy once.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 352 tests
across 61 suites passed. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3 and 2.12.0; other Geyser core versions require validation.

The notes below describe the previous beta.

## Twilight 1.0.0-beta.4

**Configuration that keeps itself current.** At every start and reload, `config.yml` of Twilight and of
twilight-proxy gets the settings of the new version, with their defaults and explanations, where the
default file has them. Invalid values (a word where a number belongs, a number out of range, an unknown
option) are set back to their defaults one by one with a warning, and a file that is not readable YAML is
restored from the last version that worked. Values that are fine, comments, order, quoting and your own
lists are never changed.

Every change is made safely: a verified copy of the old file goes to `config-backups/` first, the new file
is written atomically and only when it passes every check and stays the same in a second run, and a file
Twilight wrote is not changed again by it, so repairs cannot loop. Links, files that are not UTF-8, larger
than 1 MiB or use YAML anchors are only read.

Update both JARs and restart the server and the proxy once.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 342 tests
across 58 suites passed. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3; other Geyser core versions require validation.

The notes below describe the previous beta.

### Twilight 1.0.0-beta.3

**Lighter traffic for Bedrock players.** A new network layer runs in every Bedrock connection of the Geyser
Twilight runs on, on a backend or on the proxy. Movement and data of entities a player cannot see (behind
them, or behind walls of at least three solid blocks) are held back, merged and sent as one up-to-date
update when the entity comes into view or every few seconds. Distant entities get fewer movement updates,
every connection has an update budget, and struggling connections get stronger compression. Every limit
is `auto` by default and follows the player's ping and how well the client keeps up; entities close by,
entities with a name tag and display entities are never held by walls, and nothing but entity movement and
data is ever held or reordered. In a test with 1200 moving mobs, 59 percent of the entity updates were
spared at about 1.5 microseconds per packet, and the client ended with exactly the server's state.

Settings are in `bedrock-network` (both configurations; every key defaults to `auto` or on).
`/twilight network` and `/twilightproxy network` show the effect per player. The line-of-sight workers
follow spigot.yml's `netty-threads` on a backend and the processor count on a proxy.

Update both JARs and restart the server and the proxy once.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 318 tests
across 55 suites passed. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3; other Geyser core versions require validation.

The notes below describe the previous beta.

### Twilight 1.0.0-beta.2

**Holograms, displays and dropped items like Java.** FancyHolograms, DecentHolograms, furniture plugins and
display builds show on Bedrock as on Java, also when plugins send them only as packets: block displays with the
block's model (rotated and tinted like Java), item displays of every item (flat items as Java's 3D sprite,
items without custom data with their own model), billboards that face the camera and brightness overrides.
Dropped custom items with a 3D model lie on the ground with their model, bobbing and spinning. Asymmetric
display models are no longer mirrored.

**Player heads with their skins.** Heads in menus of any plugin, in hands, on armour stands and in holograms show
their skins instead of Steve's, on the server and through the proxy. Twilight learns the heads menus and the
world show, reads the ones plugin configurations name (Base64 textures, skin URLs, user names, HeadDatabase
ids) and keeps the skins of the players who join, so heads of players (`head-%player_name%`, top lists) show
their skins too. Geyser registers heads when it starts: new heads a server shows need a restart; new players'
skins simply come with the next start.

**Menu titles.** Titles without images or offsets are no longer moved: they show at Java's position on desktop
and phones and can no longer drift or disappear. `/twilight menus` analyses the menus players open: plain or
laid-out titles, offset tags a plugin left unreplaced, characters the pack has no image for, heads and custom
items per menu (`reports/menus.json`).

**License.** Twilight is licensed under the [Twilight License](LICENSE): the PolyForm Noncommercial License
1.0.0 with additional terms. Anyone may build and run it on their servers and networks, including ones that
earn money. Selling it under any name is not permitted, and anyone who copies, quotes or adapts any part of it,
even a single code block, must credit Twilight ([NOTICE](NOTICE)).

Update both JARs and restart the server and the proxy once.

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 295 tests
across 52 suites passed. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3; other Geyser core versions require validation.

The notes below describe the previous beta.

### Twilight 1.0.0-beta.1

The first public beta of Twilight: Java custom content for Bedrock players through Geyser, without a client
mod. Twilight reads your server's plugins, datapacks and resource packs (ItemsAdder, CraftEngine, Nexo, Oraxen,
BetterModel, ModelEngine, RealisticSeasons, CustomNameplates), builds the Bedrock pack and Geyser's item
mappings, and shows Bedrock players the same items, blocks, models, menus and text as Java players see.

**Highlights**
- Custom items, 3D block items and custom blocks on note blocks, mushroom blocks and tripwire.
- Menus and text laid out with Java font metrics: negative and positive spaces, offset tags, layered menu art
  and Java's chest layout, also on phones.
- Furniture and ModelEngine, BetterModel and MythicMobs mobs and NPCs, including the ones sent only as packets.
- `TwilightProxy.jar` for Velocity and BungeeCord forks with Geyser on the proxy: every Bedrock player gets the
  pack of the server they join.
- Fast pack downloads through the built-in pack host.

**Installing.** Put `Twilight.jar` on every backend server and, on a network with Geyser on the proxy,
`TwilightProxy.jar` on the proxy, both of the same version. Restart once after the first build: Geyser
registers custom items only when it starts. Servers running an earlier development build do not announce
this version; replace both JARs by hand once. See the [wiki](WIKI.md) for configuration and the
[compatibility notes](docs/COMPATIBILITY.md) for known limits.

**License.** Twilight is licensed under the [Twilight License](LICENSE): the PolyForm Noncommercial License
1.0.0 with additional terms. Anyone may build and run it on their servers and networks, including ones that
earn money. Selling Twilight, a copy, a changed version or a renamed copy of it is not permitted, and anyone
who copies, quotes or adapts any part of it must credit Twilight ([NOTICE](NOTICE)).

The [JARs and SHA-256 files](artifacts/) were built locally under siberanka using Java 25; 279 tests
across 49 suites passed. No hosted CI was run.

Runtime requirements: Java 21+, Paper/Folia/Spigot 1.21.4+, Geyser with custom content enabled;
for twilight-proxy, Velocity or BungeeCord with Geyser on the proxy. The runtime bridges target
Geyser 2.11.3; other Geyser core versions require validation.

---

## Türkçe

### Twilight 1.0.7 - kararlı sürüm

2026-12-25.

Twilight 1.0.7, dört 1.0.7 ön sürümünü bir araya getirir ve ad plakaları ile boss çubuklarının Bedrock'taki görünümünü düzeltir. Mevcut yapılandırmalar çalışmaya devam eder.

**Ad plakaları ve konuşma balonları.** Birden çok görselden oluşan plakalar (CustomNameplates) Bedrock'ta Java düzenini korur: parçalar birbirine değer, yazı plakanın üzerinde durur, renkli arka planlar rengini korur ve balonun veya plakanın yazısı artık görselinin arkasında kalmaz. Bir oyuncuya, köylüye, hayvana veya moba binen yazı görüntüleri, gösterildikten sonra binseler de, Java'daki yükseklikte durur.

**Boss çubukları.** Çubuklar Java'daki sırayı korur; önceden Bedrock oyuncuları, katıldıktan veya dünya değiştirdikten sonra onları başka bir sırada görebiliyordu. Dünya değişiminden sonra da artık ara sıra kaybolmazlar. BetterHud'unki gibi boss çubuğu görsellerini değiştiren paketlerle başlıklar artık yaklaşık dört kat uzun kalmaz, BetterHud çubuğunun dolgusu da başka eklentilerin çubuklarının yanında çerçevesinin içinde kalır. Katmanlı çubuklar daha çok renkle ve yüzde işaretiyle de katmanlı kalır; `80%` artık `80%%` olarak görünmez.

**ModelEngine ve BetterModel.** `models.render: auto` iken Blockbench 4.x veya daha eski sürümle kaydedilmiş modellerin animasyonları doğru yönde oynar, ModelEngine modelleri koltuğunda ve zeminde durur, moba binen modeller Java'daki yükseklikte durur ve ters kinematik kullanan modeller görüntü modunda gösterilir. `/twilight diagnose` her model eklentisinin bağlı olup olmadığını gösterir.

**Ağlar.** Bir sunucu 30 saniye içinde iki kez derleme yaptığında twilight-proxy artık eski pakette kalmaz; proxy'deki Geyser hâlâ açılırken bir oyuncu katıldığında mobilyalar veya model kemikleri artık eksik kalmaz.

**Geyser destekliyorsa yeniden başlatmadan yeni içerik.** Çalışan Geyser eklentiler için içerik yenilemesi sunuyorsa yeni eşyalar, bloklar, kafalar, modeller ve mob görünümleri sonradan katılan oyunculara ulaşır. **Resmî Geyser derlemeleri bunu sunmaz**; onlarla yeni içerik yine yeniden başlatma gerektirir.

**Magic.** Magic'in paketi hiçbir kurulum gerekmeden dönüştürülür. Magic oyunculara yalnızca bir web adresi gönderir; bu yüzden dosya elle eklenmedikçe asaları ve simgeleri Bedrock'ta eksikti. Asa arayüzü de Magic'in varsayılan ayarlarıyla Bedrock oyuncularında görünür. İlk derlemeden sonra sunucuyu bir kez yeniden başlatın.

**Derlemeler.** `/oraxen reload all` ve `/nexo reload` artık arada eksik bir paket yayımlamaz, ad alanı bulunmayan bir datapack `item_model` değeri derlemeyi durdurmaz ve `geyser.learn-inventory-items` açıkken bir menünün verdiği eşyalar tıklamanın hemen ardından öğrenilir.

**Bilinenler.** Bir satırda ana fontunda bulunmayan tek bir karakter varsa (`✦`, `❤`, `★` veya Çince, Japonca ve Korece harfler gibi) Bedrock satırın tamamını daha küçük Unicode fontuyla çizer. En çok sekiz boss çubuğu gösterir ve paket görsellerini yazı rengiyle renklendirmez.

**Yükseltme.** İki JAR'ı da 1.0.7 ile değiştirip yeniden başlatın. Sonraki derlemeden sonra Geyser'in düzeltilmiş modelleri yüklemesi için bir kez daha yeniden başlatın. Otomatik derlemeler kapalıysa önce `/twilight build` çalıştırın.

**Katkı.** Sağlayıcı tanılamasını ([#6](https://github.com/siberanka/Twilight/pull/6)), tıklamadan sonra envanter öğrenimini ([#7](https://github.com/siberanka/Twilight/pull/7)) ve çalışırken yenilemeyi ([#8](https://github.com/siberanka/Twilight/issues/8)) [ege-kilavuz](https://github.com/ege-kilavuz) önerdi. siberanka bunları bağımsız olarak tasarlayıp yazdı.

**Testler.** 1467 otomatik test geçti. Yeniden başlatmalar, paket güncellemeleri, yeniden bağlanma ve sunucu değiştirme Paper 1.21.4, 26.3 ve 26.4'te, Folia'da, Velocity ve BungeeCord arkasında geçti. CustomNameplates, TAB, AuraSkills, Magic ve BetterHud; düzenlenmiş yapılandırmalarla tek tek, ikişerli ve hep birlikte, varsayılan yapılandırmalarla da hep birlikte Java 26.3 ile güncel Bedrock istemcisinde yan yana karşılaştırıldı. BetterModel, ModelEngine ve isteğe bağlı yazı ayarları da gerçek istemcilerde denetlendi.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adıyla Java 25 kullanılarak yerelde derlendi. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için proxy'de Geyser bulunan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini gerektirir. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar 1.0.7 ön sürümlerini ve önceki sürümleri anlatır.

---

### Twilight 1.0.7-pre.4 - ön sürüm

2026-12-24.

**Düzeltildi.** Bir sunucu 30 saniye içinde iki kez derleme yaptığında twilight-proxy artık eski pakette kalmaz. Sunucu ikinci paketin isteğini yok sayıyordu ve proxy onu ancak başka bir oyuncu katıldığında veya paket yeniden derlendiğinde alıyordu. Yeni paket artık hemen aktarılır; o an karşılanamayan bir istekten 45 saniye sonra paket yeniden önerilir. Paketi aynı makinedeki sunucu klasöründen okuyan proxy'ler etkilenmiyordu.

Geyser'i henüz açılmamışken twilight-proxy üzerinden katılan bir oyuncu, sunucunun eşya görüntülerinin modelleri olmadan ve sonra onlarla birlikte iki kez derleme yapmasına yol açıyordu; mobilyalar veya model kemikleri bir sonraki katılıma kadar Bedrock'ta görünmeyebiliyordu. Proxy artık sunucuya ne gösterdiğini söylemeden önce Geyser'in görüntü varlığını tanımasını bekler.

Paket aktarımı düzeltmesi sunuculardaki Twilight'ta, görüntü düzeltmesi twilight-proxy'dedir: iki JAR'ı da değiştirip yeniden başlatın. Proxy'siz tek bir sunucu için 1.0.7-pre.3'e göre bir fark yoktur.

**Test edildi.** 1425 test geçti. Birkaç saniye arayla yapılan iki derlemede en yeni paket Velocity ve BungeeCord'da proxy'ye ulaştı; 1.0.7-pre.3 ile Velocity'de ulaşmıyordu. Platform matrisi (Paper 1.21.4, 26.3 ve 26.4, Folia) ve proxy matrisi (Paper 1.21.4 ve 26.4 ile Velocity, BungeeCord) geçti. Yenilemeyi sunan bir Geyser derlemesiyle sınanan çalışırken yenileme, yeni içeriği Paper, Folia, Velocity ve ilk kez BungeeCord'da yayınladı; başarısız olan bir yenilemeden sonra bir sonraki, bekleyen değişiklikleri Paper ve Folia'da yayınladı. Bedrock'ta oyun içinde HUD, CustomFishing, boyalı eşya, silah, menü, sohbet kafası ve oturma aşamaları önceki sürümlerdekiyle aynı göründü; ModelEngine R4.1.0, R4.1.1 ve R4.2.0 ile BetterModel 3.8.0 modelleri `auto` ve `display` arasında eşleşti.

Aşağıdaki notlar 1.0.7-pre.3 ve önceki sürümleri açıklar.

### Twilight 1.0.7-pre.3 - ön sürüm

2026-12-23.

**Geyser desteklediğinde yeniden başlatmadan yeni içerik.** Bazı Geyser derlemeleri eklentilere içerik yenileme sunar (`GeyserApi#refreshCustomContent()`). Çalışan Geyser'da bu varsa Twilight dağıtımdan sonra onu kullanır: yeni ve değişen eşyalar, bloklar, oyuncu kafaları, varlık modelleri, mob görünümleri ve trident mermileri, sonradan katılan Bedrock oyuncularına ulaşır; sunucuda da twilight-proxy'de de. **Geyser'ın resmî derlemeleri bunu sunmaz; onlarla hiçbir şey değişmez** ve yeni içerik için yine yeniden başlatmak gerekir. Twilight böyle bir derleme dağıtmaz ve önermez.

Bağlı oyuncular katıldıkları içeriği korur, bu yüzden sonradan eklenen bir modeli görmezler. Bir kez yeniden bağlanmaları söylenir; `geyser.runtime-refresh-players` bunun yerine onları çıkarabilir veya hiçbir şey yapmayabilir. Yenileme başarısız olursa veya beş dakikadan uzun sürerse günlük nedeni yazar ve Twilight eskisi gibi yeniden başlatma ister. `geyser.runtime-refresh: off` özelliği kapatır; proxy'de aynı anahtarlar `item-mappings` altındadır.

**Düzeltildi.** Bir moba binen eşya görüntüleri Bedrock'ta Java'daki yükseklikte durur. Display modundaki BetterModel modelleri zombide 0,55, domuzda 0,19 blok alçaktaydı.

**Katkı.** Çalışırken yenilemeyi [ege-kilavuz](https://github.com/ege-kilavuz) [#8](https://github.com/siberanka/Twilight/issues/8) içinde önerdi. Twilight tarafını siberanka bağımsız olarak tasarlayıp yazdı.

**Test edildi.** 1421 test geçti. Resmî Geyser ile platform testleri (Paper 1.21.4, 26.3 ve 26.4, Folia) ve proxy testleri (Paper 1.21.4 ve 26.4 ile Velocity, BungeeCord) geçti. Yenileme sunan bir Geyser deneme derlemesiyle yeni içerik Paper 26.3, Folia 26.3 ve Velocity'de yeniden başlatmadan yayımlandı; Geyser'ın reddettiği yenilemede yeniden başlatma bildirimi korundu ve sonraki başarılı yenileme bekleyen değişiklikleri yayımladı. Bedrock'ta, Paper 26.3'te, sunucu çalışırken eklenen eşya, blok, koşullu mob görünümü, trident mermisi ve BetterModel modeli yeniden bağlanınca göründü, bağlı kalan oyuncu önceki içeriği korudu; yeni bir eşya Velocity üzerinden de denendi. Çalışırken yenileme BungeeCord'da denenmedi. Display modunda domuz, inek ve demir golem üzerindeki BetterModel modelleri `auto` ile aynı yükseklikte durur.

Aşağıdaki notlar 1.0.7-pre.2 ve önceki sürümleri açıklar.

### Twilight 1.0.7-pre.2 - ön sürüm

2026-12-23.

**Düzeltildi.** Blockbench 4.x veya daha eski sürümle kaydedilmiş ModelEngine ve BetterModel modellerinin animasyonları, `models.render: auto` iken Bedrock'ta artık doğru yönde oynar. X ve Y dönüşleri ile yana hareketleri ters çevriliyordu; bu yüzden kollar, kanatlar, boyunlar veya gövdenin tamamı yanlış yöne bükülebiliyordu, `render: display` ise doğruydu. Blockbench 5 ile kaydedilen modeller etkilenmiyordu.

`models.render: auto` iken ModelEngine modelleri dönerken artık koltuklarından uzaklaşmaz. Modelin kök kemiği Blockbench'te ortalanmamışsa gövde, modelin merkezi yerine o kemiğin etrafında dönüyordu ve binici yanlış yerde görünüyordu: merkezden 2,25 piksel uzaktaki bir kök kemikte yaklaşık 0,28 blok, 2 ölçekte bunun iki katı. Bu, her ModelEngine sürümünde oluyordu.

`models.render: auto` iken ModelEngine modelleri artık zeminin 0,125 blok altında değil, zeminin üzerinde durur.

Ters kinematik (IK) kullanan modeller artık `inverse-kinematics` nedeniyle görüntü modunda gösterilir, çünkü Bedrock bu zinciri çözemez. Önceden etkilenen uzuvlar hiçbir uyarı olmadan yanlış pozda kalıyordu. Bu, IK hedefi olan BetterModel modellerini ve başka eklentilerin eklediği zincirler dahil ModelEngine R4.2.0 ve üstünü kapsar; daha eski ModelEngine sürümleri IK'yi yok saydığından modelleri değişmez.

JAR'ı değiştirip yeniden başlatın; sonraki derlemeden sonra Geyser'ın düzeltilen modelleri yüklemesi için bir kez daha yeniden başlatın. Otomatik derleme kapalıysa önce `/twilight build` çalıştırın.

**Test edildi.** 1382 test geçti. Bedrock'ta oyun içinde 1.0.6, bu sürüm ve `render: display` yan yana karşılaştırıldı: ModelEngine R4.1.0 (Paper 1.21.4), R4.1.1 ve R4.2.0 (Paper 26.3) ile BetterModel 3.8.0; dururken, dönerken, ölçekli, yürürken, binilmişken, kaldırılınca ve yeniden bağlanınca. ModelEngine'de `auto` artık `display` ile birkaç piksel içinde aynıdır. 1.0.6 ve bu sürümle dönüştürülen 244 gerçek model yalnızca yukarıdaki düzeltmelerin geçerli olduğu yerlerde farklıdır. Platform testleri (Paper 1.21.4, 26.3 ve 26.4, Folia), proxy testleri (Paper 1.21.4 ve 26.4 ile Velocity, BungeeCord) ve 1.0.6'nın HUD, CustomFishing, boyalı eşya, silah, menü, sohbet kafası, yeniden yükleme ve çökme aşamaları 1.0.6 ile aynı sonucu verdi.

**Bilinen.** Display modunda, bir moba binen BetterModel modelleri önceki bütün sürümlerdeki gibi Bedrock'ta fazla alçaktadır (domuzda 0,19 blok, daha uzun moblarda daha fazla). Sonraki ön sürüm bunu düzeltir.

Aşağıdaki notlar 1.0.7-pre.1 ve önceki sürümleri açıklar.

---

### Twilight 1.0.7-pre.1 - ön sürüm

2026-12-22.

`/twilight diagnose`, varlık modeli bölümüne ModelEngine ve BetterModel için birer `Model provider` satırıyla başlar: `not installed`, `disabled`, `<version>: attached`, `<version>: attached (incomplete, missing ActiveModel.getScale)` (yalnızca ModelEngine) veya `<version>: API not reachable (<missing class or method>); its models stay in display mode`. Önceden sessiz kalan eksik ve erişilemeyen API durumları artık birer kez uyarı olarak da günlüğe yazılır.

`geyser.learn-inventory-items` açıkken oyuncunun envanteri ve imleci, envanterde tıklama veya sürüklemeden yarım saniye sonra ve el değiştirmeden sonra kontrol edilir; menü eklentisinin tıklamayı iptal edip eşyayı kendisinin vermesi de buna dahildir. Önceden bu eşyalar envanter kapatma, eşya alma, katılma veya çıkışı beklerdi. Yarım saniyeden sonra verilen eşyalar yine bu olaylardan sonrakini bekler; tıklanan menü simgesi asla öğrenilmez.

İki fikir de [ege-kilavuz](https://github.com/ege-kilavuz) tarafından önerildi: sağlayıcı tanılaması ([#6](https://github.com/siberanka/Twilight/pull/6)) ve envanter öğrenimi ([#7](https://github.com/siberanka/Twilight/pull/7)). siberanka ikisini de bağımsız kod ve testlerle yeniden uygulayıp genişletti.

**Test edildi.** 1360 test geçti. Paper 26.3 ve Geyser 2.12.2 üzerinde canlı: ModelEngine R4.1.1 bağlı olarak bildirildi; API'si olmayan, ModelEngine adlı bir eklenti ise tek uyarı verdi ve tanılamada aynı satır göründü. Bir test modeline binen Bedrock oyuncusu, `models.render` `auto` ve `display` iken aynı yerde oturdu. Tıklamaları iptal eden bir menünün verdiği eşya, menü hâlâ açıkken öğrenildi, simgesi ise öğrenilmedi; ayar kapalıyken hiçbir şey kaydedilmedi.

Aşağıdaki notlar 1.0.6 ve önceki sürümleri açıklar.

---

### Twilight 1.0.6 - kararlı sürüm

2026-12-19.

Twilight 1.0.6, on sekiz 1.0.6 ön sürümünü tek bir kararlı sürümde toplar. Yeni olan her şey ya yalnızca Java'ya daha çok benzediği için varsayılan olarak açıktır ya da Bedrock oyuncularının gördüğünü değiştirdiği yerde isteğe bağlıdır.

**Java'daki gibi HUD'lar ve yazılar.** Üst üste binen gliflerle çizilen eylem çubuğu, boss çubuğu ve başlık HUD'ları Bedrock'ta Java düzenini korur: CustomNameplates, TAB, AuraSkills, Magic, BetterHud (HUD'unu Bedrock'a gönderdiğinde) ve CustomFishing'in mini oyun çubukları, tek başına ya da birlikte. Boss çubukları Java'nın renklerini kullanır, eski unicode karakterler Java genişliklerini korur ve üst bilgi sohbeti eylem çubuğu gibi gösterilir. Java diyalogları (1.21.6+) Bedrock formlarında özel font simgelerini ve çevirileri gösterir; datapack'lerin kaydettiği ve sunucunun kimlikle gösterdiği diyaloglar ile özel sunucu bağlantısı etiketleri de buna dahildir. Dikey veya yatay billboard'lu ya da sola/sağa hizalı yazı görüntüleri Java'daki gibi döner ve hizalanır.

**Daha çok yerde isteğe bağlı Java yazısı.** `ui.java-item-text` (proxy: `bedrock.item-text`) eşya adlarında ve açıklamalarında paket görsellerini gösterir. `ui.java-tab-names` (proxy: `bedrock.tab-names`) eklentilerin belirlediği sekme listesi adlarını Bedrock oyuncu listesinde gösterir. `ui.sidebar-width: java` uzun yan tablo başlıklarını ve satırlarını tam gösterir. `ui.scoreboard-numbers` yan tablo sayılarını gizler veya Java'nın sayı biçimlerini izler. `ui.java-chat-sprites`, Geyser arka uçta da twilight-proxy üzerinde de olsa Java 26.1+ sohbetindeki blok ve eşya sprite'larını ve oyuncu kafalarını satır içinde çizer.

**Eşyalar ve modeller.** Java 1.21.4+ eşya tanımlarında tanımlanan eşyalar (örneğin Magic asaları) Bedrock özel eşyası olur. Datapack köylü ve gezgin tüccar takasları Bedrock eşlemeleri alır. `geyser.learn-inventory-items` açıkken oyunculara bir derlemeden sonra verilen özel eşyalar sonraki otomatik derleme için öğrenilir ve güncel tutulur. `generation.held-weapons` açıkken özel yaylar ve arbaletler çekme modellerini Java'nın sürelerinde değiştirir. Eşya görüntülerindeki (mobilya, süslemeler) boyalı eşyalar Java'nın tam renklerini kullanır. Özel mızraklar Riptide fırlatışını alır. Oyuncu skin'leri Java'daki gibi temizlenir; Notch'unki gibi eski skin'ler artık siyah kare göstermez.

**Operatör menüsü.** `/twilight menu` (takma adı `gui`, izin `twilight.admin`) Twilight işlemleri ve kaynak anahtarları için bir menü açar: Java'da sandık, Geyser'in aynı sunucuda çalıştığı Bedrock oyuncuları için yerel form.

**Yükseltme.** İki JAR'ı da 1.0.6 ile değiştirip yeniden başlatın. Sonraki derleme eşya eşlemelerini değiştirebilir; Twilight'ın günlüğü istediğinde Geyser'i çalıştıran sunucuyu veya proxy'yi yeniden başlatın. Mevcut yapılandırmalar çalışmaya devam eder; yeni ayarlar varsayılan değerlerini alır. İsteğe bağlı özellikler açılana kadar kapalı kalır. Önceki sürümlerin önbelleğe aldığı skin'ler yeniden kullanılır.

**Testler.** 1349 test geçti. Sürümden önce tekrarlanan bir test kampanyasının her aşaması sürüm adayında geçti: platform matrisi (iki Geyser derlemesiyle Paper 26.4, 26.3 ve 1.21.4, Folia 26.3: temiz kurulum, yeniden başlatmalar, komutlar, tüm üretim anahtarları, bozuk bir kaynak arşivi, yeniden yükleme ve derleme fırtınaları) ve proxy matrisi (Paper 1.21.4 ve 26.4 ile Velocity, BungeeCord). Paper 1.21.4 ve Folia 26.3'te eksik yapılandırma, CRLF satır sonları, bozuk bir öğrenilmiş dosya, derleme ve dağıtım sırasında yeniden yükleme, sonlandırma ve durdurma, Geyser yeniden yüklemeleri ve geri almalar son iyi paketi korudu; Paper'da bir derleme sırasında 20 Java botu katıldı. Bir Windows Bedrock istemcisi HUD eklenti setini (CustomNameplates, TAB, AuraSkills, Magic, BetterHud), CustomFishing ve EcoItems'ı, boyalı eşya görüntülerini, silahları (yay ve arbalet çekme süreleri, mızrak, Riptide, kalkan, kılıç, elytra, mobilya), yeniden başlatmadan sonra öğrenilmiş eşyaları, operatör menüsünü, datapack diyaloglarını, sohbet sprite'larını ve oyuncu kafalarını (Geyser Velocity'deyken de) ve survival ile yaratıcı mod envanterlerindeki eşya yazılarını kontrol etti.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adıyla Java 25 kullanılarak yerelde derlendi. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için proxy'de Geyser bulunan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini gerektirir. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar 1.0.6 ön sürümlerini ve önceki sürümleri anlatır.

---

### Twilight 1.0.6-pre.18 - ön sürüm

2026-12-19.

**Düzeltildi.** Başladıktan birkaç saniye sonra durdurulan bir sunucu, eklenti yapılandırmalarındaki oyuncu kafalarının arka plan taramasından kaynaklanan yığın izli bir uyarı artık yazmaz; tarama Twilight devre dışı kaldığında sessizce biter.

**Testler.** `ui.java-item-text` açıkken paket simgeli adlandırılmış bir eşya Bedrock hızlı erişim çubuğunda simgesini korudu ve yaratıcı mod envanterinde taşındığında sunucudaki eşya değişmedi (simge karakteri adında duruyor). Geyser 2.12.2 üzerinde, `generation.held-weapons` açıkken de kapalıyken de Riptide III büyülü özel mızrak her denemede Bedrock oyuncusunu yağmurda vanilla mızrağa yakın bir mesafeye fırlattı; Riptide'sız özel mızrak fırlatıldı. Wiki artık istemcinin özel mızrakları doldurmadığını söylemiyor. Proxy matrisi, Aşama C yeniden başlatma ve yeniden yükleme testleri, HUD, CustomFishing ve boya kontrolleri 1.0.6-pre.17 üzerinde yeniden geçti.

---

### Twilight 1.0.6-pre.17 - ön sürüm

2026-12-19.

**Sohbette oyuncu kafaları.** `ui.java-chat-sprites` açıkken Java 26.1+ oyuncu kafası nesneleri (`"object":"player"`) artık `[Notch head]` gibi yazı yerine Java boyutunda 8x8 yüz olarak, nesne isterse şapka katmanıyla satır içinde çizilir. Skin nesnenin kendi dokularından, sunucuya katılmış oyunculardan, ada veya UUID'ye göre Mojang profil hizmetinden (`generation.download-vanilla-assets` açıkken; `plugins/Twilight/cache/chat-head-profiles.txt` içinde önbelleğe alınır) ya da bunlar yoksa Java'nın o oyuncu için seçtiği varsayılan skin'den alınır. Kafalar Geyser arka uçtayken de twilight-proxy üzerindeyken de çalışır.

**Düzeltildi.** Paketinde özel font olmayan sunucular artık sohbet sprite'larını ve kafaları öğrenir. Önceden yazı yerleşimli bir paket oluşana kadar hiçbir şey öğrenilmiyordu; bu yüzden 1.0.6-pre.7'nin isteğe bağlı sprite'ları böyle sunucularda hiç görünmüyordu. Oyuncu skin'leri Java'daki gibi temizlenir: eski 64x32 bir skin'in hiç saydam pikseli olmayan şapka katmanı yok sayılır; böylece Notch'unki gibi kafalar sohbette ve kafa modellerinde artık siyah kare göstermez. Önceki sürümlerin önbelleğe aldığı skin'ler yeniden indirilmeden kullanılır.

**Testler.** Geyser'li ve özel fontu olmayan Paper 26.3'te bir Bedrock istemcisi önce kafa adlarını gördü; sunucu kafaları öğrenip paketi derledi ve yeniden girişten sonra Mojang'dan gelen Notch ve jeb_ yüzlerini, istemcinin kendi Floodgate skin'ini ve bilinmeyen bir çevrimdışı ad için Java'nın varsayılan skin'ini çizdi. Proxy'de Geyser bulunan Velocity ile arkasındaki Paper 1.21.11'de bir kafa ve bir blok sprite'ı proxy'den öğrenildi ve yeniden girişten sonra çizildi.

---

### Twilight 1.0.6-pre.16 - ön sürüm

2026-12-19.

**twilight-proxy arkasında sohbet sprite'ları.** Geyser twilight-proxy üzerinde çalışırken proxy, yerleştirdiği Java sohbet blok ve eşya sprite'larını imzalı paket kanalı üzerinden oyuncunun bulunduğu arka uca bildirir. O arka uçta `ui.java-chat-sprites` açıksa sprite'lar, Geyser arka uçtayken olduğu gibi sonraki derlemeden sonra satır içinde çizilir. Twilight ve twilight-proxy birlikte güncellenmelidir.

**Kimlikle gösterilen diyaloglar.** Datapack'lerin kaydettiği ve sunucunun kimlikle gösterdiği diyaloglar (`namespace:id`, duraklatma menüsü ve hızlı eylem diyalogları dahil) artık satır içi diyaloglar gibi Bedrock'ta Java yazı yerleşimini ve özel font simgelerini alır. Sunucu bağlantıları diyaloğundaki özel bağlantı etiketleri de aynı yerleşimi alır.

**Düzeltildi.** Yeni görülen bir sohbet sprite'ı artık her zaman paket derlemesi başlatır. Önceden başka bir şey değişmemişse otomatik derleme atlanıyordu; yeni sprite ancak başka bir değişiklikten veya `/twilight convert` komutundan sonra görünüyordu.

**Not.** 1.0.6-pre.11 notları Bedrock fontunda bulunmayan emojileri bir sınır olarak listeliyordu. Ne Minecraft'ın fontları ne de CustomFishing'in paketi olta emojisini çizer; Java da aynı eksik karakter kutusunu gösterir.

**Testler.** Proxy'de Geyser ve Floodgate bulunan Velocity ile arkasındaki Paper 1.21.11 üzerinde bir Bedrock istemcisi elmas blok sprite'ını önce adıyla gördü; arka uç sprite'ı saniyeler içinde proxy'den öğrenip paketi derledi ve yeniden girişten sonra sprite sohbette satır içinde çizildi. Geyser'li Paper 26.3'te kimlikle gösterilen bir datapack diyaloğu başlıkta, gövdede ve düğmede simgelerini gösterdi; 1.0.6-pre.15 burada düz harfler gösteriyordu. Satır içi diyaloglar değişmedi.

---

### Twilight 1.0.6-pre.15 - ön sürüm

2026-12-19.

**Öğrenilen eşyalar güncel kalır.** `geyser.learn-inventory-items` açıkken modeli aynı kalıp bileşenleri değişen öğrenilmiş bir eşya, örneğin yeni kanatlar verilen bir elytra, sonraki paket derlemesinde güncellenir. Önceden ilk kaydedilen biçim yeniden başlatmadan sonra geri geliyordu ve özel bir elytra Bedrock'ta kanatlarını kaybedebiliyordu.

**Testler.** Paper 1.21.4, Geyser ve bir Bedrock istemcisinde özel bir elytra `elytra-override` ile yeniden başlatmadan sonra dururken ve süzülürken kanatlarını korudu; `elytra-per-player` ile giyen oyuncu özel kanatları gördü ve vanilla bir elytra vanilla kaldı. Yay ve arbalet çekme modelleri, operatör menüsü, HUD eklentileri, CustomFishing ve boyalı eşya görüntüleri yeniden denetlendi; olağandışı durumlar (eksik veya CRLF yapılandırma, bozuk öğrenilmiş eşya dosyası, derleme sırasında yeniden yükleme veya durdurma, `geyser reload`, derleme sırasında katılan 20 oyuncu, geri alma) geçti. 1235 arka uç testi (1 atlandı) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.14 - ön sürüm

2026-12-19.

**Yay ve arbalet çekme modelleri.** `generation.held-weapons` açıkken özel yaylar Bedrock'ta çekme modellerini artık Java'nın çekme sürelerinde (0,65 ve 0,9 saniye) değiştirir. Özel arbaletler üç doldurma modelini Java'nın sürelerinde (Hızlı Doldurma olmadan 0,725 ve 1,25 saniye) gösterir. Güncel Bedrock istemcilerinde yay çekilirken bekleme modelinde, arbalet de dolana kadar ilk doldurma modelinde kalıyordu. Çekme modellerini `pulling` ve `pull` koşullarıyla listeleyen eski paketlerdeki yaylar bu düzeltmeyi varsayılan yapılandırmada da alır.

**Envanter eşyası öğrenme yeniden başlatmada eşyaları korur.** `geyser.learn-inventory-items` açıkken bir oyuncunun komutla veya bir eklentiden aldığı eşyalar artık her paket derlemesinde ve oyuncu çıkarken kaydedilir. Önceden o oyuncu bir envanter açmadan veya yeniden katılmadan önceki bir yeniden başlatma, bu eşyaları başka bir derleme ve yeniden başlatmaya kadar Bedrock paketinden çıkarıyordu.

**Yükseltme.** Geyser'in yeni yay ve arbalet dosyalarını yüklemesi için paketi yeniden derleyin ve sunucuyu yeniden başlatın.

**Testler.** Paper 1.21.4, Geyser ve bir Bedrock istemcisinde tıklama anından ölçüldü: yay ilk çekme modelini 0,2 ve 0,44 saniyede, ikincisini 0,68'de, üçüncüsünü 0,92 saniyeden itibaren gösterdi. Arbalet ilk doldurma modelini 0,59 saniyeye kadar, ikincisini 0,87 ve 1,16'da, üçüncüsünü 1,44'te ve ardından dolu modelini gösterdi. Özel üç dişli mızraklar, kalkanlar ve kılıçlar, üçüncü şahısta yay çekilirken ikinci eldeki eşya, mobilya ve elytra hem varsayılan yapılandırmada hem tüm üretim seçenekleri açıkken denetlendi. Öğrenilen eşyalar yeniden başlatmadan sonra derlemede kaldı. 1235 arka uç testi (1 atlandı) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.13 - ön sürüm

2026-12-19.

**Boyalı eşya görüntüleri.** Bir eşya tanımı bir katmanı `minecraft:dye` ile renklendirdiğinde ve gösterilen eşya yığınında `dyed_color` olduğunda, mobilya ve süslemeler dahil Java eşya görüntülerindeki boyalı eşyalar Bedrock'ta artık Java'nın rengiyle eşleşir. Doku boya rengiyle çarpılır: beyaz boya rengini alır, gri daha koyu bir tona dönüşür ve siyah siyah kalır; daha açık olan yarım güçlü kaplama kullanılmaz.

**Paket derlemeleri ve sınırlar.** Sunucu gösterilen her boya rengini `displayed-items.txt` içinde, eşya modeli başına en fazla 16 renk olacak şekilde saklar. Sonraki paket derlemesi saklanan her renk için önceden renklendirilmiş bir model ekler ve Bedrock oyuncuları bunları alır. O derlemeye kadar ve 16'yı aşan renkler için önceki kaplama kullanılır. ModelEngine ve BetterModel kemik renkleri, hasar parlamaları ve özel model verisi renkleri çalışma zamanında değiştikleri için yarım güçlü kaplamayı kullanmaya devam eder.

**Yükseltme.** Yapılandırılacak bir şey yoktur; boyalı eşyalar gösterildikten sonraki paket derlemesiyle renkler görünür.

**Testler.** Paper 1.21.4, Geyser 2.12.2 ve bir Bedrock istemcisinde kırmızı, yeşil, mavi, beyaz ve boyasız küpler Java'nın çarpılmış renkleriyle eşleşti. Velocity ve BungeeCord proxy matrisi geçti. 1234 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.12 - ön sürüm

2026-12-19.

**Operatör menüsü.** `/twilight menu` (takma ad `gui`, izin `twilight.admin`) oyuncular için oyun içi bir menü açar. Konsol alt komutları kullanmaya devam eder; mevcut komutlar değişmez. Status, Scan, Convert, Deploy, Roll back, Reload, Diagnose, Network ve Sources ilgili komutların işlemlerini çalıştırır. Sonuçlar sohbette görünür ve uzun işlemler arka planda çalışır. Roll back, `/twilight rollback` gibi önceki Geyser anlık görüntüsünü geri yükler.

**Kaynaklar.** Sayfa ItemsAdder, Nexo, CraftEngine, Oraxen, BetterModel, ModelEngine, CustomNameplates, BetterHud ve RealisticSeasons için `sources.providers` modunu ve eklentinin kurulu olup olmadığını gösterir. Bir sağlayıcıyı seçmek modunu auto, generated, contents ve off arasında sırayla değiştirir; bir anahtar dünya veri paketlerini (`sources.datapacks`) kontrol eder. Her değişiklik `plugins/Twilight/config.yml` dosyasında yalnızca o değeri yazar, yorumları, diğer ayarları ve düzeni korur, ardından yapılandırmayı yeniden yükler. Başka bir Twilight işlemi çalışırken değişiklikler reddedilir. Paketi yeni kaynaklarla yeniden derlemek için Convert kullanın; Back ana sayfaya döner.

**Oyuncu menüleri.** Java oyuncuları eşyaları alınamayan bir sandık menüsü alır. Aynı sunucudaki Geyser üzerinden katılan Bedrock oyuncuları aynı düğmeleri içeren yerel bir form alır; Geyser çalıştıran Velocity veya BungeeCord proxy arkasındakiler Geyser'ın gösterdiği sandık menüsünü alır. `/twilight menus` raporunda Twilight'ın kendi menüsüne yer vermez.

**Yükseltme.** Yapılandırılacak bir şey yoktur.

**Testler.** Paper 1.21.4 ve Geyser 2.12.2 üzerinde bir Java test istemcisi sandıktaki her düğmeyi, mod geçişlerini, eşya korumasını ve izin kaybında menünün kapanmasını kontrol etti; bir Bedrock istemcisi formu, durumu, kaynakları, mod geçişini ve geri dönüşü kontrol etti. Folia 26.3 üzerinde bir Bedrock istemcisi formu, kaynakları ve mod geçişini kontrol etti. Tüm modlar geri değiştirildikten sonra `config.yml` bayt bayt ilk haliyle aynıydı. 1229 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.11 - ön sürüm

2026-12-19.

**Katmanlı başlıklar ve alt başlıklar.** `ui.java-text-surfaces` ve `ui.java-text-layers` ile (ikisi de varsayılan), üst üste çizilen görseller ve yazılar, eylem çubuğunda zaten olduğu gibi, katman başına bir etiket kullanır; en fazla dört katman vardır. Buna CustomFishing mini oyunundaki çubuk, hedef alanı ve gösterge dahildir. Normal başlık ve alt başlıklar eskisi gibi görünür; Bedrock'un başlık kutusu normal başlıklarda korunur, Java kutu çizmediği için katmanlılarda çıkarılır.

**Not.** Hiçbir fontun sağlamadığı emojiler, örneğin CustomFishing yarışma mesajlarındaki olta, Java'da da Bedrock'ta da eksik karakter kutusu olarak görünür; ne Minecraft'ın fontları ne de CustomFishing'in paketi bu karakteri çizer.

**Yükseltme.** Yapılandırılacak bir şey yoktur; değişiklik sonraki paket derlemesinde uygulanır.

**Testler.** Paper 26.3, Geyser 2.12.2 ve bir Bedrock istemcisinde kaynak paketiyle CustomFishing 2.3.29, CustomFishing'in oluşturduğu biçimde kurulup başlık olarak gönderilen mini oyun alt başlık çubuğunu, hedef alanı ve gösterge Java'nın font genişliklerinin yerleştirdiği yerde olacak şekilde gösterdi; yarışma mesajları, eşyalar ve pazar menüsü kontrol edildi. EcoItems 2026.50 ücretsiz sürümü eco 2026.50 ile eşya adlarını gösterdi; ücretsiz sürümde dönüştürülecek özel doku yoktur. CustomNameplates, TAB, AuraSkills, Magic ve BetterHud birlikte 1.0.6-pre.10'daki gibi göründü. 1217 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.10 - ön sürüm

2026-12-19.

**Bedrock'ta BetterHud.** BetterHud'ın `config.yml` dosyasındaki `disable-to-bedrock-player` ayarı HUD'unu Bedrock oyuncularına gönderip göndermeyeceğini belirler; varsayılanı `true` değeridir. `false` ile Twilight bu HUD'u Java'nın çizdiği yerlerde gösterir. Twilight, HUD gliflerini kodlanmış bir yükselimle ekran konumlarına taşıyan paketteki çekirdek yazı shader'ını Minecraft 26.2 dosya adı dahil okur; glifleri gerçek yükselimleri ve ekran konumlarıyla derler ve Bedrock HUD ekranına HUD panelleri ekler. Boss çubuğu satırının bir ekran konumuna ait her parçası Java'daki konumunda kendi gizli boss çubuğuyla gösterilir. Çerçevelerin üzerindeki dolgular veya ilkinin altındaki ikinci satır gibi üst üste çizilen glifler Java'nın çizim sırasındaki ayrı katmanları kullanır. BetterHud'ın birleştirdiği diğer eklentilerin boss çubuğu satırları dahil satırın kalanı normal boss çubuğu yerleşimini korur. Kaynaklar arasında BetterHud paketiyle yeniden derleme gerekir; Twilight ayarı yoktur. BetterHud'ın varsayılanıyla hiçbir şey değişmez.

**Bilinen sınırlar.** Bedrock en fazla sekiz boss çubuğu çizer; bunlar HUD ve diğer boss çubukları arasında paylaşılır. Diğer eklentilerin çubukları yerlerini korur; çerçeve üzerindeki dolgu gibi artık sığmayan HUD katmanları bu çubuklar gösterilirken çıkarılır. BetterHud'ın HUD'u Java'da başka bir eklentinin satırıyla çakıştığında (pusulası CustomNameplates'in bilgi satırının üstünde), Bedrock'ta da aynı şekilde çakışır.

**Yükseltme.** BetterHud'ın `config.yml` dosyasında `disable-to-bedrock-player: false` ayarlayın, ardından kaynaklar arasında BetterHud paketiyle Twilight paketini yeniden derleyin.

**Testler.** Paper 26.3, Geyser 2.12.2 ve bir Bedrock istemcisiyle, HUD'unu Bedrock'a gönderen düzenlenmiş BetterHud yapılandırmasında pusula ve can, zırh, yemek ve hava çubukları boşta, hasar sonrasında, Magic asasıyla ve başka boss çubukları eklendiğinde Java'daki konumlarında durdu. CustomNameplates, TAB, AuraSkills, Magic ve BetterHud (varsayılan, yalnızca Java) birlikte 1.0.6-pre.9'daki gibi göründü; BetterHud'ın Bedrock HUD'u açıkken de bu eklentilerin hepsi gösterildi. 1215 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.9 - ön sürüm

2026-12-18.

**Veri paketi ticaretleri.** Minecraft 26.x köylü ve gezgin tüccar ticaretlerini `data/<namespace>/villager_trade/...json` içinde tanımlar. Veri paketi keşfi ticaretlerin verdiği ve istediği eşya yığınlarını okur, `given_item_modifier` değiştiricisini yalnızca verilen yığına uygular; böylece yalnızca ticaret sonucu olan özel eşyalar Bedrock eşlemesi alır. Bu, veri paketi keşfi kapsamında varsayılan olarak açıktır ve yalnızca eşya ekler.

**Envanter eşyaları.** İsteğe bağlı `geyser.learn-inventory-items` (varsayılan `false`), son paket derlemesinden sonra edinilen eşya modeli veya özel model verisi bulunan eşyaları, örneğin eklenti ödüllerini veya veri paketi ganimetlerini, katılma, eşya alma veya envanter kapatma sırasında fark eder. Paper eşya serileştirmesini kullanarak en fazla 2048 eşyayı `plugins/Twilight/inventory-items.txt` dosyasında hatırlar ve yaklaşık bir dakika sonrasına otomatik derleme planlar; o sırada oyuncu çevrimdışı olsa da eşyalar korunur. Son derlemede zaten bulunan eşyalar derleme başlatmaz; `/twilight convert` gerekmez.

**Bilinen sınırlar.** Doğrudan envantere konan eşyalar hemen değil, sonraki envanter kapatma, eşya alma veya katılmada fark edilir. Yalnızca sayıları, adları, açıklamaları veya büyüleri değiştiren ganimet işlevleri değerlendirilmez; bunlar eşyanın görünümünü değiştirmez. Yalnızca arka uç biyomlarının değişmesi derleme başlatmaz.

**Yükseltme.** Ticaretlerin okunması veri paketi keşfinin parçasıdır. Envanter eşyalarını öğrenmek için geyser bölümünde `geyser.learn-inventory-items: true` ayarlayın ve yeniden başlatın. Her özel eşya değişikliğinde olduğu gibi Geyser için `geyser.restart-for-item-changes` ayarının açıkladığı yeniden başlatma gerekir.

**Testler.** Paper 26.3 ve Geyser 2.12.2 üzerinde derlemeden sonra verilen, paket eşya modeline sahip bir çubuk öğrenildi ve otomatik derlemede eşlendi (2 yerine 3 özel eşya); ayar kapalıyken derleme gerçekleşmedi. 1197 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

### Twilight 1.0.6-pre.8 - ön sürüm

2026-12-18.

**Yan tablo genişliği.** Bedrock hedef başlıklarını 170 pikselde, satırları 100 pikselde kırpar ve sonlarına `...` ekler; Java bunun yerine yan tabloyu genişletir. `ui.sidebar-width: java`, Twilight paketindeki yan tablo gövdesini bu kırpmalar olmadan kendi yerleşimiyle değiştirir; uzun satırlar ve logo gibi geniş özel font başlıkları tam görünür. Skor sayıları `ui.scoreboard-numbers` ayarını izlemeye devam eder. Paket arka uçta oluşturulduğu için Geyser-Spigot'lu Paper arka uçları ve twilight-proxy arkasındaki kurulumlar dahil Twilight paketinin kullanıldığı her yerde çalışır.

**Bilinen sınırlar.** Arka plan paneli için geniş görseli negatif boşluklarla birleştiren başlıklar henüz Java'daki gibi yerleşmez: yazı görselin üzerine değil yanına gelebilir. Yan tablonun arka plan rengi ve sekme listesindeki skor tablosu değişmez.

**Yükseltme.** `ui.sidebar-width: java` ayarlayın ve paketi yeniden derleyin. Varsayılan `bedrock` değeridir; bu değer bırakıldığında paket tam olarak eskisi gibi kalır.

**Testler.** Paper 26.3 ve Geyser 2.12.2 ile 64 piksellik logo başlığı, simgeli satırlar ve 83 karakterlik bir satır `java` ile tam göründü; `bedrock` ile uzun satır eskisi gibi kırpıldı. 1193 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

### Twilight 1.0.6-pre.7 - ön sürüm

2026-12-18.

**Sohbet sprite'ları.** Java 26.1+ sohbetinde, örneğin tellraw veya eklenti mesajlarında `{"type":"object","atlas":"minecraft:blocks","sprite":"block/stone"}` gibi blok veya eşya nesne bileşenleri bulunabilir. Geyser bunları `[block/stone]` gibi adlarla gösterir. Geyser-Spigot'lu Paper'da ayar açıldığında Twilight kullanılan en fazla 1024 sprite'ı `plugins/Twilight/chat-sprites.txt` dosyasında hatırlar ve yeni bir sprite görüldükten yaklaşık bir dakika sonra paket oluşturmayı planlar. Sonraki paket bunları Bedrock sohbetinde ve yazı yerleşimini kullanan diğer yazı yüzeylerinde Java boyutunda satır içinde gösterir.

**Bilinen sınırlar.** Yeni paket oluşturulup oyuncuya ulaşana kadar sprite'lar adlarıyla görünür. Bir pakete en fazla 512 sprite girer; dokular sunucu kaynak paketlerinden veya `generation.download-vanilla-assets` açıkken (varsayılan) indirilen resmî vanilla varlıklarından alınır. Animasyonlu, kare olmayan ve eksik dokular atlanır ve adlarıyla görünmeye devam eder. Oyuncu kafası nesneleri (`"object":"player"`) `[Notch head]` gibi yazı olarak kalır; Bedrock sohbetinde tıklanabilir yazı olmadığından tıklama ve üzerine gelme olayları gösterilmez ve `fallback` kullanılmaz. Sohbetin proxy'de yerleştirildiği twilight-proxy üzerinde Geyser kullanıldığında sprite'lar öğrenilmez.

**Yükseltme.** Geyser-Spigot'lu Paper arka uçlarında `ui.java-chat-sprites: true` ayarlayın, `ui.java-text-layout` seçeneğini açın ve yeniden başlatın. Ayarın varsayılanı `false` değeridir; kapalıyken dosya veya ek paket içeriği oluşmaz ve sohbet eskisi gibi kalır.

**Testler.** Paper 26.3 ve Geyser 2.12.2 ile bir taş blok sprite'ı, bir elmas eşya sprite'ı ve renkli yazı arasındaki bir sprite, bir kez yeniden başlatıldıktan sonra satır içinde göründü; ayar kapalıyken sohbet eskisi gibi göründü. 1190 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.6 - ön sürüm

2026-12-18.

**Sekme listesi adları.** Açıldığında eklentilerin Java sekme listesi için belirlediği, yazılı rütbeler de içerebilen adlar, Bedrock'un duraklatma ekranında, oyuncunun kendi karakterinin üstünde de gösterdiği oyuncu listesi adları olur. Adlar düz yazıyla görünür: Bedrock'un oyuncu listesi renk kodlarını harf olarak yazar ve paket görsellerini çizmez; bu yüzden renkler ve özel font simgeleri çıkarılır. Aksi hâlde Geyser Java sekme listesi adlarını yok sayar ve düz kullanıcı adlarını gösterir. Değişiklikler yeniden gönderilir, temizlenen adlar kullanıcı adına döner ve hata durumunda liste Geyser'in gösterdiği gibi kalır.

**Bilinen sınırlar.** Ayar isteğe bağlıdır, çünkü Bedrock oyuncu listesi adlarını komut önerilerinde de sunar; böylece öneriler kullanıcı adları yerine sekme adlarını gösterir. Bedrock oyuncu listesinde üst veya alt bilgi yoktur; ping ve sekme listesi adı olmadan yalnızca skor tablosu takım önekleri ve soneklerinden oluşan adlar kapsanmaz.

**Yükseltme.** Geyser-Spigot'lu Paper arka uçlarında `ui.java-tab-names: true` ayarlayın, `ui.java-text-layout` seçeneğini açın ve yeniden başlatın. twilight-proxy'de (Velocity veya BungeeCord) `proxy-config.yml` içinde `bedrock.tab-names: true` ayarlayın ve `bedrock.text-layout` seçeneğini açın. İki ayar da varsayılan olarak `false` değerindedir; kapalı bırakıldığında hiçbir şey değişmez.

**Testler.** Paper 26.3, Geyser 2.12.2 ve TAB 6.2.1 ile özel font simgeli rütbe öneki, renk ve sonek Bedrock'ta, `/tab reload` sonrasında da göründü; ayar kapalıyken düz kullanıcı adı göründü. 1180 arka uç testi (1 atlanan) ve 92 proxy testi geçti.

---

### Twilight 1.0.6-pre.5 - ön sürüm

2026-12-18.

**Eşya adları ve açıklamaları.** Yeni isteğe bağlı eşya yazısı ayarı, Bedrock oyuncuları için özel adlarda, eşya adlarında ve açıklamalarda özel font karakterlerini paket görselleri olarak gösterir; envanterler, sandıklar ve diğer konteynerler, eldeki eşya adı ve ipuçları buna dahildir. Aksi hâlde bunlar düz harfler olarak kalır. Twilight sunucudaki eşyaları hiç değiştirmez, yalnızca Geyser'in gönderdiği yazıyı değiştirir. Örste değiştirilmemiş ad olduğu gibi kalır; düzenlenen ad, ayar kapalıyken olduğu gibi sunucuya düz harfler olarak ulaşır. Bedrock'un örs alanı düzenleme sırasında renk kodlarını gösterir. Çeviri anahtarları Geyser'in gösterdiği gibi kalır; hata durumunda eşyalar Geyser'in Twilight olmadan gösterdiğiyle tam olarak aynı görünür.

**Yazı görüntüleri.** Geyser 2.12.x üzerinde daha önce görünmeyen `vertical` ve `horizontal` billboard'lar artık `center` gibi tamamen kameraya döner. Sola ve sağa hizalı çok satırlı görüntüler Java font genişlikleriyle doldurulur; kalın yazı ve genişliği bilinmeyen karakterler dahil genişliği bilinmeyen satırlar ortalı kalır. Yazı gölgesi çizilmez, eşit olmayan ölçek eşit görünür ve Geyser uzun satırları kendi karakter genişlikleriyle böler. Arka plan rengi, yazı opaklığı, içinden görünme, eşit ölçek ve döndürme zaten Java ile eşleşir. Geyser 2.11.3 yazı görüntülerini hâlâ ad etiketi olarak gösterir.

**Yükseltme.** Geyser-Spigot'lu Paper arka uçlarında `ui.java-item-text: true` ayarlayın ve `ui.java-text-layout` seçeneğini açın; ayarın uygulanması için yeniden başlatın. twilight-proxy'de (Velocity veya BungeeCord) `proxy-config.yml` içinde `bedrock.item-text: true` ayarlayın ve `bedrock.text-layout` seçeneğini açın. Her iki eşya yazısı ayarı varsayılan olarak `false` değerindedir; kapalıyken Bedrock oyuncuları önceki sürümlerde gördüklerinin tam olarak aynısını görür. Yazı görüntüsü değişiklikleri yeni bir seçenek gerektirmez ve `ui.java-text-surfaces` ayarını (varsayılan `true`) izler.

**Testler.** 1174 arka uç testi (1 atlanan) ve 92 proxy testi geçti. Eşya ayarı yeni olduğu için isteğe bağlıdır: Geyser 2.12.2 üzerinde survival envanteri, hızlı erişim çubuğu, ipuçları ve örste değiştirilmemiş ve düzenlenmiş adlar canlı test edildi; Geyser sembolleri 2.11.3 ve 2.12.2 derlemelerinde kontrol edildi. Yaratıcı mod envanterleri henüz canlı test edilmedi.

---

### Twilight 1.0.6-pre.4 - ön sürüm

2026-12-18.

**Java diyalogları.** Minecraft 1.21.6 ve yenisindeki Java diyalogları Geyser tarafından Bedrock formları olarak gösterilir ve artık sohbetle aynı Java yazı yerleşimini kullanır. Özel font karakterleri paketin görselleri olarak görünür ve Java çeviri anahtarları çözülür. Düz yazı, eski renkler ve Türkçe harfler eskisi gibi kalır.

Yerleşim başlıkları, dış başlıkları (diyalog listesindeki iç içe bir diyalog için düğme yazısı), gövde yazısını, eşya açıklamalarını, bildirim, onay, çok eylemli ve çıkış düğmelerinin etiketlerini, giriş etiketlerini, tek seçenekli seçim adlarını ve diyalog listesinde satır içinde 8 seviyeye kadar iç içe diyalogları kapsar.

**Kapsam dışı.** Yalnızca kayıt kimliğiyle belirtilen diyaloglar, örneğin `namespace:id` ile başvurulan datapack diyalogları ve sunucu bağlantıları diyaloğu Geyser'in yazısını korur. Geyser düğme ipuçlarını göstermez. Oyuncunun yazdığı metin, varsayılan değerler, eylem kimlikleri, komutlar, URL'ler ve seçenek kimlikleri hiç değiştirilmez.

**Yükseltme.** Geyser-Spigot'lu Paper arka uçlarında ve twilight-proxy'de (Velocity veya BungeeCord) diyaloglar `ui.java-text-surfaces` seçeneğini (varsayılan `true`) izler. Yapılandırılacak yeni bir seçenek veya yeniden derleme gerekmez. Herhangi bir hata durumunda diyalog, Geyser'in Twilight olmadan gösterdiğiyle tam olarak aynı gösterilir. Geyser 2.11.3 ile 2.12.2 arası desteklenir.

**Test edildi.** 1154 arka uç testi (1 atlanan) ve 92 proxy testi geçti. Paper 26.3 arka ucuyla Bedrock'ta canlı olarak bildirim, onay, girişler (metin, anahtar, tek seçenek ve sayı aralığı) ve iç içe diyalog içeren bir diyalog listesi iki simgeli bir test fontuyla kontrol edildi: simgeler, renkler ve Türkçe harfler Java'daki gibi göründü, hata olmadı. Proxy test sunucuları diyalog içermeyen Minecraft 1.21.4 çalıştırdığından proxy diyalogları yalnızca birim testleriyle kontrol edildi. Sohbet, başlıklar, boss çubukları, skor tabloları ve beş HUD eklentisi gerileme için yeniden canlı kontrol edildi.

---

### Twilight 1.0.6-pre.3 - ön sürüm

2026-12-18.



**Skor tablosu sayıları.** `ui.scoreboard-numbers` varsayılan olarak `shown` değerindedir; `hidden` kırmızı yan tablo sayılarını daima gizler, `java` ise TAB gibi eklentilerin ayarladığı boş veya sabit hedef sayı biçimlerinde Java'nın gizlediği gibi gizler. `java` Java yazı yerleşimini gerektirir; yoksa bildirimle `shown` kullanılır.

**Özel üç dişli mızraklar.** Geyser-Spigot arka ucunda ve twilight-proxy'de Java sunucusu Geyser özel mızrağı tutan bir Bedrock oyuncusu için Riptide dönüşünü başlattığında Twilight bakış yönünde tick başına 0,75 x (1 + seviye) blokluk fırlatma gönderir. Vanilla `minecraft:trident` istemcinin kendisi tarafından fırlatıldığı için değiştirilmez. Twilight eşlemeleriyle Geyser 2.12.2 üzerinde Bedrock istemcisi özel mızrağı doldurmaz, dolayısıyla dönüş hiç başlamaz; köprü istemcinin mızrağı kullanabildiği yerlerde geçerlidir, Geyser 2.12.1 üzerinde yağmurda gözlenmiştir. Özel mızrakları Bedrock'ta kullanılabilir yapmak ayrıca planlanıyor. Köprü ayar veya yeniden derleme gerektirmez.

**Dahil edilmeyenler.** GeyserFontFixer GPL-3.0 lisanslıdır; Bedrock'un kendi fontu Java karakterlerinin neredeyse tamamını çizer, 80 nadir fark vardır. Flat glass panes, istemci sürümü ve özel eşyalara göre değişen sabit Bedrock eşya kimliklerini karşılaştırdığı için yanlış eşya çizebilir. No Red Scoreboard Numbers lisanssızdır ve yerini skor tablosu seçeneği alır. BetterHud pre.2'deki gibi yalnızca Java'da kalır.

**Yükseltme.** İki JAR'ı da 1.0.6-pre.3 ile değiştirin; yapılandırma değişikliği gerekmez. Skor tablosu sayıları varsayılan olarak `shown` değerindedir. Bunu değiştirmek yeniden derleme gerektirir.

**Test edildi.** 1261 test geçti (1 atlanan ile 1169 arka uç, 92 proxy). Paper 26.3, Geyser 2.12.2 ve bir Bedrock istemcisiyle canlı olarak: CustomNameplates, TAB, AuraSkills, Magic ve BetterHud birlikte; Paper 1.21.4 ve 26.4 arka uçlarıyla Velocity ve BungeeCord'da proxy gerileme matrisi.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka tarafından Java 25 ile yerelde derlendi. İki JAR da
`META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için
Geyser'i proxy'de çalışan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini gerektirir.
Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek sürümleri
doğrulama gerektirir.

**Katkıda bulunanlar.** Skor tablosu sayıları ([#7](https://github.com/engrkarlo/Twilight/pull/7) içindeki paketler) ve özel mızrak Riptide ([#8](https://github.com/engrkarlo/Twilight/pull/8)) fikirleri Karlo_W'nun ([engrkarlo](https://github.com/engrkarlo)) [fork'undan](https://github.com/engrkarlo/Twilight) gelir. siberanka bunları bağımsız kod ve testlerle yeniden uyguladı; bunları Java ile birebir skor tablosu moduyla genişletti.

---

### Twilight 1.0.6-pre.2 - ön sürüm

**Bedrock'ta HUD eklentileri.** Bu ön sürüm CustomNameplates, TAB, AuraSkills ve Magic'i Bedrock'ta Java'daki gibi
gösterir; birlikte kullanıldıklarında ve yapılandırma düzenlemelerinden sonra da:
- CustomNameplates'in eylem çubuğu ve boss çubuğu HUD'ları uzun ya da düzenlenmiş yazıyla düzenini korur, CJK yazılı
  karşılamalar arka planlarına oturur ve başka bir eklentinin arayüzünü (Magic'in asa arayüzü) içine alan HUD'lar
  her simgeyi yerinde tutar. Eylem çubuğu artık 8 katmana kadar kullanır.
- Her renkteki boss çubuğu paketin ya da Java'nın kendi görsellerini kullanır.
- Magic'in 1.21.4+ paketinde vanilya eşya tanımlarıyla tanımlanan asaları çubuk yerine Bedrock özel eşyasıdır.
- Üst katman sistem sohbeti Java'daki gibi eylem çubuğu görünümündedir.

**HUD eklentileri birlikte.** Paper 26.3 ve Geyser 2.12.2 üzerinde aynı anda test edildi: CustomNameplates,
TAB, AuraSkills, Magic ve BetterHud; varsayılan ve düzenlenmiş yapılandırmalarla (daha uzun yazı, başka arka plan,
başka boss çubuğu rengi, Magic arayüzünün boss çubuğuna taşınması), `/nameplates reload`, `/tab reload`,
`/skills reload` ve sunucu yeniden başlatmalarıyla; oyuncular izlerken boss çubukları eklenip yeniden adlandırılarak
(renkli ve Türkçe yazıyla), rengi, stili ve doluluğu değiştirilip kaldırılarak. Bu eklentiler için notlar:
- Magic asa arayüzünü yalnızca paketine sahip olduğunu bildiği oyunculara gönderir. Paketi `server.properties` ya da
  başka bir eklenti gönderiyorsa Magic'in `config.yml` dosyasında `assume_resource_pack_downloaded: true` ayarlayın.
- `/magic load` sonrasında eklenen boss çubukları Bedrock oyuncularına görünmez; bu Twilight olmadan da olur (Magic
  ve Geyser davranışı). Magic arayüzünü sunucu başlamadan önce yapılandırmada ayarlayın.
- BetterHud varsayılan olarak HUD'unu Bedrock oyuncularına göndermez (`disable-to-bedrock-player: true`); bu
  varsayılanla Java oyuncuları için çalışır ve Bedrock oyuncularını bozmaz. HUD'u Bedrock boss çubuğunun
  gösteremediği kod noktaları ve satır uzunluğu kullandığı için Twilight onu henüz Bedrock'ta çizmez.
- TAB'ın varsayılan yapılandırması `/bossbar` komutunu kendi aç/kapa komutu olarak kullanır; bu ayar açıkken vanilla
  boss çubukları için `/minecraft:bossbar` kullanın.

**Yükseltme.** İki JAR'ı da 1.0.6-pre.2 ile değiştirin. Bir sonraki derleme yeni yazı yerleşimini ve HUD ekranını
yazar. Yapılandırma değişikliği gerekmez.

**Test edildi.** 1229 test geçti (1137 arka uç, 92 proxy). Paper 26.3, Geyser 2.12.2, bir Bedrock istemcisi ve referans olarak bir
Java 26.3 istemcisiyle canlı olarak; her eklenti tek başına, ikişer ve beşi birlikte.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka tarafından Java 25 ile yerelde derlendi. İki JAR da
`META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için
Geyser'i proxy'de çalışan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini gerektirir.
Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek sürümleri
doğrulama gerektirir.

### Twilight 1.0.6-pre.1 - ön sürüm

**Üst üste binen eylem çubuğu HUD'ları.** Magic'in büyü çubuğu gibi eylem çubuğu HUD'unu üst üste binen
gliflerle çizen eklentiler, Bedrock eylem çubuğunun sahip olduğundan fazla yazı katmanına ihtiyaç duyar. Yerleşim
bu durumda glifleri yan yana çizmeye dönüyordu; büyü simgeleri çerçevelerinin içinde değil yanında görünüyordu.
Eylem çubuğu artık 6 katmana kadar kullanır (sandık başlıkları ve boss çubukları 4'te kalır) ve tam yerleşim yoksa
bir glif boş alana bir piksel sağa kayabilir. [Sorun #4](https://github.com/siberanka/Twilight/issues/4) ile bildirildi.

**Yükseltme.** İki JAR'ı da 1.0.6-pre.1 ile değiştirin. Bir sonraki derleme yeni yazı yerleşimini yazar; önceki
sürümlerin derlediği paketler o zamana kadar 4 eylem çubuğu katmanıyla kalır. Yapılandırma değişikliği gerekmez.

**Test edildi.** 1206 test geçti (1114 arka uç, 92 proxy). Paper 26.3, Geyser 2.12.2 ve bir Bedrock istemcisiyle
Magic'in tek büyü, üç büyü ve bekleme süresindeki büyü çubuk satırları her simgeyi çerçevesinin içinde gösterdi;
1.0.5 bunları bildirimdeki gibi ayırıyordu. Binekler bu ön sürümde değişmedi.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka tarafından Java 25 ile yerelde derlendi. İki JAR da
`META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için
Geyser'i proxy'de çalışan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini gerektirir.
Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek sürümleri
doğrulama gerektirir.

---

### Twilight 1.0.5 - kararlı sürüm

**CraftEngine'in Geyser uzantısı.** CraftEngine 26.11 kendi Geyser uzantısıyla gelir. Uzantı kuruluysa ve
`craftengine.cedata` dosyasını ürettiyse Twilight artık uzantının kaydettiği CraftEngine eşyalarını ve blok
durumlarını, görüntü varlıklarını ve Java menü/yazı yerleşimini ona bırakır, geri kalan her şeyi dönüştürür.
Önceden ikisi aynı eşyaları kaydediyordu ve Geyser kopyaları reddediyordu (testimizde 94 eşya varyantı). Yeni
`integrations.conflicts.craftengine-extension` ayarı (`auto`, `twilight` veya `other`, varsayılan `auto`) arka uçta
ve twilight-proxy'de bulunur; `/twilight diagnose` kararı gösterir. Geyser proxy'deyken twilight-proxy uzantının
eşyalarını ve blok durumlarını kendi kayıtlarının dışında bırakır ve arka uçlara bildirir.

**İçerik eklentilerinin kullanılabilir eşyaları.** ItemsAdder, Nexo, Oraxen, CraftEngine ve diğer eklentilerin
Java `consumable` veya `food` bileşeni taşıyan eşyaları artık bunu, veri paketi eşyalarında olduğu gibi Geyser
eşlemelerine taşır. Önceden böyle bir eşyayla Bedrock'ta tek dokunuş Java'daki "kullanma" durumunu saniyelerce
açık bırakabiliyor, sağ tık eşyaları tekrar tekrar tetikleniyordu.

**Eşya çerçevesi gölgeleri.** `frame-shadow-hitbox` artık varsayılan olarak açık: model gösteren görünmez eşya
çerçeveleri Bedrock'ta yuvarlak gölge bırakmaz ve vuruş ile tıklamaları almaya devam eder.

**Güncelleme.** İki JAR'ı da 1.0.5 ile değiştirin. Sonraki derleme tüketilebilir eşyaların eşlemelerini değiştirir;
Twilight günlüğü istediğinde Geyser'ın çalıştığı sunucuyu veya proxy'yi yeniden başlatın. 1.0.3 veya 1.0.4'ün
yazdığı yapılandırmalar `frame-shadow-hitbox: false` değerini korur (arka uçta `geyser.`, proxy'de `bedrock.`);
elle `true` yapın. CraftEngine uzantısı kuruluysa başka bir şey gerekmez: `auto`, uzantının verisine göre karar verir.

**Test edildi.** 166 paketteki 1197 test geçti. Sürüm adayındaki son regresyon Paper 26.4, 26.3 ve 1.21.4 ile Folia
26.3'te (başlatma, derlemeler, yeniden yüklemeler, yeniden başlatmalar), Geyser proxy'deyken Velocity ve
BungeeCord'da, Bedrock 26.70 bağlantıları, cep arayüzü denetimi ve Stellarity/Terralith veri paketi denetimiyle
geçti. Velocity'nin Java bağlantı denetimi bir kez test botunun zaman aşımıyla başarısız oldu ve üç tekrarda geçti.
Leaf 26.3'te uzantısıyla CraftEngine 26.11: Geyser sunucudayken ve Velocity'deyken Geyser CraftEngine'in hiçbir eşya
varyantını reddetmedi (önceden 94); Velocity'de arka uç, bir Bedrock bağlantısından sonra proxy'nin kararını öğrenip
yeniden derledi. Görünmez eşya çerçeveleri yeni varsayılanla gölge göstermedi; vuruş, döndürme ve haritalar
çalışmaya devam etti. Paper 26.3 ve Geyser 2.12.2 üzerinde eklenti tarzı iki tüketilebilir eşya: Bedrock'ta tek dokunuş Java'daki
kullanmayı artık 2 tickte bitirir (önceden 6 saniye sonra hâlâ sürüyordu), 2 saniyelik basılı tutma 40 tick sayar ve
yenebilir eşya 1,6 saniyesinin ardından yendi (açlık 0'dan 2'ye), Java'daki gibi.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka tarafından Java 25 ile yerel olarak derlendi. İki JAR da
`META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için
Geyser'ın proxy'de çalıştığı Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini
gerektirir. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek
sürümleri doğrulama gerektirir.

---

### Twilight 1.0.4 - kararlı sürüm

**Görünmez eşya çerçeveleri.** Stellarity ve mobilya veri paketlerinin kullandığı görünmez eşya çerçevelerindeki
sade vanilla eşyaları ve oyuncu kafaları artık eşya görüntüsü keşfiyle öğrenilir ve Bedrock'ta Java'daki gibi
havada duran görüntü modelleriyle gösterilir. Önceden görünmez çerçevelerde yalnızca özel eşyalar öğreniliyordu;
bu yüzden Geyser çalıştıran sunucularda bunlar küçük bir simgeli çerçeve olarak görünüyordu. Görünür çerçeveler
görüntü modeli olarak yine yalnızca özel eşyaları gösterir; dolu harita tutan çerçeveler Geyser'ın çerçevesini
korur, böylece harita sanatı kendi içeriğini gösterir.

**Güncelleme.** İki JAR'ı da 1.0.4 ile değiştirin. Görünmez çerçevelerde zaten bulunan eşyalar, chunk'ları
yüklendiğinde öğrenilir; sonraki derleme görüntü modellerini ekler. Twilight günlüğü istediğinde Geyser'ın
çalıştığı sunucuyu yeniden başlatın. Ayarlar ve varsayılanları 1.0.3 ile aynıdır.

**Test edildi.** 162 paketteki 1170 test geçti. Paper 26.3, Geyser 2.12.2 ve Bedrock 26.70 istemcisiyle aynı
sahne 1.0.3 ve 1.0.4 ile kuruldu: 1.0.4 görünmez çerçevelere konan taşı, elmas kılıcı ve More Heads kafasını
öğrendi (1.0.3 hiçbirini öğrenmedi), dolu harita ve görünür çerçevedeki eşya için anahtar öğrenmedi; Bedrock
görünmez çerçevelerdeki eşyaları havada duran modeller olarak gösterirken harita ve görünür çerçeve kendi
çerçevelerini korudu. Sunucu günlüğünde yeni hata veya uyarı görülmedi.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka tarafından Java 25 ile yerel olarak derlendi. İki JAR da
`META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy için
Geyser'ın proxy'de çalıştığı Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini
gerektirir. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek
sürümleri doğrulama gerektirir.

**Katkıda bulunanlar.** Görünmez çerçeve düzeltmesi, Karlo_W'nun ([engrkarlo](https://github.com/engrkarlo))
[fork'undaki](https://github.com/engrkarlo/Twilight) bir dala dayanır. siberanka bunu bağımsız kod ve testlerle
yeniden yazdı ve dolu harita korumasını ekledi.

---

### Twilight 1.0.3 - kararlı sürüm

**Veri paketleri ve özel içerik.** Stellarity ve Terralith gibi veri paketi içerikleri, özel ekipman, eşya
görüntüleri ve mob dokuları yeni ayarlarla Bedrock'a ulaşır. Sunucunun gösterdiği oyuncu kafaları sonraki derleme
için öğrenilir, kafa eşyası adları oyuncunun diline uyar, pocket konteyner ekranları Java düzenini ve eşya
görüntüleri Java rengini kullanır. Yinelenen ses tanımları bir kez yazılır; açılış günlüğü kataloglanan özel at
zırhı sayısını bildirir.

**Yeni ayarlar.** Aksi belirtilmedikçe ayarlar varsayılan olarak kapalıdır; ayrıntılar ve sınırlar için
[wiki'ye](WIKI.md) bakın. Veri paketi keşfi ve analizi `generation.datapack-discovery`,
`generation.datapack-static-analysis` ve `geyser.datapack-head-limit` (varsayılan `0`) kullanır. Eşya ve
görüntülere `generation.vanilla-item-names` (varsayılan `true`), `generation.max-animated-texture-frame`
(varsayılan `0`), `generation.item-display-contexts`, `generation.emissive-items`,
`generation.pack-texture-deduplication`, `generation.placed-furniture`, `generation.dynamic-composite-items`,
`generation.animation-sampling`, `generation.multipart-blocks`, `generation.held-weapons`,
`generation.player-weapon-animations` ve `generation.trident-projectiles` eklendi.

Giyilen ekipmana `generation.animated-equipment`, `generation.wearable-rigs`, `generation.horse-armor-slots`,
`generation.provider-wearables` ve `generation.offhand-cosmetics` eklendi. Biyomlar `generation.biome-ambience`
ve `generation.vanilla-biome-overrides`; varlık dokuları `geyser.entity-textures` ve
`geyser.entity-texture-variants` kullanır. `geyser.visible-frame-models` ve proxy'deki
`bedrock.visible-frame-models` varsayılan olarak `true` değerindedir; `geyser.frame-shadow-hitbox` (proxy'de
`bedrock.frame-shadow-hitbox`) çerçeve gölgelerini azaltır.

**Düzeltmeler.** Bozuk eşya tanımları ve okunamayan arşivler artık diğer içeriklerin derlenmesini durdurmaz;
dinamik bileşikler kapalıyken varsayılan görünüm kullanılır. Hasar alabilen eşyalar, eksik Mojang indirmeleri,
kaydedilmemiş özel zırhlar ve proxy paket derlemeleri ve aktarımları düzeltildi. Derin iç içe yapılar, çok büyük
sayılar, kesilmiş diziler veya çok uzun yollar içeren hazırlanmış veri paketi NBT/SNBT verileri bildirimle reddedilir.

**Yükseltme.** Yeni ayarlar yapılandırma sıfırlanmadan eklenir. `generation` ayarlarını değiştirdikten sonra
`/twilight convert` ile paketi yeniden derleyin; blok veya varlık kayıtları değiştiğinde Geyser'ı çalıştıran
sunucuyu yeniden başlatın. İki JAR'ı da aynı sürüme güncelleyin ve ilk derlemeden sonra bir kez yeniden başlatın.

**Testler.** 162 paketteki 1164 test geçti. Her yeni ayar Paper 1.21.11 üzerinde Geyser 2.12.2 ve Bedrock 26.70
ile oyun içinde test edildi. Paper 1.21.4, 26.3 ve 26.4 ile Folia 26.3 üzerinde açılış, derleme, yeniden yükleme
ve yeniden başlatma kontrolleri geçti. Bedrock bağlantıları Paper 1.21.4 ve 26.3, Folia 26.3 üzerinde ve Paper
1.21.4 üzerinde Velocity ve BungeeCord üzerinden başarılı oldu. Proxy kontrolleri (paket aktarımı, yeniden
başlatmalar, yeniden yükleme) Velocity ve BungeeCord üzerinde geçti. Paper 26.4'te Twilight açılır ve paket derler;
ancak Geyser 2.12.2 orada henüz başlamaz ve bir proxy üzerinden 26.4 arka sunucusuna bağlanamaz. 26.4'teki Bedrock
oyuncuları, bu sürümü destekleyen bir Geyser sürümüne ihtiyaç duyar.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi. İki JAR da `META-INF`
içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini ister.
Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0, 2.12.1 ve 2.12.2'yi hedefler; diğer Geyser çekirdek sürümleri
doğrulama gerektirir.

**Katkıda bulunanlar.** Bu sürüm, Karlo_W'nun ([engrkarlo](https://github.com/engrkarlo))
[fork'unda](https://github.com/engrkarlo/Twilight) yaptığı çalışmalara ve
[PR #1](https://github.com/engrkarlo/Twilight/pull/1) katkısına dayanır. siberanka bu çalışmaları bağımsız kod
ve testlerle yeniden uygulayıp genişletti. Çalışmalar veri paketi keşfi ve statik analiz, çok parçalı bloklar,
mob dokuları ve varyantları, biyom ortamı, vanilla biyom değiştirmeleri, elde tutulan silahlar, oyuncu silah
animasyonları, üç dişli mızrak mermileri, animasyonlu ekipman ve giyilebilir rig'ler, sağlayıcıya ait
giyilebilirler, sol el kozmetikleri, ışıyan eşyalar, doku tekilleştirme ve animasyon karesi sınırı,
yerleştirilmiş mobilyalar ve at zırhı yuvalarını kapsar.

---

### Twilight 1.0.2 - kararlı sürüm

**Varlık modelleri.** Uyumlu ModelEngine R4.1.0 ve BetterModel 3.3.x/3.4.x modelleri, Geyser 2.11.3 veya üstüyle
animasyonlu Bedrock varlıkları olarak çizilir. Yeni kurulumlar `models.render: auto` kullanır. Mevcut değer
korunur, anahtarın eksik olduğu eski yapılandırmalara `display` eklenir. Model her oyuncunun kendi oturum
paketinde bulunmalıdır. Varlık modu Velocity ve BungeeCord üzerinde twilight-proxy ile de çalışır
(`bedrock.entity-models: true` varsayılandır).

**Ön sürümden bu yana.** Varlık modelleri ve daha hızlı eşya görüntüleri yoğun sahnelerin yükünü azaltır.
Bedrock testlerinde 57 BetterModel modeli olan bir dünyadan çıkış varlık modunda yaklaşık 13–18 saniye,
2.000 eşya görüntüsü olan bir dünyadan çıkış ise 18–20 saniye sürdü. Her ikisi de önceden dakikalar sürüyordu.
ModelEngine modelleri için Folia zamanlayıcı desteği eklendi. İmzalı model kanalı, paket sunucusu ve kaynak
işleme sıkılaştırıldı. Model dönüşü, inme ipuçları, yeniden yükleme ve oyun ile indirme adresleri farklı olan
oyuncuların HTTP paket bağlantıları düzeltildi. Bedrock'ta ModelEngine kemik görüntülerine, pivotlara veya
temel varlığa yapılan saldırılar ve sağ tıklamalar artık varlık ve görüntü modlarında çarpışma kutusuna
ulaşır. ZIP başlıklarında yanlış girdi boyutları bulunan ItemsAdder paketleri, açılan gerçek bayt sayısı
sınırlar içinde kaldığında derlenir. Ön sürümün animasyonlu dokuları ve çakışma algılaması da dahil edildi.

**Yükseltme.** Görüntü sözleşmesi v3 için paketi yeniden derleyin. Yeni veya değişen model tanımlarını içeren
paketler yayımlandıktan sonra Geyser'ın çalıştığı sunucuyu yeniden başlatın. Geyser proxy'deyse, arka uç paketleri
ulaştıktan sonra proxy'yi yeniden başlatın. Geyser, özel eşyalarda olduğu gibi model varlıklarını açılışta kaydeder.

**Testler.** Bedrock'ta canlı çizim için Geyser 2.12.1 kullanıldı. ModelEngine çizimi ve 57 modelli
sahne doğrudan, Velocity üzerinden ve BungeeCord üzerinden test edildi. ModelEngine tıklamaları doğrudan,
Velocity üzerinden ve Folia'da test edildi: aşağı nişan alarak 0,5–3 blok mesafeden vuruş, sağ tıklama, yay ve
binme. Kullanılabilen Bedrock istemcisi
Geyser 2.11.3 ve 2.12.0'a bağlanamadığı için bu sürümlerde yalnızca açılış ve model tanımı kaydı kontrol edildi.

Folia 1.21.11 üzerinde Geyser-Spigot 2.12.1 ve ViaVersion (bu Geyser sürümünün 1.21.11'deki gereksinimi) ile
yapılan Bedrock testleri, BetterModel 3.3.0 için varlık çizimini, animasyonu, yakın ve uzak mesafeden görünümü,
yeniden yüklemeyi, yakın dövüşü ve yayı kapsadı. ModelEngine R4.1.0 için varlık çizimi, animasyon, renk tonu,
yeniden yükleme, vuruşlar ve sağ tıklama kontrol edildi. ModelEngine R4.1.0, Folia'da kendi kayıt önbelleğinden
`main thread check` hataları yazabilir. [Değişiklik günlüğüne](CHANGELOG.md#türkçe),
[model kurulumuna](WIKI.md#varlık-modelleri) ve [uyumluluk tablosuna](docs/COMPATIBILITY.md#türkçe) bakın.

İki JAR'ı da aynı sürüme güncelleyin ve ilk derlemeden sonra bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 111 paketteki
739 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Varlık modelleri Geyser 2.11.3 veya daha yenisini ister.
Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0 ve 2.12.1'i hedefler; diğer Geyser çekirdek sürümleri doğrulama
gerektirir.

---

### Twilight 1.0.2-pre.1 - ön sürüm

İlk 1.0.2 ön sürümü.

**Bedrock'ta animasyonlu dokular.** Java `.mcmeta` animasyonları artık Bedrock'un gösterebildiği yerlerde oynar:
özel bloklar Bedrock flipbook'ları olarak, elde tutulan eşyalar (3B ve düz) ve eşya görüntüleri (mobilyalar, model
kemikleri, görüntü olarak gösterilen eşyalar ve bloklar) zamana göre seçilen doku kareleriyle. Kare sırası, kare
başına süreler, kare olmayan kareler ve ara geçiş Java'daki gibi okunur. Envanter simgeleri, zırh katmanları ve
glifler ilk karede kalır, çünkü Bedrock onları canlandıramaz. Sınırlar derlemeyi asla başarısız kılmaz: çok uzun
ya da çok büyük bir animasyon bir bildirimle ilk karesinde durur.

**`generation.animated-textures`.** `full` (varsayılan), `simple` (bloklar `full` gibi; elde tutulan eşyalar ve
görüntüler en fazla 8 kareyle) ya da `off` (yalnızca ilk kare). Aynı kareler paylaşılır; böylece 358 animasyonlu
eşyası olan gerçek bir ItemsAdder paketi `full` ile 45,2 MB'tır (`off` ile 36,4 MB).

**Diğer Bedrock içerik araçlarıyla çakışmalar.** Twilight açılışta, sunucuda ve proxy'de GeyserModelEngine,
GeyserDisplayEntity, ScaffoldingExtension, başka araçların eşleme dosyalarını ve paket kopyalarını algılar ve
otomatik olarak çözer (`integrations.conflicts`). GeyserModelEngine kuruluyken Twilight ModelEngine ve BetterModel
modellerini çizmeye devam eder ve her açılışta onu nasıl kaldıracağınızı ya da modelleri ona nasıl bırakacağınızı
(`model-bones: other`) söyler; eksik bir model, iki kez görünen bir modelden daha kötüdür. Çakışan eşleme dosyaları
bildirilir; `foreign-mappings: retire` onları Geyser'ın dışına taşır.

**Tanılama.** `/twilight diagnose` ve `/twilightproxy diagnose`, hangi katmanların çalıştığını, diğerlerinin neden
çalışmadığını ve tüm çakışma bulgularını listeler; rapor `reports/diagnostics.txt` dosyasına da kaydedilir. Arka
uç, twilight-proxy'nin sürümü farklıysa uyarır.

**Geçiş rehberi.** [docs/MIGRATION.md](docs/MIGRATION.md); java2bedrock.sh, Rainbow, Scaffolding, GeyserModelEngine
ya da elle yazılmış eşlemelerden geçişi anlatır.

**Test edildi:** üretim sunucularının kopyalarında (Leaf 1.21.11, ItemsAdder 4.0.18, BetterModel 3.4.2,
ModelEngine R4.1.0, FancyHolograms), Geyser 2.12.1 (1298 numaralı derleme) ve Floodgate sunucudayken: Bedrock
26.6x'te animasyonlu bloklar, birinci ve üçüncü şahısta elde tutulan eşyalar ve eşya görüntüleri, yeniden
girişlerden sonra mobilyalar ve hologramlar, GeyserModelEngine 1.0.9 ve java2bedrock tarzı bir eşleme dosyasıyla
çakışma yönetimi ve tanılama raporu. Çakışma yönetiminin proxy tarafı birim testleriyle kapsanır.

İki JAR'ı da güncelleyin ve derlemeden sonra bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 78 paketteki
493 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0 ve
2.12.1'i hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

#### Twilight 1.0.1

1.0.1, 1.0.0 betalarından sonraki ilk kararlı sürümdür. Üç 1.0.1 ön sürümünü ve onları üretim sunucularının
kopyalarına karşı, Geyser sunucuda, Velocity'de ve BungeeCord'da iken denerken bulunan iki düzeltmeyi bir araya
getirir.

**1.0.1-pre.3'ten bu yana yeni**

- **BetterModel 3.3 modelleri Bedrock'ta görünür.** BetterModel 3.3 her kemiği özel model verisine göre ayrışan tek
  bir eşya tanımına yazar; Twilight bu kemikler için görüntü modeli bulamıyordu ve modeller Bedrock'ta görünmez
  kalıyordu. Artık BetterModel 3.4 ve ModelEngine kemikleri gibi görüntü modeli alırlar. Sayıya göre ayrışan
  (`range_dispatch`) eşya tanımları da Java'daki gibi değerin ulaştığı en yüksek eşiği seçer; önceden ilk kayıt
  kazanıyordu.
- **Yazı tipi dosyasındaki başıboş bir sondaki virgül artık dönüşümü durdurmaz.** Java onu eksik bir sağlayıcı olarak
  okur ve o paketin yazı tipi tanımını atar; Twilight da artık sıkı modda tüm derlemeyi reddetmek yerine bir
  bildirimle aynısını yapar.

**1.0.0-beta.6'dan bu yana** (ayrıntılar aşağıdaki ön sürüm notlarında ve [değişiklik günlüğünde](CHANGELOG.md))

- Güncel Bedrock istemcilerinin gerektirdiği Geyser 2.12.1'in 1298 numaralı derlemesi desteklenir. Twilight'ı
  Geyser'dan önce güncelleyin: 1.0.0-beta.6, 1298 ve sonraki derlemelerde görüntü köprüsünü başlatamaz, bu yüzden
  mobilya modelleri kaybolur.
- Görünmez eşya çerçeveleri her yönde çizilir; ItemsAdder kasaları ve diğer çerçeve mobilyaları bir oyuncu yaklaşınca
  artık yaklaşık 90 derece dönmez.
- Özel datapack biyomları proxy üzerinden, sunucu başına ve sunucu değiştirmelerde de görünür (issue #3).
- Bedrock oyuncuları diğer oyuncuların özel elytralarını görür; oyuncunun kendi elytrası için
  `geyser.elytra-override` ve deneysel `geyser.elytra-per-player` (Geyser proxy'de olduğunda da) vardır.
- Yanan CraftEngine blokları ışıklarını verir; kaktüs, şeker kamışı, fidan ve yaprak durumları üzerine kurulan
  CraftEngine blokları kendi görünümlerini gösterir.
- Büyük 3B el eşyaları Java'nın birinci şahıs boyutundadır; tek modelli özel yaylar ve arbaletler çekilirken hareket
  eder.
- Aynı içerik bayt bayt aynı paketi üretir; böylece oyunculardan değişmemiş bir paketi yeniden indirmeleri istenmez.

**Test edildi:** üretim sunucularının kopyalarında (ItemsAdder 4.0.18, CraftEngine 26.7, BetterModel 3.3.0 ve
3.4.2, MythicMobs, FancyHolograms ve CrazyCrates ile 1.21.11), Geyser 2.12.1 (1298 numaralı derleme) ve Floodgate
sunucuda, Velocity 4.2.0'da ve BungeeCord 26.1'de iken. Eldeki eşyaların, blokların, mobilyaların, sohbet ve
başlıklardaki glifler, animasyonlu model varlıklarının, hologramların, yakın ve uzak görünümlerin (5 ile 96 blok
arası ve 400 bloktan dönüş), yeniden girişlerin, transferle sunucu değiştirmelerin, sunucu ve proxy yeniden
başlatmalarının Java 1.21.4 ve Bedrock 26.6x görüntüleri karşılaştırıldı.

**Bilinen sınırlar**

- Proxy'li bir ağ tüm sunucularının özel bloklarını bir kez kaydeder, her sunucunun paketi ise yalnızca kendi
  durumlarını çizer: sunucuları aynı özel blok durumlarında tutun ya da proxy'de `bedrock.custom-blocks: false`
  yapın (wiki'nin Özel bloklar bölümü açıklar).
- Sol elde tutulan 3B eşyalar Bedrock'un birinci şahıs görünümünde çizilmez (Bedrock istemcisinin bir sınırı).
- Telefonlar ve konsollar canlı test edilmedi; büyük paketler telefonlarda yavaş yüklenir.

Test sunucusu: `oyna.twilightnw.com`.

İki JAR'ı da güncelleyin (Twilight'ı Geyser'dan önce) ve derlemeden sonra sunucuyu ve proxy'yi bir kez yeniden
başlatın; yeni özel bloklar, eşyalar ve oyuncu kafaları, Geyser onları açılışta kaydettiği için bu yeniden
başlatmadan sonra görünür.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 73 paketteki
436 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0 ve
2.12.1'i hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar 1.0.1'e giden ön sürümleri anlatır.

#### Twilight 1.0.1-pre.3 - ön sürüm

**Yanan CraftEngine bloklarının ışığı.** Lambalar, yanan bakır bobin ve `luminance` ayarı olan diğer CraftEngine
blokları artık Bedrock'ta da Java'daki gibi çevrelerini aydınlatır. CraftEngine ışık seviyesini kaynak paketinde
değil sunucu ayarlarında tutar; bu yüzden Twilight bir derleme başlarken onu CraftEngine'den okur ve Bedrock bloğu
aynı seviyede ışık verir, Geyser proxy'de olduğunda da. Işığı ekleyen derlemeden sonra, diğer blok değişikliklerinde
olduğu gibi Geyser'ı bir kez yeniden başlatın. Diğer içerik eklentilerinin blok ışığı henüz okunmaz.

**Birinci şahısta çekilen özel yaylar ve arbaletler.** Tek modelli (germe durumu olmayan) özel yaylar ve arbaletler
Bedrock'ta çekilirken hareketsiz kalıyordu. Artık Java'nın kendi çekme pozuyla, modelin birinci şahıs dönüşümüyle
birleşerek görüşün ortasına doğru döner. Zaten Java ile aynı olan germe durumlu silahlar ile vanilla yay ve
arbaletler değişmez.

**Proxy üzerinden oyuncu başına elytralar.** Deneysel `geyser.elytra-per-player` seçeneği artık Velocity veya
BungeeCord üzerindeki Geyser ile de çalışır: twilight-proxy her Bedrock oyuncusunun yüklediği paketin kanat
tablosunu okur, böylece her arka uç kendi elytralarını korur. Seçeneği arka uçlarda açın; proxy'de ayar gerekmez.
Transfer olmadan sunucu değiştiren oyuncu, yeniden katılana kadar ilk sunucunun kanat tablosunu kullanır.

**Üretim kontrolleri.** 1.0.0-beta.6'da görünmez eşya çerçevelerinden yapılan ItemsAdder kasaları ve diğer
mobilyalar, bir oyuncu yaklaşınca Bedrock'ta yaklaşık 90 derece dönüyordu; bu 1.0.1-pre.2'den beri düzeltilmiştir
ve her yönden, yeniden girişlerden ve yeniden başlatmalardan sonra tekrar kontrol edildi. Hâlâ 1.0.0-beta.6
kullanan sunucular Twilight'ı Geyser'dan önce güncellemelidir: beta.6, Geyser 2.12.1'in 1298 ve sonraki
derlemelerinde görüntü köprüsünü başlatamaz, bu yüzden mobilya modelleri kaybolur. Proxy üzerinden özel datapack
biyomları (issue #3) gerçek bir Bedrock istemcisiyle, sunucu değiştirme ve yeniden bağlanma dahil doğrulandı. Sol
elde tutulan 3B eşyalar Bedrock'un birinci şahıs görünümünde çizilmez; bu Bedrock istemcisinin bir sınırıdır
(wiki'nin sorun giderme bölümü açıklar), üçüncü şahıs etkilenmez.

**Test edildi:** Leaf 1.21.4 üzerinde CraftEngine, Geyser 2.12.1 (1298 numaralı derleme) ve Floodgate ile; gece
yanan blokların, çekilirken yay ve arbaletlerin, kalkanların, özel elytrayla süzülmenin (kendi görünümü ve
başkalarının gördüğü), mobilya oturaklarının, tüm yönlerdeki eşya çerçevelerinin ve yeni bitki bloklarının Java
1.21.4 ve Bedrock 26.6x görüntüleri karşılaştırıldı. Velocity üzerinde Geyser 2.12.1 (1298 numaralı derleme) ile
özel biyomlar ve oyuncu başına elytralar, sunucu değiştirme ve yeniden bağlanma dahil, gerçek bir Bedrock
istemcisiyle arka uçtaki Geyser'a göre kontrol edildi.

Test sunucusu: `oyna.twilightnw.com`.

İki JAR'ı da güncelleyin ve derlemeden sonra sunucuyu ve proxy'yi bir kez yeniden başlatın; yeni özel bloklar,
eşyalar ve oyuncu kafaları, Geyser onları açılışta kaydettiği için bu yeniden başlatmadan sonra görünür.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 72 paketteki
429 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0 ve
2.12.1'i hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

#### Twilight 1.0.1-pre.2 - ön sürüm

**Görünmez eşya çerçeveleri.** Kuzeye bakan görünmez eşya çerçevelerindeki mobilyalar ve 3B eşyalar yeniden
çizilir; doğuya, batıya, yukarı ve aşağı bakan çerçeveler de artık yaklaşık bir blok yanlış yerde durmaz. Yeni
Geyser derlemeleri çerçeve varlığını oluşturduktan sonra baktığı yöne göre döndürür ve Twilight'ın görüntüsü bu
dönüşü izliyordu; önceden yalnızca güney doğruydu. Altı yönün hepsinde Java ile canlı karşılaştırıldı; görünür
çerçeveler değişmedi.

**Proxy üzerinden özel datapack biyomları** (GitHub issue #3). Geyser Velocity veya BungeeCord üzerinde
çalışırken özel biyomlar Bedrock'ta okyanus olarak görünüyordu; özel çim, yaprak, su, sis veya gökyüzü renkleri
yoktu. twilight-proxy artık her Bedrock oyuncusunun özel biyomlarını o oyuncunun yüklediği paketin tablolarıyla
eşler; böylece farklı özel biyomlara sahip birden çok arka uç, sunucu değiştirmelerden ve yeniden bağlanmalardan
sonra da kendi görünümlerini korur. Farklı görünümlere sahip iki sunucunun paylaştığı bir biyom adı artık diğer
sunucunun görünümünü almaz. Twilight olmayan veya `world.bedrock-biome-matching: false` olan arka uçlar
değişmedi; arka uçtaki Geyser eskisi gibi davranır. İki JAR'ın da güncellenmesi gerekir. Oyuncu çevrimiçiyken
yalnızca biyomu değiştiren işlemler (mevsim eklentileri, `/fillbiome`) proxy üzerinden yeniden gönderilmez;
parçalar yeniden gönderildiğinde görünürler.

**Daha fazla vanilla durumda CraftEngine blokları.** Kaktüs, şeker kamışı, fide ve meşe yaprağı durumları
üzerine kurulan bloklar (örneğin bakır bobin, kamışlar, çiçekler, fideler ve palmiye yaprakları) artık vanilla
blok yerine Bedrock'ta kendi görünümlerini gösterir; çarpışma ve çerçeve Java'nınkiyle aynıdır. Yapraklar ve
kamış tabanlı bloklar Java'nın ova yaprak ve çim rengini hazır alır. Doğal kaktüs, şeker kamışı, fide ve
yapraklar, paket Java'da da tam o durumları yeniden kaplamadıkça vanilla kalır. Bedrock'un izin verdiğinden
(eksen başına 30 piksel) uzun veya geniş blok modelleri en dış piksellerinden kırpılır ve bildirim verilir;
hacmi olmayan parçalar atlanır, çünkü tek bir geçersiz blok Bedrock'un tüm özel blokları düşürmesine yol açar.

**Alan etkisi bulutları.** Yarıçapı 0 olan bulutlar artık Bedrock'ta Geyser'ın parçacık girdabını göstermez;
Java da bir şey çizmez. Üzerlerinde binen varlıklar (mobilya ve model eklentilerinin oturakları) oturmaya devam
eder.

**Deneysel oyuncu başına elytra.** Yeni `geyser.elytra-per-player` seçeneği (varsayılan `false`), bir Bedrock
oyuncusunun kendi özel elytrasını da dururken ve süzülürken görmesini sağlar; vanilla elytralar vanilla kalır.
`elytra-override` üzerinde önceliklidir. Arka uç sunucudaki Geyser ile çalışır, proxy'deki Geyser ile henüz
çalışmaz ve özel elytra içeren ilk derlemeden sonra Geyser'ın yeniden başlatılmasını gerektirir.

**Yeniden başlatmalarda aynı paket.** Aynı içerik artık her zaman bayt bayt aynı paketi derler: çok dokulu blok
modellerinin doku sırası JVM çalıştırmasına bağlıydı. Bedrock oyuncularından değişmemiş bir paketi yeniden
indirmeleri artık istenmez.

#3 numaralı issue'nun ayrıntılı raporu için JamDoggie'ye teşekkürler.

**Test edildi:** Leaf 1.21.4 üzerinde CraftEngine, Geyser 2.12.1 (1298 numaralı derleme) ve Floodgate ile; tüm
yönlerdeki eşya çerçevelerinin, yeni blokların, bulutların, süzülme dahil özel elytraların, mobilyaların,
görüntülerin, birinci şahıs bakışta 3B el eşyalarının ve zırhların Java 1.21.4 ve Bedrock 26.6x görüntüleri
karşılaştırıldı. CraftEngine, Oraxen ve ItemsAdder içeriğinden derlenen paketler çevrimdışı karşılaştırıldı:
yalnızca istenen değişiklikler vardı ve Bedrock'un geometri sınırları dışında blok kalmadı. Proxy biyomları
Velocity üzerinde Geyser 2.12.1 (1277, 1298 ve 1310 numaralı derlemeler) ve Leaf 26.3 ile 1.21.4 arka uçlarıyla
doğrulandı; biyom kimlikleri ve tanımları Bedrock tarafında kontrol edildi.

Test sunucusu: `oyna.twilightnw.com`.

İki JAR'ı da güncelleyin ve derlemeden sonra sunucuyu ve proxy'yi bir kez yeniden başlatın; yeni özel bloklar,
eşyalar ve oyuncu kafaları, Geyser onları açılışta kaydettiği için bu yeniden başlatmadan sonra görünür.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 70 paketteki
420 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0 ve
2.12.1'i hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar önceki ön sürümleri anlatır.

#### Twilight 1.0.1-pre.1 - ön sürüm

**Geyser 2.12.1 (1298 numaralı derleme).** Geyser, Twilight'ın kullandığı Java varlık türü kaydını kaldırdı;
bu yüzden o derlemede eşya ve blok görüntüleri, mobilyalar, düşen 3B eşyalar ve nokta bulutu uyarlaması
çalışmayı bıraktı ve açılışta bir hata görünüyordu. Twilight artık kaydı her derlemede bulur; önceki Geyser 2.11
ve 2.12 derlemeleri çalışmaya devam eder. Menü ve yazı yerleşimi de bunu değiştiren derlemelerde Geyser'ın
istemci arayüz profilini okur, bulamazsa klasik profile döner.

**Bedrock'ta özel elytralar.** Bedrock oyuncuları artık diğer oyuncuların özel elytralarını (CraftEngine,
ItemsAdder, Oraxen ve Nexo elytra eşyaları) kendi kanatlarıyla, dururken ve süzülürken görür; Geyser proxy'de
çalışıyorsa da (twilight-proxy). Önceden her planör vanilla elytra olarak görünüyordu. Bir Bedrock oyuncusunun
kendi özel elytrası, Bedrock istemcisi yalnızca vanilla elytra eşyasıyla süzülebildiği için o oyuncuya hâlâ
vanilla görünür. Yeni `geyser.elytra-override` seçeneği (varsayılan `false`) vanilla elytrayı özel kanatlarla
yeniden çizer; tek elytrası tek bir özel görünüm olan sunucular içindir ve Bedrock'ta giyilen her elytrayı,
vanilla olanlar dahil, değiştirir; vanilla elytrası olan sunucularda kapalı bırakın.

**Birinci şahıs bakışta büyük 3B el eşyaları.** Bedrock, 3B aletleri ve silahları (baltalar, üç dişli mızraklar,
kazmalar, kalkanlar) birinci şahıs bakışta Java'dan 1,3 ila 1,8 kat küçük gösteriyordu. Artık Java'nın birinci
şahıs görünümü gibi ölçeklenir ve yerleştirilir: ölçülen siluet alanı Java'nınkinin 0,29-0,50 katından 0,80-0,95
katına çıktı. Düz eşyalar, yaylar ve arbaletler değişmedi; üçüncü şahıs görünüm de değişmedi.

**Modeller ve bloklar.** Yüzleri dokusunu standart olmayan bir anahtar altında adlandıran modeller (bir
ItemsAdder paketinde görüldü; anahtar doku yoluydu, değer `#0`) dönüştürme sırasında onarılır; böylece katı mod
artık tüm dönüştürmeyi reddetmez. Bir `model-repaired` bildirimi modeli adlandırır ve Java istemcilerinin onu
eksik gösterebileceğini, kaynak modelin düzeltilmesi gerektiğini söyler. Belirsiz yüzler katı modda yine hata
verir; artık iletide öğe ve yüz de bulunur. Özel bloklar Java'nın ortam kapanmasını ve yüz gölgelendirmesini
korur: `"ambientocclusion": false` olan bir blok modeli veya `"shade": false` olan öğeler, o malzemeler için
Bedrock'ın `ambient_occlusion` ve `face_dimming` ayarlarını kapatır; böylece parlayan veya düz aydınlatılmış
bloklar artık kararmaz. Diğer bloklar değişmedi.

**Kaynak paketi sunucusu.** Kötü davranışı nedeniyle yasaklanan bir istemci artık ret gönderilmeden önce
yasaklı olarak kaydedilir; böylece yanıtla yarışan bir yeniden bağlanma içeri sızamaz.

Blok gölgelendirmesi, paket sunucusundaki yasak sıralaması ve birinci şahıs ölçeği gözlemi için fikirleri
veren yorik100'e teşekkürler (pull request #2).

**Bilinen sınırlamalar.** Bir Bedrock oyuncusunun kendi özel elytrası o oyuncuya vanilla görünür. Kuzeye bakan
görünmez bir eşya çerçevesindeki özel bir eşya Bedrock'ta görünmeyebilir; bu inceleniyor.

**Test edildi:** Leaf 1.21.4 üzerinde CraftEngine ve Oraxen, Geyser 2.12.1 (1298 numaralı derleme) ve Floodgate
ile; eşyaların, birinci şahıs bakışta 3B el eşyalarının, mobilyaların, görüntülerin, dururken ve süzülürken özel
elytraların ve blokların Java 1.21.4 ve Bedrock 26.6x görüntüleri karşılaştırıldı. Sunucu açılışı Geyser 2.12.0
(1263 numaralı derleme) üzerinde de denendi. CraftEngine ve Oraxen deneme paketlerinin dönüştürülmesi, istenen
değişiklikler dışında beta.6 ile aynı paketleri üretti.

Test sunucusu: `oyna.twilightnw.com`.

İki JAR'ı da güncelleyin ve sunucuyu ve proxy'yi bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 68 paketteki
400 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3, 2.12.0 ve
2.12.1'i hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

#### Twilight 1.0.0-beta.6

**Giyilen zırhlar ve Java'nın duruşları.** Özel zırhlar artık Bedrock oyuncularında, zırh askılarında ve
moblarda görünür: CraftEngine'in, Oraxen'in ve 1.21.2+ paketlerinin ekipman varlıkları, ItemsAdder'ın deri
renkli zırhları ve boyanmış ekipman. Şapkaları, kanatları ve diğer giyilebilir eşyaları Bedrock oyuncuları da
kuşanabilir. Asimetrik modellerin doğu ve batı yüzleri artık yer değiştirmez, başa giyilen eşyalar öne bakar,
elde tutulan 3B modeller Java'nın birinci şahıs duruşunu korur, ters öğeli modeller (CraftEngine'in küresi) doğru
yüzleri çizer ve görünmez eşya çerçevelerindeki mobilyalar dik durur.

**Bloklar ve dokular.** Mantar bloğu durumları üzerine kurulan CraftEngine ve ItemsAdder blokları vanilla mantar
yerine kendi görünümlerini gösterir; gri tonlu dokular tonlarını korur.

**Daha az yeniden başlatma.** Yeni bir derleme, sonradan giren Bedrock oyuncularına yeniden başlatma ve (tüm
Bedrock oyuncularının bağlantısını koparan) `geyser reload` olmadan ulaşır: yeni dokular ve modeller ile ilk kez
görülen mobilyaların modelleri. Yeni özel eşyalar, bloklar ve oyuncu kafaları, Geyser onları yalnızca açılışta
kaydettiği için hâlâ bir yeniden başlatma gerektirir. Oraxen ve Nexo sunucularından artık her yeniden başlatmadan
sonra yeni bir yeniden başlatma istenmez.

**Test edildi:** Leaf 26.3 ve Leaf 1.21.4 üzerinde ItemsAdder 5.0.0-beta-2, CraftEngine 26.9 ve Oraxen 1.220,
Geyser 2.12 ve Floodgate ile; eşyaların, aletlerin, zırhların, blokların, madenlerin ve mobilyaların Java 1.21.4
ve Bedrock görüntüleri birinci ve üçüncü şahısta karşılaştırıldı, oyuncuların çevresinde 300 eşya görüntüsü ve
300 düşen 3B eşyayla da denendi.

Test sunucusu: `oyna.twilightnw.com`.

İki JAR'ı da güncelleyin ve sunucuyu ve proxy'yi bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 63 paketteki
365 test geçti. İki JAR da `META-INF` içinde `LICENSE` ve `NOTICE` taşır. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3 ve 2.12.0'ı
hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar önceki betayı anlatır.

#### Twilight 1.0.0-beta.5

**Geyser 2.12 ve CraftEngine.** Twilight artık 2.11'in yanında Geyser 2.12'de de çalışır: eşya ve blok
görüntüleri, düşen 3B eşyalar ve ağ katmanı ikisinde de çalışır. CraftEngine'in içeriği ItemsAdder'ınki gibi
dönüştürülür: tanımları Geyser'ın okuyamadığı özellikler kullanan yaylar, arbaletler, oltalar ve mızraklar artık
temel eşya yerine modelleriyle görünür, modelleri ad alanı olmadan adlandırılan özel blok eşyaları bloklarını
gösterir ve süslenmiş özel zırhlar süs renklerini alır. Paper 26.3 üzerinde Geyser 2.12, Floodgate ve CraftEngine
26.9.2 ile canlı test edildi: eşyalar, aletler, özel bloklar ve madenler, mobilyalar ve düşen eşyalar, birinci ve
üçüncü şahısta.

**Daha az yeniden başlatma, taşma yok.** Aynı içerik her zaman aynı paketi derler; böylece sağlayıcısı
eşyalarını her açılışta başka sırayla listeleyen sunuculardan (CraftEngine) artık tekrar tekrar yeniden
başlatma istenmez. Geyser yeniden yüklendikten sonra Twilight'ın paket çeviricileri artık birbirini döngüyle
çağırmaz.

**TCPShield.** TCPShield Geyser'ın kendi bağlantısını reddedecekse Twilight bunu açılışta söyler: TCPShield'in
yapılandırmasında `enable-geyser-support: true` yapın; aksi halde Bedrock oyuncuları "Connection failed. Please
try again or contact an administrator" görür. b1262'den önceki Geyser 2.12.0 derlemeleri özel eşyaları
göstermiyordu: Geyser'ı da güncelleyin.

İki JAR'ı da güncelleyin ve sunucuyu ve proxy'yi bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 61 paketteki 352
test geçti. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3 ve 2.12.0'ı
hedefler; diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar önceki betayı anlatır.

#### Twilight 1.0.0-beta.4

**Kendini güncel tutan yapılandırma.** Her açılışta ve yeniden yüklemede Twilight'ın ve twilight-proxy'nin
`config.yml` dosyası yeni sürümün ayarlarını, varsayılanları ve açıklamalarıyla, varsayılan dosyadaki
yerlerinde alır. Geçersiz değerler (sayı olması gereken yerde bir kelime, aralık dışı bir sayı, bilinmeyen
bir seçenek) bir uyarıyla tek tek varsayılanlarına döndürülür ve okunabilir YAML olmayan bir dosya çalışan son
sürümünden geri yüklenir. Geçerli değerler, yorumlar, sıra, tırnaklar ve kendi listeleriniz asla değiştirilmez.

Her değişiklik güvenle yapılır: önce eski dosyanın doğrulanmış bir kopyası `config-backups/` içine alınır, yeni
dosya atomik olarak ve yalnızca her denetimi geçip ikinci bir çalıştırmada aynı kaldığında yazılır ve
Twilight'ın yazdığı bir dosya onun tarafından bir daha değiştirilmez; bu yüzden onarımlar döngüye giremez.
Bağlantılar, UTF-8 olmayan, 1 MiB'tan büyük veya YAML çapaları kullanan dosyalar yalnızca okunur.

İki JAR'ı da güncelleyin ve sunucuyu ve proxy'yi bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 58 paketteki 342
test geçti. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3'ü hedefler;
diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar önceki betayı anlatır.

#### Twilight 1.0.0-beta.3

**Bedrock oyuncuları için daha hafif trafik.** Yeni bir ağ katmanı, Twilight'ın çalıştığı Geyser'ın (bir arka
uçta veya proxy'de) her Bedrock bağlantısında çalışır. Bir oyuncunun göremediği varlıkların (arkasındakilerin
veya en az üç katı bloktan oluşan duvarların ardındakilerin) hareketi ve verileri bekletilir, birleştirilir ve
varlık görüşe girdiğinde veya birkaç saniyede bir tek bir güncel güncelleme olarak gönderilir. Uzaktaki
varlıklar daha az hareket güncellemesi alır, her bağlantının bir güncelleme bütçesi vardır ve zorlanan
bağlantılar daha güçlü sıkıştırma alır. Her sınır varsayılan olarak `auto` olur ve oyuncunun ping'ini ve
istemcinin ne kadar yetişebildiğini izler; yakındaki varlıklar, ad etiketi olan varlıklar ve görüntü
varlıkları duvarlarla asla bekletilmez ve varlık hareketi ve verileri dışında hiçbir şey bekletilmez veya
yeniden sıralanmaz. Hareket eden 1200 mobluk bir testte varlık güncellemelerinin yüzde 59'u paket başına
yaklaşık 1,5 mikrosaniyeyle düşürüldü ve istemci sonunda tam olarak sunucunun durumuyla kaldı.

Ayarlar `bedrock-network` bölümündedir (iki yapılandırmada da; her anahtar varsayılan olarak `auto` veya
açıktır). `/twilight network` ve `/twilightproxy network` etkisini oyuncu başına gösterir. Görüş çizgisi iş
parçacıkları arka uçta spigot.yml'deki `netty-threads` değerini, proxy'de işlemci sayısını izler.

İki JAR'ı da güncelleyin ve sunucuyu ve proxy'yi bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 55 paketteki 318
test geçti. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3'ü hedefler;
diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar önceki betayı anlatır.

#### Twilight 1.0.0-beta.2

**Hologramlar, görüntüler ve düşen eşyalar Java gibi.** FancyHolograms, DecentHolograms, mobilya eklentileri ve
görüntü yapıları, eklentiler onları yalnızca paket olarak gönderdiğinde de Bedrock'ta Java'daki gibi görünür:
blok görüntüleri bloğun modeliyle (Java gibi döndürülmüş ve renklendirilmiş), her eşyanın eşya görüntüsü (düz
eşyalar Java'nın 3B sprite'ı olarak, özel verisi olmayanlar kendi modelleriyle), kameraya dönen billboard'lar ve
parlaklık geçersiz kılmaları. 3B modeli olan düşen özel eşyalar yerde modelleriyle durur, zıplayıp döner. Asimetrik
görüntü modelleri artık ayna görüntüsü gibi görünmez.

**Kendi skinleriyle oyuncu kafaları.** Her eklentinin menülerindeki, ellerdeki, zırh standlarındaki ve
hologramlardaki kafalar Steve'inki yerine kendi skinleriyle görünür; sunucuda ve proxy üzerinden. Twilight
menülerin ve dünyanın gösterdiği kafaları öğrenir, eklenti yapılandırmalarının adını verdiklerini okur (Base64
dokular, skin URL'leri, kullanıcı adları, HeadDatabase kimlikleri) ve katılan oyuncuların skinlerini tutar;
böylece oyuncu kafaları (`head-%player_name%`, sıralama listeleri) da kendi skinleriyle görünür. Geyser kafaları
açılırken kaydeder: bir sunucunun gösterdiği yeni kafalar yeniden başlatma gerektirir; yeni oyuncuların skinleri
ise bir sonraki açılışla gelir.

**Menü başlıkları.** Görsel veya offset içermeyen başlıklar artık kaydırılmaz: masaüstünde ve telefonlarda
Java'nın konumunda görünür, artık kaymaz veya kaybolmaz. `/twilight menus` oyuncuların açtığı menüleri analiz eder:
düz veya yerleştirilmiş başlıklar, bir eklentinin değiştirmeden bıraktığı offset etiketleri, paketin görseli
olmayan karakterler, menü başına kafalar ve özel eşyalar (`reports/menus.json`).

**Lisans.** Twilight, [Twilight License](LICENSE) ile, yani ek koşullarla birlikte PolyForm Noncommercial
License 1.0.0 ile lisanslanmıştır. Herkes onu para kazananlar dahil kendi sunucularında ve ağlarında derleyip
çalıştırabilir. Hangi adla olursa olsun satılması yasaktır; herhangi bir parçasını, tek bir kod bloğu bile
olsa, kopyalayan, alıntılayan veya uyarlayan herkes Twilight'ı kaynak olarak göstermelidir ([NOTICE](NOTICE)).

İki JAR'ı da güncelleyin ve sunucuyu ve proxy'yi bir kez yeniden başlatın.

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 52 paketteki 295
test geçti. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3'ü hedefler;
diğer Geyser çekirdek sürümleri doğrulama gerektirir.

Aşağıdaki notlar önceki betayı anlatır.

#### Twilight 1.0.0-beta.1

Twilight'ın ilk herkese açık betası: istemci modu olmadan, Geyser üzerinden Bedrock oyuncularına Java özel
içeriği. Twilight sunucunuzun eklentilerini, datapack'lerini ve kaynak paketlerini (ItemsAdder, CraftEngine,
Nexo, Oraxen, BetterModel, ModelEngine, RealisticSeasons, CustomNameplates) okur, Bedrock paketini ve
Geyser'ın eşya eşlemelerini derler ve Bedrock oyuncularına Java oyuncularının gördüğü eşyaları, blokları,
modelleri, menüleri ve yazıları gösterir.

**Öne çıkanlar**
- Özel eşyalar, 3B blok eşyaları ve nota bloğu, mantar bloğu ve tuzak teli üzerindeki özel bloklar.
- Java font ölçüleriyle yerleştirilen menüler ve yazılar: negatif ve pozitif boşluklar, kaydırma etiketleri,
  katmanlı menü görselleri ve telefonlarda da Java'nın sandık yerleşimi.
- Mobilyalar ve ModelEngine, BetterModel ve MythicMobs mobları ve NPC'leri; yalnızca paket olarak
  gönderilenler de.
- Geyser'ın proxy'de olduğu Velocity ve BungeeCord türevleri için `TwilightProxy.jar`: her Bedrock oyuncusu
  katıldığı sunucunun paketini alır.
- Yerleşik paket barındırıcı üzerinden hızlı paket indirmeleri.

**Kurulum.** `Twilight.jar`'ı her arka uç sunucuya, Geyser'ın proxy'de olduğu bir ağda da `TwilightProxy.jar`'ı
proxy'ye koyun; ikisi de aynı sürümde olsun. İlk derlemeden sonra bir kez yeniden başlatın: Geyser özel
eşyaları yalnızca açılışta kaydeder. Daha önceki bir geliştirme derlemesini çalıştıran sunucular bu sürümü
duyurmaz; iki JAR'ı bir kez elle değiştirin. Yapılandırma için [wiki'ye](WIKI.md), bilinen sınırlar için
[uyumluluk notlarına](docs/COMPATIBILITY.md) bakın.

**Lisans.** Twilight, [Twilight License](LICENSE) ile, yani ek koşullarla birlikte PolyForm Noncommercial
License 1.0.0 ile lisanslanmıştır. Herkes onu para kazananlar dahil kendi sunucularında ve ağlarında derleyip
çalıştırabilir. Twilight'ı, bir kopyasını, değiştirilmiş bir sürümünü veya adı değiştirilmiş bir kopyasını
satmak yasaktır; herhangi bir parçasını kopyalayan, alıntılayan veya uyarlayan herkes Twilight'ı kaynak
olarak göstermelidir ([NOTICE](NOTICE)).

[JAR'lar ve SHA-256 dosyaları](artifacts/) siberanka adına Java 25 ile yerelde derlendi; 49 paketteki 279
test geçti. Barındırılan CI çalıştırılmadı.

Çalışma zamanı gereksinimleri: Java 21+, Paper/Folia/Spigot 1.21.4+, özel içeriği açık Geyser; twilight-proxy
için proxy'de Geyser bulunan Velocity veya BungeeCord. Çalışma zamanı köprüleri Geyser 2.11.3'ü hedefler;
diğer Geyser çekirdek sürümleri doğrulama gerektirir.
