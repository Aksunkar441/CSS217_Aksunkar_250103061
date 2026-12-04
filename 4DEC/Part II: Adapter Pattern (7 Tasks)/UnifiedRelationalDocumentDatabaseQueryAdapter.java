import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

// Filter Operators
enum FilterOperator {
    EQUALS,
    GREATER_THAN,
    LESS_THAN,
    CONTAINS
}

// Filter Predicate
class FilterPredicate {
    private final String field;
    private final FilterOperator operator;
    private final Object value;

    public FilterPredicate(
            String field,
            FilterOperator operator,
            Object value) {

        if (field == null || field.trim().isEmpty()) {
            throw new IllegalArgumentException("Filter field is required");
        }

        this.field = field;
        this.operator = Objects.requireNonNull(operator);
        this.value = Objects.requireNonNull(value);
    }

    public String getField() {
        return field;
    }

    public FilterOperator getOperator() {
        return operator;
    }

    public Object getValue() {
        return value;
    }
}

// Query Request
class QueryRequest {
    private final List<FilterPredicate> filters;
    private final int pageSize;
    private final String pageToken;

    public QueryRequest(
            List<FilterPredicate> filters,
            int pageSize,
            String pageToken) {

        if (pageSize <= 0 || pageSize > 100) {
            throw new IllegalArgumentException(
                "Page size must be between 1 and 100"
            );
        }

        this.filters = new ArrayList<>(filters);
        this.pageSize = pageSize;
        this.pageToken = pageToken;
    }

    public List<FilterPredicate> getFilters() {
        return Collections.unmodifiableList(filters);
    }

    public int getPageSize() {
        return pageSize;
    }

    public String getPageToken() {
        return pageToken;
    }
}

// Normalized Domain Entity
class Product {
    private final String id;
    private final String name;
    private final BigDecimal price;
    private final List<String> tags;
    private final int totalStock;

    public Product(
            String id,
            String name,
            BigDecimal price,
            List<String> tags,
            int totalStock) {

        this.id = id;
        this.name = name;
        this.price = price;
        this.tags = new ArrayList<>(tags);
        this.totalStock = totalStock;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public List<String> getTags() {
        return Collections.unmodifiableList(tags);
    }

    public int getTotalStock() {
        return totalStock;
    }

    @Override
    public String toString() {
        return "Product{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", price=" + price +
                ", tags=" + tags +
                ", totalStock=" + totalStock +
                '}';
    }
}

// Normalized Pagination Result
class PageResult<T> {
    private final List<T> items;
    private final String nextPageToken;

    public PageResult(List<T> items, String nextPageToken) {
        this.items = new ArrayList<>(items);
        this.nextPageToken = nextPageToken;
    }

    public List<T> getItems() {
        return Collections.unmodifiableList(items);
    }

    public String getNextPageToken() {
        return nextPageToken;
    }

    public boolean hasNextPage() {
        return nextPageToken != null;
    }
}

// Target Interface
interface RepositoryQueryInterface {
    PageResult<Product> find(QueryRequest request);
}

// NoSQL Driver Page
class DocumentPage {
    private final List<Map<String, Object>> documents;
    private final String nextCursor;

    public DocumentPage(
            List<Map<String, Object>> documents,
            String nextCursor) {

        this.documents = documents;
        this.nextCursor = nextCursor;
    }

    public List<Map<String, Object>> getDocuments() {
        return documents;
    }

    public String getNextCursor() {
        return nextCursor;
    }
}

// Incompatible NoSQL Document Driver
class NoSqlDocumentDriver {
    private final List<Map<String, Object>> documents;

    public NoSqlDocumentDriver(
            List<Map<String, Object>> documents) {

        this.documents = new ArrayList<>(documents);
    }

    // Legacy driver uses:
    // document filter + integer-based offset cursor
    public DocumentPage query(
            Map<String, Object> documentFilter,
            int limit,
            String cursor) {

        System.out.println("[NOSQL DRIVER] Query filter: " +
            documentFilter);

        int offset = parseCursor(cursor);

        List<Map<String, Object>> matchingDocuments =
            new ArrayList<>();

        for (Map<String, Object> document : documents) {
            if (matches(document, documentFilter)) {
                matchingDocuments.add(document);
            }
        }

        if (offset > matchingDocuments.size()) {
            throw new IllegalArgumentException(
                "Invalid pagination cursor"
            );
        }

        int endIndex = Math.min(
            offset + limit,
            matchingDocuments.size()
        );

        List<Map<String, Object>> result =
            new ArrayList<>(
                matchingDocuments.subList(offset, endIndex)
            );

        String nextCursor = endIndex < matchingDocuments.size()
            ? "offset:" + endIndex
            : null;

        System.out.println(
            "[NOSQL DRIVER] Returned " + result.size() +
            " documents"
        );

        return new DocumentPage(result, nextCursor);
    }

