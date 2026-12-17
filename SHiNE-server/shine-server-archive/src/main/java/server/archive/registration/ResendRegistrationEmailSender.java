package server.archive.registration;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Транзакционная отправка через Resend: HTTP API, без SMTP и внешней Java SDK. */
public final class ResendRegistrationEmailSender implements RegistrationEmailSender {
    private static final URI ENDPOINT = URI.create("https://api.resend.com/emails");
    private static final String SUBJECT = "SHiNE — код подтверждения email";
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String apiKey;
    private final String from;

    public ResendRegistrationEmailSender(String apiKey, String from) {
        if (apiKey == null || apiKey.isBlank())
            throw new IllegalStateException("Resend API key is required for free registration");
        if (from == null || from.isBlank())
            throw new IllegalStateException("Sender email is missing");
        this.apiKey = apiKey.trim();
        this.from = from.trim();
    }

    @Override
    public void sendVerificationCode(String recipient, String code) throws Exception {
        if (recipient == null || recipient.isBlank() || !code.matches("[0-9]{6}"))
            throw new IllegalArgumentException("Invalid email verification request");
        String text = "Добро пожаловать в SHiNE!\n\n"
                + "Для завершения регистрации введите код подтверждения:\n\n"
                + code + "\n\n"
                + "Код действителен в течение 1 часа.\n\n"
                + "Если вы не регистрировались в SHiNE, просто проигнорируйте это письмо.\n\n"
                + "Команда SHiNE";
        String html = "<div style=\"font-family:Arial,sans-serif;max-width:520px;margin:auto;"
                + "padding:24px;color:#1d2433;line-height:1.6\">"
                + "<h2 style=\"margin:0 0 20px\">Добро пожаловать в SHiNE!</h2>"
                + "<p>Для завершения регистрации введите код подтверждения:</p>"
                + "<p style=\"font-size:32px;font-weight:700;letter-spacing:6px\">" + code + "</p>"
                + "<p>Код действителен в течение 1 часа.</p>"
                + "<p style=\"color:#5d6470\">Если вы не регистрировались в SHiNE, "
                + "просто проигнорируйте это письмо.</p><p>Команда SHiNE</p></div>";
        String json = mapper.writeValueAsString(Map.of(
                "from", from, "to", new String[]{recipient}, "subject", SUBJECT,
                "text", text, "html", html));
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(12))
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        // Тело ошибки не выводим: нельзя логировать email или токен провайдера.
        HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() < 200 || response.statusCode() >= 300)
            throw new IllegalStateException("Resend delivery rejected (HTTP " + response.statusCode() + ")");
    }
}
