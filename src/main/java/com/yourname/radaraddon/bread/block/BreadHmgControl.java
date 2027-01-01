package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.turret.TurretSignals;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Server mount, aim and trigger. A moving gun is addressed through the player's actual seat. */
public final class BreadHmgControl {
    private BreadHmgControl() {}

    public static void mount(ServerPlayer player,BlockPos pos) {
        BlockEntity block=BreadHmgAccess.block(player.level(),pos);
        if(!(block instanceof BreadHmgGun gun)) return;
        if(gun.operator()!=null&&!gun.operator().equals(player.getUUID())&&stillRiding(player.serverLevel(),block)) {
            player.displayClientMessage(Component.literal("有人在用"),true);return;
        }
        Vec3 at=seatPoint(player.serverLevel(),pos);
        if(at==null||!Double.isFinite(at.x)||!Double.isFinite(at.y)||!Double.isFinite(at.z)||player.distanceToSqr(at)>64) return;
        BreadHmgSeatEntity seat=new BreadHmgSeatEntity(MianbaosModernwarfareModEntities.BREAD_HMG_SEAT.get(),player.serverLevel());
        seat.setGun(pos,ContraptionWeapons.byBE(block));
        seat.setPos(at.x,at.y,at.z);
        if(!player.serverLevel().addFreshEntity(seat)) return;
        if(!player.startRiding(seat,true)) {seat.discard();return;}
        gun.setOperator(player.getUUID());
    }

    public static void tick(ServerLevel level,BlockPos pos,BreadHmgGun gun) {
        BlockEntity block=(BlockEntity)gun;
        var state=BreadHmgAccess.state(level,pos);
        if(!state.hasProperty(BreadHmgBlock.FACING)) return;
        long now=level.getGameTime();
        ServerPlayer operator=operator(level,gun);
        if(gun.operator()!=null&&(operator==null||!ridingThis(operator,block))) {
            gun.setOperator(null);gun.setTriggerUntil(Long.MIN_VALUE);operator=null;
        }
        if(operator!=null) {
            Vec3 built=BreadHmgAim.toBuilt(level,pos,operator.getLookAngle());
            double[] rel=BreadHmgRules.relAim(built.x,built.y,built.z,state.getValue(BreadHmgBlock.FACING).toYRot());
            double[] clamped=BreadHmgRules.clampAim(rel[0],rel[1]);
            if(Math.abs(clamped[0]-gun.aimYaw())>.1||Math.abs(clamped[1]-gun.aimPitch())>.1) {
                gun.setAim(clamped[0],clamped[1]);BreadHmgAccess.changed(block);
            }
        }
        if(gun.reloadUntil()!=Long.MIN_VALUE&&gun.reloadUntil()<=now) {
            if(operator!=null&&!BreadHmgAmmo.loadInventory(gun,gun.items(),operator.getAbilities().instabuild))
                BreadHmgAmmo.loadInventory(gun,operator.getInventory(),operator.getAbilities().instabuild);
            if(operator==null) BreadHmgAmmo.loadInventory(gun,gun.items(),false);
            gun.setReloadUntil(Long.MIN_VALUE);BreadHmgAccess.changed(block);
        }
        if(!BreadHmgRules.cooled(now,gun.lastShotTick(),gun.fireIntervalTicks())) return;
        // Captured guns have no redstone simulation. Ship blocks read neighbours in their own grid.
        boolean reloading=gun.reloadUntil()>now;
        boolean powered=operator==null && !reloading && (gun.belt()>0 || !gun.items().isEmpty())
                && ContraptionWeapons.current(level)==null && TurretSignals.powered(level,pos);
        if(powered && com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,pos)) return;
        boolean loaded=powered && gun.belt()==0 && BreadHmgAmmo.loadInventory(gun,gun.items(),false);
        if(BreadHmgRules.mayFire(powered,now<gun.triggerUntil(),gun.belt(),reloading,operator!=null)) {
            boolean fired=BreadHmgFire.fire(level,pos,state,block);
            if(loaded && !fired) BreadHmgAccess.changed(block); // The new belt remains even if the hull blocks the shot.
        }
    }

    public static void trigger(ServerPlayer player,BlockPos pos,boolean held) {
        BlockEntity block=controlled(player,pos);
        if(!(block instanceof BreadHmgGun gun)) return;
        gun.setTriggerUntil(held?player.serverLevel().getGameTime()+BreadHmgRules.TRIGGER_HOLD_TICKS:Long.MIN_VALUE);
    }

    public static void reload(ServerPlayer player,BlockPos pos) {
        BlockEntity block=controlled(player,pos);
        if(!(block instanceof BreadHmgGun gun)) return;
        long now=player.serverLevel().getGameTime();
        if(BreadHmgRules.reloadTake(gun.belt(),BreadHmgAmmo.boxes(gun.items()),BreadHmgAmmo.boxes(player.getInventory()))>0
                &&(gun.reloadUntil()==Long.MIN_VALUE||gun.reloadUntil()<=now)) {
            gun.setReloadUntil(now+BreadHmgRules.RELOAD_TICKS);BreadHmgAccess.changed(block);
        }
    }

    private static BlockEntity controlled(ServerPlayer player,BlockPos pos) {
        if(!(player.getVehicle() instanceof BreadHmgSeatEntity seat)||!seat.gun().equals(pos)) return null;
        BlockEntity block=seat.weapon();
        return block instanceof BreadHmgGun gun&&player.getUUID().equals(gun.operator())?block:null;
    }
    /** Legacy no-op signatures retained for callers; authoritative users take an actual gun object. */
    public static void aimAt(BlockPos pos,Vec3 worldDir) {}
    public static void trigger(BlockPos pos,boolean held) {}

    public static Vec3 seatPoint(ServerLevel level,BlockPos pos) {
        var state=BreadHmgAccess.state(level,pos);
        if(!state.hasProperty(BreadHmgBlock.FACING)) return null;
        var facing=state.getValue(BreadHmgBlock.FACING);
        Vec3 built=new Vec3(pos.getX()+.5-facing.getStepX()*.9,pos.getY()+BreadHmgRules.seatHeight(BreadHmgAim.kind(level,pos)),pos.getZ()+.5-facing.getStepZ()*.9);
        return BreadHmgAim.toWorld(level,pos,built);
    }
    private static boolean stillRiding(ServerLevel level,BlockEntity block) {
        var gun=(BreadHmgGun)block;
        Player p=level.getPlayerByUUID(gun.operator());
        return p instanceof ServerPlayer sp&&ridingThis(sp,block);
    }
    private static boolean ridingThis(ServerPlayer player,BlockEntity block) {
        return player.getVehicle() instanceof BreadHmgSeatEntity seat&&seat.weapon()==block;
    }
    private static ServerPlayer operator(ServerLevel level,BreadHmgGun gun) {
        if(gun.operator()==null) return null;
        Player p=level.getPlayerByUUID(gun.operator());return p instanceof ServerPlayer sp?sp:null;
    }
}
