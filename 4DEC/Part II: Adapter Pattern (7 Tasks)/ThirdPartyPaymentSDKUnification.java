import java.math.BigDecimal;
import java.util.Objects;

// Unified Payment Status
enum PaymentStatus {
    SUCCESS,
    PENDING,
    DECLINED,
    FAILED
}

// Unified Payment Result
class PaymentResult {
    private final String transactionId;
    private final PaymentStatus status;
    private final String message;

    public PaymentResult(
            String transactionId,
            PaymentStatus status,
            String message) {
        this.transactionId = transactionId;
        this.status = status;
        this.message = message;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "PaymentResult{" +
                "transactionId='" + transactionId + '\'' +
                ", status=" + status +
                ", message='" + message + '\'' +
                '}';
    }
}

// Unified Exception
class PaymentGatewayException extends RuntimeException {
    private final String providerCode;

    public PaymentGatewayException(
            String message,
            String providerCode,
            Throwable cause) {
        super(message, cause);
        this.providerCode = providerCode;
    }

    public String getProviderCode() {
        return providerCode;
    }
}

// Target Interface
interface PaymentGateway {
    PaymentResult charge(String accountId, long amountCents);

    PaymentResult refund(String transactionId);
}

// Stripe SDK Exception
class StripeSdkException extends Exception {
    private final String code;

    public StripeSdkException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

// Stripe SDK Response
class StripeResponse {
    private final String transactionId;
    private final String status;
    private final String message;

    public StripeResponse(
            String transactionId,
            String status,
            String message) {
        this.transactionId = transactionId;
        this.status = status;
        this.message = message;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}

// External Stripe SDK (Simulated)
class StripeSdk {
    private int transactionCounter = 0;

    public StripeResponse createCharge(
            String accountId,
            long amountCents) throws StripeSdkException {

        System.out.println(
            "[STRIPE SDK] Processing " + amountCents + " cents"
        );

        if ("acct-stripe-error".equals(accountId)) {
            throw new StripeSdkException(
                "NETWORK_ERROR",
                "Stripe connection timeout"
            );
        }

        String status = "succeeded";

        if ("acct-pending".equals(accountId)) {
            status = "processing";
        } else if ("acct-declined".equals(accountId)) {
            status = "declined";
        }

        String transactionId =
            "stripe-tx-" + (++transactionCounter);

        return new StripeResponse(
            transactionId,
            status,
            "Stripe charge processed"
        );
    }

    public StripeResponse createRefund(
            String transactionId) throws StripeSdkException {

        if (transactionId.contains("refund-error")) {
            throw new StripeSdkException(
                "REFUND_ERROR",
                "Stripe refund failed"
            );
        }

        String status = transactionId.contains("refund-pending")
                ? "processing"
                : "succeeded";

        return new StripeResponse(
            transactionId,
            status,
            "Stripe refund processed"
        );
    }
}

// Stripe Object Adapter
class StripeSdkAdapter implements PaymentGateway {
    private final StripeSdk stripeSdk;

    public StripeSdkAdapter(StripeSdk stripeSdk) {
        this.stripeSdk = Objects.requireNonNull(stripeSdk);
    }

    @Override
    public PaymentResult charge(String accountId, long amountCents) {
        if (amountCents <= 0) {
            throw new IllegalArgumentException(
                "Amount must be positive"
            );
        }

        try {
            StripeResponse response =
                stripeSdk.createCharge(accountId, amountCents);

            return new PaymentResult(
                response.getTransactionId(),
                normalizeStatus(response.getStatus()),
                response.getMessage()
            );

        } catch (StripeSdkException e) {
            throw new PaymentGatewayException(
                "Stripe payment failed: " + e.getMessage(),
                "STRIPE_" + e.getCode(),
                e
            );
        }
    }

    @Override
    public PaymentResult refund(String transactionId) {
        try {
            StripeResponse response =
                stripeSdk.createRefund(transactionId);

            return new PaymentResult(
                response.getTransactionId(),
                normalizeStatus(response.getStatus()),
                response.getMessage()
            );

        } catch (StripeSdkException e) {
            throw new PaymentGatewayException(
                "Stripe refund failed: " + e.getMessage(),
                "STRIPE_" + e.getCode(),
                e
            );
        }
    }

