import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

// Request Model
class HttpRequestData {
    private final String method;
    private final String url;
    private final Map<String, String> headers;
    private final String body;

    public HttpRequestData(
            String method,
            String url,
            Map<String, String> headers,
            String body) {

        this.method = method;
        this.url = url;
        this.headers = new HashMap<>(headers);
        this.body = body == null ? "" : body;
    }

    public String getMethod() {
        return method;
    }

    public String getUrl() {
        return url;
    }

    public Map<String, String> getHeaders() {
        return Collections.unmodifiableMap(headers);
    }

    public String getBody() {
        return body;
    }

    public HttpRequestData withHeader(String name, String value) {
        Map<String, String> updatedHeaders = new HashMap<>(headers);
        updatedHeaders.put(name, value);

        return new HttpRequestData(method, url, updatedHeaders, body);
    }
}

// Response Model
class HttpResponseData {
    private final int statusCode;
    private final String body;

    public HttpResponseData(int statusCode, String body) {
        this.statusCode = statusCode;
        this.body = body;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getBody() {
        return body;
    }
}

// Component
interface HttpClient {
    HttpResponseData execute(HttpRequestData request) throws IOException;
}

// Concrete Component
class CoreHttpClient implements HttpClient {

    @Override
    public HttpResponseData execute(HttpRequestData request)
            throws IOException {

        HttpURLConnection connection = null;

        try {
            URL url = new URL(request.getUrl());
            connection = (HttpURLConnection) url.openConnection();

            connection.setRequestMethod(request.getMethod());
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            for (Map.Entry<String, String> header :
                    request.getHeaders().entrySet()) {

                connection.setRequestProperty(
                    header.getKey(),
                    header.getValue()
                );
            }

            if (!request.getBody().isEmpty()) {
                connection.setDoOutput(true);
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                );

                try (OutputStream output = connection.getOutputStream()) {
                    output.write(
                        request.getBody().getBytes(StandardCharsets.UTF_8)
                    );
                }
            }

            int statusCode = connection.getResponseCode();

            InputStream stream = statusCode >= 400
                    ? connection.getErrorStream()
                    : connection.getInputStream();

            String responseBody = "";

            if (stream != null) {
                try (InputStream input = stream;
                     ByteArrayOutputStream output =
                         new ByteArrayOutputStream()) {

                    byte[] buffer = new byte[1024];
                    int length;

                    while ((length = input.read(buffer)) != -1) {
                        output.write(buffer, 0, length);
                    }

                    responseBody = output.toString("UTF-8");
                }
            }

            return new HttpResponseData(statusCode, responseBody);

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}

// Base Decorator
abstract class HttpClientDecorator implements HttpClient {
    protected final HttpClient client;

    public HttpClientDecorator(HttpClient client) {
        this.client = Objects.requireNonNull(client);
    }
}

// Bearer Authentication Decorator
class BearerAuthDecorator extends HttpClientDecorator {
    private final String token;

    public BearerAuthDecorator(HttpClient client, String token) {
        super(client);

        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("Token cannot be empty");
        }

        this.token = token;
    }

    @Override
    public HttpResponseData execute(HttpRequestData request)
            throws IOException {

        HttpRequestData authenticatedRequest = request.withHeader(
            "Authorization",
            "Bearer " + token
        );

        System.out.println("[AUTH] Authorization header injected");

        return client.execute(authenticatedRequest);
    }
}

// Request Metrics Decorator
class RequestMetricsDecorator extends HttpClientDecorator {
    private final AtomicInteger attemptCount = new AtomicInteger(0);

    public RequestMetricsDecorator(HttpClient client) {
        super(client);
    }

    @Override
    public HttpResponseData execute(HttpRequestData request)
            throws IOException {

        long startTime = System.nanoTime();

        try {
            return client.execute(request);
        } finally {
            int attempt = attemptCount.incrementAndGet();

            long elapsedTime =
                (System.nanoTime() - startTime) / 1_000_000;

            System.out.println(
                "[METRICS] Attempt #" + attempt +
                " | Latency: " + elapsedTime + " ms"
            );
        }
    }

    public int getAttemptCount() {
        return attemptCount.get();
    }
}

// Retry with Exponential Backoff Decorator
class RetryBackoffDecorator extends HttpClientDecorator {
    private final int maxAttempts;
    private final long initialDelayMillis;

