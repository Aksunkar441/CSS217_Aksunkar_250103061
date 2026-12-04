import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

// Subject
interface ConfigDataset {
    String getValue(String key);
    void setValue(String key, String value);
}

// Real Subject. Represents a large configuration dataset in memory.
class HeavyConfigStore implements ConfigDataset {
    private final Map<String, String> values;
    private final CloneTracker cloneTracker;

    private static final class CloneTracker {
        private int cloneCount;
    }

    public HeavyConfigStore(Map<String, String> initialValues) {
        System.out.println("[HEAVY STORE] Loading configuration dataset into memory");
        this.values = new HashMap<>(Objects.requireNonNull(initialValues));
        this.cloneTracker = new CloneTracker();
    }

    private HeavyConfigStore(Map<String, String> values, CloneTracker cloneTracker) {
        this.values = new HashMap<>(values);
        this.cloneTracker = cloneTracker;
        cloneTracker.cloneCount++;
        System.out.println("[HEAVY STORE] Created private copy-on-write clone");
    }

    @Override
    public synchronized String getValue(String key) {
        return values.get(key);
    }

    @Override
    public synchronized void setValue(String key, String value) {
        validateKeyAndValue(key, value);
        values.put(key, value);
    }

    public synchronized HeavyConfigStore copy() {
        return new HeavyConfigStore(values, cloneTracker);
    }

    public synchronized Map<String, String> snapshot() {
        return Collections.unmodifiableMap(new HashMap<>(values));
    }

    public synchronized int getCloneCount() {
        return cloneTracker.cloneCount;
    }

    private void validateKeyAndValue(String key, String value) {
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalArgumentException("Configuration key cannot be empty");
        }
        Objects.requireNonNull(value, "Configuration value cannot be null");
    }
}

// Virtual proxy implementing lazy copy-on-write behavior.
// Each proxy shares the original read-only store until its first mutation.
class CopyOnWriteProxy implements ConfigDataset {
    private final HeavyConfigStore sharedReadOnlyStore;
    private HeavyConfigStore privateCopy;

    public CopyOnWriteProxy(HeavyConfigStore sharedReadOnlyStore) {
        this.sharedReadOnlyStore = Objects.requireNonNull(sharedReadOnlyStore);
    }

    @Override
    public synchronized String getValue(String key) {
        validateKey(key);
        return currentStore().getValue(key);
    }

    @Override
    public synchronized void setValue(String key, String value) {
        validateKey(key);
        Objects.requireNonNull(value, "Configuration value cannot be null");

        if (privateCopy == null) {
            privateCopy = sharedReadOnlyStore.copy();
        }
        privateCopy.setValue(key, value);
    }

    public synchronized boolean hasPrivateCopy() {
        return privateCopy != null;
    }

    public synchronized Map<String, String> snapshot() {
        return currentStore().snapshot();
    }

    private HeavyConfigStore currentStore() {
        return privateCopy == null ? sharedReadOnlyStore : privateCopy;
    }

    private void validateKey(String key) {
        if (key == null || key.trim().isEmpty()) {
            throw new IllegalArgumentException("Configuration key cannot be empty");
        }
    }
}

// Client and verification
public class LazyCopyOnWriteConfigurationDatasetProxy {
    public static void main(String[] args) {
        Map<String, String> initialConfig = new HashMap<>();
        initialConfig.put("theme", "light");
        initialConfig.put("timeout", "30");
        initialConfig.put("region", "eu-west");

        HeavyConfigStore sharedStore = new HeavyConfigStore(initialConfig);
        ConfigDataset userA = new CopyOnWriteProxy(sharedStore);
        ConfigDataset userB = new CopyOnWriteProxy(sharedStore);
        CopyOnWriteProxy proxyA = (CopyOnWriteProxy) userA;
        CopyOnWriteProxy proxyB = (CopyOnWriteProxy) userB;

        System.out.println("=== Lazy Copy-on-Write Configuration Proxy ===");
        System.out.println("User A theme: " + userA.getValue("theme"));
        System.out.println("User B theme: " + userB.getValue("theme"));

        if (proxyA.hasPrivateCopy() || proxyB.hasPrivateCopy()
                || sharedStore.getCloneCount() != 0) {
            throw new IllegalStateException("A clone was created before the first write");
        }

        // First write by A creates only A's private copy.
        userA.setValue("theme", "dark");
        if (!proxyA.hasPrivateCopy() || proxyB.hasPrivateCopy()
                || sharedStore.getCloneCount() != 1) {
            throw new IllegalStateException("First-write cloning failed for proxy A");
        }

        // B still reads the original shared dataset.
        if (!"light".equals(userB.getValue("theme"))
                || !"light".equals(sharedStore.getValue("theme"))) {
            throw new IllegalStateException("Proxy A modified the shared dataset");
        }

        // B gets its own copy only when B performs its first mutation.
        userB.setValue("timeout", "60");
        if (!proxyB.hasPrivateCopy() || sharedStore.getCloneCount() != 2) {
            throw new IllegalStateException("First-write cloning failed for proxy B");
        }

        if (!"dark".equals(userA.getValue("theme"))
                || !"light".equals(userB.getValue("theme"))
                || !"30".equals(userA.getValue("timeout"))
                || !"60".equals(userB.getValue("timeout"))) {
            throw new IllegalStateException("Per-proxy copy isolation failed");
        }

        System.out.println("User A config: " + proxyA.snapshot());
        System.out.println("User B config: " + proxyB.snapshot());
        System.out.println("Shared config: " + sharedStore.snapshot());
        System.out.println("Private clones created: " + sharedStore.getCloneCount());
        System.out.println("Lazy cloning verified!");
        System.out.println("Shared read-only state preserved!");
        System.out.println("Independent proxy mutations verified!");
        System.out.println("All copy-on-write proxy checks passed!");
    }
}
