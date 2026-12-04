import java.io.File;
import java.util.Locale;
import java.util.Objects;

// Target Interface
interface AudioPlayer {
    void play(String fileName);
}

// Native MP3 Player
class Mp3AudioPlayer implements AudioPlayer {
    private int playbackCount = 0;

    @Override
    public void play(String fileName) {
        if (!getExtension(fileName).equals("mp3")) {
            throw new IllegalArgumentException(
                "MP3 player supports only MP3 files"
            );
        }

        playbackCount++;

        System.out.println("[MP3 PLAYER] Playing: " + fileName);
    }

    public int getPlaybackCount() {
        return playbackCount;
    }

    private String getExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot == -1 ? "" :
            fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}

// Adaptee: Incompatible Advanced Codec Library
class AdvancedCodecLibrary {
    private int flacCount = 0;
    private int oggCount = 0;

    public void decodeFlac(String path) {
        flacCount++;
        System.out.println("[FLAC CODEC] Decoding: " + path);
    }

    public void decodeOgg(String path) {
        oggCount++;
        System.out.println("[OGG CODEC] Decoding: " + path);
    }

    public int getFlacCount() {
        return flacCount;
    }

    public int getOggCount() {
        return oggCount;
    }
}

// Object Adapter
class MediaFormatAdapter implements AudioPlayer {
    private final AudioPlayer mp3Player;
    private final AdvancedCodecLibrary codecLibrary;

    public MediaFormatAdapter(
            AudioPlayer mp3Player,
            AdvancedCodecLibrary codecLibrary) {

        this.mp3Player = Objects.requireNonNull(mp3Player);
        this.codecLibrary = Objects.requireNonNull(codecLibrary);
    }

    @Override
    public void play(String fileName) {
        Objects.requireNonNull(fileName, "File name cannot be null");

        int dot = fileName.lastIndexOf('.');
        String extension = dot == -1 ? "" :
            fileName.substring(dot + 1).toLowerCase(Locale.ROOT);

        switch (extension) {
            case "mp3":
                // Delegate native MP3 playback
                mp3Player.play(fileName);
                break;

            case "flac":
                // Adapt call to decodeFlac(path)
                codecLibrary.decodeFlac(fileName);
                break;

            case "ogg":
                // Adapt call to decodeOgg(path)
                codecLibrary.decodeOgg(fileName);
                break;

            default:
                throw new IllegalArgumentException(
                    "Unsupported audio format: " + extension
                );
        }
    }
}

// Client
public class LegacyMediaPlayerFormatBridge {

    public static void main(String[] args) {

        Mp3AudioPlayer mp3Player = new Mp3AudioPlayer();
        AdvancedCodecLibrary codecLibrary =
            new AdvancedCodecLibrary();

        // One unified interface for all supported formats
        AudioPlayer player = new MediaFormatAdapter(
            mp3Player,
            codecLibrary
        );

        System.out.println("=== Unified Media Player ===\n");

        player.play("music/song.mp3");
        player.play("music/concert.flac");
        player.play("music/podcast.ogg");

        // Verify format routing
        if (mp3Player.getPlaybackCount() != 1 ||
            codecLibrary.getFlacCount() != 1 ||
            codecLibrary.getOggCount() != 1) {

            throw new IllegalStateException(
                "Media format routing verification failed!"
            );
        }

        // Verify case-insensitive extension handling
        player.play("music/ANOTHER.FLAC");

        if (codecLibrary.getFlacCount() != 2) {
            throw new IllegalStateException(
                "FLAC format verification failed!"
            );
        }

        // Verify unsupported format handling
        boolean unsupportedFormatRejected = false;

        try {
            player.play("music/video.wav");
        } catch (IllegalArgumentException e) {
            unsupportedFormatRejected = true;
            System.out.println("\n[VALIDATION] " + e.getMessage());
        }

        if (!unsupportedFormatRejected) {
            throw new IllegalStateException(
                "Unsupported format was not rejected!"
            );
        }

        System.out.println("\nAll format routing checks passed!");
        System.out.println("MP3 playback count: " +
            mp3Player.getPlaybackCount());
        System.out.println("FLAC decoding count: " +
            codecLibrary.getFlacCount());
        System.out.println("OGG decoding count: " +
            codecLibrary.getOggCount());
    }
}
