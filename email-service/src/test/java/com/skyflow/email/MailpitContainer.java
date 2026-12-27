package com.skyflow.email;

import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * Mailpit (a fake mail server) in Docker for tests: the app sends real SMTP to it, and the
 * test reads the inbox through Mailpit's web API, like opening http://localhost:8025.
 */
public class MailpitContainer extends GenericContainer<MailpitContainer> {

    public static final int SMTP_PORT = 1025;
    private static final int WEB_PORT = 8025;

    /** One email as the inbox shows it. */
    public record Email(String to, String subject, String text, String html) {
    }

    private final HttpClient http = HttpClient.newHttpClient();

    public MailpitContainer() {
        super("axllent/mailpit:v1.35.1"); // same as docker-compose.yml
        withExposedPorts(SMTP_PORT, WEB_PORT);
    }

    public List<Email> inbox() {
        List<Email> emails = new ArrayList<>();
        for (JsonNode summary : get("/api/v1/messages").path("messages")) {
            JsonNode full = get("/api/v1/message/" + summary.path("ID").asString());
            emails.add(new Email(full.path("To").path(0).path("Address").asString(), full.path("Subject").asString(),
                    full.path("Text").asString(), full.path("HTML").asString()));
        }
        return emails;
    }

    public void deleteAll() {
        send(HttpRequest.newBuilder(url("/api/v1/messages")).DELETE().build());
    }

    private JsonNode get(String path) {
        return JsonMapper.shared().readTree(send(HttpRequest.newBuilder(url(path)).GET().build()));
    }

    private String send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString()).body();
        } catch (Exception e) {
            throw new IllegalStateException("Mailpit didn't answer", e);
        }
    }

    private URI url(String path) {
        return URI.create("http://" + getHost() + ":" + getMappedPort(WEB_PORT) + path);
    }
}