    private PaymentStatus normalizeStatus(String status) {
        switch (status.toLowerCase()) {
            case "succeeded":
                return PaymentStatus.SUCCESS;
            case "processing":
                return PaymentStatus.PENDING;
            case "declined":
                return PaymentStatus.DECLINED;
            default:
                return PaymentStatus.FAILED;
        }
    }
}

// PayPal Legacy Exception
class PayPalLegacyException extends Exception {
    private final int errorCode;

    public PayPalLegacyException(int errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public int getErrorCode() {
        return errorCode;
    }
}

// PayPal Legacy Response
class PayPalLegacyResponse {
    private final String referenceId;
    private final int resultCode;
    private final String message;

    public PayPalLegacyResponse(
            String referenceId,
            int resultCode,
            String message) {
        this.referenceId = referenceId;
        this.resultCode = resultCode;
        this.message = message;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public int getResultCode() {
        return resultCode;
    }

    public String getMessage() {
        return message;
    }
}

// External PayPal Legacy SDK (Simulated)
class PayPalLegacySdk {
    private int transactionCounter = 0;
    private BigDecimal lastProcessedAmount;

    // Legacy API expects dollars instead of cents
    public PayPalLegacyResponse processPayment(
            String accountId,
            BigDecimal amountDollars) throws PayPalLegacyException {

        lastProcessedAmount = amountDollars;

        System.out.println(
            "[PAYPAL SDK] Processing $" + amountDollars
        );

        if ("acct-paypal-error".equals(accountId)) {
            throw new PayPalLegacyException(
                9001,
                "PayPal gateway timeout"
            );
        }

        int resultCode = 0;

        if ("acct-pending".equals(accountId)) {
            resultCode = 10;
        } else if ("acct-declined".equals(accountId)) {
            resultCode = 20;
        }

        String referenceId =
            "paypal-tx-" + (++transactionCounter);

        return new PayPalLegacyResponse(
            referenceId,
            resultCode,
            "PayPal payment processed"
        );
    }

    public PayPalLegacyResponse reversePayment(
            String transactionId) throws PayPalLegacyException {

        if (transactionId.contains("refund-error")) {
            throw new PayPalLegacyException(
                9002,
                "PayPal refund failed"
            );
        }

        int resultCode = transactionId.contains("refund-pending")
                ? 10
                : 0;

        return new PayPalLegacyResponse(
            transactionId,
            resultCode,
            "PayPal refund processed"
        );
    }

    public BigDecimal getLastProcessedAmount() {
        return lastProcessedAmount;
    }
}

// PayPal Object Adapter
class PayPalLegacyAdapter implements PaymentGateway {
    private final PayPalLegacySdk payPalSdk;

    public PayPalLegacyAdapter(PayPalLegacySdk payPalSdk) {
        this.payPalSdk = Objects.requireNonNull(payPalSdk);
    }

    @Override
    public PaymentResult charge(String accountId, long amountCents) {
        if (amountCents <= 0) {
            throw new IllegalArgumentException(
                "Amount must be positive"
            );
        }

        // Convert cents to dollars
        BigDecimal amountDollars =
            BigDecimal.valueOf(amountCents, 2);

        try {
            PayPalLegacyResponse response =
                payPalSdk.processPayment(
                    accountId,
                    amountDollars
                );

            return new PaymentResult(
                response.getReferenceId(),
                normalizeStatus(response.getResultCode()),
                response.getMessage()
            );

        } catch (PayPalLegacyException e) {
            throw new PaymentGatewayException(
                "PayPal payment failed: " + e.getMessage(),
                "PAYPAL_" + e.getErrorCode(),
                e
            );
        }
    }

