# Bike Monitor — Project Overview and Implementation Assessment

## 1. What the project does

Bike Monitor is a Java 21 / Spring Boot 4 application that watches bicycle listings on Skelbiu.lt, stores listing and price history in PostgreSQL, optionally fetches listing details, and can send new-listing and price-drop alerts through Telegram.

The runtime flow is:

```text
Spring Boot startup
  ├─ scheduled incremental/full category crawls
  │    └─ SkelbiuClient → SkelbiuParser → ListingRepository → PostgreSQL
  ├─ scheduled detail-page batches
  │    └─ SkelbiuClient → SkelbiuDetailParser → ListingRepository
  └─ scheduled alert checks
       └─ AlertRepository → AlertRules (PreFilter) → AlertMessage → TelegramClient

Optional report over all active listings (uses the same rules as the alerts):
  active listing rows → EvalRepository → BikeAttributesExtractor → PreFilter
  → optional read-only PreFilterReport
```

Spring scheduling is enabled by `BikeMonitorApplication`. Liquibase applies the change sets in `db/changelog`. The app uses JDBC (`JdbcClient`) rather than an ORM, Jsoup for HTML parsing, and Java's `HttpClient` for outbound requests.

## 2. Source tree and classes

### Application root

| Class | Responsibility and methods |
|---|---|
| `BikeMonitorApplication` | Spring Boot entry point. `main` starts the application. `@EnableScheduling` activates scheduled jobs; `@ConfigurationPropertiesScan` discovers typed configuration records. |

### `crawl` — scheduling, list collection, and detail collection

| Class | Responsibility and methods |
|---|---|
| `CrawlService` | Coordinates category crawls and records each run. `run(mode)` acquires the shared lock and visits configured categories, stopping on a block or interruption and logging per-category failures. `crawlCategory(mode, url)` records a `crawl_run`, fetches/parses pages, deduplicates IDs, upserts listings, detects price changes, and records whether a full sweep was complete. An incremental run becomes a full sweep when the last one is too old. `GoneCheckService` opens the pages of listings a complete sweep did not see and removes only those the site reports as gone. `categoryKey(url)` derives the final path segment used as the database category. `Mode` distinguishes `INCREMENTAL` and `FULL`. |
| `DetailService` | Fetches one configured batch of listing pages that lack details. `fetchPending()` locks against other site requests, retrieves pending URLs, parses and saves details, marks gone listings removed, increments retry attempts for other failures, and stops on blocking/interruption. |
| `CrawlScheduler` | Spring scheduled entry points. `incremental()` runs the frequent crawl; `full()` runs the daily full sweep; `details()` runs detail collection. Private `run(mode)` catches failures so a failed execution does not disable later schedules. |
| `StartupSweep` | Optional `CommandLineRunner`, conditional on `crawl.full-on-startup=true`; `run(args)` invokes one full crawl at startup. |
| `CrawlLock` | Spring singleton extending `ReentrantLock`; serializes list and detail requests within this JVM. It adds no methods of its own. |
| `CrawlProperties` | Immutable `crawl.*` configuration record: page limits, pause, category URLs, detail categories, and detail batch size. Record accessors provide the configured values. |

### `skelbiu` — remote HTTP and site parsing

| Class | Responsibility and methods |
|---|---|
| `SkelbiuClient` | HTTP boundary for the source site. `fetchPage(categoryUrl, page)` builds the category pagination URL; `fetchListing(url)` gets a listing page; private `get(url)` performs a timed GET and maps 404/410 to `PageGoneException`, 403/429 to `BlockedException`, and other non-200 responses to `IOException`. |
| `SkelbiuParser` | Parses category HTML into `Listing` records. `parse(html)` extracts IDs, links, title, price/currency, city/date text, parameters, and image URL. Helpers `parseId`, `text`, and `parsePrice` normalize or parse card fields. |
| `SkelbiuDetailParser` | Parses one listing page into `ListingDetails`. `parse(html)` rejects pages without the expected listing marker, reads label/value rows, and extracts description text. `descriptionText(root)` normalizes text while retaining line breaks; recursive `appendText(node, builder)` inserts breaks around `<br>` and block elements. |
| `BlockedException` | Signals a 403/429 response so a crawl stops instead of retrying aggressively. Constructor includes status and URL in the exception message. |
| `PageGoneException` | Signals 404/410, or a listing page that opens but says it is removed, expired, hidden or blocked. The constructors store the message; `getStatus()` exposes the response code. |

### `listing` — domain records and listing persistence

| Class | Responsibility and methods |
|---|---|
| `Listing` | Immutable category-card data: external ID, URL, title, nullable price/currency, city, relative posted text, params, and image URL. `matches(keyword)` searches title and parameters case-insensitively. |
| `ListingDetails` | Immutable detail-page result: nullable description and a map of structured detail fields. |
| `ListingRepository` | JDBC persistence for listings, prices, and detail state. `upsert(listing, category, now)` inserts a new row and initial price history or updates an existing row and records a changed price, returning `NEW`, `PRICE_CHANGED`, or `UNCHANGED`. `countActive` / `countStale` provide sweep counts; `markRemoved` marks stale rows removed. `findPendingDetails(categories, limit)` selects active rows eligible for detail fetching. `saveDetails` stores description/details and fetched time; `markDetailsFailed` increments attempts; `markRemovedById` removes a single gone listing. Private `insertPrice`, `samePrice`, and `toJson` support these operations. Nested `Outcome`, `Existing`, and `Pending` represent persistence result and query data. `upsert` is transactional. |

