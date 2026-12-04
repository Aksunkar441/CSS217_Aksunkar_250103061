import java.util.*;
import java.util.function.Consumer;

// JSON DTO used by Modern CRM
class StockJsonDto {
    private final String sku;
    private final int quantity;

    public StockJsonDto(String sku, int quantity) {
        if (sku == null || sku.trim().isEmpty() ||
            !sku.equals(sku.trim()) || sku.length() > 12 ||
            quantity < 0 || quantity > 99_999_999) {
            throw new IllegalArgumentException("Invalid stock data");
        }

        this.sku = sku;
        this.quantity = quantity;
    }

    public String getSku() {
        return sku;
    }

    public int getQuantity() {
        return quantity;
    }

    public String toJson() {
        return "{\"sku\":\"" + escapeJson(sku) +
               "\",\"quantity\":" + quantity + "}";
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\")
                    .replace("\"", "\\\"");
    }

    @Override
    public String toString() {
        return toJson();
    }
}

// Legacy Fixed-Width Record Converter
class FixedWidthInventoryRecord {
    private static final int SKU_WIDTH = 12;
    private static final int QUANTITY_WIDTH = 8;
    private static final int RECORD_LENGTH =
            SKU_WIDTH + QUANTITY_WIDTH;

    public static String encode(StockJsonDto stock) {
        return String.format(
            Locale.ROOT,
            "%-12s%08d",
            stock.getSku(),
            stock.getQuantity()
        );
    }

    public static StockJsonDto decode(String record) {
        if (record == null || record.length() != RECORD_LENGTH) {
            throw new IllegalArgumentException(
                "Invalid fixed-width record length"
            );
        }

        String sku = record.substring(0, SKU_WIDTH).trim();
        String quantityText =
            record.substring(SKU_WIDTH, RECORD_LENGTH).trim();

        if (sku.isEmpty() || quantityText.isEmpty() ||
            !quantityText.matches("\\d+")) {
            throw new IllegalArgumentException(
                "Invalid fixed-width record format"
            );
        }

        int quantity;

        try {
            quantity = Integer.parseInt(quantityText);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "Invalid stock quantity",
                e
            );
        }

        return new StockJsonDto(sku, quantity);
    }
}

// Modern CRM Interface
interface ModernInventoryService {
    void updateStock(StockJsonDto stock);
}

// Legacy ERP Interface
interface LegacyErpSystem {
    void updateStock(String fixedWidthRecord);
}

// Event Source Interfaces
interface ModernStockEventSource {
    void setStockUpdateListener(
        Consumer<StockJsonDto> listener
    );
}

interface LegacyStockEventSource {
    void setStockUpdateListener(
        Consumer<String> listener
    );
}

// Simulated Modern CRM Backend
class ModernCrmClient implements
        ModernInventoryService,
        ModernStockEventSource {

    private final Map<String, StockJsonDto> inventory =
        new HashMap<>();

    private Consumer<StockJsonDto> listener;
    private int updateCount = 0;

    @Override
    public void updateStock(StockJsonDto stock) {
        inventory.put(stock.getSku(), stock);
        updateCount++;

        System.out.println(
            "[CRM] Updated: " + stock.toJson()
        );

        if (listener != null) {
            listener.accept(stock);
        }
    }

    @Override
    public void setStockUpdateListener(
            Consumer<StockJsonDto> listener) {
        this.listener = listener;
    }

    public void externalUpdate(StockJsonDto stock) {
        System.out.println("[CRM] External stock update");
        updateStock(stock);
    }

    public StockJsonDto getStock(String sku) {
        return inventory.get(sku);
    }

    public int getUpdateCount() {
        return updateCount;
    }
}

