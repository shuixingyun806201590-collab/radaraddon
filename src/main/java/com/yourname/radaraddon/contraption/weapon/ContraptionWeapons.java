package com.yourname.radaraddon.contraption.weapon;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** Server-authoritative bridge for explicitly supported devices carried by Create entities. */
public final class ContraptionWeapons {
    private static final Logger LOG=LogUtils.getLogger();
    private static final List<WeaponDevice> DEVICES=new CopyOnWriteArrayList<>();
    private static final Map<AbstractContraptionEntity,WeaponLayout> LAYOUTS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<BlockEntity,WeaponBinding> BINDINGS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Level,List<WeakReference<AbstractContraptionEntity>>> LEVELS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<WeaponMount> SCOPE=new ThreadLocal<>();
    private static final ThreadLocal<Boolean> APPLYING=ThreadLocal.withInitial(()->false);
    private static final Set<String> WARNED=Collections.synchronizedSet(new HashSet<>());
    private static final Map<ServerPlayer,Long> CLICKS=Collections.synchronizedMap(new WeakHashMap<>());
    private ContraptionWeapons() {}

    public static void register(WeaponDevice device) { DEVICES.add(device); }
    public static WeaponDevice device(BlockState state) {
        for(WeaponDevice device:DEVICES) if(device.supports(state)) return device;
        return null;
    }
    public static boolean supported(BlockState state) { return state != null && device(state)!=null; }
    private static boolean usable(AbstractContraptionEntity entity) {
        if(entity==null || entity.isRemoved() || !VsPhysics.isLiveLevel(entity.level())) return false;
        Contraption c=entity.getContraption();
        return c!=null && c.anchor!=null && !c.disassembled
            && !c.getClass().getName().equals("com.yourname.radaraddon.turret.TurretContraption");
    }
    private static WeaponLayout layout(AbstractContraptionEntity entity) {
        WeaponLayout result=LAYOUTS.computeIfAbsent(entity, ignored -> new WeaponLayout());
        synchronized(result) {
            Contraption c=entity.getContraption();
            int identity=System.identityHashCode(c), size=c.getBlocks().size();
            if(result.invalid || result.identity!=identity || result.size!=size) {
                List<BlockPos> next=new ArrayList<>();
                boolean panels=false;
                for(var entry:c.getBlocks().entrySet()) {
                    if(supported(entry.getValue().state())) next.add(entry.getKey().immutable());
                    if(entry.getValue().state().getBlock() instanceof com.yourname.radaraddon.bread.block.SingleUsePanel) panels=true;
                }
                result.cells.keySet().removeIf(local->!c.getBlocks().containsKey(local));
                result.devices=List.copyOf(next);
                result.panels=panels;
                result.identity=identity;
                result.size=size;
                result.invalid=false;
            }
            if(!result.indexed && (!result.devices.isEmpty() || result.panels)) {
                LEVELS.computeIfAbsent(entity.level(),l->new CopyOnWriteArrayList<>()).add(new WeakReference<>(entity));
                result.indexed=true;
            }
        }
        return result;
    }
    public static void admit(AbstractContraptionEntity entity) {
        if(!usable(entity))return;
        for(BlockPos local:layout(entity).devices)load(entity,local,true);
    }
    static Object motherShip(AbstractContraptionEntity entity) {
        if(!usable(entity))return null;
        Object ship=com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(entity.level(),entity.getContraption().anchor);
        if(ship==null)return null;
        long id=com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
        WeaponLayout value=layout(entity);
        if(value.motherShipId==Long.MIN_VALUE)value.motherShipId=id;
        // Managing-pos can return persisted ShipData. A weapon needs the currently loaded server/client ship.
        return value.motherShipId==id?com.yourname.radaraddon.vs2.VS2ReflectionHelper.getLoadedShipById(entity.level(),id):null;
    }
    private static boolean frameReady(AbstractContraptionEntity entity) {
        if(!usable(entity))return false;
        if(!TaovCompanionPose.ready(entity))return false;
        WeaponLayout value=layout(entity);
        Object ship=motherShip(entity);
        return value.motherShipId==Long.MIN_VALUE || ship!=null;
    }
    public static void invalidate(AbstractContraptionEntity entity) {
        WeaponLayout layout=LAYOUTS.get(entity); if(layout!=null) synchronized(layout) { layout.invalid=true; }
    }
    public static WeaponMount at(AbstractContraptionEntity entity,BlockPos local) {
        if(!usable(entity)||local==null) return null;
        var info=entity.getContraption().getBlocks().get(local);
        return info==null || !supported(info.state()) ? null : load(entity,local,true);
    }
    public static WeaponMount interactionAt(AbstractContraptionEntity entity,BlockPos clickedLocal) {
        if(!usable(entity) || clickedLocal==null)return null;
        var clicked=entity.getContraption().getBlocks().get(clickedLocal);
        WeaponDevice device=clicked==null?null:device(clicked.state());
        if(device==null)return null;
        BlockPos root=device.interactionRoot(clicked.state(),clickedLocal);
        var info=root==null?null:entity.getContraption().getBlocks().get(root);
        if(info==null || device(info.state())!=device || !root.equals(device.interactionRoot(info.state(),root)))return null;
        return at(entity,root);
    }
    private static WeaponMount load(AbstractContraptionEntity entity,BlockPos local,boolean weapon) {
        Contraption c=entity.getContraption(); var info=c.getBlocks().get(local);
        if(info==null || !(info.state().getBlock() instanceof EntityBlock factory)) return null;
        WeaponDevice handler=device(info.state());
        if(weapon && handler==null) return null;
        BlockEntity be=c.presentBlockEntities.get(local);
        if(be!=null && !be.getType().isValid(info.state())) {
            BINDINGS.remove(be); // Do not destroy a BE owned by native Create or another compatibility module.
            return null;
        }
        if(be==null) {
            CompoundTag tag=info.nbt();
            if(tag!=null) {
                CompoundTag copy=tag.copy(); copy.putInt("x",local.getX());copy.putInt("y",local.getY());copy.putInt("z",local.getZ());
                be=BlockEntity.loadStatic(local,info.state(),copy);
            } else if(handler!=null && handler.permitsMissingNbt(info.state())) be=factory.newBlockEntity(local,info.state());
            if(be==null || !be.getType().isValid(info.state())) return null;
            c.presentBlockEntities.put(local,be);
            if(entity.level().isClientSide && !c.specialRenderedBlockEntities.contains(be)) c.specialRenderedBlockEntities.add(be);
        }
        BINDINGS.put(be,new WeaponBinding(new WeakReference<>(entity),local.immutable(),handler!=null));
        WeaponLayout state=layout(entity);
        WeaponCell cell=state.cells.computeIfAbsent(local.immutable(),x->new WeaponCell());
        be.setLevel(entity.level());
        if(!be.getBlockState().equals(info.state()))be.setBlockState(info.state());
        if(handler!=null && !entity.level().isClientSide && !cell.storageClaimed) {
            cell.storageFailed=false;
            cell.storageClaimed=true; // Set before inventory callbacks; changed() must not recursively claim.
            try { WeaponStorage.claim(c,local,be); }
            catch(ReflectiveOperationException | RuntimeException error) {
                cell.storageClaimed=false;cell.storageFailed=true;
                warn("storage "+entity.getUUID()+"/"+local,error); return null;
            }
        }
        return new WeaponMount(entity,local,be);
    }
    public static WeaponMount byBE(BlockEntity be) {
        if(be==null) return null;
        WeaponBinding binding=BINDINGS.get(be);
        if(binding==null) return null;
        AbstractContraptionEntity entity=binding.entity().get();
        if(!usable(entity) || entity.getContraption().presentBlockEntities.get(binding.local())!=be) {
            BINDINGS.remove(be); return null;
        }
        var info=entity.getContraption().getBlocks().get(binding.local());
        if(info==null || !be.getType().isValid(info.state()) || binding.device()&&!supported(info.state())) {
            BINDINGS.remove(be); return null;
        }
        if(!be.getBlockState().equals(info.state()))be.setBlockState(info.state());
        WeaponCell cell=layout(entity).cells.get(binding.local());
        if(cell!=null && cell.storageFailed)return null;
        return new WeaponMount(entity,binding.local(),be);
    }
    public static WeaponMount resolve(Level level,WeaponAddress address) {
        if(!VsPhysics.isLiveLevel(level)||address==null) return null;
        Entity entity=level.getEntity(address.entityId());
        return entity instanceof AbstractContraptionEntity ace && ace.getUUID().equals(address.entityUuid()) && frameReady(ace)
            ? at(ace,address.local()) : null;
    }
    public static WeaponMount byOriginal(Level level,BlockPos pos) {
        WeaponMount scope=current(level);
        if(scope!=null) return at(scope.entity(),pos.subtract(scope.entity().getContraption().anchor));
        WeaponMount found=null;
        for(WeaponMount mount:all(level)) {
            if(!mount.original().equals(pos)) continue;
            if(found!=null) return null; // An old construction address is not a unique persistent identity.
            found=mount;
        }
        return found;
    }
    public static List<WeaponMount> all(Level level) {
        List<WeaponMount> result=new ArrayList<>();
        if(!VsPhysics.isLiveLevel(level)) return result;
        List<WeakReference<AbstractContraptionEntity>> list=LEVELS.get(level);
        if(list==null) return result;
        list.removeIf(ref->{AbstractContraptionEntity e=ref.get();return !usable(e)||e.level()!=level;});
        for(var ref:List.copyOf(list)) {
            AbstractContraptionEntity e=ref.get(); if(!usable(e)||!frameReady(e)) continue;
            for(BlockPos pos:layout(e).devices) { WeaponMount m=at(e,pos);if(m!=null)result.add(m); }
        }
        return result;
    }
    /** Same loaded-entity lifecycle as weapons; includes a bare ERA shell with no device block entity. */
    public static List<AbstractContraptionEntity> panelParts(Level level) {
        List<AbstractContraptionEntity> result=new ArrayList<>();
        if(!VsPhysics.isLiveLevel(level) || level.isClientSide)return result;
        var list=LEVELS.get(level);if(list==null)return result;
        list.removeIf(ref->{var e=ref.get();return !usable(e)||e.level()!=level;});
        for(var ref:List.copyOf(list)) {
            var entity=ref.get();
            if(carriesPanels(entity))result.add(entity);
        }
        return result;
    }
    public static boolean carriesPanels(AbstractContraptionEntity entity) {
        return usable(entity) && frameReady(entity) && layout(entity).panels;
    }
    public static WeaponMount current(Level level) {
        WeaponMount mount=SCOPE.get(); return mount!=null && mount.level()==level && usable(mount.entity()) ? mount : null;
    }
    public static boolean active(Level level) { return current(level)!=null; }
    public static void run(WeaponMount mount,Runnable action) { call(mount,()->{action.run();return null;}); }
    public static <T> T call(WeaponMount mount,Supplier<T> action) {
        WeaponMount before=SCOPE.get(); SCOPE.set(mount);
        try { return action.get(); }
        finally { if(before==null) SCOPE.remove();else SCOPE.set(before); }
    }
    public static BlockState state(Level level,BlockPos pos) {
        if(!VsPhysics.isLiveLevel(level))return Blocks.AIR.defaultBlockState();
        WeaponMount m=current(level);
        if(m==null) return level.getBlockState(pos);
        var info=m.entity().getContraption().getBlocks().get(pos.subtract(m.entity().getContraption().anchor));
        return info==null ? Blocks.AIR.defaultBlockState() : info.state();
    }
    public static BlockEntity blockEntity(Level level,BlockPos pos) {
        if(!VsPhysics.isLiveLevel(level))return null;
        WeaponMount m=current(level);
        if(m==null) return level.hasChunkAt(pos) ? level.getBlockEntity(pos) : null;
        WeaponMount target=load(m.entity(),pos.subtract(m.entity().getContraption().anchor),false);
        return target==null ? null : target.blockEntity();
    }
    public static boolean setState(Level level,BlockPos pos,BlockState state,int flags) {
        if(!VsPhysics.isLiveLevel(level))return false;
        WeaponMount m=current(level);
        if(m==null) return level.setBlock(pos,state,flags);
        BlockPos local=pos.subtract(m.entity().getContraption().anchor);
        Contraption c=m.entity().getContraption(); var old=c.getBlocks().get(local);
        if(old==null) return false;
        BlockEntity be=c.presentBlockEntities.get(local);
        var update=new StructureBlockInfo(local,state,old.nbt());
        // Auxiliary parts (e.g. UR77 FRONT) have no BE/NBT packet; use Create's native state-only update.
        if(be==null && !level.isClientSide)m.entity().setBlock(local,update);
        else c.getBlocks().put(local,update);
        if(be!=null && be.getType().isValid(state)) be.setBlockState(state);
        layout(m.entity()).cells.computeIfAbsent(local.immutable(),x->new WeaponCell()).dirty=true;
        invalidate(m.entity()); return true;
    }
    public static <T extends BlockEntity> List<T> members(Level level,Class<T> type) {
        WeaponMount m=current(level); List<T> result=new ArrayList<>();
        if(m==null) return result;
        for(var entry:List.copyOf(m.entity().getContraption().getBlocks().entrySet())) {
            if(entry.getValue().nbt()==null && !supported(entry.getValue().state())) continue;
            WeaponMount member=load(m.entity(),entry.getKey(),false);
            if(member!=null && type.isInstance(member.blockEntity())) result.add(type.cast(member.blockEntity()));
        }
        return result;
    }
    public static boolean changed(BlockEntity be) {
        WeaponMount m=byBE(be); if(m==null) return false;
        if(!m.level().isClientSide && !APPLYING.get()) layout(m.entity()).cells.computeIfAbsent(m.local(),x->new WeaponCell()).dirty=true;
        return true;
    }
    public static boolean reachable(WeaponMount mount,Player player) {
        if(mount==null || player==null || player.level()!=mount.level() || player.isSpectator() || !player.isAlive() || !frameReady(mount.entity())) return false;
        Vec3 point=mount.localPoint(Vec3.atCenterOf(mount.local()));
        Vec3 eye=player.getEyePosition();
        Object ship=com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(player.level(),BlockPos.containing(eye));
        if(ship!=null) {Vec3 world=VsPhysics.pointToWorld(ship,eye,player.level().isClientSide);if(world!=null)eye=world;}
        double reach=player.getAttributeValue(net.minecraftforge.common.ForgeMod.BLOCK_REACH.get());
        return Double.isFinite(reach)&&reach>=0&&Double.isFinite(point.x)&&Double.isFinite(point.y)&&Double.isFinite(point.z)
            &&eye.distanceToSqr(point)<=(reach+1)*(reach+1);
    }
    public static boolean interact(AbstractContraptionEntity entity,Player player,BlockPos local,InteractionHand hand,Direction side) {
        if(hand==null || side==null) return false;
        WeaponMount m=interactionAt(entity,local);
        // Client hit testing is native Create's exact ray. The send site replaces its ID-only packet.
        return m!=null && player!=null && player.level()==entity.level() && !player.isSpectator()
            && entity.level().isClientSide && frameReady(entity);
    }
    public static void click(ServerPlayer sp,WeaponClick click) {
        if(sp==null || click==null || click.hand()==null || click.side()==null)return;
        long now=sp.level().getGameTime();
        Long previous=CLICKS.put(sp,now);
        if(previous!=null && previous==now)return;
        Entity raw=sp.level().getEntity(click.address().entityId());
        if(!(raw instanceof AbstractContraptionEntity entity) || !entity.getUUID().equals(click.address().entityUuid()) || !frameReady(entity))return;
        WeaponMount m=interactionAt(entity,click.address().local());
        if(m==null || !WeaponSight.clear(m,sp,click.address().local(),click.localHit()))return;
        WeaponDevice device=device(m.state()); if(device==null) return;
        sync(m,sp);
        try { if(call(m,()->device.interact(m,sp,click.hand(),click.side())))sp.swing(click.hand(),true); }
        finally { flush(m.entity(),true); }
    }
    public static void tick(AbstractContraptionEntity entity) {
        if(!usable(entity)||!frameReady(entity)) return;
        WeaponLayout layout=layout(entity); long now=entity.level().getGameTime();
        for(BlockPos local:layout.devices) {
            WeaponMount m=at(entity,local); if(m==null)continue;
            WeaponCell cell=layout.cells.get(local);
            if(cell.lastTick==now)continue; cell.lastTick=now;
            WeaponDevice device=device(m.state());
            if(device!=null) {
                try { run(m,()->device.tick(m)); }
                catch(RuntimeException failure) { warn("tick "+entity.getUUID()+"/"+local,failure); }
            }
        }
        flush(entity,false);
    }
    public static void flush(AbstractContraptionEntity entity,boolean forceNetwork) {
        if(!usable(entity) || entity.level().isClientSide || APPLYING.get()) return;
        WeaponLayout state=LAYOUTS.get(entity);if(state==null)return;
        APPLYING.set(true);
        try {
            for(var entry:List.copyOf(state.cells.entrySet())) {
                BlockPos local=entry.getKey(); WeaponCell cell=entry.getValue();
                if(cell.storageFailed)continue;
                BlockEntity be=entity.getContraption().presentBlockEntities.get(local);
                var info=entity.getContraption().getBlocks().get(local);
                if(be==null || info==null || !be.getType().isValid(info.state()))continue;
                if(!cell.dirty && !supported(info.state()))continue;
                CompoundTag save=be.saveWithFullMetadata();
                entity.getContraption().getBlocks().put(local,new StructureBlockInfo(local,info.state(),save));
                if(supported(info.state())) {
                    CompoundTag update=save.copy();update.merge(be.getUpdateTag());
                    long now=entity.level().getGameTime();
                    if(!update.equals(cell.sent) || cell.dirty) {
                        if(forceNetwork || cell.lastSync==Long.MIN_VALUE || now-cell.lastSync>=4) {
                            WeaponNetwork.tracking(entity,new WeaponSnapshot(new WeaponAddress(entity.getId(),entity.getUUID(),local),info.state(),update));
                            cell.sent=update.copy();cell.lastSync=now;cell.dirty=false;
                        }
                    } else cell.dirty=false;
                } else cell.dirty=false;
            }
        } finally { APPLYING.remove(); }
    }
    public static void sync(WeaponMount mount,ServerPlayer player) {
        if(mount==null || player==null || player.level()!=mount.level() || !usable(mount.entity()) || mount.level().isClientSide)return;
        flush(mount.entity(),false);
        CompoundTag tag=mount.blockEntity().saveWithFullMetadata();tag.merge(mount.blockEntity().getUpdateTag());
        WeaponNetwork.player(player,new WeaponSnapshot(mount.address(),mount.state(),tag));
    }
    public static void track(AbstractContraptionEntity entity,ServerPlayer player) {
        if(!usable(entity))return;
        for(BlockPos local:layout(entity).devices){WeaponMount m=at(entity,local);if(m!=null)sync(m,player);}
    }
    public static void apply(Level level,WeaponSnapshot snapshot) {
        if(level==null || !level.isClientSide || !VsPhysics.isLiveLevel(level))return;
        Entity raw=level.getEntity(snapshot.address().entityId());
        if(!(raw instanceof AbstractContraptionEntity entity)||!entity.getUUID().equals(snapshot.address().entityUuid())||!usable(entity))return;
        BlockPos local=snapshot.address().local();
        var previous=entity.getContraption().getBlocks().get(local);
        if(previous==null || previous.state().getBlock()!=snapshot.state().getBlock() || !supported(snapshot.state()))return;
        APPLYING.set(true);
        try {
            entity.getContraption().getBlocks().put(local,new StructureBlockInfo(local,snapshot.state(),snapshot.tag().copy()));
            WeaponMount m=at(entity,local);if(m==null)return;
            m.blockEntity().setBlockState(snapshot.state());
            m.blockEntity().handleUpdateTag(snapshot.tag().copy());
            if(!previous.state().equals(snapshot.state()))entity.getContraption().deferInvalidate=true;
        } finally { APPLYING.remove(); }
    }
    public static void forget(AbstractContraptionEntity entity) {
        LAYOUTS.remove(entity);
        synchronized(BINDINGS) {BINDINGS.entrySet().removeIf(e->e.getValue().entity().get()==null || e.getValue().entity().get()==entity);}
        var refs=LEVELS.get(entity.level());if(refs!=null)refs.removeIf(ref->ref.get()==null||ref.get()==entity);
    }
    public static void unload(Level level) {
        var refs=LEVELS.remove(level);
        if(refs!=null)for(var ref:List.copyOf(refs)){AbstractContraptionEntity e=ref.get();if(e!=null)forget(e);}
        WeaponMount m=SCOPE.get();if(m!=null && m.level()==level)SCOPE.remove();
    }
    public static void clear() { LAYOUTS.clear();BINDINGS.clear();LEVELS.clear();CLICKS.clear();SCOPE.remove();APPLYING.remove();WARNED.clear(); }
    static void warn(String key,Exception error) { if(WARNED.size()>256)WARNED.clear();if(WARNED.add(key))LOG.error("[contraption-weapons] "+key,error); }
}

