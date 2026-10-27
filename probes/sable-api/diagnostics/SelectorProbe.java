import java.nio.channels.Pipe;
import java.nio.channels.Selector;
import java.nio.channels.spi.SelectorProvider;

/** JDK-only reproduction; no Gradle, Minecraft, Sable or network destination. */
public final class SelectorProbe {
    public static void main(String[] args) throws Exception {
        System.out.println("java=" + System.getProperty("java.runtime.version"));
        System.out.println("os=" + System.getProperty("os.name") + " " + System.getProperty("os.version"));
        System.out.println("provider=" + SelectorProvider.provider().getClass().getName());
        Pipe pipe = Pipe.open();
        pipe.source().close();
        pipe.sink().close();
        System.out.println("Pipe.open=PASS");
        try (Selector selector = Selector.open()) {
            System.out.println("Selector.open=PASS " + selector.getClass().getName());
        }
    }
}
