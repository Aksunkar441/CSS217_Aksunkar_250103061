import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

// Subject
interface DatabaseChannel {
    void execute(String statement);
    void release();
}

// Real Subject
class PhysicalDbConnection {
    private boolean closed;
    private int executedStatementCount;

    public synchronized void execute(String statement) {
        if (closed) {
            throw new IllegalStateException("Physical database connection is closed");
        }
        executedStatementCount++;
        System.out.println("[PHYSICAL DB] Executing: " + statement);
    }

    public synchronized void close() {
        if (!closed) {
            closed = true;
            System.out.println("[PHYSICAL DB] Connection physically closed");
        }
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    public synchronized int getExecutedStatementCount() {
        return executedStatementCount;
    }
}

// Smart reference proxy. Each retained handle has its own release state,
// while all handles share the same physical connection and reference count.
class SmartConnectionProxy implements DatabaseChannel {
    private static final class SharedConnection {
        private final PhysicalDbConnection physicalConnection;
        private int referenceCount = 1;
        private boolean closed;

        private SharedConnection(PhysicalDbConnection physicalConnection) {
            this.physicalConnection = physicalConnection;
        }
    }

    private final SharedConnection shared;
    private final AtomicBoolean released = new AtomicBoolean(false);

    public SmartConnectionProxy(PhysicalDbConnection physicalConnection) {
        this.shared = new SharedConnection(Objects.requireNonNull(physicalConnection));
    }

    private SmartConnectionProxy(SharedConnection shared) {
        this.shared = shared;
    }

    // Acquiring a retained handle increments the shared reference count.
    public SmartConnectionProxy retain() {
        synchronized (shared) {
            ensureHandleActive();
            if (shared.closed) {
                throw new IllegalStateException("Connection is already closed");
            }
            shared.referenceCount++;
            System.out.println("[PROXY] Reference acquired. Active references: " + shared.referenceCount);
            return new SmartConnectionProxy(shared);
        }
    }

    @Override
    public void execute(String statement) {
        if (statement == null || statement.trim().isEmpty()) {
            throw new IllegalArgumentException("SQL statement cannot be empty");
        }
        synchronized (shared) {
            ensureHandleActive();
            if (shared.closed) {
                throw new IllegalStateException("Connection is already closed");
            }
            System.out.println("[SQL LOG] " + Instant.now() + " | " + statement);
            shared.physicalConnection.execute(statement);
        }
    }

    @Override
    public void release() {
        if (!released.compareAndSet(false, true)) {
            return; // Releasing the same handle twice is harmless.
        }

        synchronized (shared) {
            if (shared.referenceCount <= 0) {
                throw new IllegalStateException("Invalid connection reference count");
            }
            shared.referenceCount--;
            System.out.println("[PROXY] Reference released. Active references: " + shared.referenceCount);
            if (shared.referenceCount == 0) {
                shared.closed = true;
                shared.physicalConnection.close();
            }
        }
    }

    public int getActiveReferenceCount() {
        synchronized (shared) {
            return shared.referenceCount;
        }
    }

    public boolean isPhysicallyClosed() {
        return shared.physicalConnection.isClosed();
    }

    private void ensureHandleActive() {
        if (released.get()) {
            throw new IllegalStateException("This connection handle has been released");
        }
    }
}

// Client and verification
public class SmartReferenceConnectionPoolProxy {
    public static void main(String[] args) {
        PhysicalDbConnection physical = new PhysicalDbConnection();
        SmartConnectionProxy firstHandle = new SmartConnectionProxy(physical);
        SmartConnectionProxy secondHandle = firstHandle.retain();

        System.out.println("=== Smart Reference / Connection Proxy ===");
        firstHandle.execute("SELECT * FROM products");
        secondHandle.execute("UPDATE products SET stock = 12 WHERE id = 7");

        firstHandle.release();
        if (physical.isClosed() || secondHandle.getActiveReferenceCount() != 1) {
            throw new IllegalStateException("Connection closed while a reference was still active");
        }

        secondHandle.execute("SELECT stock FROM products WHERE id = 7");
        secondHandle.release();

        if (!physical.isClosed() || physical.getExecutedStatementCount() != 3) {
            throw new IllegalStateException("Connection lifecycle verification failed");
        }

        boolean releasedHandleRejected = false;
        try {
            secondHandle.execute("SELECT 1");
        } catch (IllegalStateException expected) {
            releasedHandleRejected = true;
            System.out.println("[PROXY] Released handle correctly rejected further execution");
        }

        if (!releasedHandleRejected) {
            throw new IllegalStateException("Released handle remained usable");
        }

        System.out.println("All smart connection proxy checks passed!");
    }
}
