import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;

/** Explicit AF_UNIX bind/connect reproduction, using a caller-owned temporary path. */
public final class UnixSocketProbe {
    public static void main(String[] args) throws Exception {
        Path path = Path.of(args[0]);
        if (Files.exists(path)) throw new IllegalStateException("Refusing existing path: " + path);
        try (ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            var address = UnixDomainSocketAddress.of(path);
            server.bind(address);
            System.out.println("requested=" + address);
            System.out.println("reported=" + server.getLocalAddress());
            System.out.println("same=" + address.equals(server.getLocalAddress()));
            try (SocketChannel client = SocketChannel.open(StandardProtocolFamily.UNIX)) {
                client.connect(address);
                System.out.println("connect requested=PASS");
            }
        } catch (Exception failure) {
            failure.printStackTrace();
            throw failure;
        } finally {
            try { Files.deleteIfExists(path); }
            catch (Exception cleanup) { System.err.println("Socket cleanup failed: " + cleanup); }
        }
    }
}
