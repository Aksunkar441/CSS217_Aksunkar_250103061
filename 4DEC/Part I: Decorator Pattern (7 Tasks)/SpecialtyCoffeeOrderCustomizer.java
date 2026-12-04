import java.util.Objects;

// Component
interface Beverage {
    String getDescription();
    double getCost();
}

// Concrete Components
class HouseBlend implements Beverage {
    @Override
    public String getDescription() {
        return "House Blend";
    }

    @Override
    public double getCost() {
        return 2.50;
    }
}

class DarkRoast implements Beverage {
    @Override
    public String getDescription() {
        return "Dark Roast";
    }

    @Override
    public double getCost() {
        return 3.00;
    }
}

// Base Decorator
abstract class CondimentDecorator implements Beverage {
    protected final Beverage beverage;

    public CondimentDecorator(Beverage beverage) {
        this.beverage = Objects.requireNonNull(beverage);
    }
}

// Concrete Decorators
class SteamedMilk extends CondimentDecorator {
    public SteamedMilk(Beverage beverage) {
        super(beverage);
    }

    @Override
    public String getDescription() {
        return beverage.getDescription() + ", Steamed Milk";
    }

    @Override
    public double getCost() {
        return beverage.getCost() + 0.50;
    }
}

class CaramelDrizzle extends CondimentDecorator {
    public CaramelDrizzle(Beverage beverage) {
        super(beverage);
    }

    @Override
    public String getDescription() {
        return beverage.getDescription() + ", Caramel Drizzle";
    }

    @Override
    public double getCost() {
        return beverage.getCost() + 0.70;
    }
}

class WhippedCream extends CondimentDecorator {
    public WhippedCream(Beverage beverage) {
        super(beverage);
    }

    @Override
    public String getDescription() {
        return beverage.getDescription() + ", Whipped Cream";
    }

    @Override
    public double getCost() {
        return beverage.getCost() + 0.60;
    }
}

// Client
public class SpecialtyCoffeeOrderCustomizer {

    public static void printOrder(Beverage beverage) {
        System.out.printf("%s | Total: $%.2f%n",
                beverage.getDescription(),
                beverage.getCost());
    }

    public static void main(String[] args) {

        Beverage order1 = new HouseBlend();
        order1 = new SteamedMilk(order1);
        order1 = new CaramelDrizzle(order1);
        order1 = new WhippedCream(order1);

        Beverage order2 = new DarkRoast();
        order2 = new CaramelDrizzle(order2);
        order2 = new SteamedMilk(order2);

        System.out.println("=== Specialty Coffee Orders ===");

        printOrder(order1);
        printOrder(order2);

        if (Math.abs(order1.getCost() - 4.30) > 0.001 ||
            Math.abs(order2.getCost() - 4.20) > 0.001) {
            throw new IllegalStateException("Price calculation failed!");
        }

        System.out.println("All price calculations verified!");
    }
}
