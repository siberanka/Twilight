# Changelog

> Türkçe: [aşağıda](#türkçe)

All notable changes in Twilight are documented here.

## 1.0.2 (unreleased)

- Item displays (the default render mode) no longer overload Geyser in crowds of models. Every ModelEngine or BetterModel
  bone is a display, about 25 per model, and each update used to be translated at once on the Bedrock player's Geyser thread;
  with many models that thread fell behind, its client ticks went out in bursts and ViaVersion's packet limiter kicked the
  player ("You are sending too many packets!"). Display updates now go through a per-session queue: only the changed
  properties are sent, updates of one display merge, far displays update every 2nd to 8th tick (nearest first, with the
  interpolation stretched so motion stays smooth) and at most 300 updates are sent per tick (`-Dtwilight.display.budget=N`).
- Item displays are tinted: the dye colour of the displayed item (`dyed_color`, or the first colour of the custom model
  data) is drawn as an overlay, which covers ModelEngine and BetterModel bone tints, damage flashes and BetterModel 3.3
  per-stack dye. Java multiplies the texture by the colour and Bedrock can only mix a colour in, so the same colour reads
  brighter on Bedrock (known limit). The pack gets the new `twilight:tint` entity property.
- Experimental, off by default: entity models. New setting `models.render` (`display` default, `entity`, `auto`). With
  `entity` or `auto` the build converts every ModelEngine blueprint and BetterModel model it can into the resources of one
  Bedrock custom entity (geometry in one atlas, one animation per source animation, once/hold animations through animation
  controllers, bone visibility and tint by entity properties, head bones following the look direction) and lists them with
  their property layout in `twilight/entity-models.json`. Models with item bones (`i_`), player limbs (`p_`), ghost bones
  (`g_`), sub-hitboxes (`b_`, `ob_`) or IK/segment bones, or beyond Bedrock's limits (32 properties, 4096 px atlas), stay
  display models with one reason each. Bone tags follow ModelEngine R4 and BetterModel: `p_` is a passenger seat (metadata, not a
  fallback), item bones are `ih_`/`ir_`/`il_`, player limbs `phead_`/`prarm_`/..., segments `seg_`/`tl_`. BetterModel bones hidden in the blueprint
  start hidden (ModelEngine ignores that flag). Runtime for ModelEngine models with Geyser on the same server: the model's hitbox entity becomes the Bedrock
  entity, its state (animations, bone visibility and tint, damage flash, scale, hitbox, head and body rotation) is sent as
  diffed property updates, its bone displays are hidden for those players, and models fall back to display mode (and back) when
  they gain several models or a manual animator. `/twilight diagnose` lists them. Entity-mode models are marked before any Bedrock player is near and their bone displays are not created for Bedrock players, which removed the packet bursts that ViaVersion's limiter kicked Bedrock players for in scenes with ~90 models; a dead model plays its death animation until ModelEngine removes it. BetterModel 3.3.x and 3.4.x models work the same way (their base entity is the carrier, bone displays are linked by the ids the tracker reports); dummy trackers, proxies and mounts stay
  display models in this step. Tested on ModelEngine and BetterModel models of real servers: 304 of 374 convert fully.
- Experimental: entity models now also work when Geyser runs on Velocity or BungeeCord (`models.render: entity` or `auto` on the
  backends, `bedrock.entity-models: true` on the proxy, the default). The backend sends the model state (animations, bone
  visibility and tint, scale, hitbox, head and body rotation, only the changes) to twilight-proxy over the signed plugin-message
  channel, only for Bedrock players the proxy can show entity models to, with the same diffing and batching as on a direct
  Geyser (at most 96 operations per message, 6 messages per flush, 192 KiB/s). The proxy registers the definitions of all
  backends once, when its Geyser starts (persisted in `entity-model-pool.json`); a changed set needs one proxy restart, like
  custom items, and until then those models stay item displays with one log line and a line in `/twilightproxy diagnose`.
  Model ids now include the Bedrock property layout, so two backends with different blueprints at the same path never share an
  id (state is kept per backend). A model the proxy cannot show, a Java player, a missing pack or an unsigned or malformed
  message falls back to display mode (never invisible or doubled, logged once per reason), the state of a backend is cleared
  when a player switches server (with or without transfer) and when its last Bedrock viewer leaves.
  Marks are repeated every 30 seconds, so a proxy that restarted while a backend kept running learns that backend's models
  within half a minute instead of keeping them in display mode until the backend restarts too.
- Bedrock players no longer get stuck on the old world when they leave a world with many item displays (a switch between
  servers behind a proxy, or a dimension change). The Bedrock client builds the whole geometry and the pose script of every
  display entity again when it leaves a world, and with about 2,000 displays that took minutes (up to 6 GB of memory, the old
  world still drawn). Display sheets now hold 4 parts instead of 64 and the pose is sent as 12 numbers (translation, scale
  and the two rotations as Euler angles) that the client only interpolates linearly, so its script is less than half of the
  former size. Measured on the Bedrock client: leaving a world with 2,000 displays takes about 20 seconds (was never within
  5 minutes), a scene with 57 BetterModel models about 40 to 75 seconds (was over 150 seconds), memory stays near 1.7 GB, and
  three switches each way on Velocity and BungeeCord showed the right world every time.
- Recipes that cannot be read from a data pack or plugin (for example a recipe without a result item) are reported once as
  an information line naming the recipe, instead of a warning that looked like a Twilight problem.
- A server that is used directly (not behind a proxy) no longer reports a TwilightProxy remembered from an earlier run
  (`proxy-features.properties`, kept 30 days).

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

#### 1.0.2 (yayınlanmadı)

- Eşya görüntüleri (varsayılan çizim kipi) artık kalabalık model sahnelerinde Geyser'ı aşırı yüklemiyor. Her ModelEngine veya
  BetterModel kemiği bir görüntüdür (model başına yaklaşık 25) ve her güncelleme eskiden hemen Bedrock oyuncusunun Geyser
  iş parçacığında çevriliyordu; çok modelde o iş parçacığı geride kalıyor, istemci tikleri yığınlar halinde çıkıyor ve
  ViaVersion'ın paket sınırlayıcısı oyuncuyu atıyordu ("You are sending too many packets!"). Görüntü güncellemeleri artık oturum
  başına bir kuyruktan geçer: yalnızca değişen özellikler gönderilir, bir görüntünün güncellemeleri birleşir, uzak görüntüler
  2 ile 8 tikte bir güncellenir (en yakın önce; hareket akıcı kalsın diye ara değerleme uzatılır) ve tik başına en fazla 300
  güncelleme gönderilir (`-Dtwilight.display.budget=N`).
- Eşya görüntüleri renklendirilir: gösterilen eşyanın boya rengi (`dyed_color`, yoksa özel model verisinin ilk rengi) bir
  katman olarak çizilir; ModelEngine ve BetterModel kemik renkleri, hasar parlaması ve BetterModel 3.3'ün eşya başına boyası
  bu kapsamdadır. Java dokuyu renkle çarpar, Bedrock yalnızca renk karıştırabilir; aynı renk Bedrock'ta daha açık görünür
  (bilinen sınır). Pakete yeni `twilight:tint` varlık özelliği eklenir.
- Deneysel, varsayılan olarak kapalı: varlık modelleri. Yeni ayar `models.render` (`display` varsayılan, `entity`, `auto`).
  `entity` veya `auto` ile derleme, dönüştürebildiği her ModelEngine planını ve BetterModel modelini tek bir Bedrock özel
  varlığının kaynaklarına çevirir (tek atlasta geometri, kaynak animasyon başına bir animasyon, bir kez/tut animasyonları
  animasyon denetleyicileriyle, kemik görünürlüğü ve renk varlık özellikleriyle, bakış yönünü izleyen kafa kemikleri) ve
  özellik düzeniyle birlikte `twilight/entity-models.json` içinde listeler. Eşya kemiği (`ih_`/`ir_`/`il_`), oyuncu uzvu (`phead_`...),
  parça kemiği (`seg_`), alt isabet kutusu (`b_`, `ob_`) veya IK/parça kemiği olan ya da Bedrock sınırlarını aşan modeller (32 özellik,
  4096 piksel atlas) birer nedenle görüntü modeli olarak kalır. Kemik etiketleri ModelEngine R4 ve BetterModel'i izler: `p_` yolcu
  koltuğudur (üst veri, geri dönüş nedeni değil). Planda gizli BetterModel kemikleri gizli başlar (ModelEngine bu bayrağı yok sayar). Geyser ile aynı sunucudaki ModelEngine modelleri
  için çalışma zamanı: modelin isabet kutusu varlığı Bedrock varlığı olur, durumu (animasyonlar, kemik görünürlüğü ve rengi, hasar
  parlaması, ölçek, isabet kutusu, kafa ve gövde dönüşü) farkları alınmış özellik güncellemeleri olarak gönderilir, kemik görüntüleri o
  oyuncular için gizlenir; birden çok model ya da elle animatör olunca model görüntü moduna (ve geri) geçer. `/twilight diagnose`
  bunları listeler. Varlık kipindeki modeller, yakında hiçbir Bedrock oyuncusu yokken işaretlenir ve kemik görüntüleri Bedrock oyuncuları için oluşturulmaz; bu, yaklaşık 90 modelli sahnelerde ViaVersion sınırlayıcısının Bedrock oyuncularını attığı paket patlamalarını ortadan kaldırdı; ölen model, ModelEngine kaldırana kadar ölüm animasyonunu oynar. BetterModel 3.3.x ve 3.4.x modelleri aynı şekilde çalışır (temel varlıkları taşıyıcıdır, kemik görüntüleri izleyicinin bildirdiği kimliklerle bağlanır); sahte izleyiciler, vekil sunucular ve binekler bu adımda görüntü modeli olarak kalır. Gerçek sunucuların
  ModelEngine ve BetterModel modelleriyle denendi: 374 modelin 304'ü tam dönüşür.
- Deneysel: varlık modelleri artık Geyser'ın Velocity veya BungeeCord üzerinde çalıştığı kurulumlarda da çalışır (arka uçlarda
  `models.render: entity` veya `auto`, vekilde varsayılan olan `bedrock.entity-models: true`). Arka uç, model durumunu (animasyonlar,
  kemik görünürlüğü ve rengi, ölçek, isabet kutusu, kafa ve gövde dönüşü; yalnızca değişenler) imzalı eklenti-mesajı kanalı
  üzerinden twilight-proxy'ye gönderir; yalnızca vekilin varlık modeli gösterebildiği Bedrock oyuncuları için, doğrudan Geyser'daki
  ile aynı fark alma ve gruplama ile (mesaj başına en fazla 96 işlem, akıtma başına 6 mesaj, 192 KiB/sn). Vekil, tüm arka uçların
  tanımlarını Geyser'ı başlarken bir kez kaydeder (`entity-model-pool.json` içinde saklanır); küme değişirse eşyalardaki gibi bir
  vekil yeniden başlatması gerekir ve o zamana dek bu modeller eşya görüntüsü olarak kalır (bir günlük satırı ve
  `/twilightproxy diagnose` içinde bir satır). Model kimlikleri artık Bedrock özellik düzenini de içerir; aynı yolda farklı plana
  sahip iki arka uç hiç aynı kimliği paylaşmaz (durum arka uç başına tutulur). Vekilin gösteremediği model, Java oyuncusu, eksik paket
  veya imzasız ya da bozuk mesaj görüntü moduna düşer (asla görünmez ya da çift olmaz, neden başına bir kez günlüklenir); oyuncu sunucu
  değiştirince (aktarmalı veya aktarmasız) ve son Bedrock izleyicisi ayrılınca arka ucun durumu temizlenir.
  İşaretler 30 saniyede bir yinelenir; arka uç çalışırken yeniden başlayan bir proxy, o arka ucun modellerini arka uç da yeniden
  başlayana kadar görüntü modunda tutmak yerine yarım dakika içinde öğrenir.
