package com.yourname.radaraddon.rounds;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.IdentityHashMap;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.ap_round.APAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;

/** All state belongs to the server thread. No world queries, collision or ticket changes. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class RoundStream {
    private static final boolean LEGACY=Boolean.getBoolean("radaraddon.legacyCbcEntities");
    private static final IdentityHashMap<ServerPlayer,Audience> VIEWS=new IdentityHashMap<>();
    private RoundStream() {}

    public static BiConsumer<ServerPlayer,Boolean> bind(ServerLevel level,Entity entity) {
        if (LEGACY || (entity.getClass()!=APAutocannonProjectile.class && entity.getClass()!=FlakAutocannonProjectile.class)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || level!=entity.level()
                || !level.getServer().isSameThread()) return null;
        AbstractAutocannonProjectile round=(AbstractAutocannonProjectile)entity;
        return (player,add)->{
            if (add) {
                Audience view=VIEWS.get(player);
                if (view==null || view.level!=level) VIEWS.put(player,view=new Audience(level));
                view.active.put(round.getId(),new Watch(round));
                round.startSeenByPlayer(player);
                ForgeEventFactory.onStartEntityTracking(round,player);
            } else {
                Audience view=VIEWS.get(player);
                if (view!=null && view.level==level) {
                    Watch old=view.active.get(round.getId());
                    if (old!=null && old.round==round) old.leaving=true;
                }
                round.stopSeenByPlayer(player);
                ForgeEventFactory.onStopEntityTracking(round,player);
            }
        };
    }

    @SubscribeEvent public static void flush(TickEvent.ServerTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || VIEWS.isEmpty()) return;
        var it=VIEWS.entrySet().iterator();
        while (it.hasNext()) {
            var entry=it.next();
            var player=entry.getKey();
            var view=entry.getValue();
            if (player.level()==view.level && !player.isRemoved() && player.connection!=null
                    && player.connection.connection.isConnected()) view.flush(player);
            else { it.remove(); continue; }
            if (view.active.isEmpty()) it.remove();
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { VIEWS.remove(event.getEntity()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { VIEWS.clear(); }

    private static final class Watch {
        final AbstractAutocannonProjectile round;
        final RoundMotion predicted=new RoundMotion();
        Vec3 previous;
        boolean leaving;
        int flags=-1;

        Watch(AbstractAutocannonProjectile round) {
            this.round=round;
            previous=round.position();
        }
    }

    private static final class Audience {
        final ServerLevel level;
        final Int2ObjectOpenHashMap<Watch> active=new Int2ObjectOpenHashMap<>();
        Audience(ServerLevel level) { this.level=level; }

        void flush(ServerPlayer player) {
            RoundBatch out=null;
            var it=active.values().iterator();
            while (it.hasNext()) {
                Watch w=it.next();
                var r=w.round;
                boolean last=w.leaving || r.isRemoved() || r.level()!=level;
                Vec3 pos=r.position();
                // Transmit the actual segment, including the incoming leg of a ricochet.
                double dx=pos.x-w.previous.x,dy=pos.y-w.previous.y,dz=pos.z-w.previous.z;
                w.previous=pos;
                if (w.flags<0 && dx==0 && dy==0 && dz==0) {
                    if (last) it.remove();
                    continue;
                }
                int flags=(r instanceof FlakAutocannonProjectile ? RoundBatch.FLAK : 0)
                        | (r.isTracer()?RoundBatch.TRACER:0) | (last?RoundBatch.LAST:0);
                RoundMotion m=w.predicted;
                m.advance();
                if (last || flags!=w.flags || m.needsUpdate(pos.x,pos.y,pos.z,dx,dy,dz)) {
                    if (out==null) out=new RoundBatch(level.dimension().location(),Math.min(active.size(),RoundBatch.MAX));
                    out.add(r.getId(),flags,pos.x,pos.y,pos.z,dx,dy,dz);
                    // Prediction uses exactly the float step transmitted to the client.
                    m.reset(pos.x,pos.y,pos.z,(float)dx,(float)dy,(float)dz);
                    w.flags=flags;
                    if (out.count==out.ids.length) {
                        RoundNetwork.send(player,out);
                        out=null;
                    }
                }
                if (last) it.remove();
            }
            if (out!=null) RoundNetwork.send(player,out);
        }
    }
}
