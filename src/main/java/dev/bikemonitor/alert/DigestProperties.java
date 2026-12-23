package dev.bikemonitor.alert;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.LocalTime;

/** The daily list of the best bikes. size 0 switches it off; time is Lithuanian time, for example 09:00. */
@ConfigurationProperties(prefix = "telegram.digest")
public record DigestProperties(@DefaultValue("5") int size, @DefaultValue("09:00") String time) {

    /** More would not fit into one Telegram message. */
    private static final int MAX_SIZE = 15;

    public DigestProperties {
        if (size < 0 || size > MAX_SIZE) {
            throw new IllegalArgumentException("telegram.digest.size must be between 0 and " + MAX_SIZE);
        }
        LocalTime.parse(time); // a wrong time must stop the start, not the first list
    }

    public LocalTime at() {
        return LocalTime.parse(time);
    }
}
