# Roadmap

What to build next, in order. If another document gives a different order, this one wins.
Last reviewed: 2026-12-23.

## How to use it

- To continue, say **"do the next roadmap item"**, or name one: "do R3".
- The next item is the first one in the table with status `todo`. Items marked "needs you" are skipped until you have answered.
- Each item says what "done" means. Where a choice is needed, the default is used unless you change it here.
- To change the plan, move or edit rows. Keep the IDs, even when the order changes.
- Finishing an item includes setting its status to `done` here, in the same commit.

## Order

| Order | ID | Item | Why | Size | Status |
|---|---|---|---|---|---|
| 1 | R1 | Database backup | Price history exists only on this computer | S | todo |
| 2 | R2 | Compare the price with similar bikes | Tells whether 500 € is cheap for that bike | M | todo |
| 3 | R3 | Score matches from 0 to 100 | Shows which match to look at first | M | todo, after R2 |
| 4 | R4 | Daily list of the best bikes still for sale | Alerts cover only bikes found in the last 24 hours; 22 bikes on sale match today | S | todo, after R3 |
| 5 | R5 | Warn in Telegram when the crawler stops working | A site change or block would look like "no new bikes" | S | todo |
| 6 | R7 | Save every decision and score | Shows why a bike was dropped and whether a rule is wrong | M | todo |
| 7 | R8 | Run the app in Docker | Starts with the database, no terminal needed | S | todo |
| 8 | R6 | Find gravel bikes filed under other categories | A few suitable ads are never evaluated | M | todo |
| 9 | R9 | AI extraction for ads the rules cannot read | Fewer "Нужно уточнить" | L | todo, needs you |

Size: S = one small change, M = several classes with tests, L = should be split into steps first.

## Items

### R1. Database backup
- The code is already on GitHub (`origin`). The database is not backed up yet.
- Add a script that dumps the database to a dated file outside git. It deletes nothing.
- **Default:** run by hand; the dump folder is ignored by git, because ads contain other people's texts.
- **Done when:** a dump has been restored into a separate test database and the row counts match.

### R2. Price comparison
- Compare a bike with gravel ads in our own database, including sold and removed ones, using the last asking price. The real sale price is unknown.
- Compare with the same model first. If there are too few, use the same groupset level and frame material. Never mix carbon with aluminium.
- Show the median, the number of bikes and the difference: "на 15% дешевле похожих (12 объявлений)".
- Leave out several-bike ads, framesets, wanted ads, shop ads and the bike itself.
- Extend `ModelCatalog` with the common models. Nuroad, Grizl, Grail, Speedster and Topstone each have over 20 ads; Rove, Revolt and Esker have about 3.
- **Default:** at least 5 similar bikes, otherwise say there is not enough data. Price never rejects a bike here.
- **Done when:** alerts show the comparison, and a preview on real ads has been checked by hand.

### R3. Score
- Weights from `bike-listing-evaluation.md`: price 25, components 20, frame/tyres/weight/year 20, condition/documents 15, brand 10, seller 5, logistics 5.
- Unknown facts lower the "how much we know" percentage, not the score.
- Seller data is not collected, so that block is left out and the rest is rescaled.
- **Default:** the score only sorts and informs. It hides nothing until you have seen it on real ads.
- **Done when:** alerts show the score with its two or three main reasons, and weights are in the configuration.

### R4. Daily list
- One Telegram message a day with the best matches that are still for sale: score, price, comparison, link.
- **Default:** 5 bikes at 09:00; bikes already listed are marked, new ones come first.
- **Done when:** the message arrives once a day, also when the computer was off at 09:00.

### R5. Crawler warning
- Send one Telegram message when the site blocks us, when pages contain no ads, or when no crawl has succeeded for 6 hours. Send another when it works again.
- Never retry harder or work around a block.
- **Done when:** each case has a test and the same problem is not reported repeatedly.

### R6. Gravel bikes in other categories
- Read the pages of ads elsewhere only if the title or model field looks like gravel, then apply the same rules and alerts.
- A search on 2026-12-23 found only about 5 real gravel or cyclocross bikes between 300 and 800 €, and most were last seen in November. Low priority for that reason.
- **Default:** only the categories already crawled. Adding road bikes (`plento-sportiniai`) is a separate choice because it makes sweeps longer.
- **Done when:** such a bike produces an alert, without reading the pages of every ad in those categories.

### R7. Saved decisions
- New table, changeset `009-...` or the next free number: listing, result, reason, score, rules version, time.
- Add a unique key so that a crash cannot send the same alert twice.
- **Done when:** one query shows why any bike was dropped, and a rule change shows which results changed.

### R8. Docker
- Add the app to `docker-compose.yml` next to the database. Secrets stay in `.env`.
- **Done when:** `docker compose up -d` starts everything and restarts it after a reboot. Only one copy of the app may run.

### R9. AI extraction
- Only for facts the rules left unknown. AI reads facts; ordinary code still decides.
- Every fact must quote the ad, and the quote is checked. Phone numbers and emails are removed before sending.
- Start with about 50 hand-checked ads to measure whether AI is better than the rules.
- **Default:** free models only.
- **Needs you:** approve sending ad texts to an outside service, and add the key to `.env` yourself.
- Details: `bike-monitor-handoff.md`, section 9, "Phase 1".

## Rule choices waiting for you

These do not block anything. Until you decide, the current behaviour stays.

| Question | Now |
|---|---|
| Reject flat-handlebar gravel bikes (Kreidler custom, Niner RLT)? | Shown |
| Reject KTM Strada and White Riche? | Shown as matching |
| Is CTM Koyuk a gravel bike? | Shown as unclear |

## Later, no order yet

- Split `AttributeExtractor` and make `BikeAttributes` immutable. Best done just before a change that needs it.
- Check configuration values at startup.
- Photo in the Telegram message.
- Detect the same bike posted again under a new ad.
- MCP server and agent (learning project). Move it up if the course needs it.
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
| 2026-12-23 | Code connected to a GitHub repository |
| 2026-12-23 | Known fitness, hybrid and mountain models rejected |
| 2026-12-23 | "Проверить" section in alerts |
| 2026-12-23 | Rules for XL frames, wheel size and several bikes in one ad |
| 2026-12-23 | Buyer rules decide what Telegram sends |
| 2026-12-23 | Removed, expired, hidden and blocked ads recognised |
| 2026-12-22 | Configurable buyer profile, brand size charts, Liquibase, sold-bike detection, database tests |
| 2026-11-09 | Crawler, price history, Telegram alerts, first rules |
