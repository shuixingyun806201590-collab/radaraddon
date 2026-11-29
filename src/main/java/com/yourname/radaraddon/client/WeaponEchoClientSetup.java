package com.yourname.radaraddon.client;
import com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponEchoClientSetup {
    @SubscribeEvent public static void setup(FMLClientSetupEvent event){
        event.enqueueWork(() -> {
            MunitionClientBridge.installEcho(WeaponEchoDisplay::accept);
            MunitionClientBridge.installNativeFlight(WeaponEchoClientSetup::nativeFlight);
        });
    }

    private static void nativeFlight(com.yourname.radaraddon.weaponecho.NativeFlightPacket packet) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        MunitionFrameClock.observe(packet.tick());
        for (var row : packet.rows()) {
            var entity = level.getEntity(row.entityId());
            if (entity == null || !entity.getUUID().equals(row.uuid())) continue;
            if (entity.getType().is(com.yourname.radaraddon.weaponecho.WeaponEchoTags.FALL_WHISTLE))
                JdamFallLoopSound.ensure(entity);
            MunitionSmoothing.snapshot(entity, packet.tick(),
                    new net.minecraft.world.phys.Vec3(row.x(),row.y(),row.z()),
                    new net.minecraft.world.phys.Vec3(row.vx(),row.vy(),row.vz()));
        }
    }
}
