# Bike Monitor: передача контекста в новую сессию

Дата сводки: 2026-11-09. Документ описывает цель проекта, принятые решения, текущее состояние кода и базы, проверенные факты, план и оставшуюся разработку. Его нужно загрузить в новую сессию вместе с архивом проекта и двумя документами с требованиями (см. раздел 12).

Секретов (токены, ключи, пароли) в документе нет. Их нельзя присылать в чат.

---

## 1. Цель проекта

Мониторинг объявлений о продаже велосипедов на Skelbiu.lt (Литва) с накоплением в PostgreSQL, уведомлениями в Telegram и интеллектуальным предварительным отбором gravel-велосипедов под требования покупателя.

Требования владельца проекта (Art):
- цель: monitor, охват: all, хранение: database, технология: любая (выбрана Java);
- уведомления в Telegram о новых подходящих объявлениях и падении цены;
- анализ объявлений с оценкой соответствия требованиям (LLM только извлекает данные, решения принимает код);
- интеграция с ИИ через бесплатные модели (OpenRouter), не через платный Anthropic API;
- в рамках учёбы (Rocket Software academy, неделя про MCP) добавить собственный MCP-сервер и собственный MCP-клиент (не Claude Desktop и не Claude Code).

Профиль покупателя (из спецификации): рост 180 см, размер L (рама примерно 54-56 см), gravel/cyclocross, гидравлические дисковые тормоза, бюджет 300-1000 € (цель около 1000 €), Вильнюс, осмотр в радиусе 50-100 км, доставка допустима.

## 2. Технологии и среда

- Java 21, Spring Boot 4.2 (с 31.12.2026, до этого 3.4.1), Spring AI 2.1 (только MCP-сервер), Maven, PostgreSQL 17 в Docker Compose, Liquibase (spring-boot-starter-liquibase), JdbcClient (без JPA), Jsoup 1.18.3, `java.net.http.HttpClient`, Jackson 3 (`tools.jackson`).
- Пакеты: `dev.bikemonitor` (точка входа), `crawl`, `skelbiu`, `listing`, `telegram`, `alert` и `eval` с подпакетами `text`, `component`, `attribute`, `prefilter` (правила, Phase 2).
- Веб-страница (`frontend/`, React, TypeScript, Vite): список подходящих и неясных велосипедов, карточка каждого, свои отметки и заметки, сравнение 2–4 велосипедов, http://localhost:8090, только на этом компьютере. Данные отдаёт `web/BikeController` через `alert/BikePageService`. Записываются только отметки и заметки (`BikeMarkRepository`, таблица `bike_mark`); на правила и Telegram они не влияют. Фото показываются по ссылке и не сохраняются. Подробности: `PROJECT_OVERVIEW.md`, «Web page».
- Пользователь работает на Windows в PowerShell. Запуск: `docker compose up -d --build` (приложение и база) или `mvn spring-boot:run` из корня проекта. Одновременно работает только одна копия (`SingleInstance`).
- Кавычки в PowerShell: `mvn spring-boot:run "-Dspring-boot.run.arguments=--telegram.send-test=true"`.
- Секреты в файле `.env` в корне проекта (без кавычек, без пробелов вокруг `=`): `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`. Подключается строкой `spring.config.import=optional:file:.env[.properties]`. `.env` в `.gitignore`, шаблон в `.env.example`.
- Если порт 5432 занят локальным PostgreSQL, перенести контейнер на 5433 и поменять `spring.datasource.url`. Не запускать `docker compose down -v`: команда удаляет всю базу.

## 3. Правила работы с сайтом (важно соблюдать)

- robots.txt Skelbiu.lt запрещает: `/ajax/`, `/select/`, `/selector/`, любые URL с параметрами `keywords`, `orderBy`, `detailsSearch`, `mod=ajax`. Поэтому поиск и сортировка через параметры НЕ используются. Обходятся только страницы категорий (`.../dviraciai/<подкатегория>/`, пагинация путём `/2`, `/3`) и страницы объявлений.
- Сайт блокирует ИИ-ботов (в том числе Claude), поэтому ассистент сам сайт не открывает. Все данные о вёрстке приходят от пользователя.
- Вежливый режим: пауза 8 секунд между запросами, честный User-Agent `bike-monitor/0.1 (personal hobby project)`, при 403/429 весь запуск прекращается (без обхода защиты).
- Данные продавца (имя, телефон, дата регистрации, число объявлений, ID) не читаются и не хранятся. Телефоны и email из описаний вырезаются перед отправкой в LLM. В аналитическом контуре допустимы только производные поля (например `seller_type`, группа возраста аккаунта), это решение ещё нужно подтвердить (см. раздел 10).
- Сайт ограничивает пагинацию: страница 201 категории отвечает HTTP 410. Максимум примерно 200 страниц по 24 объявления (около 4800) на один список. Поэтому охват достигается обходом подкатегорий.

## 4. Факты о данных (проверено на реальных запусках)

