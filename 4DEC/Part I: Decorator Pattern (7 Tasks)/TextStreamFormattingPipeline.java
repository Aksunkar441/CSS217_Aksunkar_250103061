import java.util.Objects;

// Component
interface TextComponent {
    String render();
}

// Concrete Component
class PlainText implements TextComponent {
    private final String text;

    public PlainText(String text) {
        this.text = text;
    }

    @Override
    public String render() {
        return text;
    }
}

// Base Decorator
abstract class TextDecorator implements TextComponent {
    protected final TextComponent component;

    public TextDecorator(TextComponent component) {
        this.component = Objects.requireNonNull(component);
    }
}

// Concrete Decorators
class BoldDecorator extends TextDecorator {
    public BoldDecorator(TextComponent component) {
        super(component);
    }

    @Override
    public String render() {
        return "**" + component.render() + "**";
    }
}

class ItalicDecorator extends TextDecorator {
    public ItalicDecorator(TextComponent component) {
        super(component);
    }

    @Override
    public String render() {
        return "_" + component.render() + "_";
    }
}

class UpperCaseDecorator extends TextDecorator {
    public UpperCaseDecorator(TextComponent component) {
        super(component);
    }

    @Override
    public String render() {
        return component.render().toUpperCase();
    }
}

// Client
public class TextStreamFormattingPipeline {

    public static void main(String[] args) {

        TextComponent plainText =
                new PlainText("Hello Decorator Pattern");

        // Order 1: Bold -> Italic -> UpperCase
        TextComponent firstPipeline =
                new BoldDecorator(
                    new ItalicDecorator(
                        new UpperCaseDecorator(plainText)
                    )
                );

        // Order 2: Italic -> Bold -> UpperCase
        TextComponent secondPipeline =
                new ItalicDecorator(
                    new BoldDecorator(
                        new UpperCaseDecorator(plainText)
                    )
                );

        System.out.println("=== Text Formatting Pipeline ===");

        System.out.println("Original: " + plainText.render());

        System.out.println("Pipeline 1: " + firstPipeline.render());

        System.out.println("Pipeline 2: " + secondPipeline.render());

        // Verify transformations
        if (!firstPipeline.render().equals("**_HELLO DECORATOR PATTERN_**")) {
            throw new IllegalStateException("Pipeline 1 failed!");
        }

        if (!secondPipeline.render().equals("_**HELLO DECORATOR PATTERN**_")) {
            throw new IllegalStateException("Pipeline 2 failed!");
        }

        // Verify that the base component remains unchanged
        if (!plainText.render().equals("Hello Decorator Pattern")) {
            throw new IllegalStateException("Base component was modified!");
        }

        System.out.println("All transformations verified!");
        System.out.println("Base component remains unchanged!");
    }
}
