package dev.bikemonitor.telegram;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

/**
 * Telegram alerts. Unset filters (maxPrice, frame sizes, empty keyword lists) are not applied.
 * A listing with an unknown price or frame size is not rejected by the price or frame filter.
 */
@ConfigurationProperties(prefix = "telegram")
public record TelegramProperties(
        @DefaultValue("false") boolean enabled,
        String botToken,
        String chatId,
        @DefaultValue("gravel-krosiniai-dviraciai") List<String> categories,
        BigDecimal maxPrice,
        Integer frameMinCm,
        Integer frameMaxCm,
        @DefaultValue List<String> keywords,
        @DefaultValue List<String> excludeKeywords,
        @DefaultValue("PT3H") Duration maxAge,
        @DefaultValue("5") int priceDropMinPercent,
        @DefaultValue("10") int maxPerRun) {
}
