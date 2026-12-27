package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.director.NativeBreaks;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.function.Consumer;

/** Both paths use the same native block material, distribution and particle budget. */
public final class S50PadFx {
    private S50PadFx() {}
    private static final float WIDTH=.4f, HEIGHT=.08f, SPEED=.055f;
    static void land(ServerLevel level,long ship,BlockState state,Vec3 pad,int count) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,state),pad.x,pad.y+.1,pad.z,
                count,WIDTH,HEIGHT,WIDTH,SPEED);
        if (NativeBreaks.accepting(level))
            NativeBreaks.note(level,"NATIVE_FX_CUE",ship,pad.x,pad.y+.1,pad.z,
                    "s50_pad;"+Block.getId(state)+";"+count,null);
    }
    public static void replay(String key,Vec3 at,Consumer<ClientboundLevelParticlesPacket> sink) {
        String[] args=key.split(";",-1);
        if(args.length!=3 || !args[0].equals("s50_pad"))return;
        int count=Integer.parseInt(args[2]);
        if(count!=3 && count!=7)return;
        BlockState state=Block.stateById(Integer.parseInt(args[1]));
        if(state.isAir())return;
        sink.accept(new ClientboundLevelParticlesPacket(new BlockParticleOption(ParticleTypes.BLOCK,state),
                false,at.x,at.y,at.z,WIDTH,HEIGHT,WIDTH,SPEED,count));
    }
}
