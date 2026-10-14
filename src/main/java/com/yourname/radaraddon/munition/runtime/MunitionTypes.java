package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm3tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;
import com.yourname.radaraddon.bread.entity.BombtansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.GlidebombtansheEntity;
import com.yourname.radaraddon.bread.entity.MediumBombtansheEntity;
import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.Agm2explodeProcedure;
import com.yourname.radaraddon.bread.procedures.AgmexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.BombexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.CloseMissileexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.GlideBombexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.MediumBombexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.Rocket_explodeProcedure;
import com.yourname.radaraddon.flight.MunitionProfile;
import com.yourname.radaraddon.ordnance.OrdinanceAssembly;
import com.yourname.radaraddon.ordnance.OrdinanceContact;
import com.yourname.radaraddon.ordnance.OrdinanceIgnition;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.ordnance.OrdinanceWarhead;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.phys.EntityHitResult;
import java.util.List;

/** Sole registration list. Factories are lazy: Forge registry objects are read only on creation.
 * Keep legacy keys 0/1 and their profile versions unchanged; append reviewed G1 definitions here.
 */
public final class MunitionTypes {
    private MunitionTypes() {}
    public static final MunitionCatalog CATALOG=new MunitionCatalog(List.of(
        new MunitionDefinition(0,"radaraddon:bombtanshe",BombtansheEntity.class,MunitionProfile.prototypeBomb(),
            level->new BombtansheEntity(MianbaosModernwarfareModEntities.BOMBTANSHE.get(),level),
            BombDropSafe::blockDetonation,96,
            (level,entity,pos,target)->{
                if(target!=null)((BombtansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else BombexplodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.BOMB_FALL),
        new MunitionDefinition(2,"radaraddon:medium_bombtanshe",MediumBombtansheEntity.class,MunitionProfile.prototypeMediumBomb(),
            level->new MediumBombtansheEntity(MianbaosModernwarfareModEntities.MEDIUM_BOMBTANSHE.get(),level),
            BombDropSafe::blockDetonation,32,
            (level,entity,pos,target)->{
                if(target!=null)((MediumBombtansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else MediumBombexplodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.BOMB_FALL),
        new MunitionDefinition(1,"radaraddon:rocketstanshewu",RocketstanshewuEntity.class,MunitionProfile.prototypeRocket(),
            level->new RocketstanshewuEntity(MianbaosModernwarfareModEntities.ROCKETSTANSHEWU.get(),level),
            entity->false,24,
            (level,entity,pos,target)->{
                if(target!=null)((RocketstanshewuEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else Rocket_explodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.ROCKET_TRAIL),
        new MunitionDefinition(3,"radaraddon:closemissile_1tanshe",Closemissile1tansheEntity.class,
            MunitionProfile.prototypeCloseMissile(),
            level->new Closemissile1tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get(),level),
            entity->AamDropSafe.isDud(entity)||AamDropSafe.inFreefall(entity),18,
            (level,entity,pos,target)->{
                if(target!=null)((Closemissile1tansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else CloseMissileexplodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.ROCKET_TRAIL, CloseMissileCommand::observe),
        new MunitionDefinition(4,"radaraddon:glidebombtanshe",GlidebombtansheEntity.class,
            MunitionProfile.prototypeGlideBomb(),
            level->new GlidebombtansheEntity(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(),level),
            BombDropSafe::blockDetonation,48,
            (level,entity,pos,target)->{
                if(target!=null)((GlidebombtansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else GlideBombexplodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.BOMB_FALL, GlideBombGuidance::observe),
        new MunitionDefinition(OrdinanceAssembly.KIND,"radaraddon:ordinance_missile",OrdinanceMissileEntity.class,
            MunitionProfile.prototypeOrdinance(),
            level->new OrdinanceMissileEntity(RadarAddonMod.ORDINANCE_MISSILE.get(),level),
            OrdinanceAssembly::blocksDetonation,40,
            (level,entity,pos,target)->OrdinanceWarhead.detonate((OrdinanceMissileEntity)entity),
            MunitionVisualStyle.ORDINANCE_TRAIL, MunitionGuidanceAdapter.NONE,
            OrdinanceAssembly::resolve, OrdinanceContact::commit),
        new MunitionDefinition(AgmCommand.KIND_AGM1,"radaraddon:agm_1tanshe",Agm1tansheEntity.class,
            MunitionProfile.prototypeAgm(),
            level->new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(),level),
            entity->AamDropSafe.isDud(entity)||AamDropSafe.inFreefall(entity),96,
            (level,entity,pos,target)->{
                if(target!=null)((Agm1tansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else AgmexplodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.ROCKET_TRAIL, AgmCommand::observe),
        new MunitionDefinition(AgmCommand.KIND_AGM2,"radaraddon:agm_2tanshe",Agm2tansheEntity.class,
            MunitionProfile.prototypeAgm(),
            level->new Agm2tansheEntity(MianbaosModernwarfareModEntities.AGM_2TANSHE.get(),level),
            entity->AamDropSafe.isDud(entity)||AamDropSafe.inFreefall(entity),96,
            (level,entity,pos,target)->{
                if(target!=null)((Agm2tansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else Agm2explodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.ROCKET_TRAIL, AgmCommand::observe),
        new MunitionDefinition(AgmCommand.KIND_AGM3,"radaraddon:agm_3tanshe",Agm3tansheEntity.class,
            MunitionProfile.prototypeAgm(),
            level->new Agm3tansheEntity(MianbaosModernwarfareModEntities.AGM_3TANSHE.get(),level),
            entity->AamDropSafe.isDud(entity)||AamDropSafe.inFreefall(entity),96,
            (level,entity,pos,target)->{
                if(target!=null)((Agm3tansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else AgmexplodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.ROCKET_TRAIL, AgmCommand::observe),
        new MunitionDefinition(AgmCommand.KIND_AGM4,"radaraddon:agm_4tanshe",Agm4tansheEntity.class,
            MunitionProfile.prototypeAgm(),
            level->new Agm4tansheEntity(MianbaosModernwarfareModEntities.AGM_4TANSHE.get(),level),
            entity->AamDropSafe.isDud(entity)||AamDropSafe.inFreefall(entity),96,
            (level,entity,pos,target)->{
                if(target!=null)((Agm4tansheEntity)entity).onHitEntity(new EntityHitResult(target,pos));
                else Agm2explodeProcedure.execute(level,pos.x,pos.y,pos.z,entity);
            },MunitionVisualStyle.ROCKET_TRAIL, AgmCommand::observe)
    ));
}
