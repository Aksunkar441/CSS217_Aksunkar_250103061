import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

// Subject
interface InventoryLookup {
    InventoryAvailability checkAvailability(String itemId);
}

// Native domain response returned to the caller.
final class InventoryAvailability {
    private final String itemId;
    private final boolean available;
    private final int quantity;

    public InventoryAvailability(String itemId, boolean available, int quantity) {
        this.itemId = Objects.requireNonNull(itemId);
        if (quantity < 0 || available != (quantity > 0)) {
            throw new IllegalArgumentException("Inconsistent inventory response");
        }
        this.available = available;
        this.quantity = quantity;
    }

    public String getItemId() { return itemId; }
    public boolean isAvailable() { return available; }
    public int getQuantity() { return quantity; }

    @Override
    public String toString() {
        return "InventoryAvailability{" +
                "itemId='" + itemId + '\'' +
                ", available=" + available +
                ", quantity=" + quantity +
                '}';
    }
}

// Simulated socket transport boundary.
interface SocketTransport {
    byte[] exchange(byte[] requestPayload, int timeoutMillis) throws IOException;
}

// Simulated remote server/transport. Requests and responses cross this boundary as bytes.
class SimulatedSocketTransport implements SocketTransport {
    private final Map<String, Integer> inventory = new HashMap<>();
    private int timeoutsRemaining;
    private int requestCount;

    public SimulatedSocketTransport(Map<String, Integer> inventory, int initialTimeouts) {
        if (initialTimeouts < 0) {
            throw new IllegalArgumentException("Initial timeout count cannot be negative");
        }
        this.inventory.putAll(Objects.requireNonNull(inventory));
        this.timeoutsRemaining = initialTimeouts;
    }

    @Override
    public synchronized byte[] exchange(byte[] requestPayload, int timeoutMillis) throws IOException {
        requestCount++;
        System.out.println("[TRANSPORT] Sending serialized request, attempt " + requestCount);

        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException("Timeout must be positive");
        }
        if (timeoutsRemaining > 0) {
            timeoutsRemaining--;
            throw new SocketTimeoutException("Simulated RPC response timeout");
        }

        String itemId = decodeRequest(requestPayload);
        int quantity = inventory.getOrDefault(itemId, 0);
        return encodeResponse(quantity > 0, quantity);
    }

    public synchronized int getRequestCount() {
        return requestCount;
    }

    private String decodeRequest(byte[] payload) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            String operation = input.readUTF();
            if (!"CHECK_AVAILABILITY".equals(operation)) {
                throw new IOException("Unsupported RPC operation: " + operation);
            }
            String itemId = input.readUTF();
            if (input.available() != 0 || itemId.trim().isEmpty()) {
                throw new IOException("Malformed RPC request payload");
            }
            return itemId;
        }
    }

    private byte[] encodeResponse(boolean available, int quantity) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeBoolean(available);
            output.writeInt(quantity);
        }
        return bytes.toByteArray();
    }
}

// Remote Proxy: serializes, sends, retries timeouts, and deserializes.
class RemoteInventoryProxy implements InventoryLookup {
    private final SocketTransport transport;
    private final int timeoutMillis;
    private final int maxAttempts;
    private final long initialBackoffMillis;

    public RemoteInventoryProxy(SocketTransport transport, int timeoutMillis,
                                int maxAttempts, long initialBackoffMillis) {
        this.transport = Objects.requireNonNull(transport);
        if (timeoutMillis <= 0 || maxAttempts <= 0 || initialBackoffMillis < 0) {
            throw new IllegalArgumentException("Invalid RPC retry configuration");
        }
        this.timeoutMillis = timeoutMillis;
        this.maxAttempts = maxAttempts;
        this.initialBackoffMillis = initialBackoffMillis;
    }

    @Override
    public InventoryAvailability checkAvailability(String itemId) {
        if (itemId == null || itemId.trim().isEmpty()) {
            throw new IllegalArgumentException("Item ID cannot be empty");
        }

        final byte[] requestPayload;
        try {
            requestPayload = marshalRequest(itemId);
        } catch (IOException e) {
            throw new IllegalStateException("Could not serialize inventory request", e);
        }

        long backoff = initialBackoffMillis;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                byte[] responsePayload = transport.exchange(requestPayload, timeoutMillis);
                return unmarshalResponse(itemId, responsePayload);
            } catch (SocketTimeoutException timeout) {
                System.out.println("[RPC PROXY] Timeout on attempt " + attempt);
                if (attempt == maxAttempts) {
                    throw new IllegalStateException("Inventory RPC timed out after "
                            + maxAttempts + " attempts", timeout);
                }
                sleepBeforeRetry(backoff);
                backoff = Math.min(backoff * 2, 5_000L);
            } catch (IOException e) {
                throw new IllegalStateException("Inventory RPC transport failed", e);
            }
        }
        throw new IllegalStateException("Inventory RPC failed unexpectedly");
    }

    private byte[] marshalRequest(String itemId) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeUTF("CHECK_AVAILABILITY");
            output.writeUTF(itemId);
        }
        return bytes.toByteArray();
    }

    private InventoryAvailability unmarshalResponse(String itemId, byte[] payload) throws IOException {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            boolean available = input.readBoolean();
            int quantity = input.readInt();
            if (input.available() != 0) {
                throw new IOException("Unexpected trailing bytes in RPC response");
            }
            return new InventoryAvailability(itemId, available, quantity);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid RPC response payload", e);
        }
    }

    private void sleepBeforeRetry(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("RPC retry interrupted", e);
        }
    }
}

// Client and verification
public class RemoteRpcInventoryServiceProxy {
    public static void main(String[] args) {
        Map<String, Integer> stock = new HashMap<>();
        stock.put("SKU-100", 8);
        stock.put("SKU-200", 0);

        // The first two transport attempts simulate socket timeouts.
        SimulatedSocketTransport transport = new SimulatedSocketTransport(stock, 2);
        InventoryLookup inventory = new RemoteInventoryProxy(transport, 500, 3, 10);

        System.out.println("=== Remote RPC Inventory Proxy ===");
        InventoryAvailability available = inventory.checkAvailability("SKU-100");
        InventoryAvailability unavailable = inventory.checkAvailability("SKU-999");

        System.out.println(available);
        System.out.println(unavailable);

        if (!available.isAvailable() || available.getQuantity() != 8) {
            throw new IllegalStateException("Available inventory response was incorrect");
        }
        if (unavailable.isAvailable() || unavailable.getQuantity() != 0) {
            throw new IllegalStateException("Unavailable inventory response was incorrect");
        }
        if (transport.getRequestCount() != 4) {
            throw new IllegalStateException("Timeout retry count was incorrect");
        }

        System.out.println("Serialized request / response verified!");
        System.out.println("Timeout retries verified!");
        System.out.println("Native response unmarshalling verified!");
        System.out.println("Transport requests: " + transport.getRequestCount());
        System.out.println("All remote RPC proxy checks passed!");
    }
}
