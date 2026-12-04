import java.util.Objects;

// Component
interface Graphic {
    void display();
    String getDimensions();
}

// Real Subject
class HighResImage implements Graphic {
    private final String fileName;
    private final int width;
    private final int height;

    private static int loadCount = 0;

    public HighResImage(String fileName, int width, int height) {
        this.fileName = Objects.requireNonNull(fileName);
        this.width = width;
        this.height = height;

        // Simulate expensive disk loading
        loadFromDisk();
    }

    private void loadFromDisk() {
        System.out.println(
            "[HIGH-RES IMAGE] Loading image from disk: " + fileName
        );

        try {
            Thread.sleep(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                "Image loading interrupted", e
            );
        }

        loadCount++;

        System.out.println(
            "[HIGH-RES IMAGE] Image loaded successfully!"
        );
    }

    @Override
    public void display() {
        System.out.println(
            "[HIGH-RES IMAGE] Displaying " + fileName +
            " (" + getDimensions() + ")"
        );
    }

    @Override
    public String getDimensions() {
        return width + "x" + height;
    }

    public static int getLoadCount() {
        return loadCount;
    }
}

// Virtual Proxy
class ImageProxy implements Graphic {
    private final String fileName;

    // Cached metadata
    private final int width;
    private final int height;

    // Real object is created only when display() is called
    private HighResImage realImage;

    public ImageProxy(String fileName, int width, int height) {
        this.fileName = Objects.requireNonNull(fileName);

        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException(
                "Invalid image dimensions"
            );
        }

        this.width = width;
        this.height = height;
    }

    @Override
    public void display() {
        if (realImage == null) {
            System.out.println(
                "[IMAGE PROXY] First display request. Loading image..."
            );

            realImage = new HighResImage(
                fileName,
                width,
                height
            );
        }

        realImage.display();
    }

    @Override
    public String getDimensions() {
        // Return cached metadata without loading the real image
        return width + "x" + height;
    }

    public boolean isLoaded() {
        return realImage != null;
    }
}

// Client
public class VirtualProxyHighResolutionImageGallery {

    public static void main(String[] args) {

        System.out.println("=== Virtual Image Proxy ===\n");

        // Creating proxy does not load the actual image
        ImageProxy image = new ImageProxy(
            "landscape.jpg",
            7680,
            4320
        );

        System.out.println("--- Requesting Image Metadata ---");

        long startTime = System.nanoTime();

        String dimensions = image.getDimensions();

        long elapsedTime =
            (System.nanoTime() - startTime) / 1_000_000;

        System.out.println("Dimensions: " + dimensions);
        System.out.println("Metadata retrieval: " + elapsedTime + " ms");

        // Verify that image has not been loaded
        if (image.isLoaded() ||
            HighResImage.getLoadCount() != 0) {

            throw new IllegalStateException(
                "Image was loaded before display()!"
            );
        }

        System.out.println("\nImage loaded: " + image.isLoaded());
        System.out.println("Disk load count: " +
            HighResImage.getLoadCount());

        // Explicit display request triggers expensive loading
        System.out.println("\n--- First Display Request ---");

        image.display();

        if (!image.isLoaded() ||
            HighResImage.getLoadCount() != 1) {

            throw new IllegalStateException(
                "Lazy loading verification failed!"
            );
        }

        // Second display should reuse the existing real object
        System.out.println("\n--- Second Display Request ---");

        image.display();

        if (HighResImage.getLoadCount() != 1) {
            throw new IllegalStateException(
                "Image was loaded more than once!"
            );
        }

        // Metadata remains accessible after loading
        if (!image.getDimensions().equals("7680x4320")) {
            throw new IllegalStateException(
                "Cached metadata verification failed!"
            );
        }

        System.out.println("\n=== Verification Results ===");
        System.out.println("Metadata available without loading!");
        System.out.println("Lazy loading verified!");
        System.out.println("Image loaded only once!");
        System.out.println("Cached dimensions verified!");
        System.out.println("\nAll proxy checks passed!");
    }
}
