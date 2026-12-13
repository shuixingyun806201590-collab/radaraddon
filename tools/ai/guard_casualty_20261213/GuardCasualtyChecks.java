package com.yourname.radaraddon.ai.ground.core;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.debris.GroundTurretBlowoff;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.bread.procedures.ShellrackexplodeProcedure;
import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class GuardCasualtyChecks {
    static final BlockPos CORE = BlockPos.ZERO, MANAGER = new BlockPos(1,0,0), MOUNT = new BlockPos(2,0,0), SCHEMATIC = new BlockPos(3,0,0);
    static ServerLevel level; static GroundCoreBlockEntity core; static AIManagerBlockEntity manager; static VsPhysics.Hull hull;
    static int checks, scenarios, failures;
    static void check(boolean ok, String why) { checks++; if (!ok) throw new AssertionError(why); }
    static void scenario(String name, Runnable body) { scenarios++; try { body.run(); System.out.println("PASS " + name); }
        catch (AssertionError error) { failures++; System.out.println("FAIL " + name + ": " + error.getMessage()); } }
    static void reset(String model) {
        GroundGuardCasualties.stopped(new ServerStoppedEvent());
        TaovAiBridge.pooled = GroundTankSpawner.building = ShipYardCaptureGuard.active = CampaignBodies.discarding = CampaignBodies.teardown = false;
        GroundPilots.drives = GroundPilots.parks = GroundGuardCombat.ticks = GroundGuardCombat.releases = 0;
        GroundTurretBlowoff.attempts = 0; GroundTurretBlowoff.success = true; GroundTurretBlowoff.latched = false;
        ShellrackexplodeProcedure.starts = AiCombatMass.sinks = AiCombatMass.discards = CampaignCombat.deaths = 0;
        AiCombatMass.debit = AiCombatMass.span = 0;
        com.yourname.radaraddon.ai.ground.guards.GroundGuardNativeDeath.calls=0;
        com.yourname.radaraddon.destruction.WeaponDestructionService.allowed=true;
        level = new ServerLevel("casualty", new MinecraftServer());
        hull = new VsPhysics.Hull(100, 60, 200); hull.id = 42; hull.level = level; level.hulls.put(42L, hull);
        core = new GroundCoreBlockEntity(CORE, new BlockState()); core.level = level;
        CompoundTag t = new CompoundTag(); t.putString("DriveModel", model); core.load(t); level.blocks.put(CORE, core);
        manager = new AIManagerBlockEntity(MANAGER); manager.level = level; level.blocks.put(MANAGER, manager);
        BlockEntity mount = new BlockEntity(null, MOUNT, new BlockState("createbigcannons:cannon_mount")); mount.level = level; level.blocks.put(MOUNT, mount);
        BlockEntity schematic = new BlockEntity(null, SCHEMATIC, new BlockState("taov_core:ai_schematic")); schematic.level = level; level.blocks.put(SCHEMATIC, schematic);
        core.serverTick();
    }
    static void hit(BlockPos p) { GroundGuardCasualties.hit(level, p); }
    static void end(long tick) { level.time = tick; GroundGuardCasualties.tickEnd(new TickEvent.ServerTickEvent(TickEvent.Phase.END)); }
    static void dead(boolean turret) {
        check(ShellrackexplodeProcedure.starts == 1, "cookoff must start exactly once");
        check(GroundTurretBlowoff.attempts == (turret ? 1 : 0), "wrong physical turret request count");
        if (turret) check(GroundTurretBlowoff.latched, "death must latch before detach callback");
        check(manager.hpLeft == 0 && manager.network.data.get("ai").hpRemain == 0, "native bar and attached network bar must be zero");
        check(core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD), "core death must persist");
        check(manager.getPersistentData().getBoolean(GroundGuardCasualties.DEAD), "manager death must persist");
        check(AiCombatMass.sinks == 1, "real mass debit must be made once");
        check(com.yourname.radaraddon.ai.ground.guards.GroundGuardNativeDeath.calls==1 && com.yourname.radaraddon.ai.ground.guards.GroundGuardNativeDeath.effectBeforeSettlement,
                "native settlement must be one request, after physical effect transfer");
        int drive = GroundPilots.drives, combat = GroundGuardCombat.ticks;
        level.time++; core.serverTick();
        check(GroundPilots.drives == drive && GroundGuardCombat.ticks == combat, "dead vehicle resumed drive or combat");
        check(ShellrackexplodeProcedure.at.x < 1_000 && ShellrackexplodeProcedure.at.z < 1_000, "cookoff used a shipyard coordinate");
    }
    public static void main(String[] args) {
        for (String model : new String[]{"n90m", "z90m"}) {
            boolean turret = model.equals("n90m");
            scenario(model + " exact HP zero enters same terminal path", () -> {
                reset(model); GroundGuardCasualties.managerTick(manager, 100, .75);
                check(ShellrackexplodeProcedure.starts == 0, "healthy manager detonated"); hull.mass = 75;
                GroundGuardCasualties.managerTick(manager, 100, .75); dead(turret);
                GroundGuardCasualties.managerCrash(manager); GroundGuardCasualties.managerTick(manager,100,.75); hit(CORE);
                check(ShellrackexplodeProcedure.starts == 1, "native crash repeated effect");
                check(GroundGuardCasualties.replacesExplosion(manager), "native duplicate explosion not replaced");
            });
            scenario(model + " direct core hit without block removal", () -> { reset(model); hit(CORE); hit(CORE); dead(turret); check(level.blocks.containsKey(CORE), "fixture must leave core intact"); });
            scenario(model + " manager and schematic are critical cores", () -> {
                reset(model); hit(MANAGER); dead(turret); reset(model); hit(SCHEMATIC); dead(turret);
            });
            scenario(model + " teardown unload pool and spawning stay quiet", () -> {
                reset(model); ShipYardCaptureGuard.active=true; hit(CORE); ShipYardCaptureGuard.active=false;
                CampaignBodies.discarding=true; hit(CORE); CampaignBodies.discarding=false;
                CampaignBodies.teardown=true; GroundGuardCasualties.beforeBlockChange(level,MOUNT,level.getBlockState(MOUNT),new BlockState("minecraft:air")); CampaignBodies.teardown=false;
                TaovAiBridge.pooled=true; hit(CORE); TaovAiBridge.pooled=false;
                GroundTankSpawner.building=true; hit(CORE); GroundTankSpawner.building=false;
                level.live=false; hit(CORE); level.live=true;
                level.server.sameThread=false; hit(CORE); level.server.sameThread=true;
                core.onChunkUnloaded(); core.setRemoved();
                check(ShellrackexplodeProcedure.starts==0 && GroundTurretBlowoff.attempts==0, "administrative lifecycle detonated");
            });
            scenario(model + " saved wreck does not rearm or replay", () -> {
                reset(model); hit(CORE); CompoundTag saved=core.saveWithoutMetadata(); GroundGuardCasualties.stopped(new ServerStoppedEvent());
                ShellrackexplodeProcedure.starts=0; GroundTurretBlowoff.attempts=0; manager.getPersistentData().remove(GroundGuardCasualties.DEAD);
                core=new GroundCoreBlockEntity(CORE,new BlockState());core.level=level;core.load(saved);level.blocks.put(CORE,core);
                int drive=GroundPilots.drives,combat=GroundGuardCombat.ticks;core.serverTick();manager.hpLeft=1;
                GroundGuardCasualties.managerTick(manager,100,.75);
                check(GroundPilots.drives==drive && GroundGuardCombat.ticks==combat,"saved wreck resumed");
                check(ShellrackexplodeProcedure.starts==0 && GroundTurretBlowoff.attempts==0,"saved effect replayed");
                check(manager.hpLeft==0,"restored manager bar returned to full");
            });
            scenario(model + " fresh pool incarnation is not deleted by old timer", () -> {
                reset(model); hit(CORE); core.onChunkUnloaded();
                core=new GroundCoreBlockEntity(CORE,new BlockState());core.level=level;CompoundTag tag=new CompoundTag();tag.putString("DriveModel",model);core.load(tag);level.blocks.put(CORE,core);
                manager=new AIManagerBlockEntity(MANAGER);manager.level=level;level.blocks.put(MANAGER,manager);level.time=20;core.serverTick();end(130);
                check(AiCombatMass.discards==0,"old death timer recycled the replacement");
                check(!core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD),"old death propagated to new core");
            });
            scenario(model + " campaign bar settles once and unload clears pending", () -> {
                reset(model); CampaignUnit unit=new CampaignUnit();unit.blueprint="radaraddon:"+model;CampaignSavedData.get(level).unit=unit;
                hit(CORE);end(2);check(unit.hp==0 && CampaignCombat.deaths==1,"campaign HP not zero");
                end(3);check(CampaignCombat.deaths==1 && ShellrackexplodeProcedure.starts==1,"campaign recursion repeated death");
                GroundGuardCasualties.unloaded(new LevelEvent.Unload(level));end(200);check(AiCombatMass.discards==0,"world unload retained old deletion");
            });
        }
        scenario("mount replacement is fatal before native removal; property change is not", () -> {
            reset("n90m");BlockState old=level.getBlockState(MOUNT);
            GroundGuardCasualties.beforeBlockChange(level,MOUNT,old,new BlockState("createbigcannons:cannon_mount"));
            check(ShellrackexplodeProcedure.starts==0,"same-block state update detonated");
            GroundGuardCasualties.beforeBlockChange(level,MOUNT,old,new BlockState("minecraft:air"));dead(true);
            level.blocks.remove(MOUNT);end(120);end(121);check(AiCombatMass.discards==1,"terminal cleanup repeated or missing");
        });
        scenario("non-guard and ordinary armor never inherit catastrophic rule", () -> {
            reset("t72");hit(CORE);GroundGuardCasualties.managerTick(manager,100,.75);check(ShellrackexplodeProcedure.starts==0,"T72 scope changed");
            reset("n90m");BlockPos p=new BlockPos(4,0,0);BlockEntity armor=new BlockEntity(null,p,new BlockState("minecraft:stone"));armor.level=level;level.blocks.put(p,armor);
            hit(p);GroundGuardCasualties.beforeBlockChange(level,p,armor.getBlockState(),new BlockState("minecraft:air"));check(ShellrackexplodeProcedure.starts==0,"ordinary armor is critical");
        });
        scenario("failed debris spawn cannot replay cookoff or revive AI", () -> {
            reset("n90m");GroundTurretBlowoff.success=false;hit(CORE);dead(true);hit(CORE);check(ShellrackexplodeProcedure.starts==1,"failed debris retriggered effect");
        });
        scenario("no-damage or canceled projectile events do not detonate a core", () -> {
            reset("n90m");var projectile=new net.minecraft.world.entity.Entity(level,java.util.UUID.randomUUID());var contact=new BlockHitResult(Vec3.atCenterOf(CORE),Direction.UP,CORE,false);
            var event=new ProjectileImpactEvent(projectile,contact);event.result=ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE;
            GroundGuardCasualties.projectile(event);check(ShellrackexplodeProcedure.starts==0,"no-damage impact detonated");
            event.result=ProjectileImpactEvent.ImpactResult.DEFAULT;event.canceled=true;GroundGuardCasualties.projectile(event);
            check(ShellrackexplodeProcedure.starts==0,"canceled impact detonated");
            event.canceled=false;com.yourname.radaraddon.destruction.WeaponDestructionService.allowed=false;GroundGuardCasualties.projectile(event);
            check(ShellrackexplodeProcedure.starts==0,"protected core impact detonated");
            com.yourname.radaraddon.destruction.WeaponDestructionService.allowed=true;GroundGuardCasualties.projectile(event);dead(true);
        });
        scenario("protected or canceled mining is quiet; actual core attack is fatal", () -> {
            reset("n90m");var event=new PlayerInteractEvent.LeftClickBlock(level,CORE);event.use=net.minecraftforge.eventbus.api.Event.Result.DENY;
            GroundGuardCasualties.attacked(event);check(ShellrackexplodeProcedure.starts==0,"denied attack detonated");
            event.use=net.minecraftforge.eventbus.api.Event.Result.DEFAULT;event.canceled=true;GroundGuardCasualties.attacked(event);
            check(ShellrackexplodeProcedure.starts==0,"canceled attack detonated");event.canceled=false;event.action=PlayerInteractEvent.LeftClickBlock.Action.STOP;
            GroundGuardCasualties.attacked(event);check(ShellrackexplodeProcedure.starts==0,"STOP interaction detonated");
            event.action=PlayerInteractEvent.LeftClickBlock.Action.START;GroundGuardCasualties.attacked(event);dead(true);
        });
        scenario("real pool-reset cancels a dead guard timer before same-ship non-guard reuse", () -> {
            reset("n90m");hit(CORE);com.yourname.radaraddon.ai.ground.GroundShipReset.pooled(42);
            level.blocks.clear();level.hulls.put(42L,hull);TaovAiBridge.pooled=false;end(200);
            check(AiCombatMass.discards==0,"old timer discarded same-ship non-guard replacement");
        });
        System.out.println("GuardCasualtyChecks scenarios="+scenarios+" assertions="+checks+" failures="+failures);
        if(failures!=0)throw new AssertionError("guard casualty regressions");
    }
}
