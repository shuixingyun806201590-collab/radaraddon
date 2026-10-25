/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.CreateClient
 *  com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation
 *  com.simibubi.create.foundation.utility.Color
 *  com.simibubi.create.foundation.utility.Couple
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  kotlin.Pair
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Vec3i
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.LivingEntity
 *  net.minecraft.world.level.ClipContext
 *  net.minecraft.world.level.ClipContext$Block
 *  net.minecraft.world.level.ClipContext$Fluid
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.levelgen.structure.BoundingBox
 *  net.minecraft.world.phys.AABB
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.EntityHitResult
 *  net.minecraft.world.phys.Vec3
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  net.minecraftforge.network.NetworkEvent$Context
 *  net.minecraftforge.network.PacketDistributor
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix4d
 *  org.joml.Matrix4dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBd
 *  org.joml.primitives.AABBdc
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 *  org.valkyrienskies.mod.common.util.VectorConversionsMCKt
 *  org.valkyrienskies.mod.common.world.RaycastUtilsKt
 */
package com.verr1.controlcraft.content.blocks.camera;

import com.simibubi.create.CreateClient;
import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Color;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.CameraPeripheral;
import com.verr1.controlcraft.content.compact.shaolib.ShaoLibCompact;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.camera.CameraBoundFakePlayer;
import com.verr1.controlcraft.foundation.camera.CameraMovementTracker;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.CameraPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.ShipHitResult;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.render.RayLerpHelper;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.managers.ServerCameraManager;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ReceiveLatestWorldPosPacket;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.descriptive.CameraClipType;
import com.verr1.controlcraft.foundation.type.descriptive.CameraViewType;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.ClipUtils;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSAccessUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import kotlin.Pair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