    private int parseCursor(String cursor) {
        if (cursor == null) {
            return 0;
        }

        if (!cursor.startsWith("offset:")) {
            throw new IllegalArgumentException(
                "Invalid driver cursor"
            );
        }

        try {
            int offset = Integer.parseInt(
                cursor.substring("offset:".length())
            );

            if (offset < 0) {
                throw new IllegalArgumentException(
                    "Negative cursor offset"
                );
            }

            return offset;

        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "Malformed driver cursor",
                e
            );
        }
    }

    // Evaluate translated document query operators
    private boolean matches(
            Map<String, Object> document,
            Map<String, Object> filter) {

        for (Map.Entry<String, Object> entry :
                filter.entrySet()) {

            Object actualValue = getNestedValue(
                document,
                entry.getKey()
            );

            Map<?, ?> condition =
                (Map<?, ?>) entry.getValue();

            for (Map.Entry<?, ?> operator :
                    condition.entrySet()) {

                if (!matchesOperator(
                        actualValue,
                        operator.getKey().toString(),
                        operator.getValue())) {

                    return false;
                }
            }
        }

        return true;
    }

    private Object getNestedValue(
            Map<String, Object> document,
            String path) {

        Object current = document;

        for (String part : path.split("\\.")) {
            if (!(current instanceof Map<?, ?>)) {
                return null;
            }

            current = ((Map<?, ?>) current).get(part);
        }

        return current;
    }

    private boolean matchesOperator(
            Object actual,
            String operator,
            Object expected) {

        if (actual == null) {
            return false;
        }

        switch (operator) {
            case "$eq":
                return valuesEqual(actual, expected);

            case "$gt":
                return compareValues(actual, expected) > 0;

            case "$lt":
                return compareValues(actual, expected) < 0;

            case "$contains":
                List<Object> values = new ArrayList<>();
                flattenValues(actual, values);

                for (Object value : values) {
                    if (valuesEqual(value, expected)) {
                        return true;
                    }
                }

                return false;

            default:
                throw new IllegalArgumentException(
                    "Unsupported NoSQL operator: " + operator
                );
        }
    }

    private boolean valuesEqual(Object first, Object second) {
        if (first instanceof Number &&
            second instanceof Number) {

            return new BigDecimal(first.toString()).compareTo(
                new BigDecimal(second.toString())
            ) == 0;
        }

        return Objects.equals(first, second);
    }

    private int compareValues(Object first, Object second) {
        if (first instanceof Number &&
            second instanceof Number) {

            return new BigDecimal(first.toString()).compareTo(
                new BigDecimal(second.toString())
            );
        }

        return first.toString().compareTo(second.toString());
    }

    private void flattenValues(
            Object value,
            List<Object> result) {

        if (value instanceof Collection<?>) {
            for (Object item : (Collection<?>) value) {
                flattenValues(item, result);
            }
        } else {
            result.add(value);
        }
    }
}

// Object Adapter
class DocumentQueryAdapter implements RepositoryQueryInterface {
    private final NoSqlDocumentDriver driver;

    public DocumentQueryAdapter(NoSqlDocumentDriver driver) {
        this.driver = Objects.requireNonNull(driver);
    }

    @Override
    public PageResult<Product> find(QueryRequest request) {
        Objects.requireNonNull(request);

        // Translate relational-style predicates
        // into NoSQL document query syntax
        Map<String, Object> documentFilter =
            translateFilters(request.getFilters());

        // Convert unified page token into driver cursor
        String driverCursor =
            decodePageToken(request.getPageToken());

        DocumentPage documentPage = driver.query(
            documentFilter,
            request.getPageSize(),
            driverCursor
        );

        // Normalize document results into domain entities
        List<Product> products = new ArrayList<>();

        for (Map<String, Object> document :
                documentPage.getDocuments()) {

            products.add(convertToProduct(document));
        }

        // Convert driver cursor into an opaque page token
        String nextPageToken =
            encodePageToken(documentPage.getNextCursor());

        return new PageResult<>(products, nextPageToken);
    }

    // Field mapping between domain and document schema
    private String mapField(String field) {
        switch (field) {
            case "id":
                return "_id";

            case "name":
                return "name";

            case "price":
                return "pricing.amount";

            case "tag":
                return "metadata.tags";

            default:
                throw new IllegalArgumentException(
                    "Unsupported filter field: " + field
                );
        }
    }

