package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;

import com.yourname.radaraddon.munitions.NukeDetonationGuard;
import com.yourname.radaraddon.munitions.WeaponSpectacle;

public class Nuke_dynamite_explodeProcedure {
    public static void execute(LevelAccessor world,double x,double y,double z){execute(world,x,y,z,false,null,false);}
    public static void executeAirbomb(LevelAccessor world,double x,double y,double z){execute(world,x,y,z,true,null,false);}
    public static void execute(LevelAccessor world,double x,double y,double z,boolean announceDrop){execute(world,x,y,z,announceDrop,null,false);}
    public static void execute(LevelAccessor world,double x,double y,double z,Entity source){execute(world,x,y,z,false,source==null?null:source.getUUID(),false);}
    /** The ground-attack AI's nuke (GA-7, AiNukeTag) blasts the same but is not announced. */
    public static void executeAirbomb(LevelAccessor world,double x,double y,double z,Entity source){execute(world,x,y,z,!com.yourname.radaraddon.munitions.AiNukeTag.ai(source),source==null?null:source.getUUID(),false);}
    public static void execute(LevelAccessor world,double x,double y,double z,boolean announceDrop,java.util.UUID eventId,boolean guaranteedKill){
        if(!(world instanceof ServerLevel sl)||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))return;
        java.util.UUID id=eventId==null?java.util.UUID.randomUUID():eventId;
        if(!com.yourname.radaraddon.destruction.WeaponDestructionService.get(sl).claimTerminal(id))return;
        // This contract takes a world-space blast point. Storage-space hits are converted by their caller.

        NukeDetonationGuard.ensureBlastChunks(sl, x, z);
        // Hitting end crystals or TNT minecarts would trigger independent terrain explosions.
        // Combat vehicles and installed defences have their own campaign/TAOV settlement.
        Vec3 center = new Vec3(x, y, z);
        AABB blast = new AABB(center, center).inflate(100);
        DamageSource hit = guaranteedKill ? sl.damageSources().genericKill()
                : new DamageSource(sl.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION));
        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, blast.inflate(100),
                entity -> entity.isAlive() && !(entity instanceof ArmorStand))) {
            if (blast.intersects(target.getBoundingBox())) target.hurt(hit, guaranteedKill ? Float.MAX_VALUE : 1000);
            if (target.isAlive()) target.setSecondsOnFire(10);
        }
        if (announceDrop) {
            Component drop = Component.literal("有人投下了核炸弹");
            for (ServerPlayer p : sl.players()) p.sendSystemMessage(drop);
        }
        // The terminal UUID above already owns deduplication. Do not let an unrelated round in
        // the same block swallow this packet, or duplicate flash/audio via the old capability.
        WeaponSpectacle.visualOnly(sl, x, y, z, WeaponSpectacle.NUKE, WeaponSpectacle.powerOfKind(WeaponSpectacle.NUKE));
    }

	/** 实体已自行引爆后，Guard 不再补爆。 */
    public static boolean recentlyExploded(ServerLevel level,java.util.UUID id){
        return com.yourname.radaraddon.destruction.WeaponDestructionService.get(level).completed(id);
    }
}
