import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

// Component
interface Notifier {
    void send(String alertMessage);
}

// Concrete Component
class InAppNotifier implements Notifier {
    @Override
    public void send(String alertMessage) {
        System.out.println("[IN-APP] " + alertMessage);
    }
}

// Base Decorator
abstract class NotifierDecorator implements Notifier {
    protected final Notifier notifier;

    public NotifierDecorator(Notifier notifier) {
        this.notifier = Objects.requireNonNull(notifier);
    }
}

// Concrete Decorators
class EmailNotifierDecorator extends NotifierDecorator {

    public EmailNotifierDecorator(Notifier notifier) {
        super(notifier);
    }

    @Override
    public void send(String alertMessage) {
        notifier.send(alertMessage);
        sendEmail(alertMessage);
    }

    private void sendEmail(String message) {
        // Simulated email delivery
        System.out.println("[EMAIL] Sending email: " + message);
    }
}

class SmsNotifierDecorator extends NotifierDecorator {

    public SmsNotifierDecorator(Notifier notifier) {
        super(notifier);
    }

    @Override
    public void send(String alertMessage) {
        notifier.send(alertMessage);
        sendSms(alertMessage);
    }

    private void sendSms(String message) {
        // Simulated SMS delivery
        System.out.println("[SMS] Sending SMS: " + message);
    }
}

class SlackWebhookDecorator extends NotifierDecorator {
    private final String webhookUrl;

    public SlackWebhookDecorator(Notifier notifier, String webhookUrl) {
        super(notifier);
        this.webhookUrl = webhookUrl;
    }

    @Override
    public void send(String alertMessage) {
        notifier.send(alertMessage);
        sendToSlack(alertMessage);
    }

    private void sendToSlack(String message) {
        if (webhookUrl == null || webhookUrl.trim().isEmpty()) {
            // Demo mode when no Slack webhook is configured
            System.out.println("[SLACK WEBHOOK - DEMO] " + message);
            return;
        }

        HttpURLConnection connection = null;

        try {
            URL url = new URL(webhookUrl);
            connection = (HttpURLConnection) url.openConnection();

            connection.setRequestMethod("POST");
            connection.setRequestProperty(
                "Content-Type", "application/json; charset=UTF-8"
            );
            connection.setDoOutput(true);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            String json = "{\"text\":\"" + escapeJson(message) + "\"}";

            try (OutputStream output = connection.getOutputStream()) {
                output.write(json.getBytes(StandardCharsets.UTF_8));
            }

            int responseCode = connection.getResponseCode();

            if (responseCode < 200 || responseCode >= 300) {
                throw new IllegalStateException(
                    "Slack webhook failed. HTTP status: " + responseCode
                );
            }

            System.out.println("[SLACK WEBHOOK] Alert delivered successfully.");

        } catch (Exception e) {
            throw new IllegalStateException("Slack notification failed", e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private String escapeJson(String text) {
        return text.replace("\\", "\\\\")
                   .replace("\"", "\\\"")
                   .replace("\n", "\\n")
                   .replace("\r", "\\r")
                   .replace("\t", "\\t");
    }
}

// Incident Severity
enum AlertSeverity {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

// Client
public class MultiChannelAlertEscalationDecorator {

    public static Notifier createNotifier(AlertSeverity severity) {
        Notifier notifier = new InAppNotifier();

        if (severity == AlertSeverity.MEDIUM ||
            severity == AlertSeverity.HIGH ||
            severity == AlertSeverity.CRITICAL) {

            notifier = new EmailNotifierDecorator(notifier);
        }

        if (severity == AlertSeverity.HIGH ||
            severity == AlertSeverity.CRITICAL) {

            notifier = new SmsNotifierDecorator(notifier);
        }

        if (severity == AlertSeverity.CRITICAL) {
            notifier = new SlackWebhookDecorator(
                notifier,
                System.getenv("SLACK_WEBHOOK_URL")
            );
        }

        return notifier;
    }

    public static void main(String[] args) {

        String alertMessage = "Database replication lag detected!";

        for (AlertSeverity severity : AlertSeverity.values()) {

            System.out.println("\n=== " + severity + " INCIDENT ===");

            Notifier notifier = createNotifier(severity);

            notifier.send(alertMessage);
        }

        System.out.println("\nAll severity levels processed!");
    }
}
