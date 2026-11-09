SELECT id, mode, category, pages, parsed, new_count, removed_count, status FROM crawl_run ORDER BY id DESC LIMIT 10;
SELECT category, status, count(*) FROM listing GROUP BY category, status ORDER BY 1, 2;
SELECT count(*) FILTER (WHERE details_fetched_at IS NOT NULL) AS done,
       count(*) FILTER (WHERE details_attempts > 0 AND details_fetched_at IS NULL) AS failed
FROM listing WHERE category = 'gravel-krosiniai-dviraciai';
SELECT kind, count(*) FROM notification GROUP BY kind;

SELECT count(*) FILTER (
           WHERE details_fetched_at IS NOT NULL
       ) AS done,
       count(*) FILTER (
           WHERE details_attempts > 0
             AND details_fetched_at IS NULL
       ) AS failed
FROM listing
WHERE category = 'gravel-krosiniai-dviraciai';

SELECT * FROM listing