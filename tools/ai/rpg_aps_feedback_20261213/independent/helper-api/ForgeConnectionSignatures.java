import java.io.*;
import java.nio.file.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Signature-only compile overlay of two verified Forge network API augmentations. */
public final class ForgeConnectionSignatures {
  public static void main(String[] args) throws Exception {
    try (JarFile input = new JarFile(args[0]); JarOutputStream output = new JarOutputStream(Files.newOutputStream(Path.of(args[1])))) {
      String listener = "net/minecraft/server/network/ServerGamePacketListenerImpl";
      ClassNode node = read(input, listener);
      FieldNode field = node.fields.stream().filter(f -> f.name.equals("connection") && f.desc.equals("Lnet/minecraft/network/Connection;")).findFirst().orElseThrow();
      if ((field.access & Opcodes.ACC_PRIVATE) == 0) throw new IllegalStateException("Expected original private listener.connection");
      field.access = (field.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
      write(output, listener, node);

      String connection = "net/minecraft/network/Connection";
      node = read(input, connection);
      if (node.methods.stream().anyMatch(m -> m.name.equals("channel") && m.desc.equals("()Lio/netty/channel/Channel;")))
        throw new IllegalStateException("Input already has Forge channel signature");
      node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_NATIVE, "channel", "()Lio/netty/channel/Channel;", null, null));
      write(output, connection, node);
    }
    System.out.println("Signature-only overlay: public listener.connection, native Connection.channel(); no executable Forge implementation supplied.");
  }
  private static ClassNode read(JarFile input, String name) throws Exception {
    ClassNode node = new ClassNode();
    try (InputStream stream = input.getInputStream(input.getJarEntry(name + ".class"))) {
      new ClassReader(stream).accept(node, 0);
    }
    return node;
  }
  private static void write(JarOutputStream output, String name, ClassNode node) throws Exception {
    ClassWriter writer = new ClassWriter(0); node.accept(writer);
    output.putNextEntry(new JarEntry(name + ".class")); output.write(writer.toByteArray()); output.closeEntry();
  }
}
