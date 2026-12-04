import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

// Subject
interface ForecastService {
    WeatherForecast getForecast(String cityCode);
}

// Immutable response returned by the weather service
final class WeatherForecast {
    private final String cityCode;
    private final String condition;
    private final double temperatureCelsius;

    public WeatherForecast(String cityCode, String condition, double temperatureCelsius) {
        this.cityCode = Objects.requireNonNull(cityCode);
        this.condition = Objects.requireNonNull(condition);
        this.temperatureCelsius = temperatureCelsius;
    }

    public String getCityCode() {
        return cityCode;
    }

    public String getCondition() {
        return condition;
    }

    public double getTemperatureCelsius() {
        return temperatureCelsius;
    }

    @Override
    public String toString() {
        return String.format("%s: %s, %.1f°C", cityCode, condition, temperatureCelsius);
    }
}

// Real Subject: simulates an external weather API
class RemoteWeatherApi implements ForecastService {
    private final Map<String, WeatherForecast> forecasts = new HashMap<>();
    private int requestCount;

    public RemoteWeatherApi() {
        forecasts.put("ALM", new WeatherForecast("ALM", "Cloudy", 8.0));
        forecasts.put("AST", new WeatherForecast("AST", "Windy", -3.0));
    }

    @Override
    public synchronized WeatherForecast getForecast(String cityCode) {
        String key = normalizeCityCode(cityCode);
        requestCount++;
        System.out.println("[REMOTE API] Fetching forecast for " + key);
        WeatherForecast forecast = forecasts.get(key);
        if (forecast == null) {
            throw new IllegalArgumentException("Unknown city code: " + key);
        }
        return forecast;
    }

    public synchronized void updateForecast(String cityCode, String condition, double temperatureCelsius) {
        String key = normalizeCityCode(cityCode);
        forecasts.put(key, new WeatherForecast(key, condition, temperatureCelsius));
    }

    public synchronized int getRequestCount() {
        return requestCount;
    }

    private String normalizeCityCode(String cityCode) {
        if (cityCode == null || cityCode.trim().isEmpty()) {
            throw new IllegalArgumentException("City code cannot be empty");
        }
        return cityCode.trim().toUpperCase();
    }
}

// Virtual caching proxy with a TTL per city code
class CachingForecastProxy implements ForecastService {
    private static final class CacheEntry {
        private final WeatherForecast forecast;
        private final long cachedAtNanos;

        private CacheEntry(WeatherForecast forecast, long cachedAtNanos) {
            this.forecast = forecast;
            this.cachedAtNanos = cachedAtNanos;
        }
    }

    private final ForecastService remoteService;
    private final long ttlNanos;
    private final LongSupplier nanoTime;
    private final Map<String, CacheEntry> cache = new HashMap<>();

    public CachingForecastProxy(ForecastService remoteService, long ttlMillis) {
        this(remoteService, ttlMillis, System::nanoTime);
    }

    // Injectable clock makes TTL behavior deterministic in tests.
    public CachingForecastProxy(ForecastService remoteService, long ttlMillis, LongSupplier nanoTime) {
        this.remoteService = Objects.requireNonNull(remoteService);
        this.nanoTime = Objects.requireNonNull(nanoTime);
        if (ttlMillis <= 0) {
            throw new IllegalArgumentException("TTL must be positive");
        }
        this.ttlNanos = Math.multiplyExact(ttlMillis, 1_000_000L);
    }

    @Override
    public synchronized WeatherForecast getForecast(String cityCode) {
        String key = normalizeCityCode(cityCode);
        long now = nanoTime.getAsLong();
        CacheEntry entry = cache.get(key);

        if (entry != null && now - entry.cachedAtNanos < ttlNanos) {
            System.out.println("[CACHE] HIT for " + key);
            return entry.forecast;
        }

        System.out.println(entry == null
                ? "[CACHE] MISS for " + key
                : "[CACHE] EXPIRED for " + key + "; refreshing");

        WeatherForecast freshForecast = remoteService.getForecast(key);
        cache.put(key, new CacheEntry(freshForecast, now));
        return freshForecast;
    }

    private String normalizeCityCode(String cityCode) {
        if (cityCode == null || cityCode.trim().isEmpty()) {
            throw new IllegalArgumentException("City code cannot be empty");
        }
        return cityCode.trim().toUpperCase();
    }
}

// Client and verification
public class CachingProxyExternalWeatherForecastAPI {
    public static void main(String[] args) {
        RemoteWeatherApi remoteApi = new RemoteWeatherApi();
        AtomicLong testClock = new AtomicLong(0L);
        ForecastService weather = new CachingForecastProxy(remoteApi, 1_000L, testClock::get);

        System.out.println("=== Caching Proxy: Weather Forecast ===");

        WeatherForecast first = weather.getForecast("alm");
        WeatherForecast cached = weather.getForecast("ALM");
        if (first != cached || remoteApi.getRequestCount() != 1) {
            throw new IllegalStateException("Repeated request was not served from cache");
        }

        weather.getForecast("AST");
        if (remoteApi.getRequestCount() != 2) {
            throw new IllegalStateException("Cache was not keyed by city code");
        }

        remoteApi.updateForecast("ALM", "Snow", -2.5);
        testClock.addAndGet(1_001_000_000L); // Advance beyond the 1-second TTL.
        WeatherForecast refreshed = weather.getForecast("ALM");

        if (!"Snow".equals(refreshed.getCondition())
                || refreshed.getTemperatureCelsius() != -2.5
                || remoteApi.getRequestCount() != 3) {
            throw new IllegalStateException("Expired cache entry was not refreshed");
        }

        System.out.println("Initial: " + first);
        System.out.println("Cached:   " + cached);
        System.out.println("Refreshed:" + refreshed);
        System.out.println("Remote API calls: " + remoteApi.getRequestCount());
        System.out.println("All caching proxy checks passed!");
    }
}
