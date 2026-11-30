import com.yourname.radaraddon.compat.canary.CanaryHeightPatch;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Check the optional transform against the installed Canary jar, including normal and expanded stack frames. */
public class CanaryHeightPatchCheck {
    static final String LEVEL = "net/minecraft/world/level/Level";
    static final String MIXIN = "com/abdelaziz/canary/mixin/world/inline_block_access/LevelMixin";

    static ClassNode installed(byte[] bytes, int flags) {
        ClassNode n = new ClassNode();
        new ClassReader(bytes).accept(n, flags);
        n.name = LEVEL;
        n.methods.removeIf(m -> !m.name.equals("m_8055_"));
        for (AbstractInsnNode i : n.methods.get(0).instructions)
            if (i instanceof MethodInsnNode call && call.owner.equals(MIXIN)) call.owner = LEVEL;
        return n;
    }

    static void require(boolean yes) { if (!yes) throw new AssertionError(); }

    public static void main(String[] args) throws Exception {
        byte[] bytes;
        try (ZipFile z = new ZipFile(args[0])) {
            bytes = z.getInputStream(z.getEntry(MIXIN + ".class")).readAllBytes();
        }
        for (int flags : new int[]{0, ClassReader.EXPAND_FRAMES}) {
            ClassNode n = installed(bytes, flags);
            require(CanaryHeightPatch.apply(n));
            require(!CanaryHeightPatch.apply(n)); // no double installation
            ClassWriter w = new ClassWriter(0);
            n.accept(w);
            ClassNode roundTrip = new ClassNode();
            new ClassReader(w.toByteArray()).accept(roundTrip, ClassReader.EXPAND_FRAMES);
            MethodNode m = roundTrip.methods.get(0);
            new Analyzer<>(new BasicVerifier()).analyze(LEVEL, m);
            int returns = 0;
            for (AbstractInsnNode i : m.instructions) if (i.getOpcode() == Opcodes.ARETURN) ++returns;
            require(returns == 4); // one exact VOID_DEFAULT_BLOCKSTATE branch plus the three original returns
        }
        ClassNode amended = installed(bytes, 0);
        amended.methods.get(0).instructions.insert(new InsnNode(Opcodes.NOP));
        require(!CanaryHeightPatch.apply(amended));
        ClassNode differentVoid = installed(bytes, 0);
        for (AbstractInsnNode i : differentVoid.methods.get(0).instructions)
            if (i instanceof FieldInsnNode f && f.name.equals("VOID_DEFAULT_BLOCKSTATE")) f.name = "DEFAULT_BLOCKSTATE";
        require(!CanaryHeightPatch.apply(differentVoid));
        ClassNode wrongTarget = installed(bytes, 0);
        wrongTarget.name = "test/CustomServerLevel";
        require(!CanaryHeightPatch.apply(wrongTarget));
        System.out.println("Canary 0.3.3 matched once in both frame modes and passed bytecode verification; altered bodies and another target were declined");
    }
}
