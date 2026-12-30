package com.yourname.radaraddon.eventplatform;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipDamageEvent;
import com.yourname.radaraddon.combat.ShipDamageEvents;
import com.yourname.radaraddon.eventplatform.air.EventAir;
import com.yourname.radaraddon.eventveh.EventFleet;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class EventHooks {
    private EventHooks() {}

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) { EventConsole.register(event); }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        var d=EventPlatform.data(p.server);
        EventRoster.login(p,d);
        if (d.active) EventPlatform.sync(p.server);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        var m=EventPlatform.data(p.server).member(p.getUUID());
        if (m!=null) {
            m.countdown=0;
            EventFleet.remove(p.server,p.getUUID());
        }
        EventPlatform.forget(p.getUUID());
        if (EventPlatform.active(p.server)) EventPlatform.sync(p.server);
    }

    @SubscribeEvent public static void travel(net.minecraftforge.event.entity.EntityTravelToDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && com.yourname.radaraddon.activity.ActivityDim.KEY.equals(e.getDimension())
                && EventPlatform.enrolled(p)) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        var d=EventPlatform.data(p.server);
        var m=d.member(p.getUUID());
        if (m==null) { EventRoster.login(p,d); }
        else if (!event.isEndConquered() || m.waitingRespawn) {
            m.waitingRespawn=false;
            m.resetHit();
            EventFleet.remove(p.server,p.getUUID());
            EventRoster.attachTeam(p,m);
            if (m.team.isEmpty()) p.setGameMode(GameType.SPECTATOR);
            else EventRoster.spawn(p,EventPlatform.base(p.server,m.team));
            d.setDirty();
        }
        if (d.active) EventPlatform.sync(p.server);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var server=e.getServer();
        var d=EventPlatform.data(server);
        EventFleet.tick(server);
        EventAir.tick(server);
        if (!d.active) return;
        boolean zoneCheck=server.getTickCount()%10==0;
        for (var p:server.getPlayerList().getPlayers()) {
            if (p instanceof FakePlayer || p.hasDisconnected()) continue;
            if (zoneCheck && !p.hasPermissions(2) && p.isAlive() && d.member(p.getUUID())==null)
                EventRoster.enter(p,d);
            EventMatch.tick(p,d);
            if (zoneCheck) EventPlatform.updateZone(p);
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e) {
        EventPlatform.clear();
        EventFleet.clear(e.getServer());
        EventAir.clear(e.getServer());
    }

    private static UUID attacker(ServerPlayer p,DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer player) return player.getUUID();
        if (source.getDirectEntity() instanceof Projectile round && round.getOwner() instanceof ServerPlayer owner)
            return owner.getUUID();
        if (source.getDirectEntity()==null) return null;
        long id=ShipDamageEvents.launchShipOf(source.getDirectEntity());
        return id>0 ? EventFleet.owner(p.server,id) : null;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !EventPlatform.active(p.server) || !EventPlatform.atBase(p)) return;
        var id=attacker(p,e.getSource());
        if (id!=null && !id.equals(p.getUUID()) && EventPlatform.team(p).equals(EventPlatform.team(p.server,id)))
            e.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getAmount()>0 && EventPlatform.active(p.server))
            EventMatch.hit(p.server,p.getUUID(),attacker(p,event.getSource()),event.getSource().getDirectEntity() instanceof Projectile ? "弹药" : "交战");
    }
    @SubscribeEvent public static void ship(ShipDamageEvent event) {
        var server=event.level.getServer();
        if (!(event.amount>0) || !EventPlatform.active(server)) return;
        UUID victim=EventFleet.owner(server,event.targetShipId);
        if (victim==null) return;
        UUID from=event.attackerPlayer==null ? EventFleet.owner(server,event.attackerShipId) : event.attackerPlayer.getUUID();
        if (from==null) from=EventFleet.owner(server,ShipDamageEvents.launchAtHit(event.level,event.targetShipId,event.gameTime));
        EventMatch.hit(server,victim,from,"空战");
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void died(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !EventPlatform.active(p.server)) return;
        EventMatch.hit(p.server,p.getUUID(),attacker(p,e.getSource()),"击落");
        EventMatch.death(p);
    }

    @SubscribeEvent public static void drops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !EventPlatform.active(p.server)) return;
        var d=EventPlatform.data(p.server);
        if (d.member(p.getUUID())==null) return;
        if (d.isolate) e.getDrops().clear();
        else e.getDrops().removeIf(item->EventKit.issued(item.getItem()));
    }

    @SubscribeEvent public static void toss(ItemTossEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !EventKit.issued(e.getEntity().getItem())) return;
        e.setCanceled(true);
        if (EventPlatform.active(p.server) && !EventPlatform.team(p).isEmpty())
            p.getInventory().add(e.getEntity().getItem());
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void supplyUse(PlayerInteractEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !EventKit.issued(e.getItemStack())) return;
        // Frames, stands and similar sinks bypass the ordinary menu checks.
        if (e instanceof PlayerInteractEvent.EntityInteract || e instanceof PlayerInteractEvent.EntityInteractSpecific) {
            e.setCanceled(true);
        } else if (e instanceof PlayerInteractEvent.RightClickBlock click) {
            var level=p.serverLevel();
            var side=EventPlatform.team(p);
            long ship=VsPhysics.shipId(VsPhysics.shipAt(level,e.getPos()));
            if (side.isEmpty() || ship<=0 || !side.equals(EventPlatform.team(p.server,EventFleet.owner(p.server,ship)))) {
                e.setCanceled(true);
            } else if (e.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem) {
                click.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
            }
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void dismantle(net.minecraftforge.event.level.BlockEvent.BreakEvent e) {
        if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                && EventFleet.managed(level,e.getPos())) e.setCanceled(true);
    }

    @SubscribeEvent public static void container(PlayerContainerEvent.Open e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !EventPlatform.active(p.server) || EventPlatform.team(p).isEmpty()) return;
        var menu=e.getContainer();
        if (menu==p.inventoryMenu || !EventPlatform.data(p.server).isolate && !EventKit.carrying(p)) return;
        // A player may load an activity vehicle by interacting with its blocks, but not stash supplies in storage.
        if (menu.slots.stream().anyMatch(s->s.container!=p.getInventory())) {
            p.closeContainer();
            EventPlatform.notice(p,"活动期间请通过基地军械库领取物资");
        }
    }
}
