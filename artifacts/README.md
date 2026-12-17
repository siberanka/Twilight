# Twilight 1.0.6-pre.1 prerelease build

> Türkçe: [aşağıda](#türkçe)

[Download Twilight.jar](Twilight.jar?raw=true) | [SHA-256](Twilight.jar.sha256) (backend servers)

[Download TwilightProxy.jar](TwilightProxy.jar?raw=true) | [SHA-256](TwilightProxy.jar.sha256) (Velocity and BungeeCord proxies, optional)

Built locally by siberanka using Java 25.0.2 and Gradle 9.6.0, with
`:twilight:build :twilight-proxy:build --offline --no-daemon --no-configuration-cache`.
1206 tests passed. No hosted CI was used.

The corresponding source is in this commit under `twilight/`, `twilight-proxy/` and `protocol/`, with build files
at the repository root. Licensed under the [Twilight License](../LICENSE) (the PolyForm Noncommercial
License 1.0.0 with additional terms): it may run on any server or network, including ones that earn money;
selling it is not permitted, and copied or adapted parts must credit Twilight ([NOTICE](../NOTICE)).

Read the [release notes](../RELEASE_NOTES.md), the [wiki](../WIKI.md) and the
[status and compatibility](../README.md#status-and-compatibility) summary before deployment.
Install the same version of both JARs and restart once after the first build.
1.0.6-pre.1 is a prerelease on top of the stable 1.0.5: action bar HUDs drawn from overlapping glyphs, such as Magic's spell hotbar, show their icons inside their frames on Bedrock. 1.0.5: CraftEngine content is left to CraftEngine's own Geyser extension when it has
data, items from content plugins keep their Java eating and use behaviour on Bedrock, and new configurations
remove the shadow under invisible item frames that show a model. It builds on 1.0.4 (vanilla items in invisible
item frames) and 1.0.3 (datapack content, custom equipment, item displays and mob textures).

---

## Türkçe

### Twilight 1.0.6-pre.1 ön sürüm derlemesi

[Twilight.jar indir](Twilight.jar?raw=true) | [SHA-256](Twilight.jar.sha256) (arka uç sunucuları)

[TwilightProxy.jar indir](TwilightProxy.jar?raw=true) | [SHA-256](TwilightProxy.jar.sha256) (Velocity ve BungeeCord proxy'leri, isteğe bağlı)

siberanka tarafından Java 25.0.2 ve Gradle 9.6.0 ile yerel olarak
`:twilight:build :twilight-proxy:build --offline --no-daemon --no-configuration-cache`
komutuyla derlendi. 1206 test geçti. Barındırılan CI kullanılmadı.

İlgili kaynak kod bu commit içinde `twilight/`, `twilight-proxy/` ve `protocol/` altında, derleme
dosyaları depo kökündedir. [Twilight License](../LICENSE) ile (ek koşullarla birlikte PolyForm
Noncommercial License 1.0.0) lisanslanmıştır: para kazananlar dahil her sunucuda veya ağda çalışabilir;
satılması yasaktır ve kopyalanan veya uyarlanan parçalar Twilight'ı kaynak olarak göstermelidir
([NOTICE](../NOTICE)).

Dağıtımdan önce [sürüm notlarını](../RELEASE_NOTES.md), [wiki'yi](../WIKI.md) ve
[durum ve uyumluluk](../README.md#durum-ve-uyumluluk) özetini okuyun. İki JAR'ın aynı sürümünü
kurun ve ilk derlemeden sonra bir kez yeniden başlatın.
1.0.6-pre.1, kararlı 1.0.5 üzerine bir ön sürümdür: Magic'in büyü çubuğu gibi üst üste binen gliflerle çizilen eylem çubuğu HUD'ları Bedrock'ta simgelerini çerçevelerinin içinde gösterir. 1.0.5: CraftEngine'in kendi Geyser uzantısının verisi varsa CraftEngine içeriği ona bırakılır,
içerik eklentilerinin eşyaları Bedrock'ta Java'daki yeme ve kullanma davranışını korur ve yeni yapılandırmalar model
gösteren görünmez eşya çerçevelerinin altındaki gölgeyi kaldırır. 1.0.4 (görünmez çerçevelerdeki vanilla eşyalar) ve
1.0.3 (veri paketi içerikleri, özel ekipman, eşya görüntüleri ve mob dokuları) üzerine kuruludur.