// Simulated Legacy ERP Backend
class LegacyErpClient implements
        LegacyErpSystem,
        LegacyStockEventSource {

    private final Map<String, Integer> inventory =
        new HashMap<>();

    private Consumer<String> listener;
    private int updateCount = 0;

    @Override
    public void updateStock(String fixedWidthRecord) {
        StockJsonDto stock =
            FixedWidthInventoryRecord.decode(fixedWidthRecord);

        inventory.put(stock.getSku(), stock.getQuantity());
        updateCount++;

        System.out.println(
            "[ERP] Updated fixed-width record: [" +
            fixedWidthRecord + "]"
        );

        if (listener != null) {
            listener.accept(fixedWidthRecord);
        }
    }

    @Override
    public void setStockUpdateListener(
            Consumer<String> listener) {
        this.listener = listener;
    }

    public void externalUpdate(String fixedWidthRecord) {
        System.out.println("[ERP] External stock update");
        updateStock(fixedWidthRecord);
    }

    public Integer getStock(String sku) {
        return inventory.get(sku);
    }

    public int getUpdateCount() {
        return updateCount;
    }
}

// Bidirectional Object Adapter
class BidirectionalInventoryAdapter implements
        ModernInventoryService,
        LegacyErpSystem {

    private enum UpdateSource {
        MODERN,
        LEGACY
    }

    private final ModernInventoryService modernSystem;
    private final LegacyErpSystem legacySystem;

    private final Map<String, StockJsonDto> synchronizedState =
        new HashMap<>();

    // Prevents recursive updates between the two systems
    private boolean synchronizing = false;

    public BidirectionalInventoryAdapter(
            ModernInventoryService modernSystem,
            LegacyErpSystem legacySystem,
            ModernStockEventSource modernEvents,
            LegacyStockEventSource legacyEvents) {

        this.modernSystem = Objects.requireNonNull(modernSystem);
        this.legacySystem = Objects.requireNonNull(legacySystem);

        // Listen for updates originating from either system
        modernEvents.setStockUpdateListener(
            this::handleModernUpdate
        );

        legacyEvents.setStockUpdateListener(
            this::handleLegacyUpdate
        );
    }

    // Modern CRM entry point
    @Override
    public synchronized void updateStock(StockJsonDto stock) {
        Objects.requireNonNull(stock);

        System.out.println("\n[ADAPTER] Update initiated through CRM interface");

        synchronizeStock(stock, null);
    }

    // Legacy ERP entry point
    @Override
    public synchronized void updateStock(String fixedWidthRecord) {
        StockJsonDto stock =
            FixedWidthInventoryRecord.decode(fixedWidthRecord);

        System.out.println("\n[ADAPTER] Update initiated through ERP interface");

        synchronizeStock(stock, null);
    }

    // Handle an update originating directly from Modern CRM
    private synchronized void handleModernUpdate(StockJsonDto stock) {
        if (synchronizing) {
            System.out.println(
                "[ADAPTER] Ignoring recursive CRM callback"
            );
            return;
        }

        System.out.println(
            "[ADAPTER] CRM event received -> synchronizing ERP"
        );

        synchronizeStock(stock, UpdateSource.MODERN);
    }

    // Handle an update originating directly from Legacy ERP
    private synchronized void handleLegacyUpdate(String record) {
        if (synchronizing) {
            System.out.println(
                "[ADAPTER] Ignoring recursive ERP callback"
            );
            return;
        }

        StockJsonDto stock =
            FixedWidthInventoryRecord.decode(record);

        System.out.println(
            "[ADAPTER] ERP event received -> synchronizing CRM"
        );

        synchronizeStock(stock, UpdateSource.LEGACY);
    }

    // Synchronize the source and target systems
    private synchronized void synchronizeStock(
            StockJsonDto stock,
            UpdateSource source) {

        if (synchronizing) {
            return;
        }

        synchronizing = true;

        try {
            synchronizedState.put(stock.getSku(), stock);

            // Update CRM unless CRM was the original source
            if (source != UpdateSource.MODERN) {
                modernSystem.updateStock(stock);
            }

            // Convert JSON DTO into the ERP positional record
            if (source != UpdateSource.LEGACY) {
                String fixedWidthRecord =
                    FixedWidthInventoryRecord.encode(stock);

                legacySystem.updateStock(fixedWidthRecord);
            }

            System.out.println(
                "[ADAPTER] Synchronization completed for " +
                stock.getSku()
            );

        } finally {
            synchronizing = false;
        }
    }

    public synchronized StockJsonDto getSynchronizedStock(String sku) {
        return synchronizedState.get(sku);
    }
}

