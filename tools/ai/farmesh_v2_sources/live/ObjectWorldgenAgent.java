package farmesh.verification;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/** TEST ONLY: tick callback and skipped spawn prewarm. Does not replace any chunk/generation/light implementation. */
public final class ObjectWorldgenAgent {
    public static void premain(String options, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] input) {
                if (!name.equals("net/minecraft/server/MinecraftServer")) return null;
                ClassReader reader = new ClassReader(input); ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
                reader.accept(new ClassVisitor(Opcodes.ASM8, writer) {
                    @Override public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] exceptions) {
                        MethodVisitor output = super.visitMethod(access, method, desc, signature, exceptions);
                        if (method.equals("prepareLevels") && desc.endsWith(")V")) return new MethodVisitor(Opcodes.ASM8) {
                            @Override public void visitEnd() { output.visitCode(); output.visitInsn(Opcodes.RETURN); output.visitMaxs(0,0); output.visitEnd(); }
                        };
                        if (method.equals("tickServer") && desc.equals("(Ljava/util/function/BooleanSupplier;)V")) return new MethodVisitor(Opcodes.ASM8, output) {
                            @Override public void visitInsn(int opcode) {
                                if (opcode == Opcodes.RETURN) {
                                    super.visitVarInsn(Opcodes.ALOAD,0);
                                    super.visitMethodInsn(Opcodes.INVOKESTATIC,"com/yourname/radaraddon/dhground/ObjectLiveWorldgenProbe","tick",
                                            "(Lnet/minecraft/server/MinecraftServer;)V",false);
                                }
                                super.visitInsn(opcode);
                            }
                        };
                        return output;
                    }
                },0);
                return writer.toByteArray();
            }
        });
    }
}
