# Каталог GeoKras v1

Основная БД — SQL Server geokras_db. Телефон читает опубликованный снимок через HTTPS и хранит его в SQLite. Устройство не подключается к SQL Server. Сайт GitHub Pages обслуживает только чтение, без авторизации. Изменения в SSMS становятся доступны после отдельной публикации. Ноутбук можно выключить.

## Контракт

Базовый адрес https://nihval.github.io/GeoKras/api/v1/

| GET | Ответ 200, application/json |
|---|---|
| categories.json | categories — массив объектов id, name |
| places.json | schema 1, categories и places. Полный снимок для одного атомарного обновления |
| places/{id}.json | Один объект места, например places/paraskeva.json |

Место содержит стабильный строковый id, category_id, name, summary, description, address, координаты lat и lon в градусах, source, updated_at (локальное время SQL Server, ISO 8601) и массив photos. Для фото передаются id, place_id, url, credit, license и source. При отсутствии опубликованных фотографий массив пуст. Неизвестный ресурс возвращает HTTP 404 с телом {"error":"not_found","status":404}. Для страницы ошибок GitHub Pages выставляет тип text/html. Клиент проверяет HTTP-статус до разбора тела.

## Обновление из SSMS

Выполняйте из корня репозитория в PowerShell. Нужны SQL Server, sqlcmd, Python 3 и доступ Windows к geokras_db. При первом запуске примените миграции. Скрипт 002 добавляет одну демонстрационную запись. Существующие таблицы не пересоздаются.

~~~powershell
sqlcmd -S '.\SQLEXPRESS' -E -I -d geokras_db -b -f 65001 -i catalog/001_sqlserver.sql
sqlcmd -S '.\SQLEXPRESS' -E -I -d geokras_db -b -f 65001 -i catalog/002_sample.sql
~~~

Для публикации места заполните русские переводы, адрес и координаты, обновите updated_at, добавьте запись в catalog_publications с уникальным slug и источником, установите published=1. Для фотографий укажите атрибуцию и разрешение в catalog_photo_rights. Скрытые объекты и пользовательские данные не выгружаются. Версия 1 не публикует пустой снимок.

~~~powershell
./catalog/export.ps1
python catalog/publish.py
python catalog/test_catalog.py
git diff -- docs
~~~

После проверки выгрузки опубликуйте только публичные JSON в docs на main. GitHub Pages использует main /docs. После развёртывания выполните python catalog/test_catalog.py --live. Рабочие файлы в build/catalog не должны попадать в Git.

Android проверяет возраст кеша при запуске. Интервал — 6 часов. Кнопка «Обновить каталог» в настройках запускает синхронизацию сразу. Ошибки сети, пустой ответ, нарушение связей или координат не заменяют последнюю успешную версию.

## Данные версии 1.7.0

После 002_sample.sql запустите ./catalog/import17.ps1, затем export.ps1 и publish.py по инструкции выше. Импорт читает places17.json и сопоставляет объекты по slug, фотографии по URL. Импорт повторяемый и не перезаписывает правки существующих описаний. Начальная запись часовни сохраняет исходную справку из 1.6.0.

Координаты отвечают пешеходным подходам на основе [OpenStreetMap](https://www.openstreetmap.org/copyright) (ODbL), а не центрам зданий. Для объектов без нанесённой двери взят ближайший подход по сети, физическая доступность на месте не проверялась. Справки составлены по источникам в поле source и статьям, указанным в places17.json. Миниатюры Wikimedia Commons в docs/images распространяются без изменения файлов. Имена авторов, источники и лицензии каждой фотографии указаны в [каталоге](../docs/api/v1/places.json) и доступны при нажатии на элемент списка.

[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) · [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) · [CC0](https://creativecommons.org/publicdomain/zero/1.0/) · [Public domain](https://creativecommons.org/publicdomain/mark/1.0/).

## Версия 1.8.0

После импорта 1.7 запустите в каталоге проекта `./catalog/import18.ps1`, затем `./catalog/export.ps1` и `py catalog/publish.py`. Импорт добавляет недостающие записи EN без перезаписи переводов в SSMS. Базовые поля ответа v1 остаются русскими. Карточка дополнительно содержит name_en, category_en, address_en, summary_en и description_en. При отсутствии перевода клиент показывает исходный текст. Проверьте выгрузку командой `py catalog/test_catalog.py`.