- В разделе велосипедов сайт показывает 16075 объявлений; сумма подкатегорий 16587 (часть объявлений в нескольких подкатегориях, дубли по `external_id` не создаются).
- Размеры подкатегорий: gravel 402 (17 страниц), miesto 1640 (69 страниц). Остальные размеры неизвестны, нужно смотреть в логе полного обхода (если подкатегория упрётся в лимит 200 страниц, в логе будет сообщение про truncated).
- Подкатегории (путь после `/skelbimai/transportas/dviraciai/`): `gravel-krosiniai-dviraciai`, `plento-sportiniai-dviraciai`, `kalnu-dviraciai`, `turistiniai-dviraciai`, `hibridiniai-dviraciai`, `miesto-dviraciai`, `elektriniai-dviraciai`, `sulankstomi-dviraciai`, `vaikiski-dviraciai`, `bmx`, `triraciai`, `velomobiliai` (включены в обход); не включены: `paspirtukai`, `riedziai`, `aksesuarai`, `remontas`, `dalys`, `kita`.
- Список отсортирован по умолчанию новыми первыми. Карточка списка: `a.standard-list-item[data-item-id]`, внутри `.collapsed-info .title`, `.price`, `.second-line` («Kaunas, prieš 8 val.»), `.item-params .param`, `.img-block img`. Возраст объявления только относительный, поэтому `first_seen` ставится по времени нашего обнаружения.
- Страница объявления: заголовок `.item-title-container h1`, таблица параметров `.details-grid .details-row` (label и span: Gamintojas, Rėmo dydis, Rėmo medžiaga, Ratų dydis, Stabdžių tipas, Pavarų skaičius, Svoris kg, Būklė), описание `.item-description .description` (строки через `<br>`). Блок продавца (`.user-card`) не читается.
- Чипы списка (`params`): первый чип обычно производитель или «Kita», дальше состояние, «Rėmo dydis: 52 cm», колёса «28″».
- Страница недоступного объявления остаётся открытой (HTTP 200), подтверждено 22.12.2026 по скриншотам пользователя: внутри `.item-title-container.disabled` есть `.ad-status` с классом `removed` (удалено), `expired` (срок истёк) или `hidden` (скрыто продавцом). Заблокированное сайтом объявление: отдельная страница «Skelbimas Nr. … buvo blokuotas». `SkelbiuDetailParser` во всех этих случаях бросает `PageGoneException`, как и при 404/410; неизвестный статус попадает в лог, объявление остаётся активным.
- Загрузка описаний: пачка 50 объявлений прошла 50/50 без ошибок за около 7 минут.

## 5. Архитектура и текущее состояние (реализовано и проверено пользователем)

Шаги 1-7 работают у пользователя (сбор, база, подкатегории, описания, Telegram). Шаг 8 (оценка через Anthropic API) пользователь не применял, из проекта удалён.

### Сбор (Collector)

- `SkelbiuClient`: `fetchPage(categoryUrl, page)`, `fetchListing(url)`; 404/410 даёт `PageGoneException`, 403/429 даёт `BlockedException`.
- `SkelbiuParser` (карточки списка), `Listing`.
- `CrawlService`: режимы INCREMENTAL и FULL, по каждой категории из `crawl.categories`. Множество `seen` отсекает повторы. Инкрементальный: минимум 2 страницы, стоп на первой странице без новых (максимум 10). Полный: до конца списка (максимум 200). Если последний успешный полный обход категории старше `crawl.full-max-age` (24 ч), вместо инкрементального выполняется полный. Полный обход сам ничего не удаляет: ненайденные объявления проверяет `GoneCheckService` (открывает страницу, `removed` только если страница сообщает, что объявление недоступно, или при 404/410, пачка `crawl.gone-batch`, повтор через `crawl.gone-recheck`). Категории объявления хранятся в `listing_category`.
- `CrawlScheduler`: инкрементальный обход каждые PT30M (старт через 10 с), полный по cron `0 0 4 * * *` (Europe/Vilnius), загрузка описаний каждые PT10M (старт через 60 с).
- `CrawlLock` (общий `ReentrantLock`) не даёт запросам к сайту пересекаться. `spring.task.scheduling.pool.size=3`, чтобы бот не ждал долгий обход.
- `StartupSweep`: один полный обход при старте с флагом `--crawl.full-on-startup=true`.
- `DetailService` + `SkelbiuDetailParser` + `ListingDetails`: описание и таблица параметров для категорий из `crawl.details-categories` (сейчас только gravel), пачка 50, до 3 попыток на объявление, объявление с 404/410 помечается `removed`.
- `ListingRepository`: upsert с историей цен, методы для удаления и очереди описаний.

### Telegram

- `TelegramClient` (токен нигде не логируется), `TelegramProperties`, `AlertService`, `AlertRules`, `AlertRepository`, `AlertMessage`, `AlertScheduler` (каждые PT2M, старт через 30 с), `TelegramTestRunner` (`--telegram.send-test=true`).
- Что отправляется: новые объявления (первое появление не старше `telegram.max-age`, по умолчанию PT3H) и падения цены (от 5%) в категориях `telegram.categories` (по умолчанию gravel). Решение принимает `PreFilter` по профилю `buyer.*`: PASS отправляется («✅ Подходит»), UNKNOWN отправляется как «❓ Нужно уточнить» со списком неясного (`ReviewNotes`) и готовым вопросом продавцу на литовском, FAIL не отправляется, причина пишется в лог («No alert») один раз за запуск приложения. Раздел «Проверить» (`ViewingNotes`, факты читает `UsageFacts`) не меняет решение: не указаны год/пробег/документы, возраст, износ, заменённые детали, падение цены от 15%, продажа дольше 30 дней. Новое объявление с падением цены даёт одно сообщение. Дополнительные фильтры поверх профиля: `max-price`, `frame-min-cm`, `frame-max-cm`, `keywords`, `exclude-keywords`. Не больше `max-per-run` (10) за запуск. Дедупликация через таблицу `notification` (listing, kind, price).
- Уведомление всегда ждёт загрузки описания (или трёх неудачных попыток) для категорий из `crawl.details-categories`.
- Проверено: тестовое сообщение пришло, реальные сообщения выглядят хорошо. Предупреждение: большой `max-age` приводит к потоку старых объявлений по 10 штук каждые 2 минуты.

