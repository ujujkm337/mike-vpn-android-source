# Mike VPN — исходный проект Android-клиента

Самостоятельный Android-клиент Mike VPN со своей идентичностью, Compose UI, Android `VpnService`, настройками и пользовательским процессом. Это не переупаковка v2rayNG: его UI и управляющая логика в проект не входят. Xray используется как заменяемый native engine через AndroidLibXrayLite.

**Репозиторий содержит исходники и документацию; APK и бинарный AAR сюда не входят.** Перед сборкой Gradle загружает официальный AAR и проверяет SHA-256. APK можно собрать локально по инструкции ниже.

## Варианты

| Variant | Application ID | Назначение |
|---|---|---|
| `adminDebug` | `com.mikevpn.client.debug` | Инженерный интерфейс с отдельной вкладкой диагностики |
| `consumerRelease` | `com.mikevpn.client` | Упрощённый пользовательский интерфейс без admin-экрана и журнала |

Обе сборки можно установить рядом. Android, однако, разрешает только один активный VPN-туннель на пользователя одновременно.

## Что входит в проект

- Навигация по вкладкам **Обзор / Профили / Маршруты / Фильтры**; в `adminDebug` дополнительно доступна **Диагностика**.
- Единый `StateFlow`-источник сохранённых пользовательских настроек.
- VLESS: ручной импорт и выбор из динамического community feed по явному действию; профиль не запускается автоматически и хранится через Android Keystore.
- Split tunneling обоих режимов: только выбранные приложения или все, кроме выбранных.
- Доменные действия `proxy / direct / block`; adblock-allowlist имеет приоритет, за ним идут наиболее специфичное пользовательское правило, оставшийся блок-лист и default.
- HaGeZi Multi Normal по умолчанию, last-good cache, обновление не чаще раза в сутки; OISD Small остаётся альтернативой.
- Debug self-check проверяет локально VPN-разрешение, профиль без вывода URI, Xray JSON/outbound tags, geodata, состояние сети и cache блок-листа. Симулятор доменной политики не выполняет DNS-запрос.
- Debug event buffer хранит до 300 безопасных событий в памяти; экспорт не содержит URI/UUID/запросы DNS/трафик. В `consumerRelease` применяется no-op диагностика.

## Состояние и ограничения

Это **прототип, не подтверждённый испытаниями на физическом устройстве**. На текущем снимке проекта 21 JVM unit-тест проходит, а обе сборки проверены по package ID, версии, подписи, ABI и 16-КБ-выравниванию. Это не подтверждает надёжность реального туннеля: нужны device/integration-тесты, DNS-leak проверки и испытания IPv4/IPv6, split tunneling, остановки/перезапуска и переходов сети.

`consumerRelease` пока подписывается debug-сертификатом только для локальной проверки упаковки. Не распространять его как production APK. Публичные community-узлы могут быть недоступны или недоверенными.

Пользовательский DNS для отдельных приложений **не реализован** и остаётся в roadmap. Встроенная DNS-обработка нужна для блок-листа и доменных правил, но приложения с собственными DoH/DoT могут обходить доменную фильтрацию. Фильтр также не удаляет рекламу, размещённую на том же домене, что и контент.

## Сборка

Требуются JDK 21, Android SDK Platform 37 и Build Tools 37. Gradle загрузит AndroidLibXrayLite AAR `v26.10.31`, если проверенная копия отсутствует, и сверит SHA-256. По умолчанию собирается только `arm64-v8a`.

```bash
./gradlew --no-daemon --max-workers=1 \
  :app:testAdminDebugUnitTest \
  :app:assembleAdminDebug \
  :app:assembleConsumerRelease
```

Результаты сборки появляются локально в `app/build/outputs/apk/admin/debug/` и `app/build/outputs/apk/consumer/release/`. APK намеренно не коммитятся в исходный репозиторий.

Для дополнительных ABI можно передать `-PABI_FILTERS=arm64-v8a,x86_64`. В upstream AAR arm64 и x86_64 ELF используют 16-КБ alignment; 32-битные `armeabi-v7a`/`x86` — 4 КБ. Не добавляйте их в 16-КБ-oriented distribution без отдельной проверки/пересборки native-библиотек.

Изменённый совместимый AAR можно локально положить в `app/libs/libv2ray.aar` и собрать с `-PMIKEVPN_USE_LOCAL_LIBV2RAY=true`. Не коммитьте AAR, APK, keystore, токены или `local.properties`.

## Документация

- [`PRODUCT_SPEC_RU.md`](PRODUCT_SPEC_RU.md) — продуктовые требования, roadmap и приёмочные проверки.
- [`PROJECT_CONTEXT_RU.md`](PROJECT_CONTEXT_RU.md) — краткая история принятых решений и текущие открытые пункты.
- [`AI_BUILD_PROMPT_RU.md`](AI_BUILD_PROMPT_RU.md) — полный prompt для ИИ-агента, который должен анализировать и развивать клиент.
- [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) — зависимости, источники данных, версии и лицензии.
- [`docs/archive/previous-apk-release/GITHUB_REPO_README.md`](docs/archive/previous-apk-release/GITHUB_REPO_README.md) и [`GITHUB_RELEASE_NOTES.md`](docs/archive/previous-apk-release/GITHUB_RELEASE_NOTES.md) — архивные документы прежнего APK-only релиза, не относящиеся к бинарникам текущего исходного снимка.

Перед публикацией нужны защищённая production-подпись в CI, проверка лицензий/privacy/store policy и испытания на реальных Android-устройствах. Подробная матрица требований — в спецификации.