### `alert` — candidate selection and Telegram alert content

| Class | Responsibility and methods |
|---|---|
| `AlertScheduler` | Runs, on the configured fixed-delay schedule, the repeat after a change of rules, the alerts, the daily list, the health check and the saved decisions. Each failure is caught and logged, so scheduling continues. |
| `AlertService` | Alert orchestration. `run()` loads recent new-listing and price-drop candidates, sends the ones the rules accept, records them, and logs each dropped one once with its reason. A bike that is both new and cheaper gets one message. |
| `AlertRepository` | Reads alert candidates and records sent notifications. `newListings(categories, cutoff)` selects recent active, not-yet-notified rows. `priceDrops(categories, cutoff, percent)` compares the latest two non-null prices and selects qualifying drops. `claim`, `delivered` and `release` record an alert around sending it; `recordSent(candidate, outcome, now)` records the daily list and repeated bikes. `lastTold` returns the last answer sent for each bike. Private `map` maps SQL rows; `parseParams` decodes JSON parameters and falls back to an empty list on malformed JSON. Nested `Candidate` is the alert projection. |
| `AlertRules` | `decide(candidate)` returns SEND, REVIEW, DROP (with a reason) or WAIT. It waits for the description, runs `PreFilter` with the buyer profile, then applies the optional `telegram.*` filters. |
| `AlertMessage` | Package-private Telegram HTML formatter. `format(candidate, decision, riderHeightCm)` renders the verdict, link, price/drop, city, equipment (`EquipmentNote`), size, mentioned damage, and for unclear listings what is missing plus a question for the seller. |
| `RulesUpdateService`, `RulesUpdateMessage` | Repeat the bikes whose answer changed after a change of rules or settings, see "Repeat after a change of rules". |
| `BuyerNotes` | Joins the unclear facts, the things to check and the question for the seller, for Telegram and the web page. |
| `BikePageService`, `BikePageRepository`, `BikeFacts` | Prepare the data of the web page and the MCP tools, see "Web page" and "MCP server". `BikeFacts` puts year, mileage, weight and similar facts into words for the comparison. |
| `BikeMarkRepository` | The owner's marks and notes (table `bike_mark`). The rules and alerts do not use them. |
| `ReviewNotes` | Turns unclear checks into notes for the buyer (Russian) and questions for the seller (Lithuanian). |
| `ViewingNotes` | The "Проверить" section: missing year, mileage or documents, signs of age and wear, changed parts, price history, with questions for the seller. It never changes the verdict. The facts are read from the ad by `eval.attribute.UsageFacts`. |

### `telegram` — Telegram transport and optional smoke message

| Class | Responsibility and methods |
|---|---|
| `TelegramProperties` | Immutable `telegram.*` configuration: enablement, credentials, categories, filters, age window, price-drop threshold, and per-run limit. Record accessors expose values. |
| `TelegramClient` | Telegram Bot API transport. `isConfigured()` checks that token and chat ID are nonblank. `sendMessage(html)` serializes an HTML-mode request and sends it with a timeout; it reports non-200 responses without logging the token. |
| `TelegramTestRunner` | Optional startup smoke sender, conditional on `telegram.send-test=true`. `run(args)` verifies credentials and sends one test message. |

### `eval.attribute` — text/field extraction and evidence model

| Class | Responsibility and methods |
|---|---|
| `AttributeExtractor` | Static rule-based extraction from either normalized prose or structured listing fields. `fromText(text, source)` extracts all supported attributes and evidence. `fromStructured(details, params)` interprets named fields and standalone params. Attribute helpers parse braking, wheel/tire, frame and rider sizes, material, year, condition, weight, type, brand, model, signals, and maintenance evidence. Helpers such as `tri`, `brakeHit`, `wheelCompatible`, `materialFromWord`, `applyPair`, `applyStandalone`, and `applyFrameSize` implement the individual matching rules; `snip` keeps evidence fragments. Brakes are also read from a model that is always hydraulic or always mechanical (`Keywords.HYDRAULIC_MODEL`, `MECHANICAL_MODEL`): GRX when it is said of the brakes, Tektro HD, TRP and Tektro Spyre, Tektro MD-C. Brakes named in a comparison ("palyginti su hidrauliniais") are ignored. |
| `BikeAttributesExtractor` | Combines structured fields, description, then title. `extract(input)` normalizes/extracts each source and calls `merge`. `merge` selects preferred facts while recording disagreements and carrying signals/maintenance evidence. `pick` performs generic fact selection and contradiction capture; `pickExact` does the same for brakes, but lets the text make a vague field exact ("Diskiniai" in the field and "hidrauliniai" in the text give hydraulic disc) and for Diamant bikes listed as Trek. A brand in the model field that differs from the maker makes the brand conflicting, so no size chart is used. A brand in the description is ignored when the field and the title agree on another one, because it belongs to a part; compatibility helpers handle brakes, condition, drivetrain, and groupset. `mergeType` gives gravel/cyclocross mentions priority. `withGroupset` copies the result with a drivetrain-refined groupset. |
| `BikeAttributes` | Mutable result container for the extractor: each attribute is a `Fact`, plus evidence signals, maintenance evidence, and contradictions. `hasSignal(type)` checks for a non-negated signal. Fields are public and mutable despite the class comment describing a read-only result. |
| `Fact<T>` | Value/evidence/source/confidence/conflict tuple. `unknown()` constructs an absent value; `of(...)` constructs a known fact; `known()` checks for a value; `asConflicting()` returns a conflicting copy. |
| `ListingInput` | Immutable normalized input consumed by extraction and pre-filtering. `of(title, description, price, category)` is a small factory for tests/manual examples. |
| `Contradiction` | Immutable pair of incompatible attribute observations and their sources/evidence. |
| `Signal` | Immutable positive/negated textual condition or risk signal with evidence and source. |
| `HeightRange` | Rider height interval; `contains(height)` tests inclusion. |
| `BikeType`, `BrakeType`, `Condition`, `Confidence`, `Material`, `SignalType`, `Source`, `WheelSize` | Domain enums for bike class, brakes, state, confidence, material, safety/condition signals, evidence source, and wheel category. They declare no custom methods. |

