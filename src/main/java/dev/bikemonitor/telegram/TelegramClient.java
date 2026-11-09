package dev.bikemonitor.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

@Component
public class TelegramClient {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final TelegramProperties props;
    private final ObjectMapper mapper;

    public TelegramClient(TelegramProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
    }

    public boolean isConfigured() {
        return props.botToken() != null && !props.botToken().isBlank()
                && props.chatId() != null && !props.chatId().isBlank();
    }

    /** Sends an HTML-formatted message. The bot token is never logged or put into exception messages. */
    public void sendMessage(String html) throws IOException, InterruptedException {
        String body = mapper.writeValueAsString(Map.of(
                "chat_id", props.chatId(),
                "text", html,
                "parse_mode", "HTML"));
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://api.telegram.org/bot" + props.botToken() + "/sendMessage"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            String text = response.body();
            throw new IOException("Telegram HTTP " + response.statusCode() + ": "
                    + (text.length() > 200 ? text.substring(0, 200) : text));
        }
    }
}
