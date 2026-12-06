# Контекст проекта и принятые решения

Этот файл — handoff-контекст для разработчика/ИИ-агента. Он суммирует значимые решения из истории проекта; это не дословная переписка. Если нужно изменить продуктовые требования, сначала явно зафиксируй изменение в `PRODUCT_SPEC_RU.md`.

## Цель и границы

Пользователь заказал самостоятельный Android-клиент **Mike VPN**, а не переупаковку предыдущего клиента. Должны быть отдельные бренд, package IDs, интерфейс, пользовательский поток, настройки и собственный `VpnService`. Старый прототип `/home/user/android_prototype/V2rayNG` остаётся отдельным ориентиром: не изменять его и не переносить UI/управляющий процесс. Старый APK-only GitHub-репозиторий также не является исходным проектом.

## Продуктовые решения

- Variants: только `adminDebug` (`com.mikevpn.client.debug`) и `consumerRelease` (`com.mikevpn.client`); версии на базовом снимке `3.0.0`, `minSdk 24`, `targetSdk 37`.
- Оба variants должны устанавливаться рядом. Android всё равно допускает один активный VPN на пользователя.
- `adminDebug` — приоритет разработки: инженерная панель, диагностика и redacted logs. `consumerRelease` остаётся коротким пользовательским приложением без admin UI, log store и diagnostic controls.
- Сохранить VLESS, ручной импорт и динамический opt-in community feed (schema v3); ни один профиль не запускается автоматически. Никогда не писать URI/UUID/токены профиля/трафик в журналы.
- App split tunneling имеет две взаимно исключающие настройки Android: «только выбранные через VPN» и «все через VPN, кроме выбранных». Пользовательские настройки должны объяснять, что приложения вне VPN используют системный маршрут/DNS.
- Доменные действия: `proxy`, `direct`, `block`; `direct` — outbound Xray, не исключение приложения из Android VPN.
- Источник adblock по умолчанию — HaGeZi Multi Normal; OISD Small рассматривался как альтернатива. Последняя успешная копия списка кэшируется; не обещать блокировку DoH/DoT и рекламы на том же домене, что и контент.
- Приоритет доменного решения: явный adblock allowlist → самое специфичное пользовательское правило → оставшийся blocklist → default proxy. DNS-out и routing должны быть согласованы: пользовательский DIRECT/PROXY не должен получать NXDOMAIN из-за adblock. В коде есть `DomainPolicy.decisionFor()` и локальный debug simulator.
- Пользовательский DNS для отдельных приложений намеренно отложен. В первой версии есть только внутренний DNS-путь для доменной фильтрации; не добавлять поле пользовательского resolver и не говорить, что per-app DNS реализован.

## Технические решения и зависимости

- Kotlin + Jetpack Compose, собственный `VpnService`, Xray config compiler, AndroidLibXrayLite native AAR.
- HEV в новой версии не подключён и не должен описываться как доступная функция.
- Upstream AAR `AndroidLibXrayLite v26.10.31` скачивается Gradle по фиксированному URL и проверяется по SHA-256 `2efdf731b1ed624eb1cb0d5a4d0aa95c0672e89f9702226d1ba2dc90308630b6`. Локальный AAR прошлой сборки был побайтно сопоставлен с upstream. В source-only GitHub repo AAR не коммитить.
- Default ABI — `arm64-v8a`. Для собранного ARM64 APK проверялся 16-КБ ZIP alignment; оба native ELF имели PT_LOAD alignment `0x4000`. Не включать 32-bit ABI без отдельной native alignment проверки.
- Сторонние лицензии/notices находятся в `licenses/` и перечислены в `THIRD_PARTY_NOTICES.md`. Legal distribution review до магазина не проводился.

## Последний локальный redesign

В текущем исходном снимке есть вкладки Обзор / Профили / Маршруты / Фильтры и отдельная Debug вкладка. Persisted настройки собраны в `MikeVpnAppState` (`StateFlow`). Admin console умеет локально проверять VPN permission, выбранный профиль без вывода URI, Xray JSON/outbound tags, geodata, состояние сети и локальный blocklist cache. Domain-policy simulator не отправляет DNS-запрос. Debug buffer — ограниченный in-memory список типизированных безопасных событий и redacted report export. В `consumerRelease` admin-only маркеры проверялись на отсутствие в DEX.

Дизайн: тёмный technical dashboard в navy/slate, mint/blue акценты и amber предупреждения. Не добавлять fake latency, traffic counters или серверное health состояние без настоящего измерения.

## Build и тесты на базовом локальном снимке

- Под JDK 21 команда `./gradlew --no-daemon --max-workers=1 :app:testAdminDebugUnitTest :app:assembleAdminDebug :app:assembleConsumerRelease` проходила успешно.
- После последней правки source tree: 21 JVM unit-тест проходил; package IDs, версия, подпись, `arm64-v8a`, 16-КБ ZIP alignment проверялись.
- Реальных Android-устройств в среде не было. TUN, DNS leakage, IPv4/IPv6, app routing, network handover и новый визуальный интерфейс не подтверждены device-тестами.
- Локальный `consumerRelease` использует debug signing только для сборочной проверки; не распространять как production APK. Для публикации нужны protected release/upload key, CI signing, AAB и store/privacy/licensing review.

## История GitHub публикаций

Ранее был создан публичный APK-only репозиторий `ujujkm337/mike-vpn-apk-prototype` с release `v3.0.0-prototype`. Он содержит **предыдущие** debug-signed APK, а не исходный код этой версии. Не изменять и не использовать его как canonical source без отдельной просьбы. Этот репозиторий — отдельный source-only проект: не включать APK/AAB, AAR, local.properties, credentials, PAT или signing keys.

## Незакрытые пункты

1. Установить variants рядом на физическое устройство; проверить реальную UI/permission/service flow.
2. Выполнить VLESS-тест на сервере, которому доверяет тестировщик; проверить HTTPS, IPv4/IPv6, stop/start и сетевой handover.
3. Проверить DNS-leak/block/direct/proxy/adblock allowlist на устройстве; зафиксировать границы DoH/DoT.
4. Проверить два app-routing режима на установленном Android.
5. Подключить безопасную production-подпись/AAB и завершить лицензии/privacy/store review.
6. Per-app custom DNS — только отдельный future PoC, не часть первой версии.