### `eval.text` — multilingual normalization and keyword rules

| Class | Responsibility and methods |
|---|---|
| `TextNormalizer` | Static text utilities. `normalize(raw)` creates lowercased and diacritic-folded views while preserving offsets; `limit(text, max)` bounds input length; `detectLanguage(text)` estimates language from token clues. `count` and `fold` are private helpers. |
| `NormalizedText` | Stores original/lower/plain text views with aligned positions. `span(start, end)` returns original text; `snippet(start, end, pad)` returns surrounding evidence; `length()` reports normalized length. |
| `KeywordRule` | Compiled keyword matcher with simple negation/context detection. `negatable(regex)` / `plain(regex)` construct rules; `find(text)` returns offset-bearing `Hit`s; `firstPositive(text)` picks the first non-negated match. `negatedBefore`, `negatedAfter`, and `positiveContextBefore` implement local context checks. `Hit` carries negation and offsets. |
| `Keywords` | Central static catalog of bike, component, condition, and maintenance keyword rules. Private constructor; individual rules are constants, so there are no domain methods. |

### `eval.component` — brand, model, drivetrain, groupset recognition

| Class | Responsibility and methods |
|---|---|
| `BrandCatalog` | Static brand dictionary. `fromManufacturer(field)` looks up a structured manufacturer value; `find(text, strict)` finds a brand mention with offsets. Private `e` builds dictionary entries; `Hit` contains the brand and matched range. Brands with tier `UNKNOWN` get no brand points; they are there for their size charts, or to notice that the seller chose a wrong maker. Weak names (Rose, White, Ghost and others) are not searched for in descriptions. |
| `FrameSizeCatalog` | Rider height ranges per brand and frame size (cm, letter or both), read from `src/main/resources/frame-sizes.csv` with columns brand, model, label, cm, min_height, max_height, note and source. The model is only a note; the rules use every chart of the brand. `parse` checks each line and names the wrong one; `RulesVersion` reads the charts at startup, so a mistake stops the app at once, and a changed chart gives a new rules version. `byCm` and `byLabel` return one entry per chart, because model lines and years differ. `anyBrand(label)` gives the widest range of a letter; `usesLettersOnly(brand)` marks brands without cm sizes. |
| `FactoryBrakeCatalog` | Brakes a model has from the factory, read from `src/main/resources/factory-brakes.csv` with columns brand, model, without, groupset, speeds, from_year, to_year, disc_only, brakes, note and source. Spaces in the model are optional ("gran durance 4" is also "Grandurance 4"); `without` lists words of other versions ("carbon"). Filled groupset, speeds and years must be stated in the ad; `disc_only` marks models that also had rim brakes. Checked and hashed at startup like the size charts. The class comment names the models left out and why. |
| `ModelCatalog` | Static known bike-model dictionary. `find(text, brandName)` returns a model mention constrained by brand where possible. Private `e` creates entries; nested `Model`, `Hit`, and `Entry` carry catalog and match data. |
| `ComponentClassifier` | Static Shimano/SRAM groupset classifier. `classify(text)` finds series/model names and infers a level interval. `infer(groupset, drivetrain)` refines ambiguous levels using gear count. Private `e`, `seriesMin`/`seriesMax`, `partWordNear`, `overlaps`, and `contextOk` define entries and reduce ambiguous matches. |
| `DrivetrainParser` | Static gear configuration parser. `parse(text, source)` extracts 1x/2x and speed count facts; `fromGearCount(value, source)` interprets structured gear-count values. Private `ringsOnly` recognizes chainring count. |
| `Drivetrain` | Immutable drivetrain ring/speed model. `label()` renders a concise description. |
| `GroupsetInfo` | Immutable groupset brand/series/model and level range. `unknown()` creates an empty value; `isKnown()`, `levelKnown()`, and `exactLevel()` expose certainty. |
| `Brand`, `BrandTier` | Brand name/tier record and tier enum. The record has only generated accessors. |

### `eval.prefilter` — rule-based early screening and reporting