### База (Liquibase, `db/changelog/changes/001`-`005`, бывшие Flyway V1-V5)

- V1: `listing` (external_id unique, url, title, price, currency, city, posted_relative, params jsonb, image_url, status, first_seen, last_seen), `price_history`, `crawl_run`.
- V2: `crawl_run.mode`, `removed_count`.
- V3: `listing.category` (старые строки получили `dviraciai`), `crawl_run.category`.
- V4: `listing.description`, `details` jsonb, `details_fetched_at`, `details_attempts`, частичный индекс очереди.
- V5: `notification`.
- Следующее изменение схемы: новый файл `009-<название>.sql`, подключённый в `db.changelog-master.yaml`.

### Ключевые настройки (`application.properties`)

`crawl.categories`, `crawl.incremental-*`, `crawl.full-*`, `crawl.pause-ms=8000`, `crawl.details-categories`, `crawl.details-batch=50`, `crawl.details-interval`, `telegram.*`, `buyer.*` (профиль покупателя для правил), `spring.main.keep-alive=true`.

## 6. Phase 2 (правила без LLM): реализовано, ждёт проверки на реальных данных

Пакеты `dev.bikemonitor.eval.text`, `.component`, `.attribute`, `.prefilter`, архив `bike-monitor-phase2.zip`. Это чистая логика без сети.

Состав:
- Нормализация: `TextNormalizer` (NFC, нижний регистр, текст без диакритики той же длины, чтобы позиции совпадений давали дословное evidence; кавычки, тире, `×`; обрезка длины; грубое определение языка), `NormalizedText`.
- `KeywordRule` + `Keywords`: поиск по основам слов на тексте без диакритики, отрицания («be įtrūkimų», «čekio nėra», «nenukrito», «nesiunčiu» дают negated).
- `ComponentClassifier` + `GroupsetInfo`: уровни 0-4 по таблице спецификации (Shimano и SRAM). Специфичное раньше общего (Apex XPLR раньше Apex, GRX Di2 раньше GRX, Deore XT раньше Deore), совпавший фрагмент не матчится повторно. Короткие имена (105, XT, SLX, Rival, Force, GX и т.д.) только с контекстом бренда. GRX без модели даёт диапазон 1-4, а не догадку; `infer` сужает по скоростям (10 скоростей даёт RX400, 12 даёт диапазон 2-3) и помечает `inferred`. Признаки `mixed` (разные группы) и `partial` (упомянуты только манетки).
- `DrivetrainParser` (1x/2x, число скоростей, общее число передач 20/22/24), `BrandCatalog` (уровни TOP/MID/LOW), `ModelCatalog` (канонические модели: Aspre 2, Boreas 1, Nuroad Pro, Speedster Gravel 30, Esker 2.0; расширять вручную).
- `AttributeExtractor`: из текста и из структурных полей (таблица параметров и чипы): тормоза, колёса, ширина покрышки (установленная, не клиренс), размер рамы в см и буквой, диапазон роста, материалы рамы и вилки по отдельности, год, состояние, вес, чек/гарантия/торг/доставка/педали как трёхзначные значения (true/false/null; отсутствие упоминания остаётся null), сигналы (на запчасти, не работает, авария, падение, вмятина, трещина с учётом отрицания), сквозные оси, тип велосипеда.
- `Fact<T>`: значение, дословное evidence, источник (`DETAILS_TABLE`, `LIST_PARAMS`, `TITLE`, `DESCRIPTION`), уверенность, флаг конфликта.
- `BikeAttributesExtractor`: объединяет таблицу, описание и заголовок (приоритет в таком порядке); расхождения не скрываются: список `Contradiction` и флаг `conflicting`. 29" и 700c считаются совместимыми (одинаковый обод 622 мм).
- `PreFilter` + `PreFilterResult` + `BuyerProfile`: проверки PASS/FAIL/UNKNOWN по цене, типу, тормозам, колёсам, состоянию с reason-кодами. UNKNOWN не означает FAIL (такие объявления идут дальше). FAIL: цена вне диапазона, механические или ободные тормоза, детский размер колёс, на запчасти/не работает/после аварии, другой тип в заголовке, или не-gravel категория без слов gravel/cyclocross. 650b и 29" дают предупреждения, а не отказ. Неизвестный размер колёс или 29" сам по себе не делает объявление из gravel-категории неясным. Буква XL и больше без таблицы бренда даёт FAIL, если рост ниже начала всех известных таблиц XL. Объявление с несколькими велосипедами в заголовке (`SeveralBikes`) всегда неясное (`SEVERAL_BIKES`): размер, тормоза и колёса не проверяются, цена, тип и состояние проверяются. Известные фитнес-, гибридные и горные модели (`OtherModels`: Merida Speeder, Specialized Sirrus, Scott Metrix, Trek FX и др.) дают FAIL `TYPE_OTHER_MODEL`, даже если продавец пишет «gravel»; модель ищется в заголовке и полях марки/модели, не в описании, и не в объявлениях с несколькими велосипедами. Спорные модели в список не добавлять.
- Сравнение цены (`eval.price.Market`): медиана запрашиваемых цен минимум 5 похожих объявлений из собственной базы, включая проданные; сначала та же модель, иначе тот же уровень группы; материал рамы, новые и б/у не смешиваются. На вердикт не влияет, цена на 45% и более ниже похожих добавляет предупреждение в «Проверить». Группа из самого объявления показана отдельной строкой «⚙️ Shimano CUES 2x10» (`EquipmentNote`), а строка цены перечисляет группы похожего уровня.
- Оценка 0–100 (`eval.score.Scorer`, веса `score.*` в настройках): считается только по известным фактам, рядом показана доля известных данных; ниже 40% число не показывается. Оценка только информирует, порога отправки 65 нет. Блок «продавец» не считается: эти данные не собираются.
- Повтор после смены правил (`RulesUpdateService`, с 23.12.2026): в `notification.outcome` хранится последний отправленный ответ. После запуска с другими правилами или настройками `buyer.*` приходят только велосипеды, по которым ответ изменился: подходящие отдельными сообщениями, неясные и больше не подходящие списками. Первый запуск повторяет всё, потому что у старых сообщений ответ не сохранён.
- Ежедневный список (`DigestService`, настройки `telegram.digest.*`): раз в день до 5 лучших подходящих велосипедов, которые подтвердил последний полный обход. Если компьютер был выключен, список приходит после запуска и полного обхода.
- Предупреждения о поломке (`HealthService`, таблица `site_problem`): блокировка 403/429, страница категории без объявлений, нет успешного обхода 6 часов при работающем приложении. Каждая проблема сообщается один раз, затем одно сообщение о восстановлении.
- Сохранённые решения (`DecisionService`, таблицы `decision` и `rules_version`, представление `decision_history`): каждые 30 минут для всех активных объявлений категорий уведомлений, новая строка только при изменении. Версия правил — хеш классов и настроек, вручную не меняется. Уведомление записывается в `notification` до отправки (`delivered`), после сбоя не повторяется, вместо него приходит короткая заметка со ссылкой.
- Гравийники в других категориях (`GravelBikes`, поле `listing.looks_gravel`): обход отмечает объявление по заголовку или модели, читаются страницы только отмеченных, правила и уведомления те же. Шоссейная категория (`plento-sportiniai-dviraciai`) тоже обходится.
- Телефоны и адреса почты заменяются на `[kontaktas]` в заголовках и описаниях до сохранения (`Contacts`), старые объявления очищены набором изменений `012-remove-contacts`. Перед отправкой текста в LLM использовать тот же класс.
- Spring-обвязка: `BuyerProperties`, `EvalConfig` (bean `PreFilter`), `EvalRepository` (read-only выборка активных объявлений), `PreFilterReport` (отчёт по реальной базе при `--eval.prefilter-report=true`).

