import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

// Cart Item
class CartItem {
    private final String name;
    private final BigDecimal price;
    private final int quantity;

    public CartItem(String name, String price, int quantity) {
        this.name = name;
        this.price = new BigDecimal(price);
        this.quantity = quantity;

        if (this.price.signum() < 0 || quantity <= 0) {
            throw new IllegalArgumentException("Invalid cart item");
        }
    }

    public String getName() {
        return name;
    }

    public BigDecimal getTotalPrice() {
        return price.multiply(BigDecimal.valueOf(quantity));
    }
}

// Calculation Result
class CartSummary {
    private final BigDecimal subtotal;
    private final BigDecimal discount;
    private final BigDecimal tax;
    private final BigDecimal shipping;

    public CartSummary(
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal tax,
            BigDecimal shipping) {

        this.subtotal = subtotal;
        this.discount = discount;
        this.tax = tax;
        this.shipping = shipping;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscount() {
        return discount;
    }

    public BigDecimal getDiscountedSubtotal() {
        return subtotal.subtract(discount)
                .max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getTax() {
        return tax;
    }

    public BigDecimal getShipping() {
        return shipping;
    }

    public BigDecimal getTotal() {
        return getDiscountedSubtotal()
                .add(tax)
                .add(shipping)
                .setScale(2, RoundingMode.HALF_UP);
    }

    public CartSummary addDiscount(BigDecimal amount) {
        BigDecimal appliedDiscount = amount
                .min(getDiscountedSubtotal())
                .max(BigDecimal.ZERO);

        return new CartSummary(
                subtotal,
                discount.add(appliedDiscount),
                tax,
                shipping
        );
    }

    public CartSummary withTax(BigDecimal tax) {
        return new CartSummary(subtotal, discount, tax, shipping);
    }

    public CartSummary withShipping(BigDecimal shipping) {
        return new CartSummary(subtotal, discount, tax, shipping);
    }
}

// Component
interface CartCalculator {
    CartSummary calculateTotal(List<CartItem> items);
}

// Concrete Component
class BaseCartCalculator implements CartCalculator {

    @Override
    public CartSummary calculateTotal(List<CartItem> items) {
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2);

        for (CartItem item : items) {
            subtotal = subtotal.add(item.getTotalPrice());
        }

        System.out.println("[BASE] Calculated subtotal: $" + subtotal);

        return new CartSummary(
                subtotal,
                BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2)
        );
    }
}

// Base Decorator
abstract class CartCalculatorDecorator implements CartCalculator {
    protected final CartCalculator calculator;

    public CartCalculatorDecorator(CartCalculator calculator) {
        this.calculator = Objects.requireNonNull(calculator);
    }
}

// Percentage Coupon Decorator
class PercentageCouponDecorator extends CartCalculatorDecorator {
    private final BigDecimal percentage;

    public PercentageCouponDecorator(
            CartCalculator calculator,
            BigDecimal percentage) {

        super(calculator);

        if (percentage.signum() < 0 ||
                percentage.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Invalid percentage");
        }

        this.percentage = percentage;
    }

    @Override
    public CartSummary calculateTotal(List<CartItem> items) {
        CartSummary summary = calculator.calculateTotal(items);

        BigDecimal discount = summary.getDiscountedSubtotal()
                .multiply(percentage)
                .setScale(2, RoundingMode.HALF_UP);

        System.out.println(
                "[COUPON] Percentage discount: $" + discount
        );

        return summary.addDiscount(discount);
    }
}

// Flat Voucher Decorator
class FlatVoucherDecorator extends CartCalculatorDecorator {
    private final BigDecimal voucherAmount;

    public FlatVoucherDecorator(
            CartCalculator calculator,
            BigDecimal voucherAmount) {

        super(calculator);

        if (voucherAmount.signum() < 0) {
            throw new IllegalArgumentException("Invalid voucher amount");
        }

        this.voucherAmount = voucherAmount;
    }

    @Override
    public CartSummary calculateTotal(List<CartItem> items) {
        CartSummary summary = calculator.calculateTotal(items);

        BigDecimal discount = voucherAmount
                .min(summary.getDiscountedSubtotal());

        System.out.println(
                "[VOUCHER] Flat discount: $" + discount
        );

        return summary.addDiscount(discount);
    }
}

// Regional Tax Decorator
class RegionalTaxDecorator extends CartCalculatorDecorator {
    private final BigDecimal taxRate;

    public RegionalTaxDecorator(
            CartCalculator calculator,
            BigDecimal taxRate) {

        super(calculator);

        if (taxRate.signum() < 0 ||
                taxRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Invalid tax rate");
        }

        this.taxRate = taxRate;
    }