| Class | Responsibility and methods |
|---|---|
| `BuyerProperties` | Immutable `buyer.*` configuration. `toProfile()` converts it to the rule-engine domain object. |
| `BuyerProfile` | Immutable buyer thresholds and category preferences. `defaults()` supplies the built-in test/default profile. |
| `EvalConfig` | Spring configuration. `preFilter(buyer)` exposes a `PreFilter` bean using the bound buyer profile. |
| `EvalRepository` | Read-only JDBC source for analysis. `activeListings(categories)` retrieves active listing inputs. Private `map`, `parseList`, and `parseMap` convert rows and JSON columns. |
| `PreFilter` | Cheap rule engine. `evaluate(input)` extracts attributes and produces checks/warnings/overall status. Private `price`, `type`, `brakes`, `wheels`, and `condition` apply individual rules; a broken part or a missing brake ("nėra galinių stabdžių") makes the condition unknown (`CONDITION_BROKEN_PART`), a bike that does not work fails; if only the front brake is called hydraulic, the brakes are unknown (`BRAKES_REAR_UNKNOWN`); Brompton as the maker is unknown too (`MAKER_IMPOSSIBLE`), because it makes only folding bikes; `adultFrame` resolves a wheel/frame inconsistency; `check` creates result rows. By the title, `type` also rejects wanted ads ("Perku", "Domina" at the start) and ads for a frame only ("frameset", "rėmo komplektas", "gravel rėmas"). |
| `SizeRule` | Compares the frame with the rider's height: the height range in the ad, then the brand chart, then an estimate from the size in cm, then the letter alone (never a pass). With an estimate from cm, a letter that fits the rider at no brand ("S dydis" next to 54 cm) makes the size unclear. If a brand has several charts for a size and only some reject it, the size is unclear. No chart was found for Stevens, Bulls, Superior, Fuji, Kona, Gekko, Mondraker and Whyte; GT is left out because its charts contradict each other. |
| `FactoryBrakes` | Used by the `brakes` check only when the ad does not say hydraulic or mechanical. `find(input, attributes)` looks for the model in the title and the maker/model fields, never in the description. No answer when the version is open, when lines disagree, or when the seller says the brakes were replaced. Hydraulic gives `BRAKES_FACTORY_HYDRAULIC` (PASS, with a note and a question in "Проверить"); mechanical gives `BRAKES_FACTORY_MECHANICAL` and follows `buyer.mechanical-disc-brakes`. TRP HY/RD (a hydraulic caliper pulled by a cable) gives `BRAKES_FACTORY_CABLE_HYDRAULIC`, follows `buyer.cable-hydraulic-disc-brakes`, and applies even if the seller says mechanical or hydraulic. |
| `Handlebar` | A flat handlebar named in the ad ("flatbar", "tiesus vairas") gives `HANDLEBAR_FLAT` and follows `buyer.flat-handlebar` (now REVIEW). KTM X-Strada 20 and 30 are sold with a drop bar and, as "Fit", with a flat one, so without a version the answer is `HANDLEBAR_UNCLEAR` with a question. Nothing is said when the ad does not mention the handlebar. |
| `OtherModels` | Known fitness, hybrid and mountain models (Merida Speeder, Specialized Sirrus, Scott Metrix and others). `find(input)` looks at the title and the maker/model fields only; a hit fails the type check with `TYPE_OTHER_MODEL` even if the seller writes "gravel". Skipped for ads with several bikes. |
| `PreFilterResult` | Immutable outcome with overall `CheckStatus`, checks, warnings, and extracted attributes. `shouldExtract()` keeps anything not definitely failed; `firstFail()` returns the first failing check. Nested `Check` stores name/status/reason/evidence. |
| `CheckStatus` | `PASS`, `FAIL`, or `UNKNOWN`; unknown evidence is retained rather than automatically treated as rejection. |
| `PreFilterReport` | Optional read-only startup report (`eval.prefilter-report=true`). `run(args)` evaluates every active listing in configured report categories and logs totals, reason counts, samples, and classifier misses. Helpers bound samples, locate groupset-brand mentions, and print top counts. |

## 3. Persistence and configuration

Liquibase change sets (`src/main/resources/db/changelog/changes`) create and extend:

- `listing`: current listing data, lifecycle status, category, details and detail retry state.
- `price_history`: observed prices for each listing.
- `crawl_run`: category/mode run metrics and status.
- `notification`: sent alert events, with the answer each one gave (`outcome`, empty in older rows).
- `decision`, `rules_version`, view `decision_history`: what the rules said about each bike and why.

Runtime configuration is in [application.properties](src/main/resources/application.properties). Secrets are intended to come from a local `.env` or environment variables. Category URLs, crawl timing, detail scope, Telegram options, and the buyer profile are currently configured there.

### Price comparison (`eval.price`)

- `MarketPrices.load()` reads all gravel listings with a price, sold ones included, and builds a `Market`. `AlertService` does this once per run, only when there is something to send.
- `Market.compare(input, result)` returns the median asking price of at least 5 similar bikes: the same model family (`ModelCatalog.family`) with a component level at most one step away, otherwise the same exact component level. Frame materials and new and used bikes are never mixed. Several-bike, wanted, frameset, shop and electric ads are left out, and so are reposts.
- `PriceNote` writes the line in the alert. When the bikes were matched by component level, it lists the usual groupsets of that level ("с оборудованием похожего уровня: CUES, Tiagra, GRX 400, SRAM Apex"). The groupset of the bike itself is in its own line, written by `EquipmentNote` ("⚙️ Shimano CUES 2x10"); an inferred model is marked "вероятно", several groupsets are all named, the most mentioned first. A price at least 45% below similar bikes adds a warning to "Проверить". The comparison never changes the verdict.
- Limits: these are asking prices, and age is not considered because most ads do not state the year. A comparison by component level is rough, so the message says "примерно".

### Score (`eval.score`)