Проверка (честно о том, что проверено):
- В среде ассистента установлен JDK 21 и JUnit 5; 60 юнит-тестов пакета `eval` проходят. Spring-зависимые файлы проверены на типы только против заглушек (stubs).
- Полностью Maven-сборку с настоящими Spring и Jackson ассистент не выполнял. Пользователь должен запустить `mvn test` и `mvn spring-boot:run`.
- Phase 2 подключён к Telegram через `AlertRules.decide` (с 23.12.2026) и по-прежнему доступен как отчёт. Код шага 8 удалён; Phase 2 ставится поверх проекта на шаге 7.

Известные ограничения Phase 2:
- Правила читают утверждения продавца как факты-заявления. Фраза вроде «brakes are hydraulic» в тексте будет извлечена как hydraulic. Это ограничение, а не защита; верификацией занимаются evidence validation и флаги в следующих фазах.
- Кроме таблицы параметров, язык описаний только литовский и частично английский; русский и польский не покрыты.
- «Hidraulika» без слов о тормозах рядом не считается тормозами (осторожно, уходит в UNKNOWN).
- Тормоза (с 23.12.2026): если поле сайта говорит только «Diskiniai», точный тип берётся из описания или заголовка; «Diskiniai» и «mechaniniai» вместе означают механические дисковые. «Mechaninės», «mechaninė grupė», «mechaninis perjungimas» относятся к переключению, а не к тормозам.
- Размеры рам (с 23.12.2026): таблицы лежат в `src/main/resources/frame-sizes.csv` (модель, источник и примечание у каждой строки), их читает `FrameSizeCatalog`. Ошибка в файле останавливает запуск и называет строку. Добавлены таблицы ещё 18 брендов (Megamo, Triban, White, Ghost, Diamant, Bergamont, KTM, Rose, BMC, CTM, Corratec, Marin, Niner, Rondo, Kellys, BH, Bianchi, Lapierre) и буквенные размеры Trek. У одного размера может быть несколько таблиц (разные модели и годы): FAIL только если отказывают все, при расхождении UNKNOWN. Для BMC, Bianchi, Lapierre и KTM X-Strada это оценка магазина, а не таблица производителя. Обе таблицы Diamant относятся к Nhoma Gen 2, для 137 отдельной таблицы нет. Без таблицы остались Stevens, Bulls, Superior, Fuji, Kona, Gekko, Mondraker, Whyte; GT не включён из-за противоречивых таблиц.
- Заводские тормоза (с 23.12.2026): если продавец не указал тип тормозов, его даёт модель из `src/main/resources/factory-brakes.csv` (`FactoryBrakeCatalog`, `FactoryBrakes`), у каждой строки есть источник. Модель ищется только в заголовке и полях производителя и модели; группа, число передач и год, если они есть в строке, должны быть указаны в объявлении. Гидравлика даёт PASS и вопрос продавцу, механика подчиняется `buyer.mechanical-disc-brakes`. Если продавец пишет, что тормоза заменены, таблица не применяется. Не включены модели, у которых тормоза менялись по годам (Giant Revolt 2, Stevens Gavere, Kross Esker 4.0, Romet Aspre 2, Cube Nuroad One, Scott Speedster Gravel 40), и модели без данных производителя (White GX, Serious Gravix). У Triban GRVL 520 и RC 520 стоят TRP HY/RD (гидравлический калипер с тросом): владелец их принимает, настройка `buyer.cable-hydraulic-disc-brakes`; для них таблица важнее слов продавца, потому что их называют и механикой, и гидравликой.
- Размер буквой без бренда или без таблицы бренда остаётся UNKNOWN (кроме XL и больше, см. выше).
- Проверка подходящих вручную (23.12.2026): из 35 подходящих семь отмечены зря. Исправлено: White Riche не гравел; «nėra galinių stabdžių», гидравлика только спереди, S рядом с 54 см без таблицы бренда и Brompton как производитель дают UNKNOWN. Настоящий бренд последнего (Boardman) виден только на фото, поэтому бот просит фото рамы.
- Прямой руль (23.12.2026): «flatbar», «tiesus vairas» следуют `buyer.flat-handlebar` (сейчас REVIEW). KTM X-Strada 20 и 30 бывает с обоими рулями («Fit» с прямым), без версии задаётся вопрос. Источники: ktm-bikes.at (X-Strada 20 FIT, 30, LFC), bike-magazin.de (X-Strada 30 FIT).
- Проверка отклонённых вручную (23.12.2026): из 58 активных объявлений с подходящей ценой зря отклонены два. Исправлено: другой бренд в поле модели делает марку неясной (Gekko был записан как Canyon); у Ridley две таблицы; «Stabdžiai: Shimano GRX RX400, hidrauliniai» читается как гидравлика; сломанная деталь даёт UNKNOWN (`CONDITION_BROKEN_PART`), а FAIL только если не работает сам велосипед.
- Проверка неясных вручную (23.12.2026): из 54 объявлений ответ был в тексте у 13. Восемь теперь читают правила: модель тормозов (Tektro Spyre и MD-C механические, Tektro HD и GRX гидравлические, но GRX только если сказано о тормозах), тормоза в сравнении («palyginti su hidrauliniais») не учитываются, размеры «57cm-XL», «M (55)», «rekomenduojamas nuo 165-175cm», продажа одной рамы и объявление «Domina…» отклоняются. Ещё пять про несколько велосипедов. Поэтому R9 (LLM) перенесён в «Later» в `ROADMAP.md`.