public class CameraBlockEntity
extends OnShipBlockEntity
implements IPacketHandler,
IReceiver,
IHaveGoggleInformation,
IPlant {
    private int sensorTickCounter = 0;
    private double lastOutputDistance = -1.0;
    private double lastSyncedPitch = Double.NaN;
    private double lastSyncedYaw = Double.NaN;
    private int broadcastCooldown = 0;
    public static NetworkKey RESET = NetworkKey.create("reset_view");
    public static NetworkKey TR = NetworkKey.create("transform_rotation");
    public static NetworkKey PITCH = NetworkKey.create("pitch");
    public static NetworkKey YAW = NetworkKey.create("yaw");
    public static NetworkKey IS_ACTIVE_SENSOR = NetworkKey.create("sensor");
    public static NetworkKey RAY_TYPE = NetworkKey.create("ray_type");
    public static NetworkKey SHIP_TYPE = NetworkKey.create("ship_type");
    public static NetworkKey ENTITY_TYPE = NetworkKey.create("entity_type");
    public static NetworkKey THIRD_PERSON = NetworkKey.create("3_person");
    public ShipHitResult latestShipHitResult = null;
    public EntityHitResult latestEntityHitResult = null;
    public EntityHitResult latestServerPlayerHitResult = null;
    public BlockHitResult latestBlockHitResult = null;
    private LatestClip latestClipType = LatestClip.BLOCK;
    public RayLerpHelper rayLerpHelper = new RayLerpHelper();
    public static ClipContext EMPTY = new ClipContext(new Vec3(0.0, 0.0, 0.0), new Vec3(0.0, 0.0, 0.0), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null);
    private double pitch = 0.0;
    private double yaw = 0.0;
    private boolean isBeingUsed = false;
    private CameraViewType viewType = CameraViewType.ROT;
    private CameraClipType rayType = CameraClipType.NO_RAY;
    private final CameraPlant plant = new CameraPlant(this);
    public final CameraMovementTracker tracker;
    private CameraClipType shipType = CameraClipType.SHIP_CLIP_OFF;
    private CameraClipType entityType = CameraClipType.ENTITY_OFF;
    private CameraPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private double clipRange = 256.0;
    private double coneAngle = 0.2;
    private boolean receivedSignalChanged = false;
    private int lastOutputSignal = 0;
    private boolean isActiveDistanceSensor = false;
    private final DirectReceiver receiver = new DirectReceiver();
    private CameraBoundFakePlayer fp;

    public CameraBoundFakePlayer watcher() {
        return this.fp;
    }

    private void syncForOtherPlayersIfChanged() {
        if (Double.compare(this.pitch, this.lastSyncedPitch) == 0 && Double.compare(this.yaw, this.lastSyncedYaw) == 0) {
            return;
        }
        this.lastSyncedPitch = this.pitch;
        this.lastSyncedYaw = this.yaw;
        if (++this.broadcastCooldown >= 2) {
            this.broadcastCooldown = 0;
            this.syncForOtherPlayers();
        }
    }

    public static Pair<Double, Double> angle(Vector3dc view) {
        return new Pair((Object)(-MathUtils.radianReset(Math.PI + Math.atan2(-view.x(), -view.z()))), (Object)Math.asin(-view.y()));
    }

    public boolean thirdPerson() {
        return this.viewType == CameraViewType.F5;
    }

    public void clipNewShip() {
        this.latestShipHitResult = this.clipShip();
        this.latestClipType = LatestClip.SHIP;
    }

    private static Vector3dc vel(Entity entity) {
        if (entity == null) {
            return new Vector3d();
        }
        if (entity instanceof IEntityDuck) {
            IEntityDuck de = (IEntityDuck)entity;
            return ValkyrienSkies.toJOML(de.controlCraft$velocityObserver());
        }
        return ValkyrienSkies.toJOML(entity.m_20184_().m_82490_(0.05));
    }

    public Vector3dc latestShipPosition() {
        return Optional.ofNullable(this.latestShipHitResult).map(ShipHitResult::getPosition).orElse((Vector3dc)new Vector3d());
    }

    public Vector3dc latestEntityPosition() {
        return (Vector3dc)Optional.ofNullable(this.latestEntityHitResult).map(EntityHitResult::m_82443_).map(r -> ValkyrienSkies.toJOML(r.m_20182_())).orElse(new Vector3d());
    }

    public Vector3dc latestBlockPosition() {
        return (Vector3dc)Optional.ofNullable(this.latestBlockHitResult).map(r -> ValkyrienSkies.toJOML(r.m_82450_())).orElse(new Vector3d());
    }

    public Vector3dc latestServerPlayerPosition() {
        return (Vector3dc)Optional.ofNullable(this.latestServerPlayerHitResult).map(EntityHitResult::m_82443_).map(r -> ValkyrienSkies.toJOML(r.m_20182_())).orElse(new Vector3d());
    }

    public Vector3dc latestShipVelocity() {
        return Optional.ofNullable(this.latestShipHitResult).map(ShipHitResult::getVelocity).orElse((Vector3dc)new Vector3d());
    }

    public Vector3dc latestEntityVelocity() {
        return Optional.ofNullable(this.latestEntityHitResult).map(r -> CameraBlockEntity.vel(r.m_82443_())).orElse((Vector3dc)new Vector3d());
    }

    public Vector3dc latestBlockVelocity() {
        return Optional.ofNullable(this.latestBlockHitResult).map(r -> ValkyrienSkies.toJOML(r.m_82450_())).map(p -> VSAccessUtils.velocity((Vector3dc)p, (ServerLevel)this.f_58857_)).orElse((Vector3dc)new Vector3d());
    }

    public Vector3dc latestServerPlayerVelocity() {
        return Optional.ofNullable(this.latestServerPlayerHitResult).map(r -> CameraBlockEntity.vel(r.m_82443_())).orElse((Vector3dc)new Vector3d());
    }

    public Vector3dc latestClipPosition() {
        return switch (this.latestClipType) {
            default -> throw new IncompatibleClassChangeError();
            case LatestClip.BLOCK -> this.latestBlockPosition();
            case LatestClip.ENTITY -> this.latestEntityPosition();
            case LatestClip.SHIP -> this.latestShipPosition();
            case LatestClip.SERVER_PLAYER -> this.latestServerPlayerPosition();
        };
    }

    public Vector3dc latestClipVelocity() {
        return switch (this.latestClipType) {
            default -> throw new IncompatibleClassChangeError();
            case LatestClip.BLOCK -> this.latestBlockVelocity();
            case LatestClip.ENTITY -> this.latestEntityVelocity();
            case LatestClip.SHIP -> this.latestShipVelocity();
            case LatestClip.SERVER_PLAYER -> this.latestServerPlayerVelocity();
        };
    }

    public void clipNewEntity() {
        this.latestEntityHitResult = this.clipEntity(Entity::m_6084_);
        this.latestClipType = LatestClip.ENTITY;
    }

    public void clipNewEntityInView() {
        this.latestEntityHitResult = this.clipEntityInView(e -> {
            if (!(e instanceof LivingEntity)) return false;
            LivingEntity lv = (LivingEntity)e;
            if (!e.m_6084_()) return false;
            if (e.m_213877_()) return false;
            if (!((double)lv.m_21223_() > 0.1)) return false;
            return true;
        });
        this.latestClipType = LatestClip.ENTITY;
    }

    public CameraClipType rayType() {
        return this.rayType;
    }

    public void setRayType(CameraClipType rayType) {
        this.rayType = rayType;
        this.queueUpdate(RAY_TYPE);
    }

    public CameraClipType shipType() {
        return this.shipType;
    }

    public void setShipType(CameraClipType shipType) {
        this.shipType = shipType;
        this.queueUpdate(SHIP_TYPE);
    }

    public CameraClipType entityType() {
        return this.entityType;
    }

    public void setEntityType(CameraClipType entityType) {
        this.entityType = entityType;
        this.queueUpdate(ENTITY_TYPE);
    }

    public void clipNewServerPlayer() {
        this.latestServerPlayerHitResult = this.clipServerPlayer();
        this.latestClipType = LatestClip.SERVER_PLAYER;
    }

    public void clipNewBlock() {
        this.latestBlockHitResult = this.clipBlock(true);
        this.latestClipType = LatestClip.BLOCK;
    }

    public double getClipRange() {
        return this.clipRange;
    }

    public void setClipRange(double clipRange) {
        this.clipRange = clipRange;
    }

    public boolean isActiveDistanceSensor() {
        return this.isActiveDistanceSensor;
    }

    public void setActiveDistanceSensor(boolean activeDistanceSensor) {
        this.isActiveDistanceSensor = activeDistanceSensor;
        this.queueUpdate(IS_ACTIVE_SENSOR);
    }

    public void setConeAngle(double coneAngle) {
        this.coneAngle = coneAngle;
    }

    public boolean transformRotation() {
        return this.viewType == CameraViewType.ROT;
    }

    public CameraViewType viewType() {
        return this.viewType;
    }

    public void setViewType(CameraViewType viewType) {
        this.viewType = viewType;
        this.queueUpdate(TR);
    }

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    public String getUserUUID() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return "";
        }
        return ServerCameraManager.getUserUUID(WorldBlockPos.of(this.f_58857_, this.f_58858_)).toString();
    }

    public void updateNeighbor() {
        if (this.f_58857_ == null) {
            return;
        }
        if (!this.receivedSignalChanged) {
            return;
        }
        this.receivedSignalChanged = false;
        Arrays.stream(Direction.values()).filter(this.receiver().view().get((int)0).view().get((int)0).direction::test).forEach(face -> {
            BlockPos attachedPos = this.f_58858_.m_121945_(face);
            this.f_58857_.m_6289_(this.f_58858_, this.f_58857_.m_8055_(this.f_58858_).m_60734_());
            this.f_58857_.m_6289_(attachedPos, this.f_58857_.m_8055_(attachedPos).m_60734_());
        });
    }

    public double getClipDistance() {
        BlockHitResult r = this.clipBlock(true);
        if (r == null) {
            return 0.0;
        }
        Vector3d p = this.getCameraPosition();
        Vector3d q = ValkyrienSkies.set(new Vector3d(), r.m_82450_());
        return p.distance((Vector3dc)q);
    }

    public void validateClientInstance() {
        if (this.f_58857_ == null || this.f_58857_.m_7702_(this.m_58899_()) != this) {
            this.m_7651_();
        }
    }

    public int getOutputSignal() {
        return this.lastOutputSignal;
    }

    public void updateOutputSignal() {
        if (!this.isActiveDistanceSensor) {
            return;
        }
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        double d = this.getClipDistance();
        if (Math.abs(d - this.lastOutputDistance) < 0.1 && this.lastOutputDistance >= 0.0) {
            return;
        }
        this.lastOutputDistance = d;
        double a = (Double)this.receiver().view().get((int)0).view().get((int)0).min_max.get(true);
        double b = (Double)this.receiver().view().get((int)0).view().get((int)0).min_max.get(false);
        double ratio = MathUtils.clampHalf((b - d) / (Math.abs(a - b) + 1.0E-8), 1.0);
        int newSignal = (int)(ratio * 15.0);
        if (newSignal != this.lastOutputSignal) {
            this.receivedSignalChanged = true;
            this.lastOutputSignal = newSignal;
            this.m_6596_();
        }
    }

    public void setPitch(double pitch) {
        this.pitch = pitch;
        this.queueUpdate(PITCH);
    }

    public void setYaw(double yaw) {
        this.yaw = yaw;
        this.queueUpdate(YAW);
    }

    public void setPitchYaw(double pitch, double yaw) {
        this.setPitch(pitch);
        this.setYaw(yaw);
    }

    public boolean isBeingUsed() {
        return this.isBeingUsed;
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean isLinkedCamera() {
        return Optional.ofNullable(ClientCameraManager.getLinkCameraPos()).map(c -> c.equals((Object)this.m_58899_())).orElse(false);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void setPitchForceClient(double pitch) {
        this.setPitch(pitch);
        if (!this.isLinkedCamera()) {
            return;
        }
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        player.m_146926_((float)pitch);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void setYawForceClient(double yaw) {
        this.setYaw(yaw);
        if (!this.isLinkedCamera()) {
            return;
        }
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        player.m_146922_((float)yaw);
    }

    public void setPitchYawForceServer(double pitch, double yaw) {
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SYNC_1).withDouble(pitch).withDouble(yaw).build();
        this.setPitch(pitch);
        this.setYaw(yaw);
        ControlCraftPackets.getChannel().send(PacketDistributor.ALL.noArg(), (Object)p);
    }

    public double getPitch() {
        return this.pitch;
    }

    public double getYaw() {
        return this.yaw;
    }

    public double getTransformedPitch() {
        if (this.transformRotation()) {
            return this.pitch;
        }
        return Math.toDegrees((Double)CameraBlockEntity.angle((Vector3dc)this.getLocViewForward()).getSecond());
    }

    public double getTransformedYaw() {
        if (this.transformRotation()) {
            return this.yaw;
        }
        return Math.toDegrees((Double)CameraBlockEntity.angle((Vector3dc)this.getLocViewForward()).getFirst());
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new CameraPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @NotNull
    private ClipContext clipContext() {
        if (this.f_58857_ == null) {
            return EMPTY;
        }
        Vector3d camPos_wc = this.getCameraPosition();
        Vector3d camFront_wc = this.getAbsViewForward();
        Vector3d camStart_wc = camPos_wc.add((Vector3dc)camFront_wc, new Vector3d());
        Vector3d camTo_wc = camStart_wc.fma(this.clipRange, (Vector3dc)camFront_wc, new Vector3d());
        return new ClipContext(ValkyrienSkies.toMinecraft((Vector3dc)camStart_wc), ValkyrienSkies.toMinecraft((Vector3dc)camTo_wc), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null);
    }

    @NotNull
    private ClipContext clipContextShip() {
        if (this.f_58857_ == null) {
            return EMPTY;
        }
        Vector3d camPos_wc = this.getCameraPositionShip();
        Vector3d camFront_wc = this.getLocViewForward();
        Vector3d camStart_wc = camPos_wc.add((Vector3dc)camFront_wc, new Vector3d());
        Vector3d camTo_wc = camStart_wc.fma(this.clipRange, (Vector3dc)camFront_wc, new Vector3d());
        return new ClipContext(ValkyrienSkies.toMinecraft((Vector3dc)camStart_wc), ValkyrienSkies.toMinecraft((Vector3dc)camTo_wc), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null);
    }

    @NotNull
    private AABB clipAABB() {
        if (this.f_58857_ == null) {
            return AABB.m_82321_((BoundingBox)BoundingBox.m_162375_((Vec3i)new Vec3i(0, 0, 0), (Vec3i)new Vec3i(0, 0, 0)));
        }
        Vector3d center = this.getCameraPosition();
        Vector3d view = this.getAbsViewForward();
        Vector3d camMin = center.fma(this.clipRange, (Vector3dc)view, new Vector3d());
        Vector3d camMax = center.fma(-10.0, (Vector3dc)view, new Vector3d());
        return new AABB(ValkyrienSkies.toMinecraft((Vector3dc)camMin), ValkyrienSkies.toMinecraft((Vector3dc)camMax));
    }

    @NotNull
    private AABB trivialAABB() {
        if (this.f_58857_ == null) {
            return AABB.m_82321_((BoundingBox)BoundingBox.m_162375_((Vec3i)new Vec3i(0, 0, 0), (Vec3i)new Vec3i(0, 0, 0)));
        }
        Vector3d center = this.getCameraPosition();
        return new AABB(ValkyrienSkies.toMinecraft((Vector3dc)center.add((Vector3dc)new Vector3d(this.clipRange, this.clipRange, this.clipRange), new Vector3d())), ValkyrienSkies.toMinecraft((Vector3dc)center.add((Vector3dc)new Vector3d(-this.clipRange, -this.clipRange, -this.clipRange), new Vector3d())));
    }

    @NotNull
    private AABB coneAABB() {
        if (this.f_58857_ == null) {
            return AABB.m_82321_((BoundingBox)BoundingBox.m_162375_((Vec3i)new Vec3i(0, 0, 0), (Vec3i)new Vec3i(0, 0, 0)));
        }
        Vector3d center = this.getCameraPosition();
        Vector3d view = this.getAbsViewForward();
        Vector3d camEnd = center.fma(this.clipRange * 0.7, (Vector3dc)view, new Vector3d());
        double radiusSquare = Math.tan(this.coneAngle) * this.clipRange;
        AABBd endAABB = MathUtils.centerWithRadius((Vector3dc)camEnd, radiusSquare).intersection((AABBdc)ValkyrienSkies.toJOML(this.trivialAABB()));
        ArrayList<Vector3dc> points = new ArrayList<Vector3dc>(MathUtils.pointOf((AABBdc)endAABB));
        points.add((Vector3dc)center);
        return ValkyrienSkies.toMinecraft((AABBdc)MathUtils.coverOf(points));
    }

    public void resetView() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        switch (this.getDirection()) {
            case UP: {
                this.setPitchYawForceServer(-90.0, 0.0);
                break;
            }
            case DOWN: {
                this.setPitchYawForceServer(90.0, 0.0);
                break;
            }
            case SOUTH: {
                this.setPitchYawForceServer(0.0, 0.0);
                break;
            }
            case NORTH: {
                this.setPitchYawForceServer(0.0, 180.0);
                break;
            }
            case EAST: {
                this.setPitchYawForceServer(0.0, -90.0);
                break;
            }
            case WEST: {
                this.setPitchYawForceServer(0.0, 90.0);
            }
        }
    }

    public BlockHitResult transformToWorld(@Nullable BlockHitResult hitResult, Level level) {
        if (hitResult == null) {
            return null;
        }
        if (!VSGameUtilsKt.isBlockInShipyard((Level)level, (BlockPos)hitResult.m_82425_())) {
            return hitResult;
        }
        Ship ship = VSGameUtilsKt.getShipManagingPos((Level)level, (BlockPos)hitResult.m_82425_());
        if (ship == null) {
            return hitResult;
        }
        Vector3d v = ship.getTransform().getShipToWorld().transformPosition(ValkyrienSkies.toJOML(hitResult.m_82450_()));
        return new BlockHitResult(new Vec3(v.x, v.y, v.z), hitResult.m_82434_(), hitResult.m_82425_(), hitResult.m_82436_());
    }

    @Nullable
    public BlockHitResult clipBlock(Vector3d from, Vector3d to) {
        if (this.f_58857_ == null) {
            return null;
        }
        ClipContext context = new ClipContext(ValkyrienSkies.toMinecraft((Vector3dc)from), ValkyrienSkies.toMinecraft((Vector3dc)to), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null);
        return ShaoLibCompact.fastClip((ServerLevel)this.f_58857_, ValkyrienSkies.toMinecraft((Vector3dc)from), ValkyrienSkies.toMinecraft((Vector3dc)to));
    }

    @Nullable
    public ShipHitResult clipShip() {
        ClipContext context = this.clipContext();
        long selfId = this.getShipOrGroundID();
        return ClipUtils.clipShip(context.m_45702_(), context.m_45693_(), this.coneAABB(), 3.0, this.f_58857_, s -> s.getId() != selfId);
    }

    @Nullable
    public EntityHitResult clipServerPlayer() {
        ClipContext context = this.clipContext();
        return ClipUtils.clipServerPlayer(context.m_45702_(), context.m_45693_(), this.coneAABB(), 3.0, (ServerLevel)this.f_58857_, p -> true);
    }

    @Nullable
    public BlockHitResult clipBlock(boolean transformToWorld) {
        if (this.f_58857_ == null) {
            return null;
        }
        return RaycastUtilsKt.clipIncludeShips((Level)this.f_58857_, (ClipContext)this.clipContext(), (boolean)transformToWorld, (Long)this.getShipOrGroundID());
    }

    @Nullable
    public EntityHitResult clipEntity(Predicate<Entity> filter) {
        if (this.f_58857_ == null) {
            return null;
        }
        ClipContext context = this.clipContext();
        return ClipUtils.clipEntity(context.m_45702_(), context.m_45693_(), this.coneAABB(), this.coneAngle, this.f_58857_, filter);
    }

    @Nullable
    public EntityHitResult clipEntityInView(Predicate<Entity> filter) {
        if (this.f_58857_ == null) {
            return null;
        }
        ClipContext context = this.clipContext();
        return ClipUtils.clipEntityInView(context.m_45702_(), context.m_45693_(), this.coneAABB(), this.coneAngle, this.f_58857_, filter);
    }

    @NotNull
    public List<Entity> clipAllEntityInView(Predicate<Entity> filter) {
        if (this.f_58857_ == null) {
            return List.of();
        }
        ClipContext context = this.clipContext();
        return ClipUtils.clipAllEntityInView(context.m_45702_(), context.m_45693_(), this.coneAABB(), 0.2, this.f_58857_, filter);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineViewClip() {
        BlockHitResult hitResult = this.clipBlock(false);
        if (hitResult == null) {
            return;
        }
        if (this.f_58857_ == null) {
            return;
        }
        double sign_x = hitResult.m_82434_().m_122434_() == Direction.Axis.X ? 0.0 : 1.0;
        double sign_y = hitResult.m_82434_().m_122434_() == Direction.Axis.Y ? 0.0 : 1.0;
        double sign_z = hitResult.m_82434_().m_122434_() == Direction.Axis.Z ? 0.0 : 1.0;
        this.outlineLocation(hitResult.m_82450_().m_82549_(new Vec3(-0.5 * sign_x, -0.5 * sign_y, -0.5 * sign_z)), hitResult.m_82434_().m_122424_(), Color.RED.getRGB(), "camera_clip");
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineEntityClip() {
        EntityHitResult hitResult = this.clipEntity(e -> true);
        if (hitResult == null) {
            return;
        }
        if (this.f_58857_ == null) {
            return;
        }
        Entity entity = hitResult.m_82443_();
        if (entity instanceof IEntityDuck) {
            IEntityDuck lv = (IEntityDuck)entity;
            lv.controlCraft$setClientGlowing(4);
        }
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineEntityInView() {
        Optional.ofNullable(this.clipEntityInView(e -> {
            if (!(e instanceof LivingEntity)) return false;
            LivingEntity lv = (LivingEntity)e;
            if (!e.m_6084_()) return false;
            if (e.m_213877_()) return false;
            if (!((double)lv.m_21223_() > 0.1)) return false;
            return true;
        })).ifPresent(e -> {
            Entity patt27213$temp = e.m_82443_();
            if (patt27213$temp instanceof IEntityDuck) {
                IEntityDuck lv = (IEntityDuck)patt27213$temp;
                lv.controlCraft$setClientGlowing(4);
            }
        });
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineAllEntityInView() {
        this.clipAllEntityInView(LivingEntity.class::isInstance).forEach(e -> {
            if (e instanceof IEntityDuck) {
                IEntityDuck lv = (IEntityDuck)e;
                lv.controlCraft$setClientGlowing(4);
            }
        });
    }

    @OnlyIn(value=Dist.CLIENT)
    public void db_outlineConeAABB() {
        AABB coneAABB = this.coneAABB();
        Vector3d center = this.getCameraPosition();
        Vector3d view = this.getAbsViewForward();
        Vector3d camEnd = center.fma(this.clipRange * 0.7, (Vector3dc)view, new Vector3d());
        double radiusSquare = Math.tan(this.coneAngle) * this.clipRange;
        AABBd endAABB = MathUtils.centerWithRadius((Vector3dc)camEnd, radiusSquare).intersection((AABBdc)ValkyrienSkies.toJOML(this.trivialAABB()));
        CreateClient.OUTLINER.showAABB((Object)"camera_cone_aabb", coneAABB).colored(Color.RED).lineWidth(4.0f);
        CreateClient.OUTLINER.showAABB((Object)"camera_cone_aabb_end", ValkyrienSkies.toMinecraft((AABBdc)endAABB)).colored(Color.GREEN).lineWidth(4.0f);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineClipRay() {
        ClipContext clipContext = this.clipContext();
        Vector3d offset = this.isLinkedCamera() ? new Vector3d(0.0, -0.5, 0.0) : new Vector3d(0.0, 0.0, 0.0);
        Matrix4dc w2c = Optional.ofNullable(this.getClientShip()).map(ClientShip::getRenderTransform).map(ShipTransform::getWorldToShip).orElse((Matrix4dc)new Matrix4d());
        Function<Vec3, Vec3> convert = v -> {
            Vector3d v1 = new Vector3d(v.f_82479_, v.f_82480_, v.f_82481_);
            return ValkyrienSkies.toMinecraft((Vector3dc)w2c.transformPosition(v1));
        };
        ControlCraftClient.CLIENT_LERPED_OUTLINER.showLine("camera_clip_ray_" + this.m_58899_().m_121878_(), convert.apply(clipContext.m_45702_()).m_82549_(ValkyrienSkies.toMinecraft((Vector3dc)offset)), convert.apply(clipContext.m_45693_())).colored(Color.SPRING_GREEN.setAlpha(0.6f)).lineWidth(0.3f);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineClipRayShip() {
        ClipContext clipContext = this.clipContextShip();
        Vector3d offset = this.isLinkedCamera() ? new Vector3d(0.0, -0.5, 0.0) : new Vector3d(0.0, 0.0, 0.0);
        ControlCraftClient.CLIENT_LERPED_OUTLINER.showLine("camera_clip_ray_" + this.m_58899_().m_121878_(), clipContext.m_45702_().m_82549_(ValkyrienSkies.toMinecraft((Vector3dc)offset)), clipContext.m_45693_()).colored(Color.SPRING_GREEN.setAlpha(0.6f)).lineWidth(0.3f);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineShipClip() {
        ShipHitResult hitResult = this.clipShip();
        if (hitResult == null) {
            return;
        }
        if (this.f_58857_ == null) {
            return;
        }
        double distance = hitResult.ship().getTransform().getPositionInWorld().distance((Vector3dc)this.getCameraPosition());
        ClientOutliner.drawOutline(VectorConversionsMCKt.toMinecraft((AABBdc)hitResult.ship().getWorldAABB()), Color.SPRING_GREEN.getRGB(), "camera_clip_ship", distance / 5.0, 0.0625);
    }

    @OnlyIn(value=Dist.CLIENT)
    private void outlineLocation(Vec3 center, Direction direction, int color, String slot) {
        double distance = center.m_82546_(ValkyrienSkies.toMinecraft((Vector3dc)this.getCameraPosition())).m_82553_();
        double scale = distance / 5.0;
        ClientOutliner.drawOutline(center, direction, scale, color, slot);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void outlineExtra(Vec3 pos, Direction direction, String slot, int rgb) {
        if (this.f_58857_ == null) {
            return;
        }
        if (!ClientCameraManager.isLinked()) {
            return;
        }
        if (!this.isLinkedCamera()) {
            return;
        }
        this.outlineLocation(pos, direction, rgb, slot);
    }

    public void outlineExtraTo(CameraDrawingContext context) {
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SYNC_0).withDouble(context.pos.f_82479_).withDouble(context.pos.f_82480_).withDouble(context.pos.f_82481_).withUtf8(context.dir.name()).withUtf8(context.slot).withLong(context.rgb).build();
        ControlCraftPackets.sendToPlayer(p, context.player);
    }

    public void outlineExtraToUser(Vec3 pos, Direction dir, String slot, int rgb) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        ServerPlayer player = ((ServerLevel)this.f_58857_).m_6907_().stream().filter(p -> p.m_20148_().equals(ServerCameraManager.getUserUUID(WorldBlockPos.of(this.f_58857_, this.m_58899_())))).findFirst().orElse(null);
        if (player == null) {
            return;
        }
        CameraDrawingContext ctx = new CameraDrawingContext(player, pos, dir, slot, rgb);
        this.outlineExtraTo(ctx);
    }

    public Vector3d getCameraPositionShip() {
        Vec3 front = this.m_58899_().m_252807_();
        return new Vector3d(front.f_82479_, front.f_82480_, front.f_82481_);
    }

    public Vector3d getCameraPosition() {
        Vector3d original = this.getCameraPositionShip();
        if (this.f_58857_ == null) {
            return original;
        }
        return Optional.ofNullable(this.getShipOn()).map(Ship::getTransform).map(t -> t.getShipToWorld().transformPosition(original)).orElse(original);
    }

    public Quaterniondc getCameraBaseRotation() {
        Quaterniond q = new Quaterniond();
        Ship ship = this.getShipOn();
        if (ship == null) {
            return q;
        }
        if (ship instanceof ClientShip) {
            ClientShip cs = (ClientShip)ship;
            return cs.getRenderTransform().getShipToWorldRotation();
        }
        return this.readSelf().quaternion();
    }

    @Override
    public void tickServer() {
        super.tickServer();
        if (this.isActiveDistanceSensor()) {
            if (++this.sensorTickCounter >= 5) {
                this.sensorTickCounter = 0;
                this.updateOutputSignal();
            }
            this.updateNeighbor();
        }
        this.syncForOtherPlayersIfChanged();
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.isBeingUsed = ServerCameraManager.getUser(this.getWorldBlockPos()) != null;
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void tickClient() {
        super.tickClient();
        if (this.m_58901_()) {
            return;
        }
        this.validateClientInstance();
        boolean isLinked = this.isLinkedCamera();
        if (!isLinked && !BlockPropertyConfig._CAMERA_CLIENT_EFFECTS) {
            return;
        }
        if (this.rayType() == CameraClipType.RAY_ALWAYS || this.rayType() == CameraClipType.RAY_ON_USE && isLinked) {
            this.outlineClipRayShip();
        }
        if (this.shipType() == CameraClipType.SHIP_CLIP_ON && isLinked) {
            this.outlineShipClip();
        }
        if (isLinked) {
            if (this.entityType() == CameraClipType.ENTITY_IN_VIEW) {
                this.outlineAllEntityInView();
            }
            if (this.entityType() == CameraClipType.ENTITY_NEAREST) {
                this.outlineEntityInView();
            }
            if (this.entityType() == CameraClipType.ENTITY_TARGETED_ONLY) {
                this.outlineEntityClip();
            }
        }
    }

    @Override
    protected void writeExtra(CompoundTag compound) {
        super.writeExtra(compound);
        compound.m_128347_("Pitch", this.pitch);
        compound.m_128347_("Yaw", this.yaw);
    }

    @Override
    protected void readExtra(CompoundTag compound) {
        super.readExtra(compound);
        if (compound.m_128441_("Pitch")) {
            this.pitch = compound.m_128459_("Pitch");
            this.yaw = compound.m_128459_("Yaw");
        }
    }

    public Quaterniond getAbsViewTransform() {
        Quaterniond originalRotation = new Quaterniond().rotateY(Math.toRadians(-this.getYaw())).rotateX(Math.toRadians(this.getPitch())).normalize();
        return this.transformRotation() ? this.getCameraBaseRotation().mul((Quaterniondc)originalRotation, new Quaterniond()) : originalRotation;
    }

    public Vector3d getAbsViewForward() {
        return this.getAbsViewTransform().transform(new Vector3d(0.0, 0.0, 1.0)).normalize();
    }

    public Quaterniond getLocViewTransform() {
        Quaterniond originalRotation = new Quaterniond().rotateY(Math.toRadians(-this.getYaw())).rotateX(Math.toRadians(this.getPitch())).normalize();
        return this.transformRotation() ? originalRotation : this.getCameraBaseRotation().conjugate(new Quaterniond()).mul((Quaterniondc)originalRotation, new Quaterniond());
    }

    public Vector3d getLocViewForward() {
        return this.getLocViewTransform().transform(new Vector3d(0.0, 0.0, 1.0)).normalize();
    }

    public void syncServer(String uuid) {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            return;
        }
        BlockBoundServerPacket p = new BlockBoundServerPacket.builder(this.m_58899_(), RegisteredPacketType.SETTING_0).withDouble(this.getPitch()).withDouble(this.getYaw()).withUtf8(uuid).build();
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }

    public void syncServerNoChunkLoading(String uuid) {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            return;
        }
        BlockBoundServerPacket p = new BlockBoundServerPacket.builder(this.m_58899_(), RegisteredPacketType.SETTING_1).withDouble(this.getPitch()).withDouble(this.getYaw()).withUtf8(uuid).build();
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }

    @OnlyIn(value=Dist.CLIENT)
    public void syncServerFromClient() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            return;
        }
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        this.syncServerNoChunkLoading(player.m_7755_().getString());
    }

    public void syncForOtherPlayers() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SETTING_1).withDouble(this.getPitch()).withDouble(this.getYaw()).build();
        ControlCraftPackets.getChannel().send(PacketDistributor.ALL.noArg(), (Object)p);
    }

    public void displayScreen(ServerPlayer player) {
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withBoolean(this.isActiveDistanceSensor).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        String uuid;
        double y;
        double p;
        if (packet.getType() == RegisteredPacketType.SETTING_0) {
            p = packet.getDoubles().get(0);
            y = packet.getDoubles().get(1);
            uuid = packet.getUtf8s().get(0);
            this.setPitch(p);
            this.setYaw(y);
            ServerPlayer user = context.getSender();
            if (user == null || this.f_58857_ == null) {
                return;
            }
            this.getOrCreateFakePlayer().activate(user);
        }
        if (packet.getType() == RegisteredPacketType.SETTING_1) {
            p = packet.getDoubles().get(0);
            y = packet.getDoubles().get(1);
            uuid = packet.getUtf8s().get(0);
            this.setPitch(p);
            this.setYaw(y);
        }
        if (packet.getType() == RegisteredPacketType.EXTEND_0) {
            ServerPlayer user = context.getSender();
            if (user == null || this.f_58857_ == null) {
                return;
            }
            user.m_9119_(this.tracker.lastSectionPos());
            ServerCameraManager.remove(user.m_20148_());
        }
        if (packet.getType() == RegisteredPacketType.EXTEND_1) {
            ServerPlayer user = context.getSender();
            if (user == null || this.f_58857_ == null) {
                return;
            }
            ServerCameraManager.registerUser(WorldBlockPos.of(this.f_58857_, this.m_58899_()), user);
            ReceiveLatestWorldPosPacket ack = new ReceiveLatestWorldPosPacket(ValkyrienSkies.toMinecraft((Vector3dc)this.getCameraPosition()));
            ControlCraftPackets.sendToPlayer(ack, user);
            this.getOrCreateFakePlayer().activate(user);
        }
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void handleClient(NetworkEvent.Context context, BlockBoundClientPacket packet) {
        if (packet.getType() == RegisteredPacketType.SYNC_0) {
            Vec3 pos = new Vec3(packet.getDoubles().get(0).doubleValue(), packet.getDoubles().get(1).doubleValue(), packet.getDoubles().get(2).doubleValue());
            Direction dir = Direction.valueOf((String)packet.getUtf8s().get(0));
            String slot = packet.getUtf8s().get(1);
            int rgb = packet.getLongs().get(0).intValue();
            this.outlineExtra(pos, dir, slot, rgb);
        }
        if (packet.getType() == RegisteredPacketType.SYNC_1) {
            double p = packet.getDoubles().get(0);
            double y = packet.getDoubles().get(1);
            this.setPitchForceClient(p);
            this.setYawForceClient(y);
        }
        if (packet.getType() == RegisteredPacketType.SETTING_1) {
            if (this.isLinkedCamera()) {
                return;
            }
            double p = packet.getDoubles().get(0);
            double y = packet.getDoubles().get(1);
            this.setPitchForceClient(p);
            this.setYawForceClient(y);
        }
    }

    @Override
    public void initialize() {
        super.initialize();
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.getOrCreateFakePlayer();
    }

    private CameraBoundFakePlayer getOrCreateFakePlayer() {
        if (this.fp == null) {
            this.fp = new CameraBoundFakePlayer((ServerLevel)this.f_58857_, this);
        }
        return this.fp;
    }

    public CameraBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.tracker = new CameraMovementTracker(pos);
        this.buildRegistry(PITCH).withBasic(SerializePort.of(this::getPitch, this::setPitch, SerializeUtils.DOUBLE)).register();
        this.buildRegistry(YAW).withBasic(SerializePort.of(this::getYaw, this::setYaw, SerializeUtils.DOUBLE)).register();
        this.buildRegistry(TR).withBasic(SerializePort.of(this::viewType, this::setViewType, SerializeUtils.ofEnum(CameraViewType.class))).withClient(ClientBuffer.ofEnum(CameraViewType.class)).dispatchToSync().register();
        this.buildRegistry(IS_ACTIVE_SENSOR).withBasic(SerializePort.of(this::isActiveDistanceSensor, this::setActiveDistanceSensor, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
        this.buildRegistry(RAY_TYPE).withBasic(SerializePort.of(this::rayType, this::setRayType, SerializeUtils.ofEnum(CameraClipType.class))).withClient(ClientBuffer.ofEnum(CameraClipType.class)).dispatchToSync().register();
        this.buildRegistry(SHIP_TYPE).withBasic(SerializePort.of(this::shipType, this::setShipType, SerializeUtils.ofEnum(CameraClipType.class))).withClient(ClientBuffer.ofEnum(CameraClipType.class)).dispatchToSync().register();
        this.buildRegistry(ENTITY_TYPE).withBasic(SerializePort.of(this::entityType, this::setEntityType, SerializeUtils.ofEnum(CameraClipType.class))).withClient(ClientBuffer.ofEnum(CameraClipType.class)).dispatchToSync().register();
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> {
            this.receiver().deserialize((CompoundTag)t);
            this.queueUpdate(FIELD);
        })).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.panel().registerUnit(RESET, this::resetView);
        this.receiver().register(new NumericField(() -> 1.0, t -> {}, "sensor"), new DirectReceiver.InitContext(SlotType.IS_SENSOR, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)));
        this.lazyTickRate = 60;
    }

    @Override
    public String receiverName() {
        return "camera";
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        Direction dir = MinecraftUtils.lookingAtFaceDirection();
        return true;
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }

    static enum LatestClip {
        SHIP,
        ENTITY,
        BLOCK,
        SERVER_PLAYER;

    }

    public record CameraDrawingContext(ServerPlayer player, Vec3 pos, Direction dir, String slot, int rgb) {
    }
}