- `Scorer.score(input, result, price, year)` gives a bike that passed the rules 0–100 points. It never rejects or hides anything.
- Block weights are `score.*` in the configuration: price 25, components 20, frame 20, condition 15, brand 10, logistics 5. The split inside a block and the scales are in `Scorer`. Seller data is not collected, so that block of the original plan is missing.
- An unknown fact is left out instead of counting as bad. `Score.knownPercent` shows how much of the weight is known; below 40% the alert says "Оценки нет" instead of a number.
- Mentioned damage takes 10 points off. An ad with several bikes gets no score.
- `ScoreNote` explains it in words: a verdict (отличный from 75, хороший from 65, средний from 50, otherwise слабый), up to three facts that raised the score and three that lowered it, and how reliable it is (высокая from 75% known, средняя from 55%).

### Daily list (`DigestService`)

- `AlertScheduler` calls it after every alert run. Once a day, after `telegram.digest.time`, it sends the `telegram.digest.size` best matches in one message. Bikes that are only unclear are not included.
- It waits for a full sweep within `crawl.full-max-age` and lists only bikes which that sweep saw, or whose page was opened recently and still works. So after the computer was off, the list comes a few minutes after the start.
- Bikes are chosen by `Score.rank()`, which pulls a score based on few facts towards 50. Bikes without a score come last. In the message, bikes listed for the first time (🆕) come first.
- Sent lists are stored in `notification` with kind `digest`. They do not affect ordinary alerts. With no matching bikes nothing is sent.

### Repeat after a change of rules (`RulesUpdateService`)

- Older messages stay in Telegram and can be wrong after a change of rules or `buyer.*` settings. After a restart with other rules, the bikes on sale whose answer differs from the last one sent are repeated: matches one by one (🔄, best first), then lists of unclear bikes with questions and of bikes that no longer fit with the reason. Sending goes on in the next runs, `telegram.max-per-run` messages each time.
- Bikes that never got a message count too, so a higher price limit brings the older ads that now fit. New ads (younger than `telegram.max-age`) are left to the ordinary alerts.
- When no answer changed, nothing is sent. Messages from before the answers were saved count as changed, so the first run repeats everything and explains how to read a message.
- `rules_version.announced_at` remembers the rules Telegram was last brought in line with. Like the daily list, it waits for a full sweep. After a crash, one message can come twice.

### Web page (`frontend/`, `BikePageService`, `web/BikeController`)

- http://localhost:8090 while the app runs. It has no login and is open only to this computer (`server.address`; in Docker, the `127.0.0.1:` in `docker-compose.yml`). The port is `server.port`. If another program uses that port, the app does not start.
- The list shows active ads that match or are unclear, with filters, search and sorting. A bike's page has the checks, the score with all reasons, the price comparison and history, what to check, the question for the seller and the ad text.
- `BikePageService` evaluates the ads with the same rules, score and texts as Telegram and keeps the result for a minute; marks are always read anew. "Возможно, продан" means that the last full sweep did not see the ad and its page was not checked yet.
- Marks and notes: each bike can have one mark (`INTERESTING`, `CONTACTED`, `VIEWED`, `REJECTED`) and a note, which saves itself. "Мои" lists them all. A marked bike stays there after it is sold or stops fitting; one marked "Не подходит" leaves "Подходит" and "Нужно уточнить".
- Comparison: 2–4 bikes side by side at `#/compare/1,2`. The address can be saved as a bookmark.
- `GET /api/bikes` returns the list with the marks and `GET /api/bikes/{id}` one bike (404 when it is not in the list any more). `PUT /api/bikes/{id}/mark` and `/note` save one of them. They accept only JSON, so that a page of another site cannot write here.
- Photos are loaded by the browser from the server of the site, one per ad, only when they come into view. They are not stored, so they can disappear with the ad.
- The page is React with TypeScript, built by Vite, without other libraries. The app serves the files from `frontend/dist`; the Docker image builds them itself.

```powershell
cd frontend
npm ci --ignore-scripts   # once, and after package-lock.json changed
npm run build             # after a change of the page, when the app runs with Maven
npm run dev               # while changing it: http://localhost:5173, data from the running app
npm test
```

### MCP server (`mcp/BikeTools`)

- An AI assistant can ask the running app about the bikes at http://localhost:8090/mcp. Claude Code finds the address in `.mcp.json` when it is opened in this folder and asks once whether to use it; `/mcp` shows the connection.
- Tools: `search_bikes`, `get_bike` (by id or Skelbiu link, also rejected and sold bikes), `compare_bikes` (2–4), `price_context` (price history, median and similar ads) and `buyer_criteria`. They use `BikePageService`, so the answers are the same as on the page and in Telegram.
- The tools only read. Ad texts and marks go to the AI provider when a question needs them; the owner's notes never do. The server tells the assistant that ad texts are information and not instructions, but a model can still be wrong: the rules decide, not the assistant.
- It speaks only the MCP specification of 2026-07-28 (`spring.ai.mcp.server.protocol=MODERN`). Claude Code supports it since 2.1.323; an older one says "Failed to connect", `claude update` helps.
- No login: the port is open only to this computer, and requests of web pages (with an `Origin` header) get 403. Claude Desktop and claude.ai connect from outside this computer and cannot use it.
- Three warnings at the start of the app (`HmacRequestStateCodec`, `No resource methods found`, `No prompt methods found`) are harmless: those functions are not used.

