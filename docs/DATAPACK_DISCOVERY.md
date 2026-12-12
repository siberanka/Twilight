# Datapack and custom content guide

Twilight discovers supported content from world datapacks and Java resource packs and converts it for Bedrock.
Discovery is optional and does not guarantee that every appearance matches Java.

## Getting started

1. Back up your Twilight JAR, configuration and generated pack.
2. Install Twilight and keep Geyser custom content enabled.
3. Let your content provider finish generating its Java pack. Add separate packs to Twilight's sources as needed.
4. Set `generation.datapack-discovery` to `true`; enable static analysis if needed. Run `/twilight scan`, then
   `/twilight convert` to build the pack.
5. Read the build report and console notices for missing content and conversion problems. Restart the server
   running Geyser when item, block, skull or entity registrations change, including after the first build that
   introduces them; then test with a Bedrock client.

## Settings

These defaults are for a new backend configuration. Existing values are preserved; an absent
`geyser.elytra-per-player` also defaults to `false`. Rebuild after changing generation settings.

| Key | Default | Effect |
| --- | --- | --- |
| `sources.datapacks` | `true` | Reads world datapacks as sources. |
| `generation.datapack-discovery` | `false` | Finds supported static datapack items and display models. |
| `generation.datapack-static-analysis` | `false` | Analyses supported functions and structures; requires discovery. |
| `generation.multipart-blocks` | `false` | Converts supported multipart blocks with custom blocks enabled. |
| `generation.max-animated-texture-frame` | `0` | Keeps original animated model frame size; 64–2048 sets a cap. |
| `geyser.datapack-head-limit` | `0` | Limits extra static loot heads; 4096 enables eager registration. |
| `geyser.entity-textures` | `false` | Converts supported entity textures and downloads Mojang files when enabled. |
| `geyser.entity-texture-variants` | `false` | Converts conditional mob textures; requires entity textures and downloads Mojang files. |
| `geyser.elytra-per-player` | `false` | Shows supported custom wings per wearer. |
| `geyser.visible-frame-models` | `true` | Shows custom models in visible item frames after restart. |

See the [wiki](../WIKI.md) for the full configuration, commands and Mojang material reference.

## Checking the result

The build report records discoveries, references and conversion notices. Check the result in game as well.

- Missing item: check its base material, model selector and the provider's regenerated pack.
- Slow startup: lower the extra datapack head limit if necessary.
- Missing furniture or mobs: check the report, the active pack and the Geyser restart.
- Custom weapons: check first- and third-person views and use the intended base material.
- Pack conflicts: test overlapping Bedrock packs and extensions separately.

## Limits

Static discovery does not execute arbitrary commands and cannot resolve every dynamic macro or storage value.
Multipart random alternatives use the highest-weight model rather than reproducing random selection.

## Türkçe

### Veri paketi ve özel içerik rehberi

Twilight, dünya veri paketleri ve Java kaynak paketlerindeki desteklenen içerikleri keşfedip Bedrock için
dönüştürür. Keşif isteğe bağlıdır ve her görünümün Java ile aynı olacağını garanti etmez.

### Başlangıç

1. Twilight JAR dosyasını, yapılandırmayı ve üretilmiş paketi yedekleyin.
2. Twilight'ı kurun ve Geyser özel içerik desteğini açık tutun.
3. İçerik sağlayıcınızın Java paketini üretmesini bekleyin. Gereken ayrı paketleri Twilight kaynaklarına ekleyin.
4. `generation.datapack-discovery` ayarını `true` yapın; gerekirse statik analizi açın. `/twilight scan`,
   ardından paketi oluşturmak için `/twilight convert` komutunu çalıştırın.
5. Eksik içerik ve dönüşüm sorunları için derleme raporunu ve konsol bildirimlerini okuyun. Eşya, blok, kafa
   veya varlık kayıtları değiştiğinde, bunları ilk kez ekleyen derlemeden sonra da Geyser'ı çalıştıran sunucuyu
   yeniden başlatın; ardından Bedrock istemcisiyle test edin.

### Ayarlar

Bu varsayılanlar yeni arka uç yapılandırması içindir. Mevcut değerler korunur; eksik
`geyser.elytra-per-player` ayarı da `false` varsayılır. Üretim ayarlarını değiştirdikten sonra paketi yeniden derleyin.

| Anahtar | Varsayılan | Etkisi |
| --- | --- | --- |
| `sources.datapacks` | `true` | Dünya veri paketlerini kaynak olarak okur. |
| `generation.datapack-discovery` | `false` | Desteklenen statik veri paketi eşyalarını ve görüntü modellerini bulur. |
| `generation.datapack-static-analysis` | `false` | Desteklenen fonksiyonları ve yapıları inceler; keşif gerektirir. |
| `generation.multipart-blocks` | `false` | Özel bloklar açıkken desteklenen çok parçalı blokları dönüştürür. |
| `generation.max-animated-texture-frame` | `0` | Animasyonlu model karelerinin özgün boyutunu korur; 64–2048 sınır belirler. |
| `geyser.datapack-head-limit` | `0` | Ek statik ganimet kafalarını sınırlar; 4096 kapsamlı kayıt sağlar. |
| `geyser.entity-textures` | `false` | Desteklenen varlık dokularını dönüştürür ve açıldığında Mojang dosyalarını indirir. |
| `geyser.entity-texture-variants` | `false` | Koşullu mob dokularını dönüştürür; varlık dokuları gerekir ve Mojang dosyaları indirilir. |
| `geyser.elytra-per-player` | `false` | Desteklenen özel kanatları giyen kişiye göre gösterir. |
| `geyser.visible-frame-models` | `true` | Yeniden başlatmadan sonra görünür eşya çerçevelerinde özel modelleri gösterir. |

Tüm yapılandırma, komutlar ve Mojang materyali bilgileri için [wiki'ye](../WIKI.md) bakın.

### Sonucu kontrol etme

Derleme raporu keşifleri, başvuruları ve dönüşüm bildirimlerini kaydeder. Sonucu oyunda da kontrol edin.

- Eksik eşya: temel malzemeyi, model seçiciyi ve sağlayıcının yeniden ürettiği paketi kontrol edin.
- Yavaş açılış: gerekirse ek veri paketi kafası sınırını düşürün.
- Eksik mobilya veya mob: raporu, etkin paketi ve Geyser'ın yeniden başlatıldığını kontrol edin.
- Özel silahlar: birinci ve üçüncü şahıs görünümlerini kontrol edin ve amaçlanan temel malzemeyi kullanın.
- Paket çakışmaları: örtüşen Bedrock paketlerini ve eklentilerini ayrı ayrı test edin.

### Sınırlar

Statik keşif rastgele komutları çalıştırmaz ve her dinamik makro veya depolama değerini çözemez.
Çok parçalı rastgele seçeneklerde rastgele seçim yerine en yüksek ağırlıklı model kullanılır.
