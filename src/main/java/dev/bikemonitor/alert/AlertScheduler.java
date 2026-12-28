package dev.bikemonitor.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Component
public class AlertScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

    private final AlertService alertService;
    private final RulesUpdateService rulesUpdateService;
    private final DigestService digestService;
    private final HealthService healthService;
    private final DecisionService decisionService;

    public AlertScheduler(AlertService alertService, RulesUpdateService rulesUpdateService, DigestService digestService,
                          HealthService healthService, DecisionService decisionService) {
        this.alertService = alertService;
        this.rulesUpdateService = rulesUpdateService;
        this.digestService = digestService;
        this.healthService = healthService;
        this.decisionService = decisionService;
    }

    @Scheduled(initialDelay = 30_000, fixedDelayString = "${telegram.interval:PT2M}")
    public void alerts() {
        try {
            rulesUpdateService.run(OffsetDateTime.now(ZoneOffset.UTC));
        } catch (Exception e) {
            log.error("Repeating bikes after a change of rules failed", e);
        }
        try {
            alertService.run();
        } catch (Exception e) {
            log.error("Alert run failed", e);
        }
        try {
            digestService.run(OffsetDateTime.now(ZoneOffset.UTC));
        } catch (Exception e) {
            log.error("Daily list failed", e);
        }
        try {
            healthService.run(OffsetDateTime.now(ZoneOffset.UTC));
        } catch (Exception e) {
            log.error("Health check failed", e);
        }
        try {
            decisionService.run(OffsetDateTime.now(ZoneOffset.UTC));
        } catch (Exception e) {
            log.error("Saving decisions failed", e);
        }
    }
}