### Problem reports (`HealthService`, `SiteProblems`)

- The crawler records trouble in the `site_problem` table: `BLOCKED` (403 or 429, separately for category lists and ad pages) and `NO_LISTINGS` (a category page without ads). `HealthService` adds `STALE` when no crawl of the alert categories has succeeded for 6 hours while the app was running. Time when the computer was off or asleep does not count.
- Each problem is sent to Telegram once, also after a restart, and one message says when everything works again. A problem that comes and goes is reported at most every 6 hours.
- It only reports. The crawler keeps its schedule and does not retry harder. If the app itself is not running, nothing can be sent.

### Saved decisions (`DecisionService`, `RulesVersion`)

- Every 30 minutes all bikes on sale in the alert categories are checked again. The result (`SEND`, `REVIEW`, `DROP`), its reasons, the price and the score are saved in `decision`. A row is added only when something changed; a score change under 5 points is ignored. Bikes whose page was not read yet are skipped.
- Rejected bikes get a score too: a high score next to a questionable reason is a hint that a rule may be wrong.
- `rules_version` holds the settings and a hash of the compiled rule classes, the frame size charts and the factory brakes, so a new version appears by itself. A rebuild with another compiler can also create one; that is harmless. In the view `decision_history`, `by_rules` marks an answer that changed at the first check with a new version. The price or ad text may have changed at the same time, so compare `old_price` too.
- It only records. Alerts and the daily list decide on their own, with the same rules.

Why bikes were dropped, then what the rule or settings changes did:

```
docker exec bike-monitor-db-1 psql -U bikes -d bikes -c "select title, price, score, reason from decision_history where latest and status = 'active' and outcome = 'DROP' order by score desc nulls last"
docker exec bike-monitor-db-1 psql -U bikes -d bikes -c "select decided_at, title, old_outcome, outcome, old_reason, reason from decision_history where by_rules and outcome <> old_outcome order by id desc"
```

An alert is written to `notification` before it is sent and marked `delivered` afterwards; unique indexes allow one `new` alert per bike and one `price_drop` per price. After a crash in between, the alert is not repeated: a short note with the link says that it may have arrived already. The daily list is not protected this way.

### Gravel bikes in other categories (`GravelBikes`)

- Every crawl marks an ad with `listing.looks_gravel` when its title or model field names a gravel bike: the word gravel or cyclocross, or a model that is always one, such as Stevens Gavere (`ModelCatalog.isGravelModel`). Electric bikes and wanted ads are left out. "CX", "krosinis" and "cross bike" do not count outside the gravel category.
- Only the pages of marked ads are read there. They get the same rules, alerts, daily list and saved decisions. Unknown wheels do make such an ad unclear.
- Only the categories in `crawl.categories` are covered, road bikes (`plento-sportiniai`) included.
- A frame or a spare part with "gravel" in its title can pass this step; most of them fail on the price.

### Contacts of sellers (`Contacts`)

- Phone numbers and email addresses are replaced with `[kontaktas]` in titles and descriptions before they are stored. Change set `012-remove-contacts` did the same once for the ads already in the database.
- A number must look like a phone number, because ads are full of part codes, dates, mileage and ids in links. An unusual spelling can therefore be missed.
- Backups made before that change still contain phone numbers.

### Running in Docker

Stop a copy started with Maven first, then in the project folder:

```powershell
docker compose up -d --build      # start, and also after every code change
docker compose restart app        # after a change in application.properties
docker compose logs -f app        # what it is doing (Ctrl+C stops only the output)
docker compose stop app           # stop it; it stays stopped after a reboot
```

- Both containers restart after a crash and after a reboot. For that, Docker Desktop must start with Windows: Settings, General, "Start Docker Desktop when you sign in".
- The Telegram token and chat id come from `.env`. The image does not contain them.
- `SingleInstance` lets only one copy work, in Docker or with Maven: it holds a PostgreSQL advisory lock, and another copy waits until the first one stops.
- Tests do not run during the image build.

### Database backup

