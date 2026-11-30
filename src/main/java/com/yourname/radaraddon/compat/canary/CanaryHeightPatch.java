package com.yourname.radaraddon.compat.canary;

import com.yourname.radaraddon.compat.ReviewedMethodShape;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** One start-up comparison of Canary 0.3.3's full getBlockState body. Other readers pass through. */
public final class CanaryHeightPatch {
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String STATE = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String REVIEWED_BODY = "9a586f5ffe7f4b6ed096a4e2fffabb8fb9115065063711fe40982d1d60115260";

    private CanaryHeightPatch() {}

    public static boolean apply(ClassNode node) {
        if (!LEVEL.equals(node.name)) return false;
        for (MethodNode m : node.methods) {
            if (!(m.name.equals("m_8055_") || m.name.equals("getBlockState")) || !m.desc.equals("(L" + POS + ";)" + STATE)) continue;
            String shape = ReviewedMethodShape.signature(m,
                    owner -> owner.equals("com/abdelaziz/canary/mixin/world/inline_block_access/LevelMixin") ? LEVEL : owner,
                    CanaryHeightPatch::named);
            if (!m.tryCatchBlocks.isEmpty() || !REVIEWED_BODY.equals(shape)) {
                if (Boolean.getBoolean("hse.transitionDiagnostics"))
                    System.out.println("[RiderWorldHeight] preserving other Level reader, shape=" + shape);
                return false;
            }
            // Canary's out-of-array branch returns this exact immutable state. The unchanged
            // original body follows the new branch. No callbacks or allocation in ordinary reads.
            InsnList prefix = new InsnList();
            LabelNode original = new LabelNode();
            prefix.add(new VarInsnNode(Opcodes.ALOAD, 0));
            prefix.add(new VarInsnNode(Opcodes.ALOAD, 1));
            prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "com/yourname/radaraddon/world/RiderWorldHeight",
                    "missingCanaryCell", "(L" + LEVEL + ";L" + POS + ";)Z", false));
            prefix.add(new JumpInsnNode(Opcodes.IFEQ, original));
            prefix.add(new FieldInsnNode(Opcodes.GETSTATIC, "com/abdelaziz/canary/common/util/constants/BlockConstants",
                    "VOID_DEFAULT_BLOCKSTATE", STATE));
            prefix.add(new InsnNode(Opcodes.ARETURN));
            prefix.add(original);
            boolean expanded = false;
            for (AbstractInsnNode i : m.instructions) if (i instanceof FrameNode f) { expanded = f.type == Opcodes.F_NEW; break; }
            prefix.add(expanded ? new FrameNode(Opcodes.F_NEW, 2, new Object[]{LEVEL, POS}, 0, null)
                    : new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            m.instructions.insert(prefix);
            return true;
        }
        return false;
    }

    private static String named(String name) {
        return switch (name) {
            case "m_123341_" -> "getX";
            case "m_123342_" -> "getY";
            case "m_123343_" -> "getZ";
            case "m_123171_" -> "blockToSectionCoord";
            case "m_6325_" -> "getChunk";
            case "m_7103_" -> "getSections";
            case "m_151564_" -> "getSectionIndex";
            case "m_188008_" -> "hasOnlyAir";
            case "m_62982_" -> "getBlockState";
            default -> name;
        };
    }
}
