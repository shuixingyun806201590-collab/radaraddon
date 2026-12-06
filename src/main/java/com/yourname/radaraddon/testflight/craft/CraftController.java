package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.ChunkPos;

/** Activation-only, loaded-BE lookup. Unknown scripts/APIs or ambiguous control buses are refused. */
final class CraftController {
    static final String LUA="com.verr1.controlcraft.content.links.integration.LuaBlockEntity";
    static final String SCRIPT="faa261e98581911c7a471d1a646a1380a16398229ee6cbd3291ac5f55958885c";
    static final List<String> DEVICES=List.of("jet","left","right","left_b","right_b","mid_f");
    private CraftController() {}
    static Object call(Object o,String method) throws ReflectiveOperationException {return o.getClass().getMethod(method).invoke(o);}
    static Object component(BlockEntity b) throws ReflectiveOperationException {return call(call(b,"linkPort"),"component");}
    static BlockEntity find(ServerPlayer p,Object ship) throws Exception {
        long id=VsPhysics.shipId(ship);var level=VsPhysics.shipLevel(p.serverLevel(),ship);
        if(!(level instanceof net.minecraft.server.level.ServerLevel server))throw new IllegalStateException("无法读取服务器船坞。");
        BlockEntity found=null;Set<Object> localPlants=Collections.newSetFromMap(new IdentityHashMap<>());
        for(long key:VsPhysics.activeChunks(ship)) {
            var chunk=server.getChunkSource().getChunkNow(ChunkPos.getX(key),ChunkPos.getZ(key));if(chunk==null)continue;
            for(var b:chunk.getBlockEntities().values()) {
                if(b.isRemoved() || VsPhysics.shipId(VsPhysics.shipAt(server,b.getBlockPos()))!=id)continue;
                if(b.getClass().getName().equals(LUA)) {
                    if(found!=null)throw new IllegalStateException("船上有多个 Lua 控制器，请先明确控制器，未接管。");
                    found=b;
                }
                if(b.getClass().getName().startsWith("com.verr1.controlcraft.")) {
                    try {localPlants.add(call(b,"plant"));}catch(NoSuchMethodException ignored){}
                }
            }
        }
        if(found==null)throw new IllegalStateException("当前飞机未找到已加载的控制学 Lua 飞控。");
        Object component=component(found);
        if(!Boolean.TRUE.equals(call(component,"initialized")))throw new IllegalStateException("飞机飞控尚未初始化，请稍后重试。");
        String code=(String)call(call(component,"script"),"code");
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.replace("\r\n","\n").getBytes(StandardCharsets.UTF_8)));
        if(!SCRIPT.equals(hash))throw new IllegalStateException("当前仅适配你提供的 F15C AC0 原飞控；此脚本不同，未接管。");
        boolean inputHook=Arrays.stream(component.getClass().getDeclaredMethods()).anyMatch(m->m.getName().contains("radar$craftInput"));
        boolean busHook=Arrays.stream(found.getClass().getDeclaredMethods()).anyMatch(m->m.getName().contains("radar$craftOutput"));
        if(!inputHook || !busHook)throw new IllegalStateException("控制学版本/输入适配钩子不匹配，未接管。");
        Method access=found.getClass().getMethod("access",String.class);
        for(String name:DEVICES) {
            Object targets=access.invoke(found,name);
            if(!(targets instanceof Set<?> set) || set.isEmpty())throw new IllegalStateException("缺少飞控设备："+name);
            for(Object target:set)if(!localPlants.contains(target))throw new IllegalStateException("飞控设备连接到了其他结构："+name+"，未接管。");
        }
        return found;
    }
    static void neutral(BlockEntity bus) throws ReflectiveOperationException {
        Method send=bus.getClass().getMethod("propagateTo",String.class,String.class,double.class);
        for(String p:List.of("thrust","horizontal","vertical"))send.invoke(bus,"jet",p,0.0);
        for(String name:DEVICES)if(!name.equals("jet"))send.invoke(bus,name,"angle",0.0);
    }
}
