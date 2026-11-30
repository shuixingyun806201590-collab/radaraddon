import com.yourname.radaraddon.compat.FluidFaceKeyPatch;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** Pass the installed Forge client jar and the named development jar to verify both private method bodies. */
public final class FluidFacePatchCheck {
    public static void main(String[] args) throws Exception {
        for (String path : args) try (ZipFile z = new ZipFile(path)) {
            ClassNode n = new ClassNode();
            new ClassReader(z.getInputStream(z.getEntry("net/minecraft/world/level/material/FlowingFluid.class")))
                    .accept(n, ClassReader.EXPAND_FRAMES);
            MethodNode m = n.methods.stream().filter(it -> it.name.equals("m_76061_") || it.name.equals("canPassThroughWall")).findFirst().get();
            var old = new ArrayList<>(Arrays.asList(m.instructions.toArray()));
            if (!FluidFaceKeyPatch.apply(n) || FluidFaceKeyPatch.apply(n)) throw new AssertionError("missing or repeated transform");
            var remaining = new ArrayList<>(Arrays.asList(m.instructions.toArray()));
            var additions = new ArrayList<>(remaining); additions.removeAll(old);
            var removals = new ArrayList<>(old); removals.removeAll(remaining);
            if (removals.size()!=3 || removals.get(0).getOpcode()!=Opcodes.NEW || removals.get(1).getOpcode()!=Opcodes.DUP
                    || !(removals.get(2) instanceof MethodInsnNode c) || !c.name.equals("<init>")
                    || additions.size()!=1 || !(additions.get(0) instanceof MethodInsnNode f)
                    || f.getOpcode()!=Opcodes.INVOKESTATIC || !f.name.equals("key")) throw new AssertionError("changed another operation");
            old.removeAll(removals); remaining.removeAll(additions);
            if (!remaining.equals(old)) throw new AssertionError("native read/callback order");
            new Analyzer<>(new BasicVerifier()).analyze(n.name,m);
            System.out.println(m.name + " preserved the order and identity of every instruction except key construction");
        }
    }
}