    // Translate predicates into document operators
    private Map<String, Object> translateFilters(
            List<FilterPredicate> filters) {

        Map<String, Object> translated = new LinkedHashMap<>();

        for (FilterPredicate predicate : filters) {
            String documentField =
                mapField(predicate.getField());

            if (translated.containsKey(documentField)) {
                throw new IllegalArgumentException(
                    "Duplicate filter field: " +
                    predicate.getField()
                );
            }

            String operator;

            switch (predicate.getOperator()) {
                case EQUALS:
                    operator = "$eq";
                    break;

                case GREATER_THAN:
                    operator = "$gt";
                    break;

                case LESS_THAN:
                    operator = "$lt";
                    break;

                case CONTAINS:
                    operator = "$contains";
                    break;

                default:
                    throw new IllegalArgumentException(
                        "Unsupported filter operator"
                    );
            }

            Map<String, Object> condition =
                new LinkedHashMap<>();

            condition.put(operator, predicate.getValue());

            translated.put(documentField, condition);
        }

        return translated;
    }

    // Decode the unified token into the legacy cursor
    private String decodePageToken(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }

        try {
            String decoded = new String(
                Base64.getUrlDecoder().decode(token),
                StandardCharsets.UTF_8
            );

            if (!decoded.matches("offset:\\d+")) {
                throw new IllegalArgumentException(
                    "Invalid page token content"
                );
            }

            return decoded;

        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                "Invalid pagination token",
                e
            );
        }
    }

    // Encode the legacy cursor as a unified opaque token
    private String encodePageToken(String cursor) {
        if (cursor == null) {
            return null;
        }

        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                cursor.getBytes(StandardCharsets.UTF_8)
            );
    }

    // Map a NoSQL document into a normalized Product
    private Product convertToProduct(
            Map<String, Object> document) {

        String id = requiredString(document.get("_id"));
        String name = requiredString(document.get("name"));

        Map<?, ?> pricing =
            requiredMap(document.get("pricing"));

        Object rawPrice = pricing.get("amount");

        if (!(rawPrice instanceof Number)) {
            throw new IllegalArgumentException(
                "Invalid product price"
            );
        }

        BigDecimal price =
            new BigDecimal(rawPrice.toString());

        Map<?, ?> metadata =
            requiredMap(document.get("metadata"));

        // Flatten nested tag arrays
        List<String> tags = new ArrayList<>();

        flattenStrings(metadata.get("tags"), tags);

        // Flatten nested warehouse stock arrays
        Map<?, ?> inventory =
            requiredMap(document.get("inventory"));

        List<Integer> stockLevels = new ArrayList<>();

        flattenStock(
            inventory.get("warehouses"),
            stockLevels
        );

        int totalStock = 0;

        for (int quantity : stockLevels) {
            totalStock = Math.addExact(totalStock, quantity);
        }

        return new Product(
            id,
            name,
            price,
            tags,
            totalStock
        );
    }

    // Recursively flatten nested string arrays
    private void flattenStrings(
            Object value,
            List<String> result) {

        if (value instanceof Collection<?>) {
            for (Object item : (Collection<?>) value) {
                flattenStrings(item, result);
            }

        } else if (value instanceof String) {
            result.add((String) value);
        }
    }

    // Recursively collect stock quantities from nested structures
    private void flattenStock(
            Object value,
            List<Integer> result) {

        if (value instanceof Collection<?>) {
            for (Object item : (Collection<?>) value) {
                flattenStock(item, result);
            }

        } else if (value instanceof Map<?, ?>) {
            Object levels =
                ((Map<?, ?>) value).get("stockLevels");

            if (levels != null) {
                flattenStock(levels, result);
            }

        } else if (value instanceof Number) {
            int quantity = ((Number) value).intValue();

            if (quantity < 0) {
                throw new IllegalArgumentException(
                    "Negative stock quantity"
                );
            }

            result.add(quantity);
        }
    }

    private String requiredString(Object value) {
        if (!(value instanceof String) ||
            ((String) value).isEmpty()) {

            throw new IllegalArgumentException(
                "Missing required document string"
            );
        }

        return (String) value;
    }

    private Map<?, ?> requiredMap(Object value) {
        if (!(value instanceof Map<?, ?>)) {
            throw new IllegalArgumentException(
                "Invalid nested document structure"
            );
        }

        return (Map<?, ?>) value;
    }
}

// Client
public class UnifiedRelationalDocumentDatabaseQueryAdapter {

    private static Map<String, Object> createProductDocument(
            String id,
            String name,
            String price,
            Object nestedTags,
            Object nestedStock) {

        Map<String, Object> document = new LinkedHashMap<>();

        document.put("_id", id);
        document.put("name", name);

        Map<String, Object> pricing = new LinkedHashMap<>();
        pricing.put("amount", new BigDecimal(price));

        document.put("pricing", pricing);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("tags", nestedTags);

        document.put("metadata", metadata);

        Map<String, Object> inventory = new LinkedHashMap<>();
        inventory.put("warehouses", nestedStock);

        document.put("inventory", inventory);

        return document;
    }