## 7. Спецификация развития (документ «Bicycle Market Monitor — Development Specification v1.0») — краткое содержание

Главный принцип: LLM извлекает информацию, код принимает решения. Неизвестное не равно плохому. Критичные утверждения подтверждаются evidence. Текст объявления всегда недоверенный ввод. Ошибка AI-провайдера не ломает Collector. Платные API без согласования не добавлять.

Конвейер: Collector, нормализация, предфильтр, LLM-извлечение, валидация схемы, валидация evidence, нормализация данных, движок оценки (hard filters, классификатор компонентов, размер, цена, red flags, scoring), рекомендация, сохранение, Telegram.

Фазы: 0 аудит (сделан), 1 LLM extraction, 2 нормализация и словари (сделана), 3 Evaluation Engine, 4 персистентность и история, 5 Telegram, 6 benchmark и тюнинг (golden dataset 50 объявлений), 7 опционально (анализ фото, рыночные цены по собственной истории, RAG-ассистент, несколько профилей).

Ключевые правила:
- Hard filters возвращают PASS/FAIL/UNKNOWN. Подтверждённые механические и ободные тормоза дают FAIL; 650b даёт warning; размер L без бренда и модели даёт UNKNOWN; размер 54-56 см только приблизительная оценка.
- Статусы рекомендации: RECOMMEND, NEEDS_REVIEW, REJECT. Score, coverage, confidence и risk flags четыре разные величины.
- Веса блоков (сумма 100): цена 25, компоненты 20, рама/покрышки/вес/год 20, состояние/документы 15, бренд/ликвидность 10, продавец 5, логистика 5. Score нормируется по оцениваемым блокам; coverage считается отдельно. Начальные пороги: score не ниже 65 для Telegram, coverage ниже 60% даёт NEEDS_REVIEW; blocking flag или FAIL блокируют рекомендацию независимо от score. Пороги нужно проверить на golden dataset.
- Цена: скидка относительно цены нового `(reference - price) / reference`; более 45% ниже нового сигнал проверки, а не автоматический отказ (для старого велосипеда нормально); справочник референсных цен с датой и источником.
- Red flags: blocking, warning, статусы confirmed/suspected/needs_verification, структура с кодом, severity, evidence, source. Примеры кодов: `PRICE_EXTREMELY_LOW`, `ADVANCE_PAYMENT_REQUEST`, `OFF_PLATFORM_CONTACT`, `STOCK_PHOTOS_ONLY`, `LISTING_CONTRADICTION`, `ACCIDENT_DAMAGE`, `NO_RECEIPT`, `UNKNOWN_BIKE_SIZE`, `LOW_EVIDENCE_COVERAGE`.
- Схема извлечения LLM: поля с `value`, `evidence`, `confidence`, плюс `contradictions`, `missing_fields`, `seller_questions`, `extraction_warnings`.
- Таблицы (логическая модель): `listing_analyses`, `listing_evaluations`, `analysis_flags`, `price_references`, `llm_requests` (история цен уже есть в `price_history`).
- Повторный LLM-запрос только при изменении текста, ID модели, версии промпта или схемы; scoring можно пересчитывать без LLM.
- Telegram: события NEW_MATCH, PRICE_DROP, ANALYSIS_CHANGED, NEEDS_REVIEW; отпечаток уведомления для дедупликации; формат с score, coverage, причинами, неизвестным, рисками, вопросами продавцу.
- Тесты: golden dataset 50 объявлений (10 корректных, 10 неоднозначных, 10 неполных, 5 противоречий, 5 неподходящих, 5 prompt injection, 5 подозрительных); обязательные юнит-тесты из раздела 14.3 спецификации (многие уже покрыты в Phase 2).
- Приоритеты: P0 extraction, validation, защита от injection, hard filters, классификация, scoring, coverage, red flags, тесты; P1 персистентность, цены, Telegram; P2 фото, рыночные цены, RAG; P3 несколько профилей.

