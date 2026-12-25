# Twilight 1.0.7 release build

> Türkçe: [aşağıda](#türkçe)

[Download Twilight.jar](Twilight.jar?raw=true) | [SHA-256](Twilight.jar.sha256) (backend servers)

[Download TwilightProxy.jar](TwilightProxy.jar?raw=true) | [SHA-256](TwilightProxy.jar.sha256) (Velocity and BungeeCord proxies, optional)

Built locally by siberanka using Java 25.0.2 and Gradle 9.6.0, with
`:twilight:build :twilight-proxy:build --offline --no-daemon --no-configuration-cache`.
1467 tests passed. No hosted CI was used.

The corresponding source is in this commit under `twilight/`, `twilight-proxy/` and `protocol/`, with build files
at the repository root. Licensed under the [Twilight License](../LICENSE) (the PolyForm Noncommercial
License 1.0.0 with additional terms): it may run on any server or network, including ones that earn money;
selling it is not permitted, and copied or adapted parts must credit Twilight ([NOTICE](../NOTICE)).

Read the [release notes](../RELEASE_NOTES.md), the [wiki](../WIKI.md) and the
[status and compatibility](../README.md#status-and-compatibility) summary before deployment.
Install the same version of both JARs and restart once after the first build.
1.0.7 is the stable release: corrected ModelEngine and BetterModel animations, seats and heights, Java's layout for name plates, speech bubbles and layered boss bars, reliable pack transfers to twilight-proxy and a content refresh without a restart where Geyser offers it. It builds on 1.0.6: HUDs, dialogs and text displays keep their Java layout on Bedrock; opt-in Java text in item names, the player list, the sidebar and chat (sprites and player heads); items from Java 1.21.4+ item definitions and datapack trades, learned inventory items, Java bow and crossbow timings, exact dye colours, custom trident Riptide and an operator menu. It builds on 1.0.5 (CraftEngine's Geyser extension, usable content-plugin items) and 1.0.3 (datapack content, custom equipment, item displays and mob textures).

---

## Türkçe

### Twilight 1.0.7 sürüm derlemesi

[Twilight.jar indir](Twilight.jar?raw=true) | [SHA-256](Twilight.jar.sha256) (arka uç sunucuları)

[TwilightProxy.jar indir](TwilightProxy.jar?raw=true) | [SHA-256](TwilightProxy.jar.sha256) (Velocity ve BungeeCord proxy'leri, isteğe bağlı)

siberanka tarafından Java 25.0.2 ve Gradle 9.6.0 ile yerel olarak
`:twilight:build :twilight-proxy:build --offline --no-daemon --no-configuration-cache`
komutuyla derlendi. 1467 test geçti. Barındırılan CI kullanılmadı.

İlgili kaynak kod bu commit içinde `twilight/`, `twilight-proxy/` ve `protocol/` altında, derleme
dosyaları depo kökündedir. [Twilight License](../LICENSE) ile (ek koşullarla birlikte PolyForm
Noncommercial License 1.0.0) lisanslanmıştır: para kazananlar dahil her sunucuda veya ağda çalışabilir;
satılması yasaktır ve kopyalanan veya uyarlanan parçalar Twilight'ı kaynak olarak göstermelidir
([NOTICE](../NOTICE)).

Dağıtımdan önce [sürüm notlarını](../RELEASE_NOTES.md), [wiki'yi](../WIKI.md) ve
[durum ve uyumluluk](../README.md#durum-ve-uyumluluk) özetini okuyun. İki JAR'ın aynı sürümünü
kurun ve ilk derlemeden sonra bir kez yeniden başlatın.
1.0.7 kararlı sürümdür: düzeltilmiş ModelEngine ve BetterModel animasyonları, koltukları ve yükseklikleri, ad plakaları, konuşma balonları ve katmanlı boss çubukları için Java düzeni, twilight-proxy'ye güvenilir paket aktarımı ve Geyser sunuyorsa yeniden başlatmadan içerik yenileme. 1.0.6 üzerine kuruludur: HUD'lar, diyaloglar ve yazı görüntüleri Bedrock'ta Java düzenini korur; eşya adlarında, oyuncu listesinde, yan tabloda ve sohbette (sprite'lar ve oyuncu kafaları) isteğe bağlı Java yazısı; Java 1.21.4+ eşya tanımlarından ve datapack takaslarından eşyalar, öğrenilen envanter eşyaları, Java'nın yay ve arbalet süreleri, tam boya renkleri, özel mızrak Riptide'ı ve bir operatör menüsü. 1.0.5 (CraftEngine'in Geyser uzantısı, kullanılabilir içerik eklentisi eşyaları) ve 1.0.3 (datapack içeriği, özel ekipman, eşya görüntüleri ve mob dokuları) üzerine kuruludur.
