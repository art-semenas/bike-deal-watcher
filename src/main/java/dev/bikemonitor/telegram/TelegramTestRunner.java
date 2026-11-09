package dev.bikemonitor.telegram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Sends one test message at startup. Enable with --telegram.send-test=true. */
@Component
@ConditionalOnProperty(name = "telegram.send-test", havingValue = "true")
public class TelegramTestRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(TelegramTestRunner.class);

    private final TelegramClient telegram;

    public TelegramTestRunner(TelegramClient telegram) {
        this.telegram = telegram;
    }

    @Override
    public void run(String... args) throws Exception {
        if (!telegram.isConfigured()) {
            log.error("TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID is not set");
            return;
        }
        telegram.sendMessage("✅ bike-monitor: тестовое сообщение");
        log.info("Test message sent");
    }
}