    @Override
    public CartSummary calculateTotal(List<CartItem> items) {
        CartSummary summary = calculator.calculateTotal(items);

        // Tax is applied after all discounts
        BigDecimal taxableAmount = summary.getDiscountedSubtotal();

        BigDecimal tax = taxableAmount
                .multiply(taxRate)
                .setScale(2, RoundingMode.HALF_UP);

        System.out.println(
                "[TAX] Tax on discounted subtotal: $" + tax
        );

        return summary.withTax(tax);
    }
}

// Free Shipping Threshold Decorator
class FreeShippingThresholdDecorator extends CartCalculatorDecorator {
    private final BigDecimal threshold;
    private final BigDecimal shippingCost;

    public FreeShippingThresholdDecorator(
            CartCalculator calculator,
            BigDecimal threshold,
            BigDecimal shippingCost) {

        super(calculator);

        if (threshold.signum() < 0 || shippingCost.signum() < 0) {
            throw new IllegalArgumentException("Invalid shipping configuration");
        }

        this.threshold = threshold;
        this.shippingCost = shippingCost;
    }

    @Override
    public CartSummary calculateTotal(List<CartItem> items) {
        CartSummary summary = calculator.calculateTotal(items);

        // Evaluate free shipping against the post-discount subtotal
        BigDecimal discountedSubtotal = summary.getDiscountedSubtotal();

        boolean freeShipping =
                discountedSubtotal.compareTo(threshold) >= 0;

        BigDecimal shipping = freeShipping
                ? BigDecimal.ZERO.setScale(2)
                : shippingCost;

        System.out.println(
                "[SHIPPING] Post-discount subtotal: $" +
                discountedSubtotal
        );

        System.out.println(
                freeShipping
                        ? "[SHIPPING] Free shipping applied!"
                        : "[SHIPPING] Shipping cost: $" + shipping
        );

        return summary.withShipping(shipping);
    }
}

// Client
public class OrderSensitiveECommerceCartPricingDecorators {

    private static void printSummary(
            String title,
            CartSummary summary) {

        System.out.println("\n=== " + title + " ===");

        System.out.println("Original subtotal: $" +
                summary.getSubtotal());

        System.out.println("Total discounts: $" +
                summary.getDiscount());

        System.out.println("Post-discount subtotal: $" +
                summary.getDiscountedSubtotal());

        System.out.println("Regional tax: $" +
                summary.getTax());

        System.out.println("Shipping: $" +
                summary.getShipping());

        System.out.println("FINAL TOTAL: $" +
                summary.getTotal());
    }

    private static void verify(
            CartSummary summary,
            String expectedTotal,
            String expectedTax,
            String expectedShipping) {

        if (summary.getTotal().compareTo(
                new BigDecimal(expectedTotal)) != 0 ||
            summary.getTax().compareTo(
                new BigDecimal(expectedTax)) != 0 ||
            summary.getShipping().compareTo(
                new BigDecimal(expectedShipping)) != 0) {

            throw new IllegalStateException(
                    "Cart pricing verification failed!"
            );
        }
    }

    public static void main(String[] args) {

        // Build the pipeline:
        // Base -> Percentage -> Flat Voucher -> Tax -> Shipping

        CartCalculator calculator =
                new FreeShippingThresholdDecorator(
                    new RegionalTaxDecorator(
                        new FlatVoucherDecorator(
                            new PercentageCouponDecorator(
                                new BaseCartCalculator(),
                                new BigDecimal("0.10")
                            ),
                            new BigDecimal("20.00")
                        ),
                        new BigDecimal("0.08")
                    ),
                    new BigDecimal("120.00"),
                    new BigDecimal("8.99")
                );

        // Cart 1: Discounts bring subtotal below free shipping threshold
        List<CartItem> cart1 = Arrays.asList(
                new CartItem("Laptop", "100.00", 1),
                new CartItem("Headphones", "50.00", 1)
        );

        // Cart 2: Post-discount subtotal remains above the threshold
        List<CartItem> cart2 = Arrays.asList(
                new CartItem("Gaming PC", "150.00", 1),
                new CartItem("Keyboard", "50.00", 1)
        );

        System.out.println("=== E-Commerce Cart Pricing ===");

        System.out.println("\n--- Processing Cart 1 ---");
        CartSummary result1 = calculator.calculateTotal(cart1);

        printSummary("Cart 1 Result", result1);

        System.out.println("\n--- Processing Cart 2 ---");
        CartSummary result2 = calculator.calculateTotal(cart2);

        printSummary("Cart 2 Result", result2);

        // Verify discounts, tax and shipping rules
        verify(result1, "133.19", "9.20", "8.99");
        verify(result2, "172.80", "12.80", "0.00");

        System.out.println("\nAll pricing rules verified!");
        System.out.println("Tax is applied after discounts!");
        System.out.println("Free shipping uses post-discount subtotal!");
    }
}
