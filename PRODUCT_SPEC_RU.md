# Mike VPN — самостоятельный Android-клиент

## Архитектура и идентичность

Это самостоятельный source-only проект с собственными package ID, интерфейсом, `VpnService`, импортом профилей и моделями правил; UI и управляющая логика v2rayNG не переносились. Туннель использует AndroidLibXrayLite/Xray через build-time AAR; собственный `VpnService` передаёт Xray TUN FD. AAR скачивается и проверяется Gradle, не хранится в Git-репозитории. HEV в новой версии пока не используется.

- Пользовательская сборка: `consumerRelease`, имя **Mike VPN**, package `com.mikevpn.client`.
- Внутренняя сборка: `adminDebug`, имя **Mike VPN Debug**, package `com.mikevpn.client.debug`.
- Это единственные разрешённые Android build variants. Встроенного `adminRelease` нет; debug и release можно установить рядом, хотя Android поддерживает только один активный VPN на пользователя.
- `minSdk 24`, `targetSdk 37`, версия `3.0.0`. Локальный `consumerRelease` пока подписывается debug-сертификатом исключительно для проверки упаковки; это не production-релиз.
- Версии, checksum и лицензии внутренней Xray-зависимости: `THIRD_PARTY_NOTICES.md`.
- Git-репозиторий публикует исходники и документацию; APK, AAR, ключи, токены и `local.properties` в него не включаются.

## Состояние реализации (05.12.2026)

| Требование | Состояние кода | Что ещё нужно |
|---|---|---|
| UI и package IDs | Новый tabbed Compose UI: Обзор / Профили / Маршруты / Фильтры; `adminDebug` получает отдельную вкладку диагностики. Оба APK проверены по package ID, version и signature; ABI только `arm64-v8a`, APK ZIP и native ELF aligned на 16 KB | Установить рядом на физический телефон и визуально проверить |
| UI state / тесты / сборка | Persisted-настройки собраны в `MikeVpnAppState`/`StateFlow`; 21 JVM unit-тест проходит; обе сборки успешны; remote `v26.10.31` AAR byte-for-byte совпал с локальным | Device/integration-тесты на Android обязательны |
| VLESS-профили | Ручной URI и opt-in загрузка динамического community feed реализованы; выбранная ссылка шифруется через Android Keystore | Проверить feed/URI импорт и реальный туннель на телефоне; публичные узлы могут быть мертвыми или недоверенными |
| Xray `VpnService` / TUN | Сервис и сборка Xray JSON реализованы | Нет нового device-test; нельзя считать транспорт надёжным, пока не пройдут real-HTTPS, IPv4/IPv6, stop/start и handover проверки |
| Выбор приложений | Оба режима allow-list/disallow-list реализованы через Android API; `Mike VPN` исключает собственный UID | Проверить на Android 13; API списки взаимоисключающие и требуют переподключить интерфейс |
| Доменные правила | `proxy / direct / block` и отдельный adblock allowlist реализованы в компиляторе конфига | Проверить DNS, TLS SNI, конфликт правил и DoH/DoT на устройствах |
| Adblock | Загрузка HaGeZi Multi Normal, суточный кэш, ошибки и доменные исключения реализованы | Не подтверждена на реальном приложении/сети; DNS-фильтр не уберёт рекламу с того же домена, что и контент |
| Debug-only диагностика | Отдельная console-вкладка: состояние сессии, local self-check с Xray JSON/outbound validation, policy simulator без DNS-запроса, буфер до 300 redacted events и безопасный экспорт; release использует no-op диагностику; admin-маркеры не найдены в consumer DEX | Проверить self-check и simulator на устройстве; полный review логов остаётся обязательным |
| Пользовательский per-app DNS | Не реализован намеренно | Остаётся отдельным будущим требованием, см. ниже |
| Always-on VPN и автоматический network handover | Пока не реализованы | Добавить после базовой проверки TUN и безопасного восстановления профиля |

## Реализованные требования первой версии

### Подключение и профили

- Ручной импорт VLESS URI плюс загрузка опубликованного feed по явному действию пользователя; профиль автоматически не запускается.
- Feed: `https://raw.githubusercontent.com/ujujkm337/mike-vpn-vless-index/main/vless_feed/public/nodes.json`, schema v3. Источник динамический, не заменять его статическим списком.
- Приложение валидирует только поддерживаемые transport/security параметры, не включает `allowInsecure`, а неподдерживаемые варианты отклоняет.
- VLESS URI хранится в Android Keystore AES/GCM; URI, UUID и трафик не записываются в debug-журнал.
- Публичный community feed не является доверенным VPN-провайдером, а опубликованные узлы не прошли проверку полного туннеля от имени пользователя. Нужен заметный выбор пользователя и предупреждение о доверии.

### Split tunneling приложений

Два взаимоисключающих режима:

1. **Только выбранные приложения через VPN** — `VpnService.Builder.addAllowedApplication`.
2. **Все приложения, кроме выбранных, через VPN** — `addDisallowedApplication`.

Пользовательская сборка не пытается смешать allow- и deny-list. Список меняется через пересоздание VPN-интерфейса; UI предупреждает и предлагает переподключение. Исключённое из Android VPN приложение использует обычный маршрут и DNS устройства; его доменные правила Mike VPN не применяются.

### Доменные правила и adblock

