package com.yourname.radaraddon.compat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import org.objectweb.asm.tree.*;

/** Compare transformed optional hot paths once at class load. */
public final class ReviewedMethodShape {
    private ReviewedMethodShape() {}

    /** Labels, source lines and frames vary across pipelines. All executable instructions,
     * operands, call signatures, field names and control-flow targets in this method are checked. */
    public static String signature(MethodNode method, java.util.function.UnaryOperator<String> ownerName, java.util.function.UnaryOperator<String> methodName) {
        IdentityHashMap<LabelNode,Integer> labels = new IdentityHashMap<>();
        int index = 0;
        for (AbstractInsnNode i : method.instructions) {
            if (i instanceof LabelNode l) labels.put(l, index);
            if (i.getOpcode() >= 0) index++;
        }
        StringBuilder code = new StringBuilder();
        for (AbstractInsnNode i : method.instructions) {
            if (i.getOpcode() < 0) continue;
            code.append(i.getOpcode()).append(':');
            if (i instanceof MethodInsnNode m) {
                String owner = ownerName.apply(m.owner);
                code.append(owner).append('.').append(methodName.apply(m.name)).append(m.desc).append(m.itf);
            } else if (i instanceof FieldInsnNode f) code.append(f.owner).append('.').append(f.name).append(f.desc);
            else if (i instanceof TypeInsnNode t) code.append(t.desc);
            else if (i instanceof VarInsnNode v) code.append(v.var);
            else if (i instanceof IntInsnNode v) code.append(v.operand);
            else if (i instanceof JumpInsnNode j) code.append(labels.get(j.label));
            else if (!(i instanceof InsnNode)) return "";
            code.append(';');
        }
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

}
