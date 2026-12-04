import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

// Target Interface
interface BlobStorage {
    void upload(String bucket, String key, byte[] bytes) throws IOException;

    byte[] download(String bucket, String key) throws IOException;
}

// Legacy FTP Client (Simulated)
class LegacyFtpClient {
    private final Map<String, byte[]> files = new HashMap<>();
    private final Set<String> directories = new HashSet<>();

    private boolean connected;
    private boolean authenticated;
    private String workingDirectory = "/";

    private int connectionCount;
    private int disconnectionCount;

    public LegacyFtpClient() {
        directories.add("/");
    }

    public void connect() throws IOException {
        if (connected) {
            throw new IOException("FTP client is already connected");
        }

        connected = true;
        connectionCount++;

        System.out.println("[FTP] Connected to legacy FTP server");
    }

    public void login(String username, String password)
            throws IOException {

        if (!connected) {
            throw new IOException("FTP connection is not established");
        }

        if (username == null || username.isEmpty() ||
            password == null || password.isEmpty()) {
            throw new IOException("FTP authentication failed");
        }

        authenticated = true;

        System.out.println("[FTP] User authenticated: " + username);
    }

    public boolean changeWorkingDirectory(String path)
            throws IOException {

        requireAuthentication();

        String targetPath = resolvePath(path);

        if (!directories.contains(targetPath)) {
            return false;
        }

        workingDirectory = targetPath;
        return true;
    }

    public boolean makeDirectory(String directoryName)
            throws IOException {

        requireAuthentication();

        String targetPath = resolvePath(directoryName);

        if (directories.contains(targetPath)) {
            return true;
        }

        int lastSlash = targetPath.lastIndexOf('/');
        String parent = lastSlash == 0
                ? "/"
                : targetPath.substring(0, lastSlash);

        if (!directories.contains(parent)) {
            return false;
        }

        directories.add(targetPath);

        System.out.println("[FTP] Created directory: " + targetPath);

        return true;
    }

    // Legacy upload API accepts an InputStream and filename
    public boolean storeFile(
            String fileName,
            InputStream input) throws IOException {

        requireAuthentication();

        if (fileName.contains("/") || fileName.contains("\\")) {
            throw new IOException("Invalid FTP filename");
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        byte[] buffer = new byte[1024];
        int length;

        while ((length = input.read(buffer)) != -1) {
            output.write(buffer, 0, length);
        }

        String remotePath = resolvePath(
            workingDirectory + "/" + fileName
        );

        files.put(remotePath, output.toByteArray());

        System.out.println("[FTP] Uploaded file: " + remotePath);

        return true;
    }

    // Legacy download API writes into an OutputStream
    public boolean retrieveFile(
            String fileName,
            OutputStream output) throws IOException {

        requireAuthentication();

        String remotePath = resolvePath(
            workingDirectory + "/" + fileName
        );

        byte[] content = files.get(remotePath);

        if (content == null) {
            return false;
        }

        output.write(content);
        output.flush();

        System.out.println("[FTP] Downloaded file: " + remotePath);

        return true;
    }

    public void logout() {
        authenticated = false;
        System.out.println("[FTP] Session logged out");
    }

    public void disconnect() {
        if (connected) {
            connected = false;
            authenticated = false;
            workingDirectory = "/";
            disconnectionCount++;

            System.out.println("[FTP] Disconnected");
        }
    }

    public boolean hasFile(String remotePath) {
        return files.containsKey(remotePath);
    }

    public int getConnectionCount() {
        return connectionCount;
    }

    public int getDisconnectionCount() {
        return disconnectionCount;
    }

    private void requireAuthentication() throws IOException {
        if (!connected || !authenticated) {
            throw new IOException("FTP session is not authenticated");
        }
    }

    private String resolvePath(String path) {
        String absolutePath = path.startsWith("/")
                ? path
                : workingDirectory + "/" + path;

        StringBuilder normalized = new StringBuilder();

        for (String part : absolutePath.split("/")) {
            if (part.isEmpty()) {
                continue;
            }

            if (part.equals(".") || part.equals("..")) {
                throw new IllegalArgumentException(
                    "Invalid FTP path segment"
                );
            }

            normalized.append("/").append(part);
        }

        return normalized.length() == 0
                ? "/"
                : normalized.toString();
    }
}

// Object Adapter
class LegacyFtpStorageAdapter implements BlobStorage {
    private final LegacyFtpClient ftpClient;
    private final String username;
    private final String password;