- В обоих вариантах доступны действия **Через VPN / Напрямую / Блокировать** и отдельный список исключений из adblock.
- `Напрямую` означает direct outbound Xray, а не исключение приложения из Android VPN.
- Приоритет доменных решений: явный adblock allowlist → самое специфичное пользовательское правило (proxy/direct/block) → оставшийся рекламный blocklist → proxy по умолчанию. Поэтому пользовательские DIRECT/PROXY исключения не получают NXDOMAIN и обходят adblock; явный allowlist, как и раньше, имеет приоритет над любым пользовательским правилом.
- Встроенный профиль: **HaGeZi Multi Normal**, сбалансированный список с сравнительно низким риском поломок.
- Приложение загружает список напрямую из upstream/CDN, не пакует его в APK, кэширует последнюю валидную версию и проверяет обновление не чаще раза в сутки.
- Формат: Wildcard Domains, URL: `https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/multi-onlydomains.txt`.
- HaGeZi list data распространяется по GPL-3.0; в этом приложении список не включён в APK. Upstream-атрибуция и license notice есть в приложении и `THIRD_PARTY_NOTICES.md`.
- В текущем конфиге DNS-запросы TUN обрабатываются Xray DNS outbound, ad domains получают NXDOMAIN, а upstream DNS отправляется через выбранный Xray proxy. Требуется подтвердить реальным DNS-leak тестом.
- DNS-фильтр не убирает рекламу, встроенную в тот же домен, что и контент. Собственные DoH/DoT, ECH и встроенные прокси приложений могут обходить доменную классификацию.

## DNS для отдельных приложений — отложено

В первой версии нет поля ввода собственного DNS и нет выбора отдельного резолвера для каждого приложения. Это будущее требование, его нельзя считать реализованным.

Внутренний DNS нужен уже сейчас для блок-листа и доменных правил, но `VpnService.Builder.addDnsServer()` задаёт DNS VPN-интерфейса, а не per-app DNS. Для будущей функции требуется отдельный Android proof-of-concept: привязать DNS-запрос к app UID, проверить утечки, DoH/DoT, переходы сети и повторное подключение. Не обещать per-app DNS до этих тестов.

## Debug и Release

- `adminDebug`: панель текущего состояния, активного размера блок-листа, ручная проверка интерфейса, in-memory события и копирование журнала.
- Debug-журнал не принимает профиль/UUID, DNS-запросы или сетевой трафик; core callback payload не сохраняется.
- `consumerRelease`: admin UI и log store отсутствуют в исходниках flavor; для сервиса доступен no-op event sink.
- Release APK локально подписан debug-ключом и не годится для публикации. Для выпуска подключить секретный upload/release keystore в CI, проверить manifest/signature, privacy, store policy и 16-КБ native alignment.

## Проверки перед заявлением «работает надёжно»

1. На физическом Android 13+ установить обе сборки рядом и проверить, что обновление одной не заменяет другую.
2. На мобильной сети подключить VLESS-сервер, которым управляет тестировщик: повторить stop/start, проверить HTTPS, IPv4, IPv6 и доступность после перехода Wi-Fi ↔ mobile.
3. Проверить внешний IP/DNS leak; убедиться, что резолверные запросы идут через Xray proxy и при сбое туннеля не обходят его.
4. В обоих app routing режимах проверить выбранное/исключённое приложение, включая перезапуск интерфейса и уже открытые соединения.
5. Для доменов проверить proxy/direct/block; для adblock — синтетический домен, allowlist precedence, stale-cache и отсутствие сети.
6. Проверить DoH/DoT и зафиксировать ожидаемые ограничения без ложного обещания блокировать собственные зашифрованные резолверы приложений.
7. Сравнить DEX/manifest обоих APK: package IDs различны; в `consumerRelease` нет debug панелей, admin event strings, копирования логов и расширенных инструментов.
8. Проверить release signing, ошибки профиля без утечки URI, управление разрешением/уведомлением VPN и восстановление после force-stop/network handover.
9. Перед Google Play подготовить корректный production keystore, privacy disclosures и проверить native alignment для всех ABI. По умолчанию собирать arm64-v8a.

## Roadmap

- **A — завершено для прототипа:** чистая структура проекта, package/flavor IDs, свой Compose UI, пользовательские настройки и unit tests.
- **B — реализовано, не подтверждено на телефоне:** профиль → Xray config → собственный `VpnService`/TUN, foreground notification, start/stop.
- **C — реализовано в коде, device test обязателен:** app allow/deny списки, переподключение после настройки.
- **D — реализовано в коде, device test обязателен:** DNS/blocklist cache, HaGeZi Multi Normal, allowlist, domain proxy/direct/block.
- **E — release:** production keystore, лог/секрет review, 16-КБ и Play compliance, тесты на физических устройствах.
- **F — будущее:** пользовательский DNS и затем отдельный технический дизайн per-app DNS.

## Технические источники

- Android `VpnService` и per-app VPN: https://developer.android.com/develop/connectivity/vpn
- `VpnService.Builder`: https://developer.android.com/reference/android/net/VpnService.Builder
- Android FGS/systemExempted для VPN: https://developer.android.com/about/versions/14/changes/fgs-types-required
- AndroidLibXrayLite: https://github.com/2dust/AndroidLibXrayLite
- Xray-core config/DNS: https://xtls.github.io/en/config/
- HaGeZi official lists and licenses: https://github.com/hagezi/dns-blocklists
- HaGeZi Multi Normal format guide: https://github.com/hagezi/dns-blocklists/blob/main/README.md#blue_book-multi-normal-all-round-protection-
- Community VLESS index: https://github.com/ujujkm337/mike-vpn-vless-index
