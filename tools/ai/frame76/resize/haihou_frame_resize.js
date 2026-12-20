function initializeCoreMod() {
    var Opcodes = Java.type('org.objectweb.asm.Opcodes');
    var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
    var api = Java.type('net.minecraftforge.coremod.api.ASMAPI');
    return {
        haihou_frame_resize: {
            target: {type: 'CLASS', name: 'io.homo.superresolution.core.graphics.vulkan.VulkanDevice'},
            transformer: function (node) {
                // SR snapshots via new ArrayList(list), then claims each action with remove(Object).
                // Protect both operations without holding a monitor across command-buffer fences.
                for (var i = 0; i < node.methods.size(); ++i) {
                    var method = node.methods.get(i);
                    if (method.name != '<init>') continue;
                    var insns = method.instructions;
                    for (var op = insns.getFirst(); op != null; op = op.getNext()) {
                        if (op.getOpcode() != Opcodes.PUTFIELD || op.name != 'deferredDestroys'
                            || op.desc != 'Ljava/util/List;' || op.owner != node.name) continue;
                        var ctor = op.getPrevious();
                        if (ctor.getOpcode() != Opcodes.INVOKESPECIAL || ctor.owner != 'java/util/ArrayList'
                            || ctor.name != '<init>' || ctor.desc != '()V') continue;
                        insns.insertBefore(op, new Call(Opcodes.INVOKESTATIC, 'java/util/Collections',
                            'synchronizedList', '(Ljava/util/List;)Ljava/util/List;', false));
                        for (var j = 0; j < node.fields.size(); ++j) {
                            var field = node.fields.get(j);
                            if (field.name == 'drainingDeferredDestroys' && field.desc == 'Z')
                                field.access = field.access | Opcodes.ACC_VOLATILE;
                        }
                        api.log('INFO', '[HaihouFrame] Protected SR deferred destruction queue');
                        return node;
                    }
                }
                api.log('WARN', '[HaihouFrame] Unknown SR queue layout, skipped resize fix');
                return node;
            }
        }
    };
}
