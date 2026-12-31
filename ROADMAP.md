# Roadmap

What to build next, in order. If another document gives a different order, this one wins.
Last reviewed: 2026-12-31.

## How to use it

- To continue, say **"do the next roadmap item"**, or name one: "do R3".
- The next item is the first one in the table with status `todo`. Items marked "needs you" are skipped until you have answered.
- Each item says what "done" means. Where a choice is needed, the default is used unless you change it here.
- To change the plan, move or edit rows. Keep the IDs, even when the order changes.
- Finishing an item includes setting its status to `done` here, in the same commit.

## Order

| Order | ID | Item | Why | Size | Status |
|---|---|---|---|---|---|
| 1 | R1 | Database backup | Price history exists only on this computer | S | done |
| 2 | R2 | Compare the price with similar bikes | Tells whether 500 € is cheap for that bike | M | done |
| 3 | R3 | Score matches from 0 to 100 | Shows which match to look at first | M | done |
| 4 | R4 | Daily list of the best bikes still for sale | Alerts cover only bikes found in the last 24 hours; 22 bikes on sale match today | S | done |
| 5 | R5 | Warn in Telegram when the crawler stops working | A site change or block would look like "no new bikes" | S | done |
| 6 | R7 | Save every decision and score | Shows why a bike was dropped and whether a rule is wrong | M | done |
| 7 | R8 | Run the app in Docker | Starts with the database, no terminal needed | S | done |
| 8 | R6 | Find gravel bikes filed under other categories | A few suitable ads are never evaluated | M | done |
| 9 | R10 | Web page with the bikes on sale | Comparing dozens of bikes in Telegram is hard | L | steps 1 and 2 of 3 done, needs you |
| 10 | R11 | MCP server: ask an AI assistant about the bikes | Comparing and judging bikes in a conversation | M | step 1 of 2 done, needs you |

R1–R8, the first two steps of R10 and the first step of R11 are done. R9 (AI extraction) was moved to "Later" on 2026-12-23. Choose the next item from there.

Size: S = one small change, M = several classes with tests, L = should be split into steps first.

## Items

### R1. Database backup
- Done: `scripts/backup-db.ps1`, run by hand. How to run and restore: `PROJECT_OVERVIEW.md`, "Database backup".

### R2. Price comparison
- Done: alerts show the price against similar bikes. How it works and its limits: `PROJECT_OVERVIEW.md`, "Price comparison".
- When more ads are collected, add rarer models to `ModelCatalog.FAMILIES`.

### R3. Score
- Done: alerts show 0–100 points, how much is known, and the main reasons. Details: `PROJECT_OVERVIEW.md`, "Score".
- Weights are `score.*` in `application.properties`. Change them after seeing the score on real alerts.

### R4. Daily list
- Done: one message a day with the 5 best matches still for sale. Settings: `telegram.digest.size` and `telegram.digest.time`. Details: `PROJECT_OVERVIEW.md`, "Daily list".

### R5. Crawler warning
- Done: Telegram says once when the site blocks the app, a category page has no ads, or nothing was read for 6 hours, and once when it works again. Details: `PROJECT_OVERVIEW.md`, "Problem reports".

### R6. Gravel bikes in other categories
- Done: gravel bikes in the other crawled categories are found by title or model and get the same rules and alerts. Details: `PROJECT_OVERVIEW.md`, "Gravel bikes in other categories".
- Road bikes (`plento-sportiniai`) were added to the crawl on 2026-12-23.

### R7. Saved decisions
- Done: the result, reasons, price, score and rules version of every bike are saved when they change, and a crash cannot send the same alert twice. Queries: `PROJECT_OVERVIEW.md`, "Saved decisions".

### R8. Docker
- Done: `docker compose up -d --build` starts the database and the app, both come back after a crash or reboot, and a second copy waits. Details: `PROJECT_OVERVIEW.md`, "Running in Docker".

### R10. Web page
- Step 1, done: a list of matching and unclear bikes with filters, and a page for each bike. http://localhost:8090, only on this computer. React, in `frontend/`. Details: `PROJECT_OVERVIEW.md`, "Web page".
- Step 2, done: your own marks ("интересно", "написал", "посмотрел", "не подходит") with a note, and 2–4 bikes side by side. A marked bike stays on the page after it is sold.
- Step 3: rejected bikes with the reason, usual prices by model, state of the crawler and the settings.
- **Needs you:** use the page for a while, then say whether to go on with step 3.
- Marks do not change Telegram. Possible next: leave bikes marked "не подходит" out of the daily list and price drops.
- Photos are shown by their link and not stored. **Default:** later keep only the photos of bikes you marked. All photos of an ad need page source from you.

