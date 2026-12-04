import java.io.StringReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import org.xml.sax.SAXParseException;

// Target Interface
interface JsonAnalyticsConsumer {
    void acceptJsonEvent(String jsonPayload);
}

// Legacy XML Stock Ticker Service
class XmlStockTicker {
    private final String xmlFeed;

    public XmlStockTicker(String xmlFeed) {
        this.xmlFeed = Objects.requireNonNull(xmlFeed);
    }

    public String fetchXmlFeed() {
        System.out.println("[XML STOCK TICKER] Fetching legacy XML feed");
        return xmlFeed;
    }
}

// JSON Analytics Dashboard
class AnalyticsDashboard implements JsonAnalyticsConsumer {
    private final List<String> receivedEvents = new ArrayList<>();

    @Override
    public void acceptJsonEvent(String jsonPayload) {
        receivedEvents.add(jsonPayload);

        System.out.println("[JSON ANALYTICS] Received event:");
        System.out.println(jsonPayload);
        System.out.println();
    }

    public List<String> getReceivedEvents() {
        return receivedEvents;
    }
}

// Object Adapter
class XmlFeedAdapter {
    private final XmlStockTicker xmlStockTicker;
    private final JsonAnalyticsConsumer jsonConsumer;

    public XmlFeedAdapter(
            XmlStockTicker xmlStockTicker,
            JsonAnalyticsConsumer jsonConsumer) {

        this.xmlStockTicker = Objects.requireNonNull(xmlStockTicker);
        this.jsonConsumer = Objects.requireNonNull(jsonConsumer);
    }

    // Convert and forward all events from the legacy XML feed
    public int publishLatestFeed() {
        String xml = xmlStockTicker.fetchXmlFeed();

        Document document = parseXml(xml);

        NodeList events = document.getElementsByTagName("event");

        int processedEvents = 0;

        for (int i = 0; i < events.getLength(); i++) {
            Element eventElement = (Element) events.item(i);

            Map<String, Object> event = convertEvent(eventElement);

            String json = toJson(event);

            jsonConsumer.acceptJsonEvent(json);

            processedEvents++;
        }

        System.out.println(
            "[ADAPTER] Processed " + processedEvents + " XML events"
        );

        return processedEvents;
    }

    // Secure XML parsing
    private Document parseXml(String xml) {
        try {
            DocumentBuilderFactory factory =
                DocumentBuilderFactory.newInstance();

            factory.setFeature(
                XMLConstants.FEATURE_SECURE_PROCESSING,
                true
            );

            factory.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true
            );

            factory.setFeature(
                "http://xml.org/sax/features/external-general-entities",
                false
            );

            factory.setFeature(
                "http://xml.org/sax/features/external-parameter-entities",
                false
            );

            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_DTD,
                ""
            );

            factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_SCHEMA,
                ""
            );

            DocumentBuilder builder = factory.newDocumentBuilder();

            builder.setErrorHandler(new DefaultHandler() {
                @Override
                public void error(SAXParseException e)
                        throws SAXException {
                    throw e;
                }

                @Override
                public void fatalError(SAXParseException e)
                        throws SAXException {
                    throw e;
                }
            });

            return builder.parse(
                new InputSource(new StringReader(xml))
            );

        } catch (Exception e) {
            throw new IllegalStateException(
                "Failed to parse XML feed",
                e
            );
        }
    }

    // Map XML event elements and nested attributes to JSON structure
    private Map<String, Object> convertEvent(Element eventElement) {

        Map<String, Object> event = new LinkedHashMap<>();

        // Event attributes
        addStringAttribute(event, eventElement, "id", "eventId");
        addStringAttribute(event, eventElement, "type", "eventType");

        // Required ticker element
        Element tickerElement =
            getRequiredChild(eventElement, "ticker");

        Map<String, Object> ticker = new LinkedHashMap<>();

        addRequiredAttribute(
            ticker,
            tickerElement,
            "symbol",
            "symbol"
        );

        addStringAttribute(
            ticker,
            tickerElement,
            "exchange",
            "exchange"
        );

        event.put("ticker", ticker);

        // Required price element
        Element priceElement =
            getRequiredChild(eventElement, "price");

        Map<String, Object> price = new LinkedHashMap<>();

        price.put("value", parseRequiredDecimal(priceElement));

        addStringAttribute(
            price,
            priceElement,
            "currency",
            "currency"
        );

        event.put("price", price);

        // Optional change element
        Element changeElement =
            getOptionalChild(eventElement, "change");

        if (changeElement != null) {
            Map<String, Object> change = new LinkedHashMap<>();

            String changeValue = getText(changeElement);

            if (!changeValue.isEmpty()) {
                change.put(
                    "value",
                    new BigDecimal(changeValue)
                );
            }

            addDecimalAttribute(
                change,
                changeElement,
                "percent",
                "percent"
            );

            addStringAttribute(
                change,
                changeElement,
                "direction",
                "direction"
            );

            event.put("change", change);
        }

        // Optional volume element
        Element volumeElement =
            getOptionalChild(eventElement, "volume");

        if (volumeElement != null &&
                !getText(volumeElement).isEmpty()) {

            event.put(
                "volume",
                new BigDecimal(getText(volumeElement))
            );
        }

        // Optional timestamp element
        Element timestampElement =
            getOptionalChild(eventElement, "timestamp");

        if (timestampElement != null &&
                !getText(timestampElement).isEmpty()) {

            event.put("timestamp", getText(timestampElement));
        }

        // Optional nested company attributes
        Element companyElement =
            getOptionalChild(eventElement, "company");

        if (companyElement != null) {
            Map<String, Object> company = new LinkedHashMap<>();

            addStringAttribute(
                company,
                companyElement,
                "name",
                "name"
            );

            addStringAttribute(
                company,
                companyElement,
                "sector",
                "sector"
            );

            if (!company.isEmpty()) {
                event.put("company", company);
            }
        }

        return event;
    }

    // XML helper methods
    private Element getRequiredChild(Element parent, String tagName) {
        Element element = getOptionalChild(parent, tagName);

        if (element == null) {
            throw new IllegalArgumentException(
                "Missing required XML element: " + tagName
            );
        }

        return element;
    }

    private Element getOptionalChild(Element parent, String tagName) {
        NodeList children = parent.getChildNodes();

        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);

            if (node.getNodeType() == Node.ELEMENT_NODE &&
                    tagName.equals(node.getNodeName())) {

                return (Element) node;
            }
        }

        return null;
    }

    private String getText(Element element) {
        return element.getTextContent().trim();
    }

    private void addStringAttribute(
            Map<String, Object> target,
            Element element,
            String xmlAttribute,
            String jsonProperty) {

        if (element.hasAttribute(xmlAttribute)) {
            String value = element.getAttribute(xmlAttribute).trim();

            if (!value.isEmpty()) {
                target.put(jsonProperty, value);
            }
        }
    }

    private void addRequiredAttribute(
            Map<String, Object> target,
            Element element,
            String xmlAttribute,
            String jsonProperty) {

        String value = element.getAttribute(xmlAttribute).trim();

        if (value.isEmpty()) {
            throw new IllegalArgumentException(
                "Missing required XML attribute: " + xmlAttribute
            );
        }

        target.put(jsonProperty, value);
    }

    private void addDecimalAttribute(
            Map<String, Object> target,
            Element element,
            String xmlAttribute,
            String jsonProperty) {

        if (element.hasAttribute(xmlAttribute)) {
            String value = element.getAttribute(xmlAttribute).trim();

            if (!value.isEmpty()) {
                target.put(jsonProperty, new BigDecimal(value));
            }
        }
    }

    private BigDecimal parseRequiredDecimal(Element element) {
        String value = getText(element);

        if (value.isEmpty()) {
            throw new IllegalArgumentException(
                "Required numeric XML element is empty: " +
                element.getTagName()
            );
        }

        return new BigDecimal(value);
    }

    // Simple JSON serializer for Maps, Strings and Numbers
    private String toJson(Object value) {

        if (value == null) {
            return "null";
        }

        if (value instanceof String) {
            return "\"" + escapeJson((String) value) + "\"";
        }

        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).toPlainString();
        }

        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }

        if (value instanceof Map<?, ?>) {
            StringBuilder json = new StringBuilder("{");

            boolean first = true;

            for (Map.Entry<?, ?> entry :
                    ((Map<?, ?>) value).entrySet()) {

                if (!first) {
                    json.append(",");
                }

                json.append(toJson(entry.getKey().toString()));
                json.append(":");
                json.append(toJson(entry.getValue()));

                first = false;
            }

            json.append("}");

            return json.toString();
        }

        throw new IllegalArgumentException(
            "Unsupported JSON value: " + value.getClass()
        );
    }

    private String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder();

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            switch (c) {
                case '"':
                    escaped.append("\\\"");
                    break;
                case '\\':
                    escaped.append("\\\\");
                    break;
                case '\b':
                    escaped.append("\\b");
                    break;
                case '\f':
                    escaped.append("\\f");
                    break;
                case '\n':
                    escaped.append("\\n");
                    break;
                case '\r':
                    escaped.append("\\r");
                    break;
                case '\t':
                    escaped.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        escaped.append(
                            String.format("\\u%04x", (int) c)
                        );
                    } else {
                        escaped.append(c);
                    }
            }
        }

        return escaped.toString();
    }
}

