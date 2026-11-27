# Чат EREZ ID — 01.11.2026

На основном сервере alpha.43 сообщения mrTNT блокировались с предупреждением
`Chat disabled due to missing profile public key`. Пользователь успешно
проходил вход EREZ ID и подключение SVC; ошибка относилась к подписи текстового
чата. В compose оставалось историческое `ENFORCE_SECURE_PROFILE=TRUE`.

В `/opt/minecraft/erezcraft/compose.json` для minecraft установлено
`ENFORCE_SECURE_PROFILE=FALSE`, контейнер штатно пересоздан после
`save-all flush`. Проверяется фактическое `enforce-secure-profile=false`
в server.properties. Это постоянная настройка compose, а не правка файла,
перезаписываемого при следующем запуске контейнера.

`ONLINE_MODE=TRUE`, EREZ ID, canonical UUID gate, OP, whitelist и все 69 JAR
сохранены. Новый клиентский релиз не нужен. Миры не заменялись и не копировались.
Служебные квитанции: `.verification/vehicle-contacts-release/chat-fix-*.json`.
Положительный обмен сообщениями настоящих игроков должен быть подтверждён
после повторного подключения; изменение настройки само по себе его не доказывает.
