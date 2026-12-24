package com.yourname.radaraddon.ai.ground.debris;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Exact native controller links, preflighted before spawning. CBC 5.8.3 mountedContraption/running and
 * TAOV 0.7.21 cannonCompanion are native fields; clearing them bypasses their block-restoring disassemble methods.
 * Nothing is found by proximity: the companion must name this exact adjacent mount through leftDirection().
 */
final class TurretNativeDetach {
    static final String MOUNT = "rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity";
    static final String COMPANION = "com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity";
    final BlockEntity mount, companion;
    final AbstractContraptionEntity gun, shell;
    private final Field gunField, runningField, shellField;
    private final boolean running;
    private final List<TurretNativeDetach> followers=new ArrayList<>(3);

    private TurretNativeDetach(BlockEntity mount, BlockEntity companion, Field gunField, Field runningField, Field shellField)
            throws ReflectiveOperationException {
        this.mount=mount;this.companion=companion;this.gunField=gunField;this.runningField=runningField;this.shellField=shellField;
        Object raw=gunField.get(mount);
        if(!(raw instanceof AbstractContraptionEntity entity) || entity.isRemoved() || entity.getContraption()==null)
            throw new IllegalArgumentException("no live CBC gun");
        gun=entity;running=runningField.getBoolean(mount);
        Object cover=companion==null?null:shellField.get(companion);
        if(cover!=null && !(cover instanceof AbstractContraptionEntity))throw new IllegalArgumentException("TAOV shell type");
        shell=(AbstractContraptionEntity)cover;
        if(shell!=null && (shell.isRemoved() || shell.getContraption()==null || shell==gun))throw new IllegalArgumentException("no live TAOV shell");
        if(mount.getClass().getMethod("taov$getContraption").invoke(mount)!=gun)throw new IllegalArgumentException("CBC controller changed");
    }

    static TurretNativeDetach find(ServerLevel yard, BlockPos position) throws ReflectiveOperationException {
        BlockEntity mount=ExistingBlockEntities.get(yard,position);
        if(mount==null || !hasClass(mount.getClass(),MOUNT))return null;
        Field gun=field(mount.getClass(),"mountedContraption"),running=field(mount.getClass(),"running");
        if(running.getType()!=boolean.class || !AbstractContraptionEntity.class.isAssignableFrom(gun.getType()))
            throw new IllegalArgumentException("CBC native field types");
        BlockEntity companion=null;
        for(Direction d:Direction.values()) {
            BlockPos next=position.relative(d);
            BlockEntity be=ExistingBlockEntities.get(yard,next);
            if(be==null || !be.getClass().getName().equals(COMPANION))continue;
            Object left=be.getClass().getMethod("leftDirection").invoke(be);
            if(left instanceof Direction side && next.relative(side).equals(position)) {
                if(companion!=null)throw new IllegalArgumentException("ambiguous turret companion");
                companion=be;
            }
        }
        var main=new TurretNativeDetach(mount,companion,gun,running,companion==null?null:field(companion.getClass(),"cannonCompanion"));
        if(companion!=null && companion.getClass().getMethod("getMountPos").invoke(companion) instanceof List<?> offsets
                && offsets.size()==4 && companion.getBlockPos().equals(position.south())
                && offsets.containsAll(List.of(new BlockPos(0,0,-1),new BlockPos(0,0,-2),new BlockPos(0,0,2),new BlockPos(0,0,3)))){
            long id=VsPhysics.shipId(VsPhysics.shipAt(yard,position));
            for(int dz:new int[]{-1,3,4}){
                BlockPos p=position.offset(0,0,dz);
                var peer=ExistingBlockEntities.get(yard,p);
                if(id<=0 || VsPhysics.shipId(VsPhysics.shipAt(yard,p))!=id || peer==null || !hasClass(peer.getClass(),MOUNT)
                    || gun.get(peer)==null)continue;
                main.followers.add(new TurretNativeDetach(peer,null,gun,running,null));
            }
        }
        return main;
    }

    List<AbstractContraptionEntity> parts() {
        List<AbstractContraptionEntity> parts=new ArrayList<>();parts.add(gun);for(var peer:followers)parts.add(peer.gun);if(shell!=null)parts.add(shell);return parts;
    }
    boolean current() throws IllegalAccessException {
        for(var peer:followers)if(!peer.current())return false;
        return !mount.isRemoved() && !gun.isRemoved() && gunField.get(mount)==gun && runningField.getBoolean(mount)==running
                && (companion==null || (!companion.isRemoved() && shellField.get(companion)==shell && (shell==null || !shell.isRemoved())));
    }
    /** Roll back the controller changes if any write fails. Entity retirement happens only after this succeeds. */
    void clear() throws IllegalAccessException {
        try {
            for(var peer:followers)peer.clear();
            gunField.set(mount,null);runningField.setBoolean(mount,false);
            if(companion!=null)shellField.set(companion,null);
        } catch(IllegalAccessException | RuntimeException failure) {
            for(var peer:followers){peer.gunField.set(peer.mount,peer.gun);peer.runningField.setBoolean(peer.mount,peer.running);}
            gunField.set(mount,gun);runningField.setBoolean(mount,running);
            if(companion!=null)shellField.set(companion,shell);
            throw failure;
        }
    }
    void dirty() {
        for(var peer:followers)peer.dirty();
        for(BlockEntity be:companion==null?List.of(mount):List.of(mount,companion)) {
            be.setChanged();
            try { be.getClass().getMethod("sendData").invoke(be); }
            catch(ReflectiveOperationException | RuntimeException ignored) { /* Entity removal itself is independently tracked. */ }
        }
    }
    private static Field field(Class<?> type,String name) throws NoSuchFieldException {
        for(Class<?> c=type;c!=null;c=c.getSuperclass())try {
            Field f=c.getDeclaredField(name);
            if(Modifier.isFinal(f.getModifiers()))throw new IllegalArgumentException("final native turret link");
            f.setAccessible(true);return f;
        }catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(type.getName()+"."+name);
    }
    private static boolean hasClass(Class<?> type,String name) {
        for(Class<?> c=type;c!=null;c=c.getSuperclass())if(c.getName().equals(name))return true;
        return false;
    }
}
