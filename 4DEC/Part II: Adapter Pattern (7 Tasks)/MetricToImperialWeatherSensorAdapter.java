import java.util.Locale;
import java.util.Objects;

// Target Interface
interface WeatherDisplay {
    double getTemperatureCelsius();
    double getWindSpeedKmh();
}

// Adaptee: Legacy Weather Station
class FahrenheitWeatherStation {
    private final double temperatureFahrenheit;
    private final double windSpeedMph;

    public FahrenheitWeatherStation(
            double temperatureFahrenheit,
            double windSpeedMph) {
        this.temperatureFahrenheit = temperatureFahrenheit;
        this.windSpeedMph = windSpeedMph;
    }

    public double getTemperatureFahrenheit() {
        return temperatureFahrenheit;
    }

    public double getWindSpeedMph() {
        return windSpeedMph;
    }
}

// Object Adapter
class LegacySensorAdapter implements WeatherDisplay {
    private final FahrenheitWeatherStation station;

    public LegacySensorAdapter(FahrenheitWeatherStation station) {
        this.station = Objects.requireNonNull(station);
    }

    @Override
    public double getTemperatureCelsius() {
        return (station.getTemperatureFahrenheit() - 32) * 5.0 / 9.0;
    }

    @Override
    public double getWindSpeedKmh() {
        return station.getWindSpeedMph() * 1.609344;
    }
}

// Existing Dashboard Module (unchanged)
class WeatherDashboard {

    public void displayWeather(WeatherDisplay weather) {
        System.out.println("=== Weather Dashboard ===");

        System.out.printf(
            Locale.US,
            "Temperature: %.2f °C%n",
            weather.getTemperatureCelsius()
        );

        System.out.printf(
            Locale.US,
            "Wind Speed: %.2f km/h%n",
            weather.getWindSpeedKmh()
        );
    }
}

// Client
public class MetricToImperialWeatherSensorAdapter {

    public static void main(String[] args) {

        // Legacy sensor provides imperial measurements
        FahrenheitWeatherStation legacyStation =
            new FahrenheitWeatherStation(77.0, 10.0);

        // Adapt legacy sensor to the expected interface
        WeatherDisplay adapter =
            new LegacySensorAdapter(legacyStation);

        // Existing dashboard works without modifications
        WeatherDashboard dashboard = new WeatherDashboard();
        dashboard.displayWeather(adapter);

        // Verify conversion accuracy
        double expectedTemperature = 25.0;
        double expectedWindSpeed = 16.09344;

        if (Math.abs(
                adapter.getTemperatureCelsius() - expectedTemperature
            ) > 0.0001 ||
            Math.abs(
                adapter.getWindSpeedKmh() - expectedWindSpeed
            ) > 0.0001) {

            throw new IllegalStateException(
                "Weather conversion verification failed!"
            );
        }

        // Verify original legacy sensor remains unchanged
        if (legacyStation.getTemperatureFahrenheit() != 77.0 ||
            legacyStation.getWindSpeedMph() != 10.0) {

            throw new IllegalStateException(
                "Legacy sensor was unexpectedly modified!"
            );
        }

        System.out.println("\nAll conversions verified!");
        System.out.println("Legacy sensor remains unchanged!");
        System.out.println("Dashboard compatibility verified!");
    }
}