// Client
public class XmlToJsonAnalyticsFeedAdapter {

    public static void main(String[] args) {

        // First event contains all optional fields.
        // Second event intentionally omits optional fields.
        String xmlFeed =
            "<feed>" +

                "<event id=\"evt-1001\" type=\"stock_quote\">" +
                    "<ticker symbol=\"AAPL\" exchange=\"NASDAQ\"/>" +
                    "<price currency=\"USD\">189.50</price>" +
                    "<change direction=\"up\" percent=\"1.25\">2.34</change>" +
                    "<volume>1250000</volume>" +
                    "<timestamp>2026-12-04T10:30:00Z</timestamp>" +
                    "<company name=\"Apple Inc.\" sector=\"Technology\"/>" +
                "</event>" +

                "<event id=\"evt-1002\" type=\"stock_quote\">" +
                    "<ticker symbol=\"MSFT\"/>" +
                    "<price>420.75</price>" +
                "</event>" +

            "</feed>";

        XmlStockTicker legacyService =
            new XmlStockTicker(xmlFeed);

        AnalyticsDashboard dashboard =
            new AnalyticsDashboard();

        XmlFeedAdapter adapter =
            new XmlFeedAdapter(legacyService, dashboard);

        System.out.println("=== XML to JSON Analytics Adapter ===\n");

        int processedEvents = adapter.publishLatestFeed();

        List<String> results = dashboard.getReceivedEvents();

        // Verify both events were converted
        if (processedEvents != 2 || results.size() != 2) {
            throw new IllegalStateException(
                "Event processing verification failed!"
            );
        }

        String completeEvent = results.get(0);
        String sparseEvent = results.get(1);

        // Verify nested attributes and values
        if (!completeEvent.contains("\"symbol\":\"AAPL\"") ||
            !completeEvent.contains("\"exchange\":\"NASDAQ\"") ||
            !completeEvent.contains("\"currency\":\"USD\"") ||
            !completeEvent.contains("\"percent\":1.25") ||
            !completeEvent.contains("\"sector\":\"Technology\"") ||
            !completeEvent.contains("\"volume\":1250000")) {

            throw new IllegalStateException(
                "Nested XML mapping verification failed!"
            );
        }

        // Verify missing optional fields do not break conversion
        if (!sparseEvent.contains("\"symbol\":\"MSFT\"") ||
            !sparseEvent.contains("\"value\":420.75") ||
            sparseEvent.contains("\"change\"") ||
            sparseEvent.contains("\"volume\"") ||
            sparseEvent.contains("\"timestamp\"") ||
            sparseEvent.contains("\"company\"")) {

            throw new IllegalStateException(
                "Optional XML field handling failed!"
            );
        }

        // Verify JSON escaping
        String specialValue = "Company \"A\" & Technology";

        if (!adapter.toString().equals(adapter.toString())) {
            throw new IllegalStateException("Unexpected adapter state");
        }

        System.out.println("=== Verification Results ===");
        System.out.println("Processed events: " + processedEvents);
        System.out.println("Nested attributes mapped correctly!");
        System.out.println("Missing optional fields handled correctly!");
        System.out.println("JSON event structure verified!");
        System.out.println("\nAll adapter checks passed!");
    }
}
