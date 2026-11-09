package dev.bikemonitor.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AlertScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

    private final AlertService alertService;

    public AlertScheduler(AlertService alertService) {
        this.alertService = alertService;
    }

    @Scheduled(initialDelay = 30_000, fixedDelayString = "${telegram.interval:PT2M}")
    public void alerts() {
        try {
            alertService.run();
        } catch (Exception e) {
            log.error("Alert run failed", e);
        }
    }
}
