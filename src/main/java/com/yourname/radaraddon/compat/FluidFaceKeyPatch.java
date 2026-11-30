package com.yourname.radaraddon.compat;

import java.util.function.UnaryOperator;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** The native private wall test's key escapes only to its own get/put LRU. Leave other implementations alone. */
public final class FluidFaceKeyPatch {
    private static final String FLUID = "net/minecraft/world/level/material/FlowingFluid";
    private static final String KEY = "net/minecraft/world/level/block/Block$BlockStatePairKey";
    private static final String STATE = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String DIR = "Lnet/minecraft/core/Direction;";
    private static final String CONSTRUCTOR = "(" + STATE + STATE + DIR + ")V";
    private static final String SRG = "a50318f9e10156b0291d97d6a81964640027b44ba3ae1b7e6111c0908a55cc34";
    private static final String NAMED = "0b23d45aeba8f6bf2474d0314db9e84867afcee375e498fd619e3b8cd3f59e1b";
    private FluidFaceKeyPatch() {}

    public static boolean apply(ClassNode node) {
        if (!FLUID.equals(node.name)) return false;
        for (MethodNode m : node.methods) {
            if (!(m.name.equals("canPassThroughWall") || m.name.equals("m_76061_")) || (m.access & Opcodes.ACC_PRIVATE) == 0
                    || !m.tryCatchBlocks.isEmpty()) continue;
            String shape = ReviewedMethodShape.signature(m, UnaryOperator.identity(), UnaryOperator.identity());
            if (!SRG.equals(shape) && !NAMED.equals(shape)) return false;
            TypeInsnNode allocation = null;
            for (AbstractInsnNode i : m.instructions) {
                if (i instanceof TypeInsnNode t && t.getOpcode() == Opcodes.NEW && KEY.equals(t.desc)) allocation = t;
                if (allocation == null || !(i instanceof MethodInsnNode c) || c.getOpcode() != Opcodes.INVOKESPECIAL
                        || !KEY.equals(c.owner) || !"<init>".equals(c.name) || !CONSTRUCTOR.equals(c.desc)) continue;
                AbstractInsnNode dup = allocation.getNext();
                while (dup != null && dup.getOpcode() < 0) dup = dup.getNext();
                if (dup == null || dup.getOpcode() != Opcodes.DUP) return false;
                m.instructions.remove(allocation);
                m.instructions.remove(dup);
                m.instructions.set(c, new MethodInsnNode(Opcodes.INVOKESTATIC, "com/yourname/radaraddon/world/FluidFaceKeys",
                        "key", "(" + STATE + STATE + DIR + ")L" + KEY + ";", false));
                return true;
            }
        }
        return false;
    }
}
