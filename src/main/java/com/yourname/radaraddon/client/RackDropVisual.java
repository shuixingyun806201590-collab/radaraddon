package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.RackDropVisualPacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Draw only the short release in the carrier frame. A UUID survives native-to-virtual transfer. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class RackDropVisual {
    private static final LinkedHashMap<UUID, RackDropVisual> ACTIVE = new LinkedHashMap<>();
    private static ClientLevel world;
    private final RackDropVisualPacket shot;
    private final long received;
    private RackDropVisual(RackDropVisualPacket shot, long received) { this.shot=shot; this.received=received; }

    public static void receive(RackDropVisualPacket packet) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        if (world != level) { ACTIVE.clear(); world=level; }
        if (ACTIVE.containsKey(packet.id())) return;
        if (ACTIVE.size() >= 128) ACTIVE.remove(ACTIVE.keySet().iterator().next());
        ACTIVE.put(packet.id(), new RackDropVisual(packet, level.getGameTime()));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var level=Minecraft.getInstance().level;
        if (level != world) { ACTIVE.clear(); world=null; return; }
        long now=level.getGameTime();
        ACTIVE.values().removeIf(v -> now-v.received >= 8 || now<v.received);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { ACTIVE.clear(); world=null; }

    public static Vec3 position(UUID id, float partial, double x,double y,double z) {
        if (ACTIVE.isEmpty() || world != Minecraft.getInstance().level) return null;
        var state=ACTIVE.get(id);
        if (state==null) return null;
        double age=world.getGameTime()-state.received+partial;
        if (age<0 || age>=8) return null;
        var shot=state.shot;
        var ship=VsPhysics.loadedShipById(world,shot.ship());
        var p=VsPhysics.pointToWorld(ship,shot.mount(),true);
        if (p==null) return null;
        double t=Math.max(0,(age-2)/6);
        double w=t*t*(3-2*t);
        var from=p.add(shot.relative().scale(age));
        return new Vec3(from.x+(x-from.x)*w,from.y+(y-from.y)*w,from.z+(z-from.z)*w);
    }
    public static boolean has(Entity e) {
        return !ACTIVE.isEmpty() && e.level()==world && ACTIVE.containsKey(e.getUUID());
    }
    public static Vec3 nativeOffset(Entity e,float partial) {
        if (!has(e)) return null;
        double x=e.xOld+(e.getX()-e.xOld)*partial, y=e.yOld+(e.getY()-e.yOld)*partial,
                z=e.zOld+(e.getZ()-e.zOld)*partial;
        Vec3 p=position(e.getUUID(),partial,x,y,z);
        return p==null ? null : p.subtract(x,y,z);
    }
}
