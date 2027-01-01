package com.yourname.radaraddon.vehicle.building;

import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
import static com.yourname.radaraddon.vehicle.building.StructureScan.MAX_BLOCKS;

/** Fixed pivot. The spawn snapshot and a single fractional contact time determine every pose. */
public final class FallingStructureEntity extends Entity implements IEntityAdditionalSpawnData, StructureContact {
    private static final EntityDataAccessor<Integer> LAND_TICK=SynchedEntityData.defineId(FallingStructureEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> LAND_TIME=SynchedEntityData.defineId(FallingStructureEntity.class,EntityDataSerializers.FLOAT);
    public static Consumer<FallingStructureEntity> clientTick;
    private BlockPos origin=BlockPos.ZERO, impact=BlockPos.ZERO;
    private final BlockPos.MutableBlockPos probe=new BlockPos.MutableBlockPos();
    private BlockState[] palette=new BlockState[0];
    private byte[] index=new byte[0];
    private int[] rel=new int[0];
    private StructureFallSim sim;
    private double radius;
    private int age;

    public FallingStructureEntity(EntityType<? extends FallingStructureEntity> type, Level level) {
        super(type,level);
        noPhysics=true;
        setNoGravity(true);
    }

    static FallingStructureEntity create(ServerLevel level,StructureCluster cluster,BlockState[] states,BlockPos hit) {
        var e=new FallingStructureEntity(StructureRegistry.FALLING_STRUCTURE.get(),level);
        e.origin=BlockPos.containing(cluster.cx(),cluster.cy(),cluster.cz());
        e.impact=hit;
        e.rel=cluster.relative(e.origin.getX(),e.origin.getY(),e.origin.getZ());
        e.index=new byte[states.length];
        var pal=new ArrayList<BlockState>();
        for (int i=0;i<states.length;i++) {
            int j=pal.indexOf(states[i]);
            if (j<0) { j=pal.size(); pal.add(states[i]); }
            e.index[i]=(byte)j;
        }
        e.palette=pal.toArray(BlockState[]::new);
        e.initialize();
        e.setPos(e.origin.getX()+e.pivotX(),e.origin.getY()+e.pivotY(),e.origin.getZ()+e.pivotZ());
        return e;
    }

    private void initialize() {
        if (index.length==0 || index.length>MAX_BLOCKS || rel.length!=3*index.length) { index=new byte[0]; return; }
        for (byte value:index) if ((value&255)>=palette.length) { index=new byte[0]; return; }
        for (int d:rel) if (d < -MAX_BLOCKS || d>MAX_BLOCKS) { index=new byte[0]; return; }
        sim=new StructureFallSim(rel,impact.getX()-origin.getX()+.5,impact.getY()-origin.getY()+.5,impact.getZ()-origin.getZ()+.5);
        for (int i=0;i<cellCount();i++) {
            double x=relX(i)+.5-pivotX(),y=relY(i)+.5-pivotY(),z=relZ(i)+.5-pivotZ();
            radius=Math.max(radius,Math.sqrt(x*x+y*y+z*z)+1);
        }
    }

    public BlockPos origin() { return origin; }
    public int cellCount() { return index.length; }
    public int relX(int i) { return rel[3*i]; }
    public int relY(int i) { return rel[3*i+1]; }
    public int relZ(int i) { return rel[3*i+2]; }
    public BlockState state(int i) { return palette[index[i]&255]; }
    public double pivotX() { return sim.pivotX; }
    public double pivotY() { return sim.pivotY; }
    public double pivotZ() { return sim.pivotZ; }
    public double dirX() { return sim.dirX; }
    public double dirZ() { return sim.dirZ; }
    public int age() { return age; }
    public int landTick() { return entityData.get(LAND_TICK); }
    private double time(float partial) {
        double t=Math.max(0,age-1+partial);
        return landTick()<0?t:Math.min(t,entityData.get(LAND_TIME));
    }
    public double renderTheta(float partial) { return sim.thetaAt(time(partial)); }
    public double renderDrop(float partial) { return sim.dropAt(time(partial)); }

    @Override protected void defineSynchedData() {
        entityData.define(LAND_TICK,-1);
        entityData.define(LAND_TIME,0f);
    }

    @Override public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level() instanceof ServerLevel) StructureCollapseService.added(this);
    }

    @Override public void onRemovedFromWorld() {
        if (level() instanceof ServerLevel) StructureCollapseService.removed(this);
        super.onRemovedFromWorld();
    }

    @Override public void tick() {
        super.tick();
        age++;
        if (level().isClientSide) {
            if (clientTick!=null && sim!=null) clientTick.accept(this);
        } else if (sim==null || age>StructureFallSim.MAX_TICKS+8) {
            discard();
        } else if (landTick()>=0) {
            if (age>=landTick()+8) discard();
        } else {
            double t=sim.landing(age-1,age,this);
            if (t>=0) {
                entityData.set(LAND_TIME,(float)t);
                entityData.set(LAND_TICK,age);
            } else if (age>=sim.fallTicks()) discard();
        }
    }

    @Override public boolean touches(double x,double y,double z) {
        x+=origin.getX(); y+=origin.getY(); z+=origin.getZ();
        probe.set(x,y-1e-6,z);
        ServerLevel server=(ServerLevel)level();
        if (probe.getY()<server.getMinBuildHeight()) return true;
        var chunk=server.getChunkSource().getChunkNow(probe.getX()>>4,probe.getZ()>>4);
        if (chunk==null) return true;
        BlockState state=chunk.getBlockState(probe);
        if (state.isAir()) return false;
        if (state.isCollisionShapeFullBlock(chunk,probe)) return true;
        var shape=state.getCollisionShape(chunk,probe);
        if (shape.isEmpty()) return false;
        double u=x-probe.getX(),v=y-probe.getY(),w=z-probe.getZ();
        for (var box:shape.toAabbs()) {
            if (u>=box.minX && u<=box.maxX && w>=box.minZ && w<=box.maxZ && v>=box.minY && v<=box.maxY+1e-6) return true;
        }
        return false;
    }

    @Override public boolean shouldRenderAtSqrDistance(double d2) {
        double r=160*getViewScale();
        return d2<r*r;
    }

    @Override public AABB getBoundingBoxForCulling() {
        if (sim==null) return super.getBoundingBoxForCulling();
        double y=getY()+renderDrop(0);
        return new AABB(getX()-radius,y-radius-4,getZ()-radius,getX()+radius,y+radius,getZ()+radius);
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("Origin",origin.asLong());
        tag.putLong("Impact",impact.asLong());
        tag.putIntArray("Rel",rel);
        tag.putByteArray("Index",index);
        var pal=new ListTag();
        for (var state:palette) pal.add(NbtUtils.writeBlockState(state));
        tag.put("Palette",pal);
        tag.putInt("Age",age);
        tag.putInt("LandTick",landTick());
        tag.putFloat("LandTime",entityData.get(LAND_TIME));
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        origin=BlockPos.of(tag.getLong("Origin"));
        impact=BlockPos.of(tag.getLong("Impact"));
        var pal=tag.getList("Palette",Tag.TAG_COMPOUND);
        if (pal.size()>MAX_BLOCKS) return;
        palette=new BlockState[pal.size()];
        for (int i=0;i<pal.size();i++) palette[i]=NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK),pal.getCompound(i));
        rel=tag.getIntArray("Rel");
        index=tag.getByteArray("Index");
        age=Math.max(0,tag.getInt("Age"));
        entityData.set(LAND_TICK,tag.contains("LandTick")?tag.getInt("LandTick"):-1);
        entityData.set(LAND_TIME,tag.getFloat("LandTime"));
        initialize();
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override public void writeSpawnData(FriendlyByteBuf buf) {
        buf.writeBlockPos(origin).writeBlockPos(impact);
        buf.writeVarInt(palette.length);
        for (var state:palette) buf.writeVarInt(Block.getId(state));
        buf.writeVarIntArray(rel);
        buf.writeByteArray(index);
        buf.writeVarInt(age);
        buf.writeVarInt(landTick());
        buf.writeFloat(entityData.get(LAND_TIME));
    }

    @Override public void readSpawnData(FriendlyByteBuf buf) {
        origin=buf.readBlockPos();
        impact=buf.readBlockPos();
        int n=buf.readVarInt();
        if (n<1 || n>MAX_BLOCKS) throw new IllegalArgumentException("Invalid fragment palette");
        palette=new BlockState[n];
        for (int i=0;i<n;i++) palette[i]=Block.stateById(buf.readVarInt());
        rel=buf.readVarIntArray(MAX_BLOCKS*3);
        index=buf.readByteArray(MAX_BLOCKS);
        age=buf.readVarInt();
        entityData.set(LAND_TICK,buf.readVarInt());
        entityData.set(LAND_TIME,buf.readFloat());
        initialize();
    }
}
