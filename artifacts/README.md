# Twilight 1.0.6-pre.18 prerelease build

> Türkçe: [aşağıda](#türkçe)

[Download Twilight.jar](Twilight.jar?raw=true) | [SHA-256](Twilight.jar.sha256) (backend servers)

[Download TwilightProxy.jar](TwilightProxy.jar?raw=true) | [SHA-256](TwilightProxy.jar.sha256) (Velocity and BungeeCord proxies, optional)

Built locally by siberanka using Java 25.0.2 and Gradle 9.6.0, with
`:twilight:build :twilight-proxy:build --offline --no-daemon --no-configuration-cache`.
1349 tests passed. No hosted CI was used.

The corresponding source is in this commit under `twilight/`, `twilight-proxy/` and `protocol/`, with build files
at the repository root. Licensed under the [Twilight License](../LICENSE) (the PolyForm Noncommercial
License 1.0.0 with additional terms): it may run on any server or network, including ones that earn money;
selling it is not permitted, and copied or adapted parts must credit Twilight ([NOTICE](../NOTICE)).

Read the [release notes](../RELEASE_NOTES.md), the [wiki](../WIKI.md) and the
[status and compatibility](../README.md#status-and-compatibility) summary before deployment.
Install the same version of both JARs and restart once after the first build.
1.0.6-pre.18 is a prerelease on top of the stable 1.0.5: a server stopped right after starting no longer logs a head-scan warning, and creative inventories and custom trident Riptide were verified live. 1.0.6-pre.17: with `ui.java-chat-sprites`, player heads in Java chat are drawn as faces on Bedrock, servers without custom fonts learn chat sprites, and legacy skins such as Notch's no longer show a black square. 1.0.6-pre.16: with Geyser on twilight-proxy, chat sprites are learned by the backend the player is on, dialogs shown by id and custom server link labels get the Java text layout, and a newly seen chat sprite always starts a pack build. 1.0.6-pre.15: learned inventory items whose components change (for example an elytra given new wings) are updated at the next pack build. 1.0.6-pre.14: with `generation.held-weapons`, custom bows and crossbows switch their pull models at Java's times again on current Bedrock clients, and learned inventory items stay in the pack after a restart. 1.0.6-pre.13: dyed items in Java item displays (furniture, decorations) show Java's exact colour on Bedrock after the next pack build. 1.0.6-pre.12: `/twilight menu` opens an in-game operator menu (a chest on Java, a native form on Bedrock) that runs Twilight's operations and switches which plugins are read as sources. 1.0.6-pre.11: titles and subtitles whose images overlap, such as CustomFishing's minigame bars, keep Java's layout on Bedrock. 1.0.6-pre.10: when BetterHud sends its HUD to Bedrock players (`disable-to-bedrock-player: false`), Twilight shows it where Java draws it. 1.0.6-pre.9: items from Minecraft 26.x datapack villager trades get Bedrock mappings, and custom items players receive after a build can be learned for the next automatic build (opt-in `geyser.learn-inventory-items`). 1.0.6-pre.8: the Bedrock sidebar can show long titles and lines in full like Java (opt-in `ui.sidebar-width: java`). 1.0.6-pre.7: Java 26.1+ chat block and item sprites can show inline in Bedrock chat after the next pack build (opt-in `ui.java-chat-sprites`). 1.0.6-pre.6: Java tab list names (ranks, colours, custom-font icons) can show in the Bedrock player list (opt-in `ui.java-tab-names`). 1.0.6-pre.5: custom-font icons in item names and lore can show on Bedrock (opt-in `ui.java-item-text`), and text displays with vertical or horizontal billboards or left/right alignment show like Java. 1.0.6-pre.4: Java dialogs show custom-font icons and translations on Bedrock forms like chat does. 1.0.6-pre.3: sidebar score numbers that can follow Java (`ui.scoreboard-numbers`) and a Riptide launch for custom tridents. 1.0.6-pre.2: boss bar and action bar HUDs from CustomNameplates, TAB, AuraSkills and Magic, alone or together, show on Bedrock as on Java, including action bars that embed another plugin's glyph line and Magic wands with vanilla item definitions. 1.0.6-pre.1: action bar HUDs drawn from overlapping glyphs, such as Magic's spell hotbar, show their icons inside their frames on Bedrock. 1.0.5: CraftEngine content is left to CraftEngine's own Geyser extension when it has
data, items from content plugins keep their Java eating and use behaviour on Bedrock, and new configurations
remove the shadow under invisible item frames that show a model. It builds on 1.0.4 (vanilla items in invisible
item frames) and 1.0.3 (datapack content, custom equipment, item displays and mob textures).

---

## Türkçe

### Twilight 1.0.6-pre.18 ön sürüm derlemesi

[Twilight.jar indir](Twilight.jar?raw=true) | [SHA-256](Twilight.jar.sha256) (arka uç sunucuları)

[TwilightProxy.jar indir](TwilightProxy.jar?raw=true) | [SHA-256](TwilightProxy.jar.sha256) (Velocity ve BungeeCord proxy'leri, isteğe bağlı)

siberanka tarafından Java 25.0.2 ve Gradle 9.6.0 ile yerel olarak
`:twilight:build :twilight-proxy:build --offline --no-daemon --no-configuration-cache`
komutuyla derlendi. 1349 test geçti. Barındırılan CI kullanılmadı.

İlgili kaynak kod bu commit içinde `twilight/`, `twilight-proxy/` ve `protocol/` altında, derleme
dosyaları depo kökündedir. [Twilight License](../LICENSE) ile (ek koşullarla birlikte PolyForm
Noncommercial License 1.0.0) lisanslanmıştır: para kazananlar dahil her sunucuda veya ağda çalışabilir;
satılması yasaktır ve kopyalanan veya uyarlanan parçalar Twilight'ı kaynak olarak göstermelidir
([NOTICE](../NOTICE)).

Dağıtımdan önce [sürüm notlarını](../RELEASE_NOTES.md), [wiki'yi](../WIKI.md) ve
[durum ve uyumluluk](../README.md#durum-ve-uyumluluk) özetini okuyun. İki JAR'ın aynı sürümünü
kurun ve ilk derlemeden sonra bir kez yeniden başlatın.
1.0.6-pre.18, kararlı 1.0.5 üzerine bir ön sürümdür: başladıktan hemen sonra durdurulan bir sunucu artık kafa taraması uyarısı yazmaz, yaratıcı mod envanterleri ve özel mızrak Riptide'ı canlı doğrulandı. 1.0.6-pre.17: `ui.java-chat-sprites` açıkken Java sohbetindeki oyuncu kafaları Bedrock'ta yüz olarak çizilir, özel fontu olmayan sunucular sohbet sprite'larını öğrenir ve Notch'unki gibi eski skin'ler artık siyah kare göstermez. 1.0.6-pre.16: Geyser twilight-proxy üzerindeyken sohbet sprite'ları oyuncunun bulunduğu arka uç tarafından öğrenilir, kimlikle gösterilen diyaloglar ve özel sunucu bağlantısı etiketleri Java yazı yerleşimini alır ve yeni görülen bir sohbet sprite'ı her zaman paket derlemesi başlatır. 1.0.6-pre.15: bileşenleri değişen öğrenilmiş envanter eşyaları (örneğin yeni kanatlar verilen bir elytra) sonraki paket derlemesinde güncellenir. 1.0.6-pre.14: `generation.held-weapons` açıkken özel yaylar ve arbaletler güncel Bedrock istemcilerinde çekme modellerini yeniden Java'nın sürelerinde değiştirir ve öğrenilen envanter eşyaları yeniden başlatmadan sonra pakette kalır. 1.0.6-pre.13: Java eşya görüntülerindeki (mobilya, süslemeler) boyalı eşyalar, sonraki paket derlemesinden sonra Bedrock'ta Java'nın tam rengiyle görünür. 1.0.6-pre.12: `/twilight menu`, Twilight işlemlerini çalıştıran ve hangi eklentilerin kaynak olarak okunacağını değiştiren oyun içi bir operatör menüsü açar (Java'da sandık, Bedrock'ta yerel form). 1.0.6-pre.11: CustomFishing'in mini oyun çubukları gibi görselleri üst üste binen başlık ve alt başlıklar Bedrock'ta Java düzenini korur. 1.0.6-pre.10: BetterHud HUD'unu Bedrock oyuncularına gönderdiğinde (`disable-to-bedrock-player: false`), Twilight onu Java'nın çizdiği yerde gösterir. 1.0.6-pre.9: Minecraft 26.x datapack köylü takaslarındaki eşyalar Bedrock eşlemeleri alır ve oyunculara bir derlemeden sonra verilen özel eşyalar sonraki otomatik derleme için öğrenilebilir (isteğe bağlı `geyser.learn-inventory-items`). 1.0.6-pre.8: Bedrock yan tablosu uzun başlıkları ve satırları Java'daki gibi tam gösterebilir (isteğe bağlı `ui.sidebar-width: java`). 1.0.6-pre.7: Java 26.1+ sohbetindeki blok ve eşya sprite'ları sonraki paket oluşturulduktan sonra Bedrock sohbetinde satır içinde gösterilebilir (isteğe bağlı `ui.java-chat-sprites`). 1.0.6-pre.6: Java sekme listesi adları (rütbeler, renkler, özel font simgeleri) Bedrock oyuncu listesinde gösterilebilir (isteğe bağlı `ui.java-tab-names`). 1.0.6-pre.5: eşya adları ve açıklamalarındaki özel font simgeleri Bedrock'ta gösterilebilir (isteğe bağlı `ui.java-item-text`), dikey veya yatay billboard'lu ya da sola/sağa hizalı yazı görüntüleri Java'daki gibi görünür. 1.0.6-pre.4: Java diyalogları, Bedrock formlarında sohbetteki gibi özel font simgelerini ve çevirileri gösterir. 1.0.6-pre.3: Java'yı izleyebilen yan tablo skor sayıları (`ui.scoreboard-numbers`) ve özel üç dişli mızraklar için Riptide fırlatışı. 1.0.6-pre.2: CustomNameplates, TAB, AuraSkills ve Magic'in boss çubuğu ve eylem çubuğu HUD'ları, tek başına ya da birlikte, Bedrock'ta Java'daki gibi görünür; buna başka bir eklentinin glif satırını içeren eylem çubukları ve vanilla eşya tanımlı Magic asaları da dahildir. 1.0.6-pre.1: Magic'in büyü çubuğu gibi üst üste binen gliflerle çizilen eylem çubuğu HUD'ları Bedrock'ta simgelerini çerçevelerinin içinde gösterir. 1.0.5: CraftEngine'in kendi Geyser uzantısının verisi varsa CraftEngine içeriği ona bırakılır,
içerik eklentilerinin eşyaları Bedrock'ta Java'daki yeme ve kullanma davranışını korur ve yeni yapılandırmalar model
gösteren görünmez eşya çerçevelerinin altındaki gölgeyi kaldırır. 1.0.4 (görünmez çerçevelerdeki vanilla eşyalar) ve
1.0.3 (veri paketi içerikleri, özel ekipman, eşya görüntüleri ve mob dokuları) üzerine kuruludur.
