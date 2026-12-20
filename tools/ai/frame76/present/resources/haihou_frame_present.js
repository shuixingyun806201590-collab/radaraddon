function initializeCoreMod() {
    var op = Java.type('org.objectweb.asm.Opcodes');
    var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
    var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
    var List = Java.type('org.objectweb.asm.tree.InsnList');
    var log = Java.type('net.minecraftforge.coremod.api.ASMAPI');
    var helper = 'haihou/frame/present/PresentedFrames';
    var vk = 'io/homo/superresolution/common/presentation/vulkan/';
    var display = 'me/srrapero720/embeddiumplus/foundation/fps/';
    function previous(n) {
        do { n = n.getPrevious(); } while (n != null && n.getOpcode() < 0);
        return n;
    }
    function patch(owner, methodName, apply) {
        return {
            target: {type:'CLASS', name:owner.replace(/\//g, '.')},
            transformer: function(node) {
                for (var i = 0; i < node.methods.size(); ++i) {
                    var m = node.methods.get(i);
                    if (m.name == methodName && apply(m)) {
                        log.log('INFO', '[HaihouFrame] FPS hook active ' + methodName);
                        return node;
                    }
                }
                log.log('WARN', '[HaihouFrame] FPS hook skipped ' + methodName);
                return node;
            }
        };
    }
    return {
        haihou_present: patch(vk+'PresentWorker','presentImage',function(m) {
            // Identify locals by the producer and consumer, never by fixed slot numbers.
            var status = -1, generated = -1;
            var insns = m.instructions;
            for (var n = insns.getFirst(); n != null; n = n.getNext()) {
                if (n.getOpcode() == op.INVOKEVIRTUAL && n.owner == vk+'VulkanSwapchain'
                    && n.name == 'presentTarget' && n.desc.endsWith(')I')
                    && n.getNext().getOpcode() == op.ISTORE) status = n.getNext()['var'];
                if (n.getOpcode() == op.INVOKESTATIC
                    && n.owner == 'io/homo/superresolution/common/perf/FrameRateLog'
                    && n.name == 'onPresent' && n.desc == '(ZJ)V'
                    && n.getPrevious().getOpcode() == op.LLOAD
                    && n.getPrevious().getPrevious().getOpcode() == op.ILOAD)
                    generated = n.getPrevious().getPrevious()['var'];
                if (n.getOpcode() == op.LRETURN && status >= 0 && generated >= 0) {
                    var add = new List();
                    add.add(new Var(op.ILOAD, status));
                    add.add(new Var(op.ILOAD, generated));
                    add.add(new Call(op.INVOKESTATIC, helper, 'presented', '(IZ)V', false));
                    insns.insertBefore(n, add);
                    m.maxStack = Math.max(m.maxStack, 4);
                    return true;
                }
            }
            return false;
        }),
        haihou_fps: patch(display+'DebugOverlayEvent','renderFPSChar',function(m) {
            for (var n = m.instructions.getFirst(); n != null; n = n.getNext()) {
                if (n.getOpcode() == op.INVOKEVIRTUAL && n.owner == display+'FPSDisplay'
                    && n.name == 'toString' && n.desc == '()Ljava/lang/String;') {
                    // The final two float stores before the pose push are
                    // the selected anchor and the top margin in Embeddium++.
                    for (var next=n.getNext(); next!=null; next=next.getNext()) {
                        if (next.getOpcode() != op.INVOKEVIRTUAL ||
                            next.desc != '()Lcom/mojang/blaze3d/vertex/PoseStack;') continue;
                        var y=previous(previous(next));
                        if (y.getOpcode()==op.FSTORE && previous(y).getOpcode()==op.FLOAD &&
                            previous(previous(y)).getOpcode()==op.FSTORE) {
                            var x=previous(previous(y));
                            log.log('INFO', '[HaihouFrame] Physics HUD margin hook active');
                            var offset=new List();
                            offset.add(new Var(op.FLOAD,x['var']));
                            offset.add(new Call(op.INVOKESTATIC,helper,'top','(FF)F',false));
                            m.instructions.insertBefore(y,offset);
                        }
                        break;
                    }
                    m.instructions.insert(n,new Call(op.INVOKESTATIC, helper, 'append',
                        '(Ljava/lang/String;)Ljava/lang/String;', false));
                    return true;
                }
            }
            return false;
        })
    };
}
