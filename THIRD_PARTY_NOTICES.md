# Сторонние компоненты и открытые данные

Mike VPN — отдельный Android-клиент со своим UI, пользовательским процессом, настройками и `VpnService`. UI и управляющая логика v2rayNG не включены. Перед публикацией проверьте лицензии и обязательные notices для конкретного способа распространения; этот файл не является юридическим заключением.

## AndroidLibXrayLite / libv2ray.aar

- Роль: native Xray engine, вызываемый собственным `MikeVpnService` с TUN FD.
- Upstream: https://github.com/2dust/AndroidLibXrayLite
- Build dependency: официальный release `v26.10.31`, URL `https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.10.31/libv2ray.aar`.
- Ожидаемый SHA-256: `2efdf731b1ed624eb1cb0d5a4d0aa95c0672e89f9702226d1ba2dc90308630b6`.
- Лицензия AndroidLibXrayLite: GNU LGPL v3; текст находится в [`licenses/AndroidLibXrayLite-LICENSE.txt`](licenses/AndroidLibXrayLite-LICENSE.txt). Соответствующий текст GNU GPL-3.0 включён в [`licenses/GPL-3.0-LICENSE.txt`](licenses/GPL-3.0-LICENSE.txt).
- AAR не коммитится: перед `preBuild` Gradle загружает его при отсутствии/несовпадении и проверяет checksum. Локальную совместимую сборку можно использовать через `-PMIKEVPN_USE_LOCAL_LIBV2RAY=true`, положив её в `app/libs/libv2ray.aar`.
- Локальный AAR предыдущей сборки был побайтно сверён с указанным официальным релизом (60,031,471 байт). Сам бинарный файл в этом исходном репозитории отсутствует.
- Android-код приложения находится отдельно от AAR, чтобы зависимость можно было заменить при пересборке. Требования LGPL по relinking/source delivery необходимо юридически проверить до распространения.

## Xray-core

- Входит внутрь native AAR AndroidLibXrayLite.
- Upstream: https://github.com/XTLS/Xray-core
- Лицензия: Mozilla Public License 2.0 (MPL-2.0); текст — [`licenses/Xray-core-LICENSE.txt`](licenses/Xray-core-LICENSE.txt).

## HaGeZi DNS Blocklists — загружаемые данные

- Источник по умолчанию: **Multi Normal**, формат Wildcard Domains.
- Upstream: https://github.com/hagezi/dns-blocklists
- URL: `https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/multi-onlydomains.txt`
- Лицензия списка: GPL-3.0; текст — [`licenses/HaGeZi-GPL-3.0-LICENSE.txt`](licenses/HaGeZi-GPL-3.0-LICENSE.txt).
- Блок-лист загружается приложением при работе и не включён как набор доменных данных в репозиторий или APK. Последняя валидная копия кэшируется; проверка обновления выполняется не чаще одного раза в сутки. Список используется «как есть»; возможны ложные срабатывания и пропуски. При модификации или повторном распространении сохраняйте атрибуцию и выполняйте GPL-3.0.

## AndroidX, Jetpack Compose, Gson, Kotlin Coroutines и Gradle Wrapper

Используемые зависимости распространяются под Apache License 2.0; текст — [`licenses/Apache-2.0-LICENSE.txt`](licenses/Apache-2.0-LICENSE.txt). Точные версии библиотек находятся в `gradle/libs.versions.toml`.