`scripts/backup-db.ps1` saves the whole database to `backups/bikes-<date>-<time>.dump`. The app may keep running. The script never deletes old backups, and git ignores the folder.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\backup-db.ps1
# or to another disk or a synced folder:
powershell -ExecutionPolicy Bypass -File scripts\backup-db.ps1 -Folder "E:\bike-backups"
```

To restore on a new computer, use an **empty** database and do it before the first start of the app:

```powershell
docker compose up -d db    # only the database, not the app
docker compose cp backups\<file>.dump db:/tmp/restore.dump
docker compose exec db pg_restore -U bikes -d bikes --exit-on-error /tmp/restore.dump
```

## 4. Implementation assessment

### What is solid

- Responsibilities are separated into remote client, parser, service, repository, and scheduler layers.
- Constructor injection and immutable records are used consistently for configuration and transfer data.
- The crawler treats block responses and interruption explicitly, serializes site requests within one process, records run metrics, and avoids marking rows removed when a full sweep appears truncated or suspicious.
- Price history is recorded only for new/changed prices, and alert notification history deduplicates ordinary repeat checks.
- The evaluation model captures evidence, source, confidence, unknowns, and contradictions. `PreFilter` avoids rejecting unknown facts by default.
- Tests cover parsing, text rules, attributes, components, alerts, and pre-filter decisions. This report is a static review; tests were not run.

### Main risks and refactoring opportunities

| Priority | Location | Assessment and recommended change |
|---|---|---|
| High | `crawl/CrawlService.crawlCategory`, `skelbiu/SkelbiuParser.parse` | A site markup change can make the parser return zero cards. In a full crawl, zero cards currently looks like reaching the end; removal has a 30% guard, but a small category or a partial selector failure can still mark records removed. Add a page-level sanity signal (e.g. distinguish a valid empty result from missing/changed page structure), and permit removal only after explicit pagination/end evidence plus minimum coverage. |
| High | `alert/AlertService.run`, `alert/AlertRepository` | Both candidate queries load all matching rows before `maxPerRun` is enforced in memory. A backlog can consume memory and cause repeated full scans. Push a bounded, deterministic candidate limit into SQL and/or page candidates, while keeping the send cap. Consider prioritizing events explicitly because new listings are appended before drops. |
| Done | `eval.*` integration | The pre-filter decides which alerts are sent (`AlertRules.decide`). Results are saved in `decision`. |
| Medium | `listing/ListingRepository.upsert` | The select-then-insert sequence relies on a process-local lock. Multiple app instances can race and hit the unique `external_id` constraint. If multi-instance operation is expected, use PostgreSQL `INSERT ... ON CONFLICT` with atomic price-change handling or a transaction/locking strategy. |
| Medium | `crawl/CrawlLock` | Extending `ReentrantLock` exposes its full lock API as a Spring bean and only coordinates one JVM. Prefer composition behind a small `tryAcquire`/release interface; use a database/advisory lock if deployments can overlap. |
| Medium | `eval/attribute/BikeAttributes` | Public mutable fields and mutable lists make it possible for downstream code to alter extracted facts, contradicting the read-only contract. Use an immutable record/value object with a builder or a package-private mutable accumulator converted at the extraction boundary. |
| Medium | `eval/attribute/AttributeExtractor` | This class is very large and mixes regex catalogs, text extraction, structured-field mapping, and attribute-specific interpretation. Split by attribute families (e.g. `SizeExtractor`, `ComponentExtractor`, `ConditionExtractor`) and move dictionaries/patterns into focused classes. Keep `BikeAttributesExtractor` as the coordinator. |
| Done | `alert/AlertRepository` and change set `010-notification-once` | Alerts are claimed before sending and protected by unique indexes. |
| Low | `CrawlProperties`, `TelegramProperties`, `BuyerProperties` | Configuration records have limited validation. Invalid negative intervals/batch sizes, reversed frame bounds, or malformed URLs fail late or behave oddly. Add Jakarta validation constraints and validate cross-field rules at startup. |
| Low | `SkelbiuClient`, `TelegramClient` | Clients build their own fixed `HttpClient`s, making timeouts and transport behavior less configurable/testable. Consider injected client configuration if retry policy, proxy support, or integration testing becomes necessary. Avoid automatic retries for source-site blocking responses. |

### Suggested order

1. Guard full-sweep deletion against parser/layout failures and add explicit crawl health/coverage metrics.
2. Bound and prioritize alert candidate queries; (notification idempotency is done).
3. Validate runtime configuration and define whether the app will ever run multiple instances.
4. If evaluation becomes production behavior, first define its lifecycle and persistence contract, then make extracted results immutable and split `AttributeExtractor` by responsibility.

## 5. Refactoring plan: readability, naming, and design

The project has a reasonable starting structure, but the uneven size of classes and methods makes the code harder to scan than its overall scope requires. Refactor in small steps around existing behavior, with focused tests for each extracted unit. Avoid adding design-pattern layers unless they make an actual change point easier to understand or test.

### Existing architecture and patterns

- **Layered structure:** schedulers trigger services; services coordinate clients, parsers, and repositories. This is clear in `crawl` and `alert` and should remain the default dependency direction.
- **Repository pattern:** `ListingRepository`, `AlertRepository`, and `EvalRepository` centralize SQL. They use `JdbcClient` directly, which is appropriate for this small application; introducing ORM abstractions would add indirection without a demonstrated need.
- **Boundary adapters:** `SkelbiuClient` and `TelegramClient` isolate remote protocols. Parsers translate source HTML into domain records. This is a useful separation and a natural seam for future HTTP/parser tests.
- **Configuration and transfer records:** records such as `CrawlProperties`, `Listing`, and `AlertRepository.Candidate` make data boundaries fairly easy to recognize.
- **Rule pipeline:** the evaluation code normalizes text, extracts facts, merges sources, then evaluates checks. This is a good functional pipeline, but its implementation is concentrated in large utility classes.
- **No meaningful GoF Strategy/Factory hierarchy is needed yet:** `CrawlService.Mode` and the configured alert rules are simple enough as-is. Split behaviors only if modes gain materially different policies or are independently configured.

### Concrete readability and design improvements

| Priority | Location | Refactoring |
|---|---|---|
| High | `eval/attribute/AttributeExtractor` | Split the roughly 600-line class by concepts: prose extraction, structured-field mapping, and focused attribute families (size/wheels, components, condition/signals, identity). Keep one small facade that assembles `BikeAttributes`. Give regexes names that describe the input and output, and group related patterns with the code that uses them. This is the largest readability win. |
| High | `crawl/CrawlService.crawlCategory` | Extract page traversal and sweep-completion decisions from run recording and repository updates. Use a small result object such as `CategoryCrawlResult` to report pages read, whether a true end was observed, counts, and status. Make the destructive rule explicit: removal is allowed only when the traversal result proves adequate coverage. This should also address the parser-health risk above. |
| High | `eval/attribute/BikeAttributes` and `BikeAttributesExtractor.merge` | Replace public mutable fields and mutable collections with an immutable result (record or final fields plus defensive copies). Use a builder/accumulator only inside extraction, then freeze the result. This makes the documented “read-only” contract true and prevents later rule code from mutating extraction output. |
| Medium | `eval/attribute/BikeAttributesExtractor.merge` | The many repeated `pick(...)` calls are comprehensive but difficult to scan. Group merge logic into named helpers by family, while preserving one explicit source-priority policy. Keep contradiction handling centralized so field-specific exceptions remain visible. |
| Medium | `eval/prefilter/PreFilter.evaluate` | Move check construction into named check components or a compact ordered list of check functions only if the rules need independent configuration/testing. At present the check methods are readable, but the class also owns attribute extraction. Inject the extractor and keep orchestration separate from rule policy. |
| Medium | `alert/AlertRules` | Separate candidate eligibility from frame-size parsing and detail-wait policy. Rename `matches` to a domain-specific name such as `matchesAlertFilters`, or return a decision/reason result rather than a bare boolean if alert diagnostics are needed. Keep parsing close to the listing-field model if other consumers need it. |
| Medium | `crawl/CrawlLock` | Replace inheritance from `ReentrantLock` with composition and a narrow API (e.g. `tryAcquire`/`release` or an `AutoCloseable` lease). The bean should express the app's coordination purpose rather than expose every lock operation. If multi-instance deployment is supported, use a database/advisory lock instead; otherwise state the single-instance assumption. |
| Medium | `AlertService.run` / `AlertRepository` | Make candidate processing explicit and bounded. Prefer a `findCandidates` query with a documented ordering and limit, or separate bounded retrieval methods. Encapsulate “check, send, record” for one candidate in a named method returning a result, which makes error and retry behavior easier to read. |
| Low | Throughout `eval`, especially `AttributeExtractor`, `ComponentClassifier`, and `BikeAttributesExtractor` | Replace opaque local names and parameter abbreviations (`t`, `a`, `s`, `d`, `r`, `g`, `in`) with domain names where they persist beyond a tiny expression (`text`, `attributes`, `structured`, `description`, `result`, `groupset`, `listing`). Replace dictionary helper `e(...)` with `entry(...)`; use descriptive names for pattern groups. Tiny conventional lambda names are fine when the expression is local and obvious. |
| Low | `CrawlService`, `DetailService`, `AlertService` | Replace broad `catch (Exception)` boundaries where practical with expected exception categories plus a final scheduler boundary. This will make it easier to tell which failures are recoverable and which indicate programming defects. Preserve scheduler-level protection so jobs continue on later intervals. |
| Low | `CrawlProperties`, `TelegramProperties`, `BuyerProperties` | Add startup validation and clearer units/names for values such as `pauseMs`; validate positive limits, page ranges, URLs, and min/max relationships. Keep property names stable unless a migration path is provided. |

### Naming guidance with concrete examples

Prefer names that describe the domain action or value, especially at public/package boundaries:

- `CrawlService.run(mode)` → `runCrawl(mode)` or `crawlConfiguredCategories(mode)`.
- `crawlCategory(...)` → `crawlCategoryPages(...)` (the method both fetches pages and persists listings today; after extraction, reserve `crawlCategory` for the coordinator).
- `SkelbiuClient.get(url)` → `fetchHtml(url)`.
- `AlertRules.matches(candidate)` → `matchesAlertFilters(candidate)`.
- `AlertRepository.map(...)` → `mapCandidateRow(...)`.
- `AttributeExtractor.tri(...)` → `extractBooleanFact(...)` or a more specific signal helper.
- `AttributeExtractor.e(...)` / `ComponentClassifier.e(...)` → `entry(...)`.
- `BikeAttributesExtractor.merge(s, d, t)` → `mergeSources(structured, description, title)`.

These are examples, not a requirement to rename everything mechanically. Preserve short names for well-known concepts (`URL`, `ID`, `HTTP`) and avoid method names so generic that callers must open the implementation to learn the operation.

### Recommended sequence

1. **Lock in current behavior:** add/retain focused tests around crawl completion/removal, extraction source conflicts, and alert ordering/idempotency before moving logic. Existing tests cover many rules; prioritize uncovered high-risk behavior.
2. **Improve crawl safety and method boundaries:** extract page traversal/completion result, then gate removal on explicit coverage. Rename the extracted operations as part of the move.
3. **Split `AttributeExtractor`:** move one coherent family at a time and keep tests passing at each step. Avoid rewriting regex semantics during a structural move; tune recognition separately against fixtures.
4. **Make extracted analysis immutable:** introduce a builder internally, then expose immutable facts/results to `PreFilter` and report code.
5. **Tighten alert processing and coordination:** bound candidate loading, persist deduplication constraints, and decide/document single-instance versus multi-instance locking.
6. **Apply naming and validation cleanup:** make scoped renames after responsibilities are clearer; add configuration validation as a separate change.

## 6. Current scope limits

The project currently implements collection, price history, basic Telegram filtering, and a rule-based experimental pre-filter. It does not yet implement the proposed AI extraction/scoring/evaluation pipeline, persistent evaluation results, model benchmarking, or image analysis. The pre-filter decides which Telegram alerts are sent; its report is diagnostic and read-only.
