package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.eval.attribute.ListingInput;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** Read-only access to the collected listings for the rules. Seller data is not selected. */
@Repository
public class EvalRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    public EvalRepository(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public List<ListingInput> activeListings(List<String> categories) {
        return listings(categories, "status = 'active'", "id");
    }

    /** Listings with a price, sold and removed ones included, newest first. */
    public List<ListingInput> pricedListings(List<String> categories) {
        return listings(categories, "price IS NOT NULL", "id DESC");
    }

    private List<ListingInput> listings(List<String> categories, String condition, String order) {
        if (categories == null || categories.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT id, url, title, description, price, currency, city,
                               (SELECT string_agg(lc.category, ',') FROM listing_category lc
                                 WHERE lc.listing_id = l.id) AS categories,
                               CAST(params AS text) AS params, CAST(details AS text) AS details
                          FROM listing l
                         WHERE %s
                           AND EXISTS (SELECT 1 FROM listing_category lc
                                        WHERE lc.listing_id = l.id AND lc.category IN (:categories))
                         ORDER BY %s
                        """.formatted(condition, order))
                .param("categories", categories)
                .query((rs, i) -> map(rs, categories))
                .list();
    }

    private ListingInput map(ResultSet rs, List<String> requested) throws SQLException {
        // a listing can be in several categories: report the first requested one
        List<String> own = List.of(rs.getString("categories").split(","));
        String category = requested.stream().filter(own::contains).findFirst().orElseThrow();
        return new ListingInput(
                rs.getLong("id"),
                rs.getString("url"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getBigDecimal("price"),
                rs.getString("currency"),
                rs.getString("city"),
                category,
                parseList(rs.getString("params")),
                parseMap(rs.getString("details")));
    }

    private List<String> parseList(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private Map<String, String> parseMap(String json) {
        if (json == null) {
            return Map.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<Map<String, String>>() { });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }
}
