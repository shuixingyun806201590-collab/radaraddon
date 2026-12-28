package com.yourname.radaraddon.logistics.lift;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import org.joml.Quaternionf;

import java.util.List;

/** A disposable Create view. Never captures, updates or puts real blocks into a world. */
@Mod.EventBusSubscriber(modid="radaraddon", bus=Mod.EventBusSubscriber.Bus.MOD)
public final class FreightEntity extends OrientedContraptionEntity {
    private static final ResourceLocation ID = new ResourceLocation("radaraddon", "freight");
    private static final EntityDataAccessor<Float> BANK = SynchedEntityData.defineId(FreightEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> RPM = SynchedEntityData.defineId(FreightEntity.class, EntityDataSerializers.BYTE);
    static EntityType<FreightEntity> type;

    private FreightBlueprint model;
    private long id, refreshed;
    private float bank, lastBank;
    private List<HeliRotorBlockEntity> rotors = List.of();

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.ENTITY_TYPE, h -> {
            type = EntityType.Builder.<FreightEntity>of(FreightEntity::new, MobCategory.MISC)
                    .sized(1, 1).noSave().noSummon().fireImmune().clientTrackingRange(16).updateInterval(1)
                    .setCustomClientFactory((packet, level) -> new FreightEntity(type, level))
                    .setShouldReceiveVelocityUpdates(true).build(ID.toString());
            h.register(ID, type);
        });
    }

    private FreightEntity(EntityType<? extends FreightEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static FreightEntity create(ServerLevel level, long source, FreightBlueprint model) {
        FreightEntity view = new FreightEntity(type, level);
        view.id = source;
        view.model = model;
        view.setInitialOrientation(Direction.SOUTH);
        view.setContraption(model.body(false));
        return view;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BANK, 0f);
        entityData.define(RPM, (byte) 0);
    }

    // The full transport is over 3,000 blocks. Transfer only the server-selected bundled key.
    @Override
    public void writeSpawnData(FriendlyByteBuf buffer) {
        buffer.writeUtf(model.key, 96);
        buffer.writeFloat(yaw);
        buffer.writeFloat(pitch);
        buffer.writeFloat(bank);
    }

    @Override
    public void readSpawnData(FriendlyByteBuf buffer) {
        model = FreightBlueprint.byKey(buffer.readUtf(96));
        startAtYaw(buffer.readFloat());
        prevPitch = pitch = buffer.readFloat();
        lastBank = bank = buffer.readFloat();
        if (model == null) return;
        setInitialOrientation(Direction.SOUTH);
        // Use Create's own decoder to restore model data and the virtual block entities for rendering.
        Contraption image = Contraption.fromNBT(level(), model.body(true).writeNBT(true), true);
        image.entity = this;
        setContraption(image);
        rotors = image.presentBlockEntities.values().stream().filter(HeliRotorBlockEntity.class::isInstance)
                .map(HeliRotorBlockEntity.class::cast).toList();
        updateBounds();
    }

    void pose(FreightMotion body, Vec3 center, Vec3 velocity) {
        refreshed = level().getGameTime();
        prevYaw = yaw;
        prevPitch = pitch;
        lastBank = bank;
        yaw = (float) body.yaw;
        pitch = (float) body.pitch;
        bank = (float) body.roll;
        entityData.set(BANK, bank);
        entityData.set(RPM, (byte) Math.round(body.spin * 100));
        setYRot(yaw);
        setXRot(pitch);
        setContraptionMotion(velocity);
        setPos(center);
        updateBounds();
    }

    @Override
    protected void tickContraption() {
        if (level().isClientSide) {
            prevYaw = yaw;
            prevPitch = pitch;
            lastBank = bank;
            yaw = getYRot();
            pitch = getXRot();
            bank = entityData.get(BANK);
            for (HeliRotorBlockEntity rotor : rotors) {
                rotor.applySyncedSpin(entityData.get(RPM) * .01f);
                rotor.tickWingmanVisual();
            }
            updateBounds();
        } else if (id == 0 || level().getGameTime() - refreshed > 5) {
            discard();
        }
        // Deliberately no tickActors, flight controller, pod, station, rider, or chunk ticket lifecycle.
    }

    private Quaternionf orientation(float t) {
        return FreightPose.rotation(model == null ? 0 : model.nose, Mth.rotLerp(t, prevYaw, yaw),
                Mth.rotLerp(t, prevPitch, pitch), Mth.rotLerp(t, lastBank, bank));
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void applyLocalTransforms(PoseStack stack, float partial) {
        if (model == null) return;
        Vec3 center = model.box.getCenter();
        stack.mulPose(orientation(partial));
        stack.translate(-center.x, -center.y, -center.z);
    }

    @Override
    public Vec3 applyRotation(Vec3 local, float t) {
        return FreightPose.transform(orientation(t), local);
    }

    @Override
    public Vec3 reverseRotation(Vec3 world, float t) {
        return FreightPose.transform(orientation(t).conjugate(), world);
    }

    @Override
    public ContraptionRotationState getRotationState() {
        ContraptionRotationState state = new ContraptionRotationState();
        state.xRotation = pitch;
        state.yRotation = -yaw + (model == null ? 0 : model.nose);
        state.zRotation = bank;
        return state;
    }

    private void updateBounds() {
        if (model == null) return;
        setBoundingBox(FreightPose.bounds(orientation(1), model.box, position()));
    }

    private boolean intersects(Projectile projectile) {
        return FreightPose.intersects(orientation(1), model.box, position(), projectile.position(),
                projectile.getDeltaMovement(), projectile.getBbWidth() * .5f);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel level) || isRemoved() || model == null) return false;
        if (source.getDirectEntity() instanceof Projectile shot &&
                !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) && !intersects(shot)) return false;
        return FreightLift.hit(level, id, this, amount);
    }

    @Override public boolean isPickable() { return isAlive(); }
    @Override protected boolean canAddPassenger(net.minecraft.world.entity.Entity passenger) { return false; }
    @Override public boolean collisionEnabled() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 256 * 256; }
    @Override public ItemStack getPickResult() { return ItemStack.EMPTY; }
    @Override public boolean handlePlayerInteraction(Player player, BlockPos p, Direction side, InteractionHand hand) { return false; }
    @Override public void disassemble() { /* No world placement, even when an external tool requests disassembly. */ }
}
