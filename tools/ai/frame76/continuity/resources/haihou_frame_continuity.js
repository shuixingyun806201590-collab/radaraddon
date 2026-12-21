function initializeCoreMod() {
    var Op=Java.type('org.objectweb.asm.Opcodes');
    var Call=Java.type('org.objectweb.asm.tree.MethodInsnNode');
    var Var=Java.type('org.objectweb.asm.tree.VarInsnNode');
    var log=Java.type('net.minecraftforge.coremod.api.ASMAPI');
    var owner='io/homo/superresolution/common/framegeneration/constants/FGConstantsBuilder';
    function patch(node) {
        for(var i=0;i<node.methods.size();i++){
            var m=node.methods.get(i);
            if(m.name!='build' || (m.access & Op.ACC_STATIC)==0)continue;
            var code=m.instructions, reset=false, guard=false;
            for(var n=code.getFirst();n!=null;n=n.getNext()){
                if(n.getOpcode()==Op.ISTORE && n['var']==9)reset=true;
                if(reset && n.getOpcode()==Op.ILOAD && n['var']==9 && n.getNext().getOpcode()==Op.IFNE)guard=true;
                if(!guard || n.getOpcode()!=Op.INVOKESTATIC || n.owner!=owner || n.name!='inverse'
                    || n.desc!='(Lorg/joml/Matrix4fc;Ljava/lang/String;)Lorg/joml/Matrix4f;')continue;
                var label=n.getPrevious(),set=n.getNext();
                if(label.getOpcode()!=Op.LDC || String(label.cst)!='clipToPrevClip')continue;
                var a=label.getPrevious(), b=a.getPrevious();
                if(a.getOpcode()!=Op.ALOAD || a['var']!=11 || b.getOpcode()!=Op.ALOAD || b['var']!=12
                    || set.getOpcode()!=Op.INVOKEVIRTUAL || set.owner!='org/joml/Matrix4f'
                    || set.name!='set' || set.desc!='(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;'
                    || set.getNext().getOpcode()!=Op.POP)continue;
                // Consume the same stack values. Store the discontinuity bit in
                // SR's existing reset local without changing control flow.
                code.set(n,new Call(Op.INVOKESTATIC,'haihou/frame/continuity/StableCamera','derive',
                    '(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Ljava/lang/String;)Z',false));
                code.remove(set.getNext());
                code.set(set,new Var(Op.ISTORE,9));
                log.log('INFO','[HaihouFrame] Validated clip history enabled');
                return node;
            }
        }
        log.log('WARN','[HaihouFrame] Unknown SR build, leaving camera history untouched');
        return node;
    }
    return {haihou_frame_continuity:{target:{type:'CLASS',name:owner.replace(/\//g,'.')},transformer:patch}};
}
