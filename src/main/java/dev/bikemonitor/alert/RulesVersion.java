package dev.bikemonitor.alert;

import dev.bikemonitor.eval.component.FactoryBrakeCatalog;
import dev.bikemonitor.eval.component.FrameSizeCatalog;
import dev.bikemonitor.eval.prefilter.BuyerProperties;
import dev.bikemonitor.eval.score.ScoreProperties;
import dev.bikemonitor.telegram.TelegramProperties;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tells one set of rules from another without a number that somebody has to remember to raise: a hash of the compiled
 * rule classes, of the settings they use, of the frame size charts and of the factory brakes. Creating it also reads
 * these two files, so a mistake in them shows at the start of the app and not at the first ad.
 */
@Component
public class RulesVersion {

    private static final String ROOT = "dev/bikemonitor/";

    private final String settings;
    private final String hash;

    public RulesVersion(BuyerProperties buyer, ScoreProperties score, TelegramProperties telegram) throws IOException {
        // never telegram.toString(): it contains the bot token
        this.settings = buyer + " " + score + " TelegramFilters[categories=" + telegram.categories()
                + ", maxPrice=" + telegram.maxPrice() + ", frameMinCm=" + telegram.frameMinCm()
                + ", frameMaxCm=" + telegram.frameMaxCm() + ", keywords=" + telegram.keywords()
                + ", excludeKeywords=" + telegram.excludeKeywords() + "]";
        this.hash = hash(settings, List.of(FrameSizeCatalog.all(), FactoryBrakeCatalog.all()));
    }

    public String settings() {
        return settings;
    }

    public String hash() {
        return hash;
    }

    static String hash(String settings, List<?> tables) throws IOException {
        Map<String, Resource> classes = new TreeMap<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        for (String pattern : new String[]{"eval/**/*.class", "alert/AlertRules*.class"}) {
            for (Resource r : resolver.getResources("classpath*:" + ROOT + pattern)) {
                String url = r.getURL().toString();
                classes.put(url.substring(url.lastIndexOf(ROOT)), r);
            }
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(settings.getBytes(StandardCharsets.UTF_8));
            digest.update(tables.toString().getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, Resource> e : classes.entrySet()) {
                digest.update(e.getKey().getBytes(StandardCharsets.UTF_8));
                digest.update(e.getValue().getContentAsByteArray());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
