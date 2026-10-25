/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 */
package com.verr1.controlcraft.content.blocks;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.valkyrienskies.attachments.Observer;
import com.verr1.controlcraft.foundation.api.operatable.IConstraintHolder;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintKey;
import com.verr1.controlcraft.foundation.managers.ConstraintCenter;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;

public abstract class ShipConnectorBlockEntity
extends OnShipBlockEntity
implements IConstraintHolder {
    private long companionShipID = -1L;
    private Direction companionShipDirection = Direction.UP;
    private boolean hasCollision = true;
    private BlockPos blockConnectContext = BlockPos.f_121853_;
    private final Map<String, ConstraintKey> registeredConstraintKeys = new HashMap<String, ConstraintKey>();
    public static final NetworkKey COLLISION = NetworkKey.create("collision");
    public static final NetworkKey COMPANION = NetworkKey.create("companion");
    public static final NetworkKey COMPANION_DIRECTION = NetworkKey.create("companion_direction");
    public static final NetworkKey BLOCK_CONNECT_CONTEXT = NetworkKey.create("block_connect_context");

    public ShipConnectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(COMPANION).withBasic(SerializePort.of(this::getCompanionShipID, this::setCompanionShipID, SerializeUtils.LONG)).dispatchToSync().register();
        this.buildRegistry(COMPANION_DIRECTION).withBasic(SerializePort.of(() -> this.companionShipDirection, d -> {
            this.companionShipDirection = d;
        }, SerializeUtils.ofEnum(Direction.class))).dispatchToSync().register();
        this.buildRegistry(BLOCK_CONNECT_CONTEXT).withBasic(SerializePort.of(() -> this.blockConnectContext().m_121878_(), l -> this.setBlockConnectContext(BlockPos.m_122022_((long)l)), SerializeUtils.LONG)).register();
        this.buildRegistry(COLLISION).withBasic(SerializePort.of(this::hasCollision, this::setHasCollision, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
    }

    public boolean hasCollision() {
        return this.hasCollision;
    }

    public void setHasCollision(boolean hasCollision) {
        this.hasCollision = hasCollision;
        this.setCollisionWithCompanion(hasCollision);
    }

    public BlockPos blockConnectContext() {
        return this.blockConnectContext;
    }

    public void setBlockConnectContext(BlockPos blockConnectContext) {
        this.blockConnectContext = blockConnectContext;
    }

    public void registerConstraintKey(String id) {
        this.registeredConstraintKeys.put(id, new ConstraintKey(this.m_58899_(), this.getDimensionID(), id));
    }

    @Nullable
    public ConstraintKey getConstraintKey(String id) {
        return this.registeredConstraintKeys.get(id);
    }

    public void overrideConstraint(String id, VSConstraint newConstraint) {
        Optional.ofNullable(this.getConstraintKey(id)).ifPresent(key -> ConstraintCenter.createOrReplaceNewConstrain(key, newConstraint));
    }

    public void setCollisionWithCompanion(boolean collide) {
        long cid = this.getCompanionShipID();
        if (cid == -1L) {
            return;
        }
        this.getServerShipWorld().ifPresent(ssw -> {
            if (collide) {
                ssw.enableCollisionBetweenBodies(cid, this.getShipOrGroundID());
            } else {
                ssw.disableCollisionBetweenBodies(cid, this.getShipOrGroundID());
            }
        });
    }

    @Override
    public void removeServer() {
        super.removeServer();
        this.setCollisionWithCompanion(true);
    }

    public void updateConstraint(String id, VSConstraint newConstraint) {
        Optional.ofNullable(this.getConstraintKey(id)).ifPresent(key -> ConstraintCenter.updateOrCreateConstraint(key, newConstraint));
    }

    public void removeConstraint(String id) {
        Optional.ofNullable(this.getConstraintKey(id)).ifPresent(ConstraintCenter::removeConstraintIfPresent);
    }

    @Nullable
    public VSConstraint getConstraint(String id) {
        return Optional.ofNullable(this.getConstraintKey(id)).map(ConstraintCenter::get).orElse(null);
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.setCollisionWithCompanion(this.hasCollision);
    }

    public void setCompanionShipID(long companionShipID) {
        this.companionShipID = companionShipID;
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return;
        }
        this.handler().syncForAllPlayers(true, COMPANION);
    }

    protected long getCompanionShipID() {
        return this.companionShipID;
    }

    @Nullable
    public LoadedServerShip getCompanionServerShip() {
        Level level = this.f_58857_;
        if (!(level instanceof ServerLevel)) {
            return null;
        }
        ServerLevel lvl = (ServerLevel)level;
        return Optional.ofNullable(ValkyrienSkies.getShipWorld(lvl.m_7654_())).map(shipWorld -> (LoadedServerShip)shipWorld.getLoadedShips().getById(this.companionShipID)).orElse(null);
    }

    @Nullable
    public ClientShip getCompanionClientShip() {
        Level level = this.f_58857_;
        if (!(level instanceof ClientLevel)) {
            return null;
        }
        ClientLevel lvl = (ClientLevel)level;
        return Optional.ofNullable(ValkyrienSkies.getShipWorld(lvl)).map(shipWorld -> (ClientShip)shipWorld.getLoadedShips().getById(this.companionShipID)).orElse(null);
    }

    public Optional<ServerShipWorldCore> getServerShipWorld() {
        Level level = this.f_58857_;
        if (!(level instanceof ServerLevel)) {
            return Optional.empty();
        }
        ServerLevel serverLevel = (ServerLevel)level;
        return Optional.ofNullable(ValkyrienSkies.getShipWorld(serverLevel));
    }

    public void setCompanionShipDirection(@NotNull Direction direction) {
        this.companionShipDirection = direction;
        if (this.isClientSide()) {
            return;
        }
        this.handler().syncForAllPlayers(true, COMPANION_DIRECTION);
    }

    public Vector3d getCompanionShipAlignJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getCompanionShipAlign().m_122436_());
    }

    @NotNull
    public Direction getCompanionShipAlign() {
        return this.companionShipDirection;
    }

    public boolean noCompanionShip() {
        return this.getCompanionServerShip() == null;
    }

    public void clearCompanionShipInfo() {
        this.setCompanionShipID(-1L);
        this.setCompanionShipDirection(Direction.UP);
        this.setBlockConnectContext(BlockPos.f_121853_);
        this.m_6596_();
    }

    @Override
    public abstract void destroyConstraints();

    @Override
    public void remove() {
        super.remove();
        if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.destroyConstraints();
        }
    }

    @NotNull
    public ShipPhysics readComp() {
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return ShipPhysics.EMPTY;
        }
        return Optional.ofNullable(this.getCompanionServerShip()).map(Observer::getOrCreate).map(Observer::read).orElseGet(() -> ShipPhysics.of((ServerShip)this.getCompanionServerShip()));
    }
}

