package dev.bikemonitor.eval.prefilter;

import dev.bikemonitor.alert.DigestProperties;
import dev.bikemonitor.eval.score.ScoreProperties;
import dev.bikemonitor.telegram.TelegramProperties;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Binds the real application.properties, without a database. */
class BuyerConfigTest {

    @Configuration
    @EnableConfigurationProperties({BuyerProperties.class, TelegramProperties.class, ScoreProperties.class, DigestProperties.class})
    static class Props {
    }

    @Test
    void scoreWeightsComeFromTheConfiguration() {
        var runner = new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(Props.class);
        runner.withPropertyValues("score.price=40").run(context ->
                assertEquals(new ScoreProperties(40, 20, 20, 15, 10, 5), context.getBean(ScoreProperties.class)));
        runner.withPropertyValues("score.brand=-1").run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Test
    void dailyListSettings() {
        var runner = new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(Props.class);
        runner.run(context -> assertEquals(new DigestProperties(5, "09:00"), context.getBean(DigestProperties.class)));
        runner.withPropertyValues("telegram.digest.time=9 am").run(context -> assertNotNull(context.getStartupFailure()));
        runner.withPropertyValues("telegram.digest.size=99").run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Test
    void oneSettingControlsBothPriceLimits() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(Props.class)
                .withPropertyValues("buyer.max-price-eur=1234", "buyer.mechanical-disc-brakes=review")
                .run(context -> {
                    BuyerProfile profile = context.getBean(BuyerProperties.class).toProfile();
                    assertEquals(new BigDecimal("1234"), profile.maxPriceEur());
                    assertEquals(new BigDecimal("1234"), context.getBean(TelegramProperties.class).maxPrice());
                    assertEquals(MechanicalDiscPolicy.REVIEW, profile.mechanicalDiscBrakes());
                    assertEquals(MechanicalDiscPolicy.ACCEPT, profile.cableHydraulicDiscBrakes());
                    assertEquals(MechanicalDiscPolicy.REVIEW, profile.flatHandlebar());
                    assertEquals(180, profile.riderHeightCm());
                });
    }
}