// Client
public class TwoWayLegacyErpModernCrmInventoryAdapter {

    private static void verifySynchronization(
            String sku,
            int expectedQuantity,
            ModernCrmClient crm,
            LegacyErpClient erp,
            BidirectionalInventoryAdapter adapter) {

        StockJsonDto crmStock = crm.getStock(sku);
        Integer erpQuantity = erp.getStock(sku);
        StockJsonDto adapterStock =
            adapter.getSynchronizedStock(sku);

        if (crmStock == null ||
            erpQuantity == null ||
            adapterStock == null ||
            crmStock.getQuantity() != expectedQuantity ||
            erpQuantity != expectedQuantity ||
            adapterStock.getQuantity() != expectedQuantity) {

            throw new IllegalStateException(
                "Inventory synchronization failed for " + sku
            );
        }
    }

    public static void main(String[] args) {

        ModernCrmClient crm = new ModernCrmClient();
        LegacyErpClient erp = new LegacyErpClient();

        BidirectionalInventoryAdapter adapter =
            new BidirectionalInventoryAdapter(
                crm,
                erp,
                crm,
                erp
            );

        ModernInventoryService modernService = adapter;
        LegacyErpSystem legacySystem = adapter;

        System.out.println("=== Bidirectional Inventory Adapter ===");

        // Test 1: Update through Modern CRM interface
        System.out.println("\n--- Test 1: Modern CRM Update ---");

        StockJsonDto apple =
            new StockJsonDto("SKU-APPLE", 120);

        modernService.updateStock(apple);

        verifySynchronization(
            "SKU-APPLE", 120, crm, erp, adapter
        );

        // Test 2: Update through Legacy ERP interface
        System.out.println("\n--- Test 2: Legacy ERP Update ---");

        String bananaRecord =
            FixedWidthInventoryRecord.encode(
                new StockJsonDto("SKU-BANANA", 75)
            );

        legacySystem.updateStock(bananaRecord);

        verifySynchronization(
            "SKU-BANANA", 75, crm, erp, adapter
        );

        // Test 3: External update directly from CRM
        System.out.println("\n--- Test 3: External CRM Event ---");

        crm.externalUpdate(
            new StockJsonDto("SKU-ORANGE", 40)
        );

        verifySynchronization(
            "SKU-ORANGE", 40, crm, erp, adapter
        );

        // Test 4: External update directly from ERP
        System.out.println("\n--- Test 4: External ERP Event ---");

        String grapeRecord =
            FixedWidthInventoryRecord.encode(
                new StockJsonDto("SKU-GRAPES", 66)
            );

        erp.externalUpdate(grapeRecord);

        verifySynchronization(
            "SKU-GRAPES", 66, crm, erp, adapter
        );

        // Verify that callbacks did not cause recursive updates
        if (crm.getUpdateCount() != 4 ||
            erp.getUpdateCount() != 4) {

            throw new IllegalStateException(
                "Unexpected recursive update detected!"
            );
        }

        System.out.println("\n=== Final Verification ===");

        System.out.println("CRM update count: " +
            crm.getUpdateCount());

        System.out.println("ERP update count: " +
            erp.getUpdateCount());

        System.out.println("All 4 inventory updates synchronized!");
        System.out.println("Bidirectional conversion verified!");
        System.out.println("Recursive update loops prevented!");

        System.out.println("\nAll adapter checks passed!");
    }
}