    @Override
    public PaymentResult refund(String transactionId) {
        try {
            PayPalLegacyResponse response =
                payPalSdk.reversePayment(transactionId);

            return new PaymentResult(
                response.getReferenceId(),
                normalizeStatus(response.getResultCode()),
                response.getMessage()
            );

        } catch (PayPalLegacyException e) {
            throw new PaymentGatewayException(
                "PayPal refund failed: " + e.getMessage(),
                "PAYPAL_" + e.getErrorCode(),
                e
            );
        }
    }

    private PaymentStatus normalizeStatus(int resultCode) {
        switch (resultCode) {
            case 0:
                return PaymentStatus.SUCCESS;
            case 10:
                return PaymentStatus.PENDING;
            case 20:
                return PaymentStatus.DECLINED;
            default:
                return PaymentStatus.FAILED;
        }
    }
}

// Client
public class ThirdPartyPaymentSDKUnification {

    private static void verifyStatus(
            PaymentResult result,
            PaymentStatus expected) {

        if (result.getStatus() != expected) {
            throw new IllegalStateException(
                "Expected " + expected +
                " but received " + result.getStatus()
            );
        }
    }

    private static void verifyException(
            PaymentGateway gateway,
            String accountId,
            String expectedCode) {

        try {
            gateway.charge(accountId, 2599);

            throw new IllegalStateException(
                "Expected payment exception was not thrown!"
            );

        } catch (PaymentGatewayException e) {
            if (!expectedCode.equals(e.getProviderCode())) {
                throw new IllegalStateException(
                    "Unexpected provider error code: " +
                    e.getProviderCode()
                );
            }

            System.out.println(
                "[EXCEPTION NORMALIZED] " + e.getProviderCode()
            );
        }
    }

    public static void main(String[] args) {

        StripeSdk stripeSdk = new StripeSdk();
        PayPalLegacySdk payPalSdk = new PayPalLegacySdk();

        // Both providers expose the same unified interface
        PaymentGateway stripe =
            new StripeSdkAdapter(stripeSdk);

        PaymentGateway payPal =
            new PayPalLegacyAdapter(payPalSdk);

        System.out.println("=== Stripe Payment Gateway ===");

        PaymentResult stripeCharge =
            stripe.charge("acct-stripe-success", 2599);

        System.out.println(stripeCharge);

        verifyStatus(stripeCharge, PaymentStatus.SUCCESS);

        PaymentResult stripeRefund =
            stripe.refund(stripeCharge.getTransactionId());

        System.out.println(stripeRefund);

        verifyStatus(stripeRefund, PaymentStatus.SUCCESS);

        // Stripe status normalization
        verifyStatus(
            stripe.charge("acct-pending", 1500),
            PaymentStatus.PENDING
        );

        verifyStatus(
            stripe.charge("acct-declined", 1500),
            PaymentStatus.DECLINED
        );

        System.out.println("\n=== PayPal Payment Gateway ===");

        PaymentResult payPalCharge =
            payPal.charge("acct-paypal-success", 2599);

        System.out.println(payPalCharge);

        verifyStatus(payPalCharge, PaymentStatus.SUCCESS);

        PaymentResult payPalRefund =
            payPal.refund(payPalCharge.getTransactionId());

        System.out.println(payPalRefund);

        verifyStatus(payPalRefund, PaymentStatus.SUCCESS);

        // Verify currency unit conversion
        if (!new BigDecimal("25.99").equals(
                payPalSdk.getLastProcessedAmount())) {

            throw new IllegalStateException(
                "Currency unit conversion failed!"
            );
        }

        // PayPal status normalization
        verifyStatus(
            payPal.charge("acct-pending", 1500),
            PaymentStatus.PENDING
        );

        verifyStatus(
            payPal.charge("acct-declined", 1500),
            PaymentStatus.DECLINED
        );

        // Verify exception normalization
        System.out.println("\n=== Exception Normalization ===");

        verifyException(
            stripe,
            "acct-stripe-error",
            "STRIPE_NETWORK_ERROR"
        );

        verifyException(
            payPal,
            "acct-paypal-error",
            "PAYPAL_9001"
        );

        System.out.println("\nAll payment adapter checks passed!");
        System.out.println("Currency conversion verified!");
        System.out.println("Status normalization verified!");
        System.out.println("Exception normalization verified!");
    }
}