Второй документ (параметры оценки): таблицы уровней компонентов Shimano/SRAM, словарь брендов с весами, таблица референсных цен нового (Romet Aspre 2, Cube Nuroad Pro, Scott Speedster Gravel 30, Kross Esker 2.0, Romet Boreas 1; значения собраны к 2026-11-08 и требуют перепроверки), правило размера (диапазон роста из объявления, потом таблица производителя, потом размер в см 54-56, иначе UNKNOWN), литовский словарь ключевых слов, формула оценки, формат сообщения в Telegram, схема извлечения.

## 8. Принятые решения и отступления от спецификации

1. Порядок фаз изменён: сначала Phase 2 (нормализация, словари, предфильтр, регулярочное извлечение), потом Phase 1 (LLM). Причина: работает без сети, хорошо тестируется и экономит бесплатную квоту.
2. Код шага 8 (оценка баллом через Anthropic API) удалён; пользователь его не применял. `AnthropicClient` не используется.
3. Реализация на Java в существующем стеке, без Python и SDK (OpenAI-совместимый `HttpClient`).
4. Структурные поля со страницы объявления (производитель, размер рамы, материал, колёса, тормоза, число передач, вес, состояние) используются как детерминированный вход, и LLM нужна только для остального.
5. OpenCode как LLM-шлюз не используется (это агент с инструментами; при использовании нужен отдельный агент без инструментов и защищённый сервер). Планируется прямой вызов провайдера.
6. Бесплатные модели через OpenRouter (в спецификации).

Замечания к спецификации, которые ещё надо закрыть:
- `PRICE_EXTREMELY_LOW` стоит среди критичных, но скидка более 45% для старых моделей нормальна. Нужна таблица код, severity в конфиге с зависимостью от возраста.
- Coverage ниже 60% даст много NEEDS_REVIEW; нужен отдельный, более строгий порог на события NEEDS_REVIEW в Telegram.
- Дедупликация: текущий ключ (listing, kind, price) расширить отпечатком из раздела 13.4 спецификации; контентные дубли (`DUPLICATE_LISTING`) пока не определяются.
- Год: 2023+ хорошо, 2019 и старше плохо, 2020-2022 нужна плавная шкала.
- Механические тормоза: в первом документе «отсев или штраф», в спецификации FAIL. Принято FAIL.
- Возраст объявления считать как `first_seen` минус возраст по тексту на момент обнаружения.
- Таблица референсных цен устаревает: хранить с датой и источником.

## 9. Оставшаяся разработка (подробности)

Порядок работ и статусы ведутся в `ROADMAP.md`; при расхождении верен он. Ниже только подробности по фазам.

### Сразу (проверка Phase 2)
1. Пользователь: `mvn test`, затем `mvn spring-boot:run "-Dspring-boot.run.arguments=--eval.prefilter-report=true"`. Прислать итог отчёта (общие счётчики, топ причин, примеры FAIL и UNKNOWN, список «бренд группы упомянут, но не распознан»).
2. По отчёту подкрутить словари, регулярки и пороги предфильтра (ложные FAIL важнее ложных PASS: FAIL выбрасывает объявление).
3. Решить, подключать ли предфильтр к `DetailService`, чтобы не читать страницы заведомо неподходящих объявлений и распространить загрузку описаний на другие категории (gravel встречается и в plento, turistiniai, hibridiniai).

### Phase 1: LLM extraction через OpenRouter
- `LlmClient` (интерфейс), `OpenRouterClient` на `HttpClient` (`https://openrouter.ai/api/v1/chat/completions`), `LlmProperties` (модель основная и запасные, лимиты, версии промпта и схемы).
- `QuotaGuard`: дневной счётчик в БД и лимит запросов в минуту; при исчерпании откладывать, а не повторять бесконечно; учёт Retry-After, backoff, таймаут, ограниченные повторы, без параллелизма.
- Типизированная схема извлечения (`value/evidence/confidence`), `ExtractionValidator`: валидный JSON, схема, enum и диапазоны, evidence найден в нормализованном исходном тексте (сравнение без диакритики и регистра); неподтверждённое значение сбрасывается в null или помечается unverified.
- `ExtractionService`: статусы PENDING, IN_PROGRESS, SUCCESS, INVALID_JSON, SCHEMA_VALIDATION_FAILED, EVIDENCE_VALIDATION_FAILED, RATE_LIMITED, PROVIDER_ERROR, TIMEOUT, SKIPPED_BY_PREFILTER. LLM получает только поля, которые правила не смогли определить, и текст без телефонов и email. Без инструментов и без function calling.
- Новый changeset Liquibase (`009-...`): `listing_analyses` (source_text_hash, extracted_json, status, model, prompt_version, schema_version, created_at), `llm_requests` (listing_id, model, provider, prompt_version, schema_version, status, latency_ms, token_usage, error_category, created_at).
- Защита от prompt injection: system prompt с запретом выполнять инструкции из объявления, экранирование угловых скобок, ограничение длины, вывод строго по схеме, повторная проверка результата кодом. Не логировать ключ API и персональные данные. Ключ в `.env` (`OPENROUTER_API_KEY`).
- Перед стартом проверить актуальные условия OpenRouter и ID моделей (см. раздел 10).

