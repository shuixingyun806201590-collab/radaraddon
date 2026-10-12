package com.yourname.radaraddon.item;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.network.LaserGuideWirePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/**
 * 手持指示器服务端 tick：登记照射、发绿虚线包。禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class LaserPointerServer {

    private LaserPointerServer() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer sp)) return;
        if (!(sp.level() instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;

        ItemStack stack = LaserPointerOps.held(sp);
        if (stack == null || !LaserPointerOps.isOn(stack) || LaserPointerOps.iff(stack) == 0) {
            LaserIlluminationIndex.removeHandheld(sl, sp.getUUID());
            if (stack != null && LaserPointerOps.isOn(stack) && (sl.getGameTime() & 3L) == 0L) {
                RadarAddonNetwork.sendToClient(sp, new LaserGuideWirePacket(new double[0][]));
            }
            return;
        }

        Vec3 eye = sp.getEyePosition();
        Vec3 look = sp.getLookAngle();
        Vec3 end = eye.add(look.scale(LaserPointerOps.MAX_LASE_RANGE));
        long skip = 0L;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, sp.blockPosition());
        if (ship != null) skip = VS2ReflectionHelper.getShipId(ship);
        Vec3 aim = WorldShipRayClip.hitOrEnd(sl, eye, end, skip);
        if (aim == null) {
            LaserIlluminationIndex.removeHandheld(sl, sp.getUUID());
            return;
        }
        LaserIlluminationIndex.putHandheld(sl, sp.getUUID(), new LaserIlluminationSnap(
                LaserIlluminationSnap.HANDHELD,
                LaserPointerOps.priority(stack),
                LaserPointerOps.iff(stack),
                aim,
                sp.position(),
                sp.getUUID(),
                null,
                skip));

        if ((sl.getGameTime() & 1L) == 0L) {
            sl.sendParticles(new DustParticleOptions(new Vector3f(1.0f, 0.12f, 0.08f), 1.05f),
                    aim.x, aim.y + 0.12, aim.z, 2, 0.03, 0.03, 0.03, 0.0);
        }
        if ((sl.getGameTime() & 3L) == 0L) {
            double[][] wires = LaserIlluminationIndex.wiresFor(sl, LaserPointerOps.iff(stack), LaserPointerOps.MAX_WIRES);
            RadarAddonNetwork.sendToClient(sp, new LaserGuideWirePacket(wires));
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.level() instanceof ServerLevel sl) {
            LaserIlluminationIndex.removeHandheld(sl, sp.getUUID());
        }
    }

    @SubscribeEvent
    public static void onDimChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (sp.getServer() == null) return;
        ServerLevel from = sp.getServer().getLevel(event.getFrom());
        if (from != null) LaserIlluminationIndex.removeHandheld(from, sp.getUUID());
    }
}