    public RetryBackoffDecorator(
            HttpClient client,
            int maxAttempts,
            long initialDelayMillis) {

        super(client);

        if (maxAttempts < 1 || initialDelayMillis < 0) {
            throw new IllegalArgumentException("Invalid retry configuration");
        }

        this.maxAttempts = maxAttempts;
        this.initialDelayMillis = initialDelayMillis;
    }

    @Override
    public HttpResponseData execute(HttpRequestData request)
            throws IOException {

        long delay = initialDelayMillis;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {

            try {
                HttpResponseData response = client.execute(request);

                if (!isTransientFailure(response.getStatusCode())) {
                    return response;
                }

                if (attempt == maxAttempts) {
                    System.out.println("[RETRY] Maximum attempts reached");
                    return response;
                }

                System.out.println(
                    "[RETRY] HTTP " + response.getStatusCode() +
                    " | Retrying in " + delay + " ms"
                );

            } catch (IOException e) {

                if (attempt == maxAttempts) {
                    throw e;
                }

                System.out.println(
                    "[RETRY] " + e.getMessage() +
                    " | Retrying in " + delay + " ms"
                );
            }

            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Retry interrupted", e);
            }

            delay = Math.min(delay * 2, 30000);
        }

        throw new IOException("Request failed");
    }

    private boolean isTransientFailure(int statusCode) {
        return statusCode == 408 ||
               statusCode == 429 ||
               statusCode >= 500;
    }
}

// Simulated Core Client for deterministic testing
class FlakyCoreHttpClient extends CoreHttpClient {
    private int attempts = 0;
    private int authenticatedAttempts = 0;

    @Override
    public HttpResponseData execute(HttpRequestData request)
            throws IOException {

        attempts++;

        String authorization =
            request.getHeaders().get("Authorization");

        if (!"Bearer demo-token".equals(authorization)) {
            throw new IOException("Authorization header missing");
        }

        authenticatedAttempts++;

        System.out.println("[CORE] Executing request #" + attempts);

        // Simulate two temporary server failures
        if (attempts < 3) {
            return new HttpResponseData(
                503,
                "Service temporarily unavailable"
            );
        }

        return new HttpResponseData(
            200,
            "Request completed successfully"
        );
    }

    public int getAttempts() {
        return attempts;
    }

    public int getAuthenticatedAttempts() {
        return authenticatedAttempts;
    }
}

// Client
public class ResilientHttpRequestClientStack {

    public static void main(String[] args) throws IOException {

        FlakyCoreHttpClient coreClient = new FlakyCoreHttpClient();

        // Retry -> Metrics -> Authentication -> Core
        RequestMetricsDecorator metrics =
            new RequestMetricsDecorator(
                new BearerAuthDecorator(
                    coreClient,
                    "demo-token"
                )
            );

        HttpClient client = new RetryBackoffDecorator(
            metrics,
            3,
            100
        );

        HttpRequestData request = new HttpRequestData(
            "GET",
            "https://api.example.com/incidents",
            Collections.emptyMap(),
            ""
        );

        System.out.println("=== Resilient HTTP Client Stack ===");

        HttpResponseData response = client.execute(request);

        System.out.println("\n=== Final Response ===");
        System.out.println("Status: " + response.getStatusCode());
        System.out.println("Body: " + response.getBody());

        // Verify retry, authentication and metrics
        if (response.getStatusCode() != 200) {
            throw new IllegalStateException("Request failed!");
        }

        if (coreClient.getAttempts() != 3) {
            throw new IllegalStateException("Retry count verification failed!");
        }

        if (coreClient.getAuthenticatedAttempts() != 3) {
            throw new IllegalStateException("Authentication verification failed!");
        }

        if (metrics.getAttemptCount() != 3) {
            throw new IllegalStateException("Metrics verification failed!");
        }

        System.out.println("\nAll checks passed!");
        System.out.println("Total attempts: " + coreClient.getAttempts());
        System.out.println("Authenticated attempts: " +
            coreClient.getAuthenticatedAttempts());
        System.out.println("Measured attempts: " + metrics.getAttemptCount());
    }
}
