import java.nio.file.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Official Forge 1.20.1 declarations only. Output is NOT a runnable engine jar. */
public final class ForgeSignatures {
    static void api(ClassNode c,String name){c.interfaces.add(name);if(c.signature!=null)c.signature+="L"+name+";";}
    static void method(ClassNode c,String name,String desc){c.methods.add(new MethodNode(Opcodes.ACC_PUBLIC|Opcodes.ACC_NATIVE,name,desc,null,null));}
    public static void main(String[] args)throws Exception {
        String[] names={"net/minecraft/world/entity/Entity","net/minecraft/world/entity/projectile/Projectile",
            "net/minecraft/world/level/block/entity/BlockEntity","net/minecraft/world/level/block/entity/BlockEntityType",
            "net/minecraft/world/level/block/entity/BlockEntityType$Builder","net/minecraft/world/level/block/entity/BlockEntityType$BlockEntitySupplier","net/minecraft/world/level/block/Block",
            "net/minecraft/world/level/block/state/BlockState","net/minecraft/client/resources/model/BakedModel",
            "net/minecraft/client/renderer/block/ModelBlockRenderer","net/minecraft/client/renderer/block/BlockRenderDispatcher","net/minecraft/client/KeyMapping","net/minecraft/client/resources/model/ModelManager"};
        try(JarFile jar=new JarFile(args[0]);JarFile forge=new JarFile(args[2]);JarOutputStream out=new JarOutputStream(Files.newOutputStream(Path.of(args[1])))){
            for(String name:names) {
                ClassNode c=new ClassNode();new ClassReader(jar.getInputStream(jar.getJarEntry(name+".class")).readAllBytes()).accept(c,0);
                switch(name) {
                    case "net/minecraft/world/entity/Entity" -> {
                        c.superName="net/minecraftforge/common/capabilities/CapabilityProvider";
                        String sup="Lnet/minecraftforge/common/capabilities/CapabilityProvider<Lnet/minecraft/world/entity/Entity;>;";
                        if(c.signature!=null)c.signature=c.signature.replaceFirst("Ljava/lang/Object;",sup);
                        else c.signature=sup+String.join("",c.interfaces.stream().map(i->"L"+i+";").toList());
                        api(c,"net/minecraftforge/common/extensions/IForgeEntity");
                        ClassNode api=new ClassNode();new ClassReader(forge.getInputStream(forge.getJarEntry("net/minecraftforge/common/extensions/IForgeEntity.class")).readAllBytes()).accept(api,0);
                        for(MethodNode m:api.methods)if((m.access&Opcodes.ACC_ABSTRACT)!=0 && c.methods.stream().noneMatch(x->x.name.equals(m.name)&&x.desc.equals(m.desc)))
                            c.methods.add(new MethodNode(Opcodes.ACC_PUBLIC|Opcodes.ACC_NATIVE,m.name,m.desc,m.signature,m.exceptions.toArray(String[]::new)));
                    }
                    case "net/minecraft/world/entity/projectile/Projectile" -> {
                        for(MethodNode m:c.methods)if(m.name.equals("<init>")&&m.desc.equals("(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V"))m.access=(m.access&~(Opcodes.ACC_PRIVATE|Opcodes.ACC_PUBLIC))|Opcodes.ACC_PROTECTED;
                    }
                    case "net/minecraft/world/level/block/entity/BlockEntity" -> {
                        c.superName="net/minecraftforge/common/capabilities/CapabilityProvider";
                        c.signature="Lnet/minecraftforge/common/capabilities/CapabilityProvider<Lnet/minecraft/world/level/block/entity/BlockEntity;>;";
                        api(c,"net/minecraftforge/common/extensions/IForgeBlockEntity");
                        method(c,"getPersistentData","()Lnet/minecraft/nbt/CompoundTag;");
                    }
                    case "net/minecraft/world/level/block/entity/BlockEntityType", "net/minecraft/world/level/block/entity/BlockEntityType$Builder", "net/minecraft/world/level/block/entity/BlockEntityType$BlockEntitySupplier" -> {
                        String supplier="net/minecraft/world/level/block/entity/BlockEntityType$BlockEntitySupplier";
                        if(name.equals(supplier))c.access=(c.access&~(Opcodes.ACC_PRIVATE|Opcodes.ACC_PROTECTED))|Opcodes.ACC_PUBLIC;
                        for(InnerClassNode inner:c.innerClasses)if(inner.name.equals(supplier))inner.access=(inner.access&~(Opcodes.ACC_PRIVATE|Opcodes.ACC_PROTECTED))|Opcodes.ACC_PUBLIC;
                    }
                    case "net/minecraft/world/level/block/Block" -> api(c,"net/minecraftforge/common/extensions/IForgeBlock");
                    case "net/minecraft/world/level/block/state/BlockState" -> api(c,"net/minecraftforge/common/extensions/IForgeBlockState");
                    case "net/minecraft/client/resources/model/BakedModel" -> api(c,"net/minecraftforge/client/extensions/IForgeBakedModel");
                    case "net/minecraft/client/renderer/block/ModelBlockRenderer" -> method(c,"renderModel","(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/resources/model/BakedModel;FFFIILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V");
                    case "net/minecraft/client/renderer/block/BlockRenderDispatcher" -> method(c,"renderSingleBlock","(Lnet/minecraft/world/level/block/state/BlockState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V");
                    case "net/minecraft/client/KeyMapping" -> {
                        api(c,"net/minecraftforge/client/extensions/IForgeKeyMapping");
                        method(c,"<init>","(Ljava/lang/String;Lnet/minecraftforge/client/settings/IKeyConflictContext;Lcom/mojang/blaze3d/platform/InputConstants$Type;ILjava/lang/String;)V");
                    }
                    case "net/minecraft/client/resources/model/ModelManager" -> method(c,"getModel","(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/resources/model/BakedModel;");
                }
                ClassWriter writer=new ClassWriter(0);c.accept(writer);JarEntry entry=new JarEntry(name+".class");entry.setTime(0L);
                out.putNextEntry(entry);out.write(writer.toByteArray());out.closeEntry();
            }
            // API-only external declaration: constructor/setBlockEntities are used by Create's setupRenderWorld.
            // No Flywheel implementation is simulated or claimed as binary validation.
            ClassNode virtual=new ClassNode();virtual.version=Opcodes.V17;virtual.access=Opcodes.ACC_PUBLIC;
            virtual.name="com/jozufozu/flywheel/core/virtual/VirtualRenderWorld";virtual.superName="net/minecraft/world/level/Level";
            method(virtual,"<init>","(Lnet/minecraft/world/level/Level;IILnet/minecraft/core/BlockPos;)V");
            method(virtual,"setBlockEntities","(Ljava/util/Collection;)V");
            method(virtual,"runLightEngine","()V");
            method(virtual,"supportsFlywheel","()Z");
            ClassWriter writer=new ClassWriter(0);virtual.accept(writer);JarEntry entry=new JarEntry(virtual.name+".class");entry.setTime(0L);
            out.putNextEntry(entry);out.write(writer.toByteArray());out.closeEntry();
        }
    }
}