### Phase 3: Evaluation Engine (чистый код, без LLM)
Size Evaluator (порядок: диапазон роста объявления, таблица производителя, размер в см 54-56, L без данных даёт UNKNOWN), Price Evaluator (референсы, скидка с учётом возраста), Condition/Seller/Logistics Evaluators (расстояние от Вильнюса: статическая таблица литовских городов), Frame/Geometry Evaluator (вилка, вес, год по плавной шкале, ширина установленных покрышек не равна клиренсу), Red Flag Detector (структура flag из спецификации), Scoring Engine (веса, нормализация по оцениваемым блокам, coverage), Recommendation Engine (RECOMMEND/NEEDS_REVIEW/REJECT, reason-коды). Конфиг: профиль, пороги, веса, справочники.

### Phase 4: персистентность
`listing_evaluations`, `analysis_flags`, `price_references`, версии конфигурации и промптов, хэш исходного текста, пересчёт scoring без LLM, исключение PII из аналитических таблиц.

### Phase 5: Telegram
Расширить существующий notifier (не создавать второй): score, coverage, разбивка, скидка к новому, красные флаги, неизвестное, вопросы продавцу, фото (`sendPhoto`), события NEW_MATCH / PRICE_DROP / ANALYSIS_CHANGED / NEEDS_REVIEW, отпечаток уведомления.

### Phase 6: benchmark и тюнинг
Golden dataset из 50 объявлений (реальные тексты без персональных данных; ожидаемый JSON готовится вручную), сравнение 2-3 бесплатных моделей, метрики из раздела 14.2 спецификации, prompt injection тесты, настройка порогов, фиксация версий модели и промпта.

### MCP (учебная часть, неделя про MCP в Rocket Software academy)
- **Сервер сделан 31.12.2026 (R11, шаг 1)** внутри приложения, пакет `mcp`, спецификация MCP 2026-07-28, только чтение; заметки владельца не передаются. Описание: `PROJECT_OVERVIEW.md`, "MCP server". Клиент (`bike-agent`) не сделан. Ниже исходный план.
- `bike-mcp-server` (Java): tools `search_listings`, `get_listing`, `price_history`, `similar_listings`, `top_deals`; resource `criteria://current` и `listing://{id}`; prompt `review_new_listings`; пользователь БД только на чтение, без инструмента произвольного SQL, транспорт stdio, затем Streamable HTTP с авторизацией.
- `bike-agent` (Java): собственный MCP-клиент: `initialize`, `tools/list`, перевод схем инструментов для API модели, цикл tool use (`tool_use` → `tools/call` → `tool_result`), лимит итераций, логирование вызовов, обработка ошибок, чтение resource с критериями.
- Описания продавцов остаются недоверенным текстом (prompt injection); оценка и извлечение выполняются отдельной задачей без инструментов, агент и сервер только читают готовые результаты. Любые записи через MCP только узкие (`save_note`) с ручным подтверждением.
- Точные артефакты Java MCP SDK или Spring AI MCP сверять с материалами академии и актуальной документацией.

### Phase 7 (опционально, после стабилизации)
Анализ фото, рыночная аналитика по собственной истории (с размером выборки и датой), RAG-ассистент (фильтры делает SQL, LLM только формулирует ответ), несколько профилей покупателя.

## 10. Открытые решения и проверки

1. OpenRouter: по проверенным источникам (2026-11-09) бесплатные модели дают до 20 запросов в минуту и 50 запросов в день без пополнения, около 1000 в день после разовой покупки кредитов от 10 долларов; список бесплатных моделей меняется. Покупка кредитов это платное действие и требует решения владельца. Без неё 50 запросов в день не покрывают накопившиеся объявления, поэтому предфильтр и регулярки критичны.
2. ID моделей из спецификации (`google/gemma-4-26b-a4b-it:free`, `google/gemma-4-31b-it:free`, `dots-studio/dots-3-note-preview:free`) НЕ проверены. Перед Phase 1 запросить список моделей OpenRouter и проверить `:free` и поддержку structured outputs; не использовать псевдоним `openrouter/free` как единственную модель; сохранять точный ID каждого запроса.
3. Производные данные продавца (`seller_type`, группа возраста аккаунта, «много объявлений»): разрешить ли их извлекать из блока продавца (без имени, телефона, ID, точных значений). Сейчас блок не читается.
4. Для каких категорий загружать описания (сейчас только gravel) и подключать ли для этого предфильтр.
5. Порог NEEDS_REVIEW в Telegram, пороги score и coverage (стартовые 65 и 60%).
6. Источник и обновление таблицы референсных цен нового.
7. Как собирать golden dataset (разметка вручную из реальных объявлений).
8. Срок реализации MCP-части относительно основного конвейера.

## 11. Известные риски и подводные камни

