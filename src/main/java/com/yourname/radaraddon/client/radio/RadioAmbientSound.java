package com.yourname.radaraddon.client.radio;

import com.yourname.radaraddon.block.CompanyHallBlock;
import com.yourname.radaraddon.client.screen.CompanyHallScreen;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;

/** 每个按键声或通话片段单独绑定同一台电台，跟随船体，失效即停。 */
final class RadioAmbientSound extends AbstractTickableSoundInstance {
    private final ClientLevel level;
    private final BlockPos pos;
    private final long shipId;
    private final boolean hall, key;
    private final Vector3d world = new Vector3d();
    boolean interrupted;

    RadioAmbientSound(ClientLevel level, RadioAmbientSources sources, boolean hall, boolean key, SoundEvent event) {
        super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.level = level;
        this.pos = sources.pos(hall).immutable();
        this.shipId = sources.ship(hall);
        this.hall = hall;
        this.key = key;
        looping = false;
        relative = false;
        attenuation = Attenuation.LINEAR;
        tick();
    }

    boolean selected(RadioAmbientSources sources) {
        return sources.found(hall) && pos.equals(sources.pos(hall)) && shipId == sources.ship(hall);
    }

    @Override public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || mc.player == null || !refresh(mc)) {
            interrupted = true;
            stop();
        }
    }

    private boolean refresh(Minecraft mc) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        var state = chunk.getBlockState(pos);
        if (hall ? !(state.getBlock() instanceof CompanyHallBlock) : !RadioAmbientSources.tactical(state)) return false;
        world.set(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (shipId != 0) {
            var ship = VsPhysics.clientShip(level, shipId);
            if (ship == null) return false;
            ship.getRenderTransform().getShipToWorld().transformPosition(world);
        }
        x = world.x;
        y = world.y;
        z = world.z;
        var ear = mc.gameRenderer.getMainCamera().getPosition();
        volume = RadioAmbientProgram.gain(hall, mc.screen instanceof CompanyHallScreen, key,
                Math.sqrt(ear.distanceToSqr(x, y, z)));
        return volume > 0;
    }
}
