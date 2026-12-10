package com.yourname.radaraddon.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import java.util.List;

/** Narrow bridge for a reviewed merged handler; ordinary block reads are never transformed. */
public final class WetAirReadTransform {
    private static final String SOURCE = "com.possible_triangle.sliceanddice.mixins.EntityMixin";
    private static final String STATE = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String LEVEL = "Lnet/minecraft/world/level/Level;";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String BRIDGE = "radaraddon$wetAir";
    private WetAirReadTransform() {}

    public static void apply(ClassNode target) {
        MethodNode handler = null;
        MethodInsnNode read = null;
        int handlers = 0, reads = 0, bridges = 0;
        String bridgeDescriptor = "(" + LEVEL + POS + "L" + ENTITY + ";)" + STATE;
        for (MethodNode method : target.methods) {
            if (method.name.equals(BRIDGE) && method.desc.equals(bridgeDescriptor)
                    && (method.access & Opcodes.ACC_STATIC) != 0) bridges++;
            if (!method.desc.equals("(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V")
                    || (!origin(method.visibleAnnotations) && !origin(method.invisibleAnnotations))) continue;
            handlers++;
            handler = method;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && call.owner.equals("net/minecraft/world/level/Level")
                        && (call.name.equals("m_8055_") || call.name.equals("getBlockState"))
                        && call.desc.equals("(" + POS + ")" + STATE)) { read = call; reads++; }
            }
        }
        if (!target.name.equals(ENTITY) || handlers != 1 || reads != 1 || bridges != 1)
            throw new IllegalStateException("Reviewed wet-air bridge mismatch: handlers=" + handlers + ", reads=" + reads + ", bridges=" + bridges);
        // Existing stack is [Level, BlockPos]. The merged handler's receiver is the entity being ticked.
        handler.instructions.insertBefore(read, new VarInsnNode(Opcodes.ALOAD, 0));
        read.setOpcode(Opcodes.INVOKESTATIC);
        read.owner = ENTITY;
        read.name = BRIDGE;
        read.desc = bridgeDescriptor;
        read.itf = false;
        handler.maxStack++;
    }

    private static boolean origin(List<AnnotationNode> annotations) {
        if (annotations == null) return false;
        for (AnnotationNode annotation : annotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;") || annotation.values == null) continue;
            for (int i = 0; i + 1 < annotation.values.size(); i += 2)
                if ("mixin".equals(annotation.values.get(i)) && SOURCE.equals(annotation.values.get(i + 1))) return true;
        }
        return false;
    }
}