### R11. MCP server
- Step 1, done: Claude Code can search, explain and compare the bikes and look at similar prices. It only reads; ad texts and marks go to the AI, your notes do not. Spring Boot was raised to 4.2 for it. Details: `PROJECT_OVERVIEW.md`, "MCP server".
- Step 2: an own MCP client (agent) for the course. **Needs you:** a model to use. A paid API key or sending ad texts to another service needs your approval.
- Possible later: set marks from the conversation, with your confirmation each time.

## Rule choices waiting for you

These do not block anything. Until you decide, the current behaviour stays.

| Question | Now |
|---|---|
| Reject flat-handlebar gravel bikes (Kreidler custom, Niner RLT)? | Sent as "Нужно уточнить". `buyer.flat-handlebar=REJECT` hides them |

## Later, no order yet

- Split `AttributeExtractor` and make `BikeAttributes` immutable. Best done just before a change that needs it.
- Check configuration values at startup.
- Photo in the Telegram message.
- Detect the same bike posted again under a new ad.
- **R9. AI extraction** for ads the rules cannot read.
  - Why it waits: on 2026-12-23 all 54 unclear ads were read by hand. Only 13 had the answer in the text. The rules now read 8 of them, and the other 5 are ads for several bikes. In the rest the seller does not say it or the size is borderline, so AI would not help.
  - Return to it if "Нужно уточнить" messages often ask about facts that are in the text.
  - Only for facts the rules left unknown. AI reads facts; ordinary code still decides. Every fact must quote the ad, and the quote is checked.
  - **Default:** free models only. **Needs you:** approve sending ad texts to an outside service, and add the key to `.env` yourself.
  - Details: `bike-monitor-handoff.md`, section 9, "Phase 1".
- Photo analysis, several buyer profiles.

## Not planned

- Working around Skelbiu's protection, or crawling faster.
- Collecting sellers' personal data.
- Paid services without your approval.
- Writing to sellers automatically.

## Rules for every item

- Preview a rule change read-only on real ads before calling it done, and list the bikes whose result changes.
- Run all tests. Update `bike-monitor-handoff.md` and `PROJECT_OVERVIEW.md` if behaviour changes.
- Never edit a database changeset that has already run; add a new one.
- Commit only when asked, one commit per topic.

## Done

| Date | What |
|---|---|
| 2026-12-29 | R10, step 2: own marks and notes, comparison of 2–4 bikes; opening a bike from the list no longer breaks the page in new browsers |
| 2026-12-28 | R10, step 1: web page with the list of bikes and a page for each bike |
| 2026-12-23 | After a change of rules or settings, Telegram repeats the bikes whose answer changed |
| 2026-12-23 | Matches read by hand, five wrong rules fixed, flat handlebar rule with its own setting |
| 2026-12-23 | Factory brakes by model (`factory-brakes.csv`) for ads that do not name the brake type; TRP HY/RD accepted, with its own setting |
| 2026-12-23 | Alerts name the groupset and gears of the ad, the price line lists groupsets of a similar level |
| 2026-12-23 | Unclear ads read by hand, rules now understand 8 more of them (brake models, sizes, frame-only and wanted ads) |
| 2026-12-23 | Rejected ads checked by hand, four wrong rules fixed (maker, Ridley sizes, brakes, broken part) |
| 2026-12-23 | Frame size charts moved from the code to `frame-sizes.csv` |
| 2026-12-23 | Frame size charts for 18 more brands and for Trek letter sizes |
| 2026-12-23 | Brake type read from the text when the site says only "disc" |
| 2026-12-23 | Sellers' phone numbers and emails are no longer stored |
| 2026-12-23 | Road bike category added to the crawl |
| 2026-12-23 | R6: gravel bikes filed under other categories |
| 2026-12-23 | R8: the app runs in Docker, only one copy works |
| 2026-12-23 | R7: saved decisions, no repeated alerts after a crash |
| 2026-12-23 | R5: Telegram warning when the site cannot be read |
| 2026-12-23 | R4: daily list of the best bikes still for sale |
| 2026-12-23 | R3: score 0–100 in alerts |
| 2026-12-23 | R2: price comparison with similar bikes in alerts |
| 2026-12-23 | R1: database backup script, restore tested |
| 2026-12-23 | Code connected to a GitHub repository |
| 2026-12-23 | Known fitness, hybrid and mountain models rejected |
| 2026-12-23 | "Проверить" section in alerts |
| 2026-12-23 | Rules for XL frames, wheel size and several bikes in one ad |
| 2026-12-23 | Buyer rules decide what Telegram sends |
| 2026-12-23 | Removed, expired, hidden and blocked ads recognised |
| 2026-12-22 | Configurable buyer profile, brand size charts, Liquibase, sold-bike detection, database tests |
| 2026-11-09 | Crawler, price history, Telegram alerts, first rules |
