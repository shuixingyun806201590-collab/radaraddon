package com.yourname.radaraddon.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/** Reviewed DH 2.4.5-b bytecode only. Retains one-time bookkeeping before the fast exit. */
public final class DhEmptyEventPatch implements Opcodes {
    private static final String OWNER="com/seibel/distanthorizons/coreapi/DependencyInjection/ApiEventInjector";
    private static final String BASE="com/seibel/distanthorizons/coreapi/DependencyInjection/DependencyInjector";
    private DhEmptyEventPatch() {}
    public static boolean apply(ClassNode node) {
        if (!OWNER.equals(node.name)) return false;
        for (MethodNode method : node.methods) {
            if (!method.name.equals("fireAllEvents") || !method.desc.equals("(Ljava/lang/Class;Ljava/lang/Object;)Z")) continue;
            MethodInsnNode found=null;
            for (AbstractInsnNode insn : method.instructions) if (insn instanceof MethodInsnNode call
                    && call.owner.equals(OWNER) && call.name.equals("getAll")
                    && call.desc.equals("(Ljava/lang/Class;)Ljava/util/ArrayList;")) {
                if (found!=null) return false;
                found=call;
            }
            if (found==null) return false;
            AbstractInsnNode arg=previous(found), receiver=previous(arg), flag=previous(receiver);
            if (!(arg instanceof VarInsnNode a) || a.getOpcode()!=ALOAD || a.var!=1
                    || !(receiver instanceof VarInsnNode r) || r.getOpcode()!=ALOAD || r.var!=0
                    || !(flag instanceof VarInsnNode f) || f.getOpcode()!=ISTORE || f.var!=3) return false;
            // At this point the one-time parameter map is already updated and the operand stack is empty.
            int frameKind=F_FULL;
            for (AbstractInsnNode insn : method.instructions) if (insn instanceof FrameNode frame) {
                if (frame.type==F_NEW) frameKind=F_NEW;
                break;
            }
            Object[] locals={OWNER,"java/lang/Class","java/lang/Object",INTEGER};
            LabelNode present=new LabelNode(), proceed=new LabelNode();
            InsnList guard=new InsnList();
            guard.add(new VarInsnNode(ALOAD,0));
            guard.add(new FieldInsnNode(GETFIELD,BASE,"dependencies","Ljava/util/Map;"));
            guard.add(new VarInsnNode(ALOAD,1));
            guard.add(new MethodInsnNode(INVOKEINTERFACE,"java/util/Map","get","(Ljava/lang/Object;)Ljava/lang/Object;",true));
            guard.add(new TypeInsnNode(CHECKCAST,"java/util/List"));
            guard.add(new InsnNode(DUP));
            guard.add(new JumpInsnNode(IFNONNULL,present));
            guard.add(new InsnNode(POP));
            guard.add(new InsnNode(ICONST_0));
            guard.add(new InsnNode(IRETURN));
            guard.add(present);
            guard.add(new FrameNode(frameKind,4,locals,1,new Object[]{"java/util/List"}));
            guard.add(new MethodInsnNode(INVOKEINTERFACE,"java/util/List","isEmpty","()Z",true));
            guard.add(new JumpInsnNode(IFEQ,proceed));
            guard.add(new InsnNode(ICONST_0));
            guard.add(new InsnNode(IRETURN));
            guard.add(proceed);
            guard.add(new FrameNode(frameKind,4,locals,0,null));
            method.instructions.insertBefore(receiver,guard);
            method.maxStack=Math.max(method.maxStack,2);
            return true;
        }
        return false;
    }
    private static AbstractInsnNode previous(AbstractInsnNode insn) {
        if (insn==null) return null;
        do { insn=insn.getPrevious(); } while(insn!=null && insn.getOpcode()<0);
        return insn;
    }
}
