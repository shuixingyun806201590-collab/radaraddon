package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.radionet.AirSupportOps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.util.UUID;

/** Isolated single-player game only. Spawn one genuine service flight for all three captures. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class BadgeProbe {
    static final BlockPos RADIO=new BlockPos(-50,155,44);
    static final UUID UNIT=UUID.randomUUID();
    static final Vec3 PAD=new Vec3(0,146,0);
    static volatile long flight;
    static volatile boolean show,hold,done;
    static int tick;
    static void log(String text){RadarAddonMod.LOGGER.info("[BadgeProbe] t={} {}",tick,text);}
    static void finish(String result){
        if(done)return;
        done=true;
        log(result);
        try{
            Files.writeString(Path.of("heli.tmp"),result);
            Files.move(Path.of("heli.tmp"),Path.of("heli.done"),StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception e){throw new RuntimeException(e);}
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END || done || System.getProperty("tk017.clientId")==null)return;
        var server=event.getServer();
        if(server.getPlayerList().getPlayerCount()!=1)return;
        try{run(server.overworld(),server.getPlayerList().getPlayers().get(0));}
        catch(Throwable e){finish("FAIL "+e);e.printStackTrace();}
    }
    static void run(ServerLevel world,ServerPlayer player){
        if(++tick==1){
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(world,-48,155,44,0,45);
            player.getAbilities().flying=true;
            player.onUpdateAbilities();
            var server=world.getServer();
            for(String command:new String[]{"gamerule doMobSpawning false","weather clear","forceload add -64 -32 47 79"})
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),command);
            world.setDayTime(6000);
        }
        if(tick<140)return;
        if(tick>1200){finish("FAIL timeout");return;}
        if(flight==0 && tick%20==0){
            flight=AirSupportOps.launch(world,player.getUUID(),UNIT,"rseji-AGM",PAD,PAD,189);
            log("launch "+flight);
        }
        if(flight<=0)return;
        long hull=AirSupportOps.hull(world,player.getUUID(),UNIT);
        var p=HeliDriver.pilot(hull);
        if(p==null || p.body==null || !p.stores.initialized)return;
        if(!show){
            if(!world.setBlockAndUpdate(RADIO,RadarAddonMod.TACTICAL_RADIO.get().defaultBlockState()))
                throw new AssertionError("no station");
            p.mission.standby(p.location());
            log("ready flight="+flight+" hull="+hull+" gun="+p.stores.gun+" laser="+p.stores.rounds(1));
            show=true;
        }
        hold=p.mission.hold;
    }
}
