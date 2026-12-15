import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Instrument two call sites in a throwaway class path only, before starting the probe JVM. */
public class Patch {
    static final String PREFIX="com/seibel/distanthorizons/core/";
    public static void main(String[] args) throws Exception {
        for (String name:new String[]{"LodRenderSection","LodQuadTree"}) {
            String path=PREFIX+"render/"+name+".class";
            ClassNode c=new ClassNode();
            try(var input=Patch.class.getResourceAsStream("/"+path)){
                new ClassReader(input).accept(c,0);
            }
            int count=0;
            for(MethodNode m:c.methods){
                if(m.name.equals("getRenderSourceForPosAsync")){
                    // Null result lets the original provider handle the request.
                    InsnList head=new InsnList();
                    head.add(new VarInsnNode(LLOAD,1));
                    head.add(new VarInsnNode(ALOAD,3));
                    head.add(new MethodInsnNode(INVOKESTATIC,"Probe","supply",
                        "(JL"+PREFIX+"enums/EDhDirection;)Ljava/util/concurrent/CompletableFuture;",false));
                    LabelNode miss=new LabelNode();
                    head.add(new InsnNode(DUP));
                    head.add(new JumpInsnNode(IFNULL,miss));
                    head.add(new InsnNode(ARETURN));
                    head.add(miss);
                    head.add(new FrameNode(F_SAME1,0,null,1,new Object[]{"java/util/concurrent/CompletableFuture"}));
                    head.add(new InsnNode(POP));
                    m.instructions.insert(head);
                    count++;
                }
                if(m.name.equals("loadQueuedSections")){
                    for(var i:m.instructions.toArray()){
                        if(i instanceof MethodInsnNode call && call.name.equals("sort") && call.desc.equals("(Ljava/util/Comparator;)V")){
                            m.instructions.insertBefore(i,new MethodInsnNode(INVOKESTATIC,"Probe","order",
                                "(Ljava/util/Comparator;)Ljava/util/Comparator;",false));
                            count++;
                        }
                    }
                }
            }
            if(count!=1)throw new IllegalStateException(name+" hooks="+count);
            ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(out);
            Files.createDirectories(Path.of(path).getParent());
            Files.write(Path.of(path),out.toByteArray(),StandardOpenOption.CREATE_NEW);
        }
    }
}
