import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

// Subject
interface SmsGateway {
    void sendMessage(String recipient, String text);
}

// Real Subject
class CarrierSmsGateway implements SmsGateway {
    private final List<String> sentMessages = new ArrayList<>();

    @Override
    public synchronized void sendMessage(String recipient, String text) {
        String message = "to=" + recipient + ", text=" + text;
        sentMessages.add(message);
        System.out.println("[CARRIER] SMS sent: " + message);
    }

    public synchronized List<String> getSentMessages() {
        return new ArrayList<>(sentMessages);
    }
}

// Access violation raised when a client exceeds its quota.
class RateLimitExceededException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public RateLimitExceededException(String message) {
        super(message);
    }
}

// Shared sliding-window quota manager, keyed by client identity.
class SlidingWindowQuota {
    private final int maxRequests;
    private final long windowMillis;
    private final LongSupplier currentTimeMillis;
    private final Map<String, Deque<Long>> requestsByClient = new HashMap<>();

    public SlidingWindowQuota(int maxRequests, long windowMillis) {
        this(maxRequests, windowMillis, System::currentTimeMillis);
    }

    public SlidingWindowQuota(int maxRequests, long windowMillis, LongSupplier currentTimeMillis) {
        if (maxRequests <= 0 || windowMillis <= 0) {
            throw new IllegalArgumentException("Quota and window must be positive");
        }
        this.maxRequests = maxRequests;
        this.windowMillis = windowMillis;
        this.currentTimeMillis = Objects.requireNonNull(currentTimeMillis);
    }

    public synchronized boolean tryAcquire(String clientKey) {
        long now = currentTimeMillis.getAsLong();
        Deque<Long> timestamps = requestsByClient.computeIfAbsent(
                clientKey, key -> new ArrayDeque<>());

        // Requests at the exact window boundary are no longer in the window.
        while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= windowMillis) {
            timestamps.removeFirst();
        }

        if (timestamps.size() >= maxRequests) {
            return false;
        }

        timestamps.addLast(now);
        return true;
    }

    public synchronized int getCurrentUsage(String clientKey) {
        Deque<Long> timestamps = requestsByClient.get(clientKey);
        if (timestamps == null) {
            return 0;
        }
        long now = currentTimeMillis.getAsLong();
        while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= windowMillis) {
            timestamps.removeFirst();
        }
        return timestamps.size();
    }
}

// Protection proxy. Each proxy instance is scoped to one client key;
// multiple instances share the same SlidingWindowQuota.
class RateLimitProxy implements SmsGateway {
    private final SmsGateway carrier;
    private final String clientKey;
    private final SlidingWindowQuota quota;

    public RateLimitProxy(SmsGateway carrier, String clientKey, SlidingWindowQuota quota) {
        this.carrier = Objects.requireNonNull(carrier);
        this.quota = Objects.requireNonNull(quota);
        if (clientKey == null || clientKey.trim().isEmpty()) {
            throw new IllegalArgumentException("Client key cannot be empty");
        }
        this.clientKey = clientKey;
    }

    @Override
    public void sendMessage(String recipient, String text) {
        if (recipient == null || recipient.trim().isEmpty() || text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("Recipient and message text are required");
        }

        if (!quota.tryAcquire(clientKey)) {
            throw new RateLimitExceededException(
                    "SMS quota exceeded for client: " + clientKey);
        }

        System.out.println("[RATE LIMIT] Allowed request for " + clientKey
                + " (" + quota.getCurrentUsage(clientKey) + " in current window)");
        carrier.sendMessage(recipient, text);
    }
}

// Client and verification
public class RateLimitingSmsGatewayProxy {
    public static void main(String[] args) {
        CarrierSmsGateway carrier = new CarrierSmsGateway();
        AtomicTestClock clock = new AtomicTestClock();
        SlidingWindowQuota sharedQuota = new SlidingWindowQuota(2, 1_000L, clock::get);

        SmsGateway clientA = new RateLimitProxy(carrier, "client-A", sharedQuota);
        SmsGateway clientB = new RateLimitProxy(carrier, "client-B", sharedQuota);

        System.out.println("=== Sliding-Window SMS Rate-Limit Proxy ===");
        clientA.sendMessage("+77010000001", "First message");
        clientA.sendMessage("+77010000001", "Second message");

        boolean rejected = false;
        try {
            clientA.sendMessage("+77010000001", "Third message");
        } catch (RateLimitExceededException expected) {
            rejected = true;
            System.out.println("[RATE LIMIT] Rejected: " + expected.getMessage());
        }
        if (!rejected || carrier.getSentMessages().size() != 2) {
            throw new IllegalStateException("Client A quota was not enforced");
        }

        // Quotas are independent per client key.
        clientB.sendMessage("+77020000002", "Client B is still allowed");
        if (carrier.getSentMessages().size() != 3) {
            throw new IllegalStateException("Per-client quota isolation failed");
        }

        // Advance beyond the sliding window; client A can send again.
        clock.advance(1_001L);
        clientA.sendMessage("+77010000001", "Quota window renewed");

        if (carrier.getSentMessages().size() != 4) {
            throw new IllegalStateException("Expired requests were not removed");
        }

        System.out.println("Forwarded SMS count: " + carrier.getSentMessages().size());
        System.out.println("All rate-limit proxy checks passed!");
    }

    private static final class AtomicTestClock {
        private long now;
        synchronized long get() { return now; }
        synchronized void advance(long millis) { now += millis; }
    }
}