    private static void verify(
            boolean condition,
            String message) {

        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    public static void main(String[] args) {

        // Simulate a NoSQL collection with nested arrays
        List<Map<String, Object>> documents = new ArrayList<>();

        documents.add(
            createProductDocument(
                "P-100",
                "Wireless Mouse",
                "29.99",
                Arrays.asList(
                    Arrays.asList("electronics", "accessories"),
                    Arrays.asList("wireless")
                ),
                Arrays.asList(
                    Arrays.asList(
                        mapOf("stockLevels", Arrays.asList(10, 5))
                    ),
                    Arrays.asList(
                        mapOf("stockLevels", Arrays.asList(7))
                    )
                )
            )
        );

        documents.add(
            createProductDocument(
                "P-200",
                "Mechanical Keyboard",
                "79.50",
                Arrays.asList(
                    Arrays.asList("electronics"),
                    Arrays.asList(
                        "accessories",
                        Arrays.asList("mechanical")
                    )
                ),
                Arrays.asList(
                    mapOf("stockLevels", Arrays.asList(3, 4))
                )
            )
        );

        documents.add(
            createProductDocument(
                "P-300",
                "Office Desk Mat",
                "15.00",
                Arrays.asList(
                    Arrays.asList("office", "accessories")
                ),
                Arrays.asList(
                    mapOf("stockLevels", Arrays.asList(20))
                )
            )
        );

        NoSqlDocumentDriver driver =
            new NoSqlDocumentDriver(documents);

        RepositoryQueryInterface repository =
            new DocumentQueryAdapter(driver);

        // Query: price > 20 AND tag contains "electronics"
        List<FilterPredicate> filters = Arrays.asList(
            new FilterPredicate(
                "price",
                FilterOperator.GREATER_THAN,
                new BigDecimal("20")
            ),
            new FilterPredicate(
                "tag",
                FilterOperator.CONTAINS,
                "electronics"
            )
        );

        System.out.println(
            "=== Relational & Document Query Adapter ==="
        );

        // First page
        System.out.println("\n--- Page 1 ---");

        QueryRequest firstRequest =
            new QueryRequest(filters, 1, null);

        PageResult<Product> firstPage =
            repository.find(firstRequest);

        for (Product product : firstPage.getItems()) {
            System.out.println(product);
        }

        verify(
            firstPage.getItems().size() == 1,
            "First page size verification failed"
        );

        Product firstProduct = firstPage.getItems().get(0);

        verify(
            firstProduct.getId().equals("P-100"),
            "First product verification failed"
        );

        // Verify nested arrays were flattened
        verify(
            firstProduct.getTags().equals(
                Arrays.asList(
                    "electronics",
                    "accessories",
                    "wireless"
                )
            ),
            "Tag flattening verification failed"
        );

        verify(
            firstProduct.getTotalStock() == 22,
            "Stock flattening verification failed"
        );

        verify(
            firstPage.hasNextPage(),
            "Next page token was not generated"
        );

        // Verify page token is opaque, not the driver's raw cursor
        verify(
            !firstPage.getNextPageToken().equals("offset:1"),
            "Driver cursor was not normalized"
        );

        // Second page using the unified page token
        System.out.println("\n--- Page 2 ---");

        QueryRequest secondRequest =
            new QueryRequest(
                filters,
                1,
                firstPage.getNextPageToken()
            );

        PageResult<Product> secondPage =
            repository.find(secondRequest);

        for (Product product : secondPage.getItems()) {
            System.out.println(product);
        }

        verify(
            secondPage.getItems().size() == 1,
            "Second page size verification failed"
        );

        Product secondProduct = secondPage.getItems().get(0);

        verify(
            secondProduct.getId().equals("P-200"),
            "Second product verification failed"
        );

        verify(
            secondProduct.getTotalStock() == 7,
            "Second product stock verification failed"
        );

        verify(
            !secondPage.hasNextPage(),
            "Unexpected additional page"
        );

        System.out.println("\n=== Verification Results ===");
        System.out.println("Filter translation verified!");
        System.out.println("Nested tag arrays flattened!");
        System.out.println("Nested stock arrays flattened!");
        System.out.println("Domain entities normalized!");
        System.out.println("Pagination cursor mapping verified!");
        System.out.println("No duplicate records between pages!");
        System.out.println("\nAll adapter checks passed!");
    }

    private static Map<String, Object> mapOf(
            String key,
            Object value) {

        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }
}