- Вёрстка Skelbiu может измениться. Признаки: резкое падение числа найденных объявлений, предупреждения «Not a listing page», рост `failed` в `crawl_run`.
- Первый полный обход всех 12 категорий занимает порядка полутора часов (около 700 страниц по 8 секунд). Новые категории дают при первом обходе много «новых» объявлений, поэтому не добавлять их в `telegram.categories`, пока обход не завершится.
- Бот присылает только свежие объявления (окно `max-age`); большое значение даёт поток старых.
- Размеры букв (L, XL) у брендов не сопоставимы. Не принимать их за надёжный признак посадки.
- Evidence и значения от LLM нельзя считать подтверждёнными фактами: это заявления продавца.
- В среде ассистента нет доступа ни к Skelbiu.lt, ни к Maven Central: код проверяется только компиляцией и тестами на JDK, а работа с реальным сайтом и базой проверяется пользователем.

## 12. Что загрузить в новую сессию

1. Этот документ.
2. Архив `bike-monitor-phase2.zip` (или актуальный репозиторий проекта).
3. Документ «Параметры оценки объявлений о гравийных велосипедах» (правила, таблицы, словари).
4. Документ «Bicycle Market Monitor — Development Specification v1.0».

## 13. С чего начать новую сессию

1. Попросить ассистента прочитать этот документ и спецификацию, а не начинать писать код сразу (в спецификации требуется сначала аудит; аудит в разделе 5 этого документа уже сделан, его можно сверить с репозиторием).
2. Получить от пользователя результаты `mvn test` и отчёта предфильтра (раздел 9, пункт «Сразу»).
3. Исправить найденные проблемы Phase 2.
4. До Phase 1 подтвердить решения 1 и 2 из раздела 10 и проверить актуальные условия OpenRouter.
5. Дальше по плану: Phase 1, Phase 3, Phase 4, Phase 5, Phase 6; MCP-сервер и клиент в учебную неделю.

## 14. Соглашения для ассистента

- Отвечать по-русски, кратко, по существу.
- Не больше одного вопроса за сообщение.
- Явно отделять проверенное от непроверенного (что скомпилировано и протестировано, что нет).
- Не просить и не принимать токены, ключи и пароли; секреты только в `.env`.
- Не открывать Skelbiu.lt и не обходить защиту; данные о вёрстке запрашивать у пользователя.
- Не переписывать работающий Collector и не создавать второй Telegram-notifier без необходимости; изменения минимальные, с привязкой к реальным файлам.
- Бизнес-правила только в обычном коде; LLM только извлекает данные.

## 15. Полезные команды

```powershell
docker compose up -d --build   # база и приложение
docker compose logs -f app
docker compose stop app        # перед запуском через mvn
mvn test
mvn spring-boot:run
mvn spring-boot:run "-Dspring-boot.run.arguments=--crawl.full-on-startup=true"
mvn spring-boot:run "-Dspring-boot.run.arguments=--telegram.send-test=true"
mvn spring-boot:run "-Dspring-boot.run.arguments=--eval.prefilter-report=true"
```

```sql
SELECT id, mode, category, pages, parsed, new_count, removed_count, status FROM crawl_run ORDER BY id DESC LIMIT 10;
SELECT category, status, count(*) FROM listing GROUP BY category, status ORDER BY 1, 2;
SELECT count(*) FILTER (WHERE details_fetched_at IS NOT NULL) AS done,
       count(*) FILTER (WHERE details_attempts > 0 AND details_fetched_at IS NULL) AS failed
FROM listing WHERE category = 'gravel-krosiniai-dviraciai';
SELECT kind, count(*) FROM notification GROUP BY kind;
```

## 16. Структура проекта

```
bike-monitor/
  pom.xml, docker-compose.yml, .gitignore, .env.example
  frontend/ (React-страница, сборка в frontend/dist)
  src/main/resources/application.properties
  src/main/resources/db/changelog/ (db.changelog-master.yaml, changes/001..006)
  src/main/java/dev/bikemonitor/
    BikeMonitorApplication
    crawl/    (CrawlService, CrawlScheduler, CrawlLock, CrawlProperties, StartupSweep, DetailService)
    skelbiu/  (SkelbiuClient, SkelbiuParser, SkelbiuDetailParser, PageGoneException, BlockedException)
    listing/  (Listing, ListingDetails, ListingRepository)
    telegram/ (TelegramClient, TelegramProperties, TelegramTestRunner)
    alert/    (AlertService, AlertRules, AlertRepository, AlertMessage, AlertScheduler)
    eval/
      text/      (TextNormalizer, NormalizedText, KeywordRule, Keywords)
      component/ (ComponentClassifier, GroupsetInfo, DrivetrainParser, Drivetrain,
                  BrandCatalog, Brand, BrandTier, ModelCatalog)
      attribute/ (AttributeExtractor, BikeAttributes, BikeAttributesExtractor, ListingInput,
                  Fact, Source, Confidence, Contradiction, HeightRange,
                  BikeType, BrakeType, WheelSize, Material, Condition, Signal, SignalType)
      prefilter/ (PreFilter, PreFilterResult, CheckStatus, BuyerProfile, BuyerProperties,
                  EvalConfig, EvalRepository, PreFilterReport)
  src/test/java/dev/bikemonitor/
    skelbiu/  (SkelbiuParserTest, SkelbiuDetailParserTest)
    alert/    (AlertRulesTest)
    eval/
      text/      (TextNormalizerTest, KeywordRuleTest)
      component/ (ComponentClassifierTest)
      attribute/ (AttributeExtractorTest, BikeAttributesExtractorTest)
      prefilter/ (PreFilterTest)
```