    public LegacyFtpStorageAdapter(
            LegacyFtpClient ftpClient,
            String username,
            String password) {

        this.ftpClient = Objects.requireNonNull(ftpClient);
        this.username = Objects.requireNonNull(username);
        this.password = Objects.requireNonNull(password);
    }

    @Override
    public void upload(String bucket, String key, byte[] bytes)
            throws IOException {

        validatePath(bucket, key);
        Objects.requireNonNull(bytes, "File content cannot be null");

        ftpClient.connect();

        try {
            ftpClient.login(username, password);

            String parentPath = getRemoteParentPath(bucket, key);

            // Create bucket and nested directories when necessary
            createDirectoryPath(parentPath);

            String fileName = getFileName(key);

            // Buffer the upload stream
            try (InputStream input = new BufferedInputStream(
                    new ByteArrayInputStream(bytes.clone()))) {

                boolean uploaded = ftpClient.storeFile(
                    fileName,
                    input
                );

                if (!uploaded) {
                    throw new IOException("FTP upload failed");
                }
            }

            System.out.println(
                "[ADAPTER] Upload completed: " + bucket + "/" + key
            );

        } finally {
            closeSession();
        }
    }

    @Override
    public byte[] download(String bucket, String key)
            throws IOException {

        validatePath(bucket, key);

        ftpClient.connect();

        try {
            ftpClient.login(username, password);

            String parentPath = getRemoteParentPath(bucket, key);

            // Navigate to existing FTP directory
            if (!changeDirectoryPath(parentPath)) {
                throw new FileNotFoundException(
                    "Remote directory does not exist: " + parentPath
                );
            }

            String fileName = getFileName(key);

            ByteArrayOutputStream output = new ByteArrayOutputStream();

            // Buffer the download stream
            try (OutputStream bufferedOutput =
                    new BufferedOutputStream(output)) {

                boolean downloaded = ftpClient.retrieveFile(
                    fileName,
                    bufferedOutput
                );

                if (!downloaded) {
                    throw new FileNotFoundException(
                        "Remote file not found: " + bucket + "/" + key
                    );
                }
            }

            byte[] result = output.toByteArray();

            System.out.println(
                "[ADAPTER] Download completed: " + bucket + "/" + key
            );

            return result;

        } finally {
            closeSession();
        }
    }

    // Translate bucket/key into an FTP directory path
    private String getRemoteParentPath(String bucket, String key) {
        String[] keyParts = key.split("/");

        StringBuilder path = new StringBuilder(
            "/buckets/" + bucket
        );

        // All key segments except the filename are directories
        for (int i = 0; i < keyParts.length - 1; i++) {
            path.append("/").append(keyParts[i]);
        }

        return path.toString();
    }

    private String getFileName(String key) {
        String[] parts = key.split("/");
        return parts[parts.length - 1];
    }

    // Create all missing directories
    private void createDirectoryPath(String path) throws IOException {
        ftpClient.changeWorkingDirectory("/");

        String[] segments = path.split("/");

        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }

            if (!ftpClient.changeWorkingDirectory(segment)) {
                if (!ftpClient.makeDirectory(segment)) {
                    throw new IOException(
                        "Could not create FTP directory: " + segment
                    );
                }

                if (!ftpClient.changeWorkingDirectory(segment)) {
                    throw new IOException(
                        "Could not enter FTP directory: " + segment
                    );
                }
            }
        }
    }

    // Navigate without creating missing directories
    private boolean changeDirectoryPath(String path)
            throws IOException {

        if (!ftpClient.changeWorkingDirectory("/")) {
            return false;
        }

        for (String segment : path.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }

            if (!ftpClient.changeWorkingDirectory(segment)) {
                return false;
            }
        }

        return true;
    }

    // Validate bucket and key to prevent path traversal
    private void validatePath(String bucket, String key) {
        if (bucket == null || bucket.trim().isEmpty() ||
            bucket.contains("/") || bucket.contains("\\") ||
            bucket.equals(".") || bucket.equals("..")) {

            throw new IllegalArgumentException("Invalid bucket name");
        }

        if (key == null || key.trim().isEmpty() ||
            key.startsWith("/") || key.contains("\\")) {

            throw new IllegalArgumentException("Invalid object key");
        }

        for (String segment : key.split("/", -1)) {
            if (segment.isEmpty() ||
                segment.equals(".") ||
                segment.equals("..")) {

                throw new IllegalArgumentException(
                    "Invalid object key segment"
                );
            }
        }
    }

    private void closeSession() {
        try {
            ftpClient.logout();
        } finally {
            ftpClient.disconnect();
        }
    }
}

// Client
public class CloudObjectStorageProviderAdapter {

    public static void main(String[] args) throws IOException {

        LegacyFtpClient legacyFtpClient = new LegacyFtpClient();

        // Unified modern interface
        BlobStorage storage = new LegacyFtpStorageAdapter(
            legacyFtpClient,
            "demo-user",
            "demo-password"
        );

        String bucket = "analytics";
        String key = "2026/december/market-summary.json";

        String originalContent =
            "{\"symbol\":\"AAPL\",\"price\":189.50,\"currency\":\"USD\"}";

        byte[] originalBytes =
            originalContent.getBytes(StandardCharsets.UTF_8);

        System.out.println("=== Cloud Object Storage Adapter ===\n");

        // Upload through the modern interface
        System.out.println("--- Upload ---");

        storage.upload(bucket, key, originalBytes);

        // Verify directory translation
        String expectedRemotePath =
            "/buckets/analytics/2026/december/market-summary.json";

        if (!legacyFtpClient.hasFile(expectedRemotePath)) {
            throw new IllegalStateException(
                "FTP directory translation failed!"
            );
        }

        // Download through the modern interface
        System.out.println("\n--- Download ---");

        byte[] downloadedBytes = storage.download(bucket, key);

        // Verify round-trip integrity
        if (!Arrays.equals(originalBytes, downloadedBytes)) {
            throw new IllegalStateException(
                "Storage round-trip verification failed!"
            );
        }

        String downloadedContent = new String(
            downloadedBytes,
            StandardCharsets.UTF_8
        );

        System.out.println("\nDownloaded content:");
        System.out.println(downloadedContent);

        // Verify session lifecycle
        if (legacyFtpClient.getConnectionCount() != 2 ||
            legacyFtpClient.getDisconnectionCount() != 2) {

            throw new IllegalStateException(
                "FTP session lifecycle verification failed!"
            );
        }

        // Verify path traversal protection
        boolean invalidPathRejected = false;

        try {
            storage.upload(
                bucket,
                "../unauthorized.txt",
                originalBytes
            );
        } catch (IllegalArgumentException e) {
            invalidPathRejected = true;
            System.out.println(
                "\n[SECURITY] Invalid object key rejected!"
            );
        }

        if (!invalidPathRejected) {
            throw new IllegalStateException(
                "Path traversal validation failed!"
            );
        }

        System.out.println("\nAll storage adapter checks passed!");
        System.out.println("Directory translation verified!");
        System.out.println("Stream buffering verified!");
        System.out.println("Session lifecycle verified!");
        System.out.println("Round-trip integrity verified!");
    }
}