- Bedrock oyuncuları, çok sayıda eşya görüntüsü olan bir dünyadan çıkarken (vekil arkasında sunucu değişimi veya boyut
  değişimi) artık eski dünyada takılı kalmıyor. Bedrock istemcisi bir dünyadan çıkarken her görüntü varlığının tüm
  geometrisini ve poz betiğini yeniden kurar; yaklaşık 2.000 görüntüyle bu dakikalar sürüyordu (6 GB'a kadar bellek, eski
  dünya hâlâ çiziliyordu). Görüntü sayfaları artık 64 yerine 4 parça taşıyor ve poz, istemcinin yalnızca doğrusal
  ara değerlediği 12 sayı olarak (öteleme, ölçek ve iki dönüş Euler açısı olarak) gönderiliyor; betik eski boyutunun
  yarısından az. Bedrock istemcisinde ölçüldü: 2.000 görüntülü bir dünyadan çıkmak yaklaşık 20 saniye (eskiden 5 dakikada
  bile bitmiyordu), 57 BetterModel modelli bir sahne yaklaşık 40 ile 75 saniye (eskiden 150 saniyenin üzerinde), bellek
  1,7 GB civarında kalıyor ve Velocity ile BungeeCord'da her yöne üç geçiş her seferinde doğru dünyayı gösterdi.
- Bir veri paketinden veya eklentiden okunamayan tarifler (örneğin sonuç eşyası olmayan bir tarif) artık Twilight
  sorunu gibi görünen bir uyarı yerine, tarifin adını veren tek bir bilgi satırı olarak bildirilir.
- Doğrudan kullanılan (vekil arkasında olmayan) bir sunucu, önceki bir çalıştırmadan hatırlanan TwilightProxy'yi
  (`proxy-features.properties`, 30 gün saklanır) artık bildirmez.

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
