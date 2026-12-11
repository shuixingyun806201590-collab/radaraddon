import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/** Standalone equivalent of the production getter Mixin; changes no terrain algorithm. */
public final class NoiseAccessorBridge {
    public static void main(String[] args) throws Exception {
        ClassWriter output = new ClassWriter(0);
        new ClassReader(Files.readAllBytes(Path.of(args[0]))).accept(new ClassVisitor(Opcodes.ASM9, output) {
            @Override public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) {
                ArrayList<String> all = new ArrayList<>(Arrays.asList(interfaces));
                all.add("com/yourname/radaraddon/worldgen/continent/NoiseChunkWrappedAccess");
                super.visit(version, access, name, signature, parent, all.toArray(String[]::new));
            }
            @Override public void visitEnd() {
                MethodVisitor method = super.visitMethod(Opcodes.ACC_PUBLIC, "radaraddon$wrapped", "()Ljava/util/Map;", null, null);
                method.visitCode();
                method.visitVarInsn(Opcodes.ALOAD, 0);
                method.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/level/levelgen/NoiseChunk", "wrapped", "Ljava/util/Map;");
                method.visitInsn(Opcodes.ARETURN);
                method.visitMaxs(1, 1);
                method.visitEnd();
                super.visitEnd();
            }
        }, 0);
        Files.write(Path.of(args[1]), output.toByteArray());
    }
}
