import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

// Component
interface DataSource {
    void writeData(String payload);
    String readData();
}

// Concrete Component
class FileDataSource implements DataSource {
    private final Path filePath;

    public FileDataSource(String fileName) {
        this.filePath = Paths.get(fileName);
    }

    @Override
    public void writeData(String payload) {
        try {
            Files.write(filePath, payload.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String readData() {
        try {
            return new String(
                Files.readAllBytes(filePath),
                StandardCharsets.UTF_8
            );
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

// Base Decorator
abstract class DataSourceDecorator implements DataSource {
    protected final DataSource dataSource;

    public DataSourceDecorator(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }
}

// Encryption Decorator
class EncryptionDecorator extends DataSourceDecorator {
    private static final int NONCE_LENGTH = 12;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public EncryptionDecorator(DataSource dataSource, String secret) {
        super(dataSource);
        this.key = createKey(secret);
    }

    private SecretKeySpec createKey(String secret) {
        try {
            byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(secret.getBytes(StandardCharsets.UTF_8));

            return new SecretKeySpec(keyBytes, "AES");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String encrypt(String payload) {
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(
                Cipher.ENCRYPT_MODE,
                key,
                new GCMParameterSpec(128, nonce)
            );

            byte[] encrypted = cipher.doFinal(
                payload.getBytes(StandardCharsets.UTF_8)
            );

            // Store nonce together with encrypted data
            byte[] combined = new byte[nonce.length + encrypted.length];

            System.arraycopy(nonce, 0, combined, 0, nonce.length);
            System.arraycopy(
                encrypted, 0, combined, nonce.length, encrypted.length
            );

            return Base64.getEncoder().encodeToString(combined);

        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    private String decrypt(String payload) {
        try {
            byte[] combined = Base64.getDecoder().decode(payload);

            if (combined.length < NONCE_LENGTH + 16) {
                throw new IllegalArgumentException("Invalid encrypted data");
            }

            byte[] nonce = Arrays.copyOfRange(
                combined, 0, NONCE_LENGTH
            );

            byte[] encrypted = Arrays.copyOfRange(
                combined, NONCE_LENGTH, combined.length
            );

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                new GCMParameterSpec(128, nonce)
            );

            byte[] decrypted = cipher.doFinal(encrypted);

            return new String(decrypted, StandardCharsets.UTF_8);

        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Decryption failed", e);
        }
    }

    @Override
    public void writeData(String payload) {
        dataSource.writeData(encrypt(payload));
    }

    @Override
    public String readData() {
        return decrypt(dataSource.readData());
    }
}

// Compression Decorator
class CompressionDecorator extends DataSourceDecorator {

    public CompressionDecorator(DataSource dataSource) {
        super(dataSource);
    }

    private String compress(String payload) {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();

            try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
                gzip.write(payload.getBytes(StandardCharsets.UTF_8));
            }

            return Base64.getEncoder().encodeToString(
                output.toByteArray()
            );

        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String decompress(String payload) {
        try {
            byte[] compressed = Base64.getDecoder().decode(payload);

            try (
                GZIPInputStream gzip = new GZIPInputStream(
                    new ByteArrayInputStream(compressed)
                );
                ByteArrayOutputStream output = new ByteArrayOutputStream()
            ) {
                byte[] buffer = new byte[1024];
                int length;

                while ((length = gzip.read(buffer)) != -1) {
                    output.write(buffer, 0, length);
                }

                return new String(
                    output.toByteArray(),
                    StandardCharsets.UTF_8
                );
            }

        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("Decompression failed", e);
        }
    }

    @Override
    public void writeData(String payload) {
        dataSource.writeData(compress(payload));
    }

    @Override
    public String readData() {
        return decompress(dataSource.readData());
    }
}

// Client
public class FileDataStreamEncryptionCompression {

    public static void main(String[] args) throws IOException {

        String originalPayload =
            "Sensitive information: Decorator Pattern, Java, Encryption, Compression! " +
            "Привет, мир!";

        Path tempFile = Files.createTempFile(
            "decorator-data-", ".bin"
        );

        try {
            // Compression -> Encryption -> File
            DataSource dataSource = new CompressionDecorator(
                new EncryptionDecorator(
                    new FileDataSource(tempFile.toString()),
                    "lab-demo-secret"
                )
            );

            // Write transformed payload
            dataSource.writeData(originalPayload);

            String storedData = new String(
                Files.readAllBytes(tempFile),
                StandardCharsets.UTF_8
            );

            // Read and reverse transformations
            String restoredPayload = dataSource.readData();

            System.out.println("=== Data Stream Pipeline ===");

            System.out.println("Original: " + originalPayload);

            System.out.println(
                "Stored data differs from original: " +
                !storedData.equals(originalPayload)
            );

            System.out.println("Restored: " + restoredPayload);

            // Verify round-trip integrity
            if (!originalPayload.equals(restoredPayload)) {
                throw new IllegalStateException(
                    "Round-trip integrity verification failed!"
                );
            }

            System.out.println("Round-trip integrity verified!");

        } finally {
            Files.deleteIfExists(tempFile);
        }
    }
}
