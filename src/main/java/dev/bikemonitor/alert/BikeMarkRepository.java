package dev.bikemonitor.alert;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** The owner's own marks and notes. Only the web page uses them: they change neither the rules nor the alerts. */
@Repository
public class BikeMarkRepository {

    public enum Mark { INTERESTING, CONTACTED, VIEWED, REJECTED }

    /** mark and note may be null. Both are null after the owner took them back. */
    public record BikeMark(Mark mark, String note, OffsetDateTime updatedAt) {
    }

    private final JdbcClient jdbc;

    public BikeMarkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<Long, BikeMark> all() {
        Map<Long, BikeMark> marks = new HashMap<>();
        jdbc.sql("SELECT listing_id, mark, note, updated_at FROM bike_mark")
                .query(rs -> {
                    marks.put(rs.getLong("listing_id"), map(rs, 0));
                });
        return marks;
    }

    /** mark may be null. Empty when there is no such bike. */
    public Optional<BikeMark> setMark(long listingId, Mark mark, OffsetDateTime now) {
        return save("mark", listingId, mark == null ? null : mark.name(), now);
    }

    /** note may be null. Empty when there is no such bike. */
    public Optional<BikeMark> setNote(long listingId, String note, OffsetDateTime now) {
        return save("note", listingId, note, now);
    }

    /** Writes one column, so that two open pages do not overwrite each other's mark or note. */
    private Optional<BikeMark> save(String column, long listingId, String value, OffsetDateTime now) {
        return jdbc.sql("""
                        INSERT INTO bike_mark (listing_id, %1$s, updated_at)
                        SELECT id, :value, :now FROM listing WHERE id = :id
                        ON CONFLICT (listing_id) DO UPDATE SET %1$s = EXCLUDED.%1$s, updated_at = EXCLUDED.updated_at
                        RETURNING mark, note, updated_at
                        """.formatted(column))
                .param("id", listingId)
                .param("value", value, Types.VARCHAR)
                .param("now", now)
                .query(BikeMarkRepository::map)
                .optional();
    }

    private static BikeMark map(ResultSet rs, int rowNum) throws SQLException {
        String mark = rs.getString("mark");
        return new BikeMark(mark == null ? null : Mark.valueOf(mark), rs.getString("note"),
                rs.getObject("updated_at", OffsetDateTime.class));
    }
}
