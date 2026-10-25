/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.authlib.GameProfile
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.Entity$RemovalReason
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.common.util.FakePlayer
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.apigame.world.IPlayer
 *  org.valkyrienskies.core.apigame.world.PlayerState
 *  org.valkyrienskies.mod.common.util.MinecraftPlayer
 */
package com.verr1.controlcraft.foundation.camera;

import com.mojang.authlib.GameProfile;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.managers.ServerCameraManager;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.apigame.world.IPlayer;
import org.valkyrienskies.core.apigame.world.PlayerState;
import org.valkyrienskies.mod.common.util.MinecraftPlayer;

public class CameraBoundFakePlayer
extends FakePlayer
implements IPlayer {
    private boolean isValid = false;
    private final int live = 30;
    private int liveCounter = 10;
    private final CameraBlockEntity owner;

    public CameraBoundFakePlayer(ServerLevel level, CameraBlockEntity owner) {
        super(level, new GameProfile(UUID.randomUUID(), "CameraBoundFakePlayer"));
        this.owner = owner;
    }

    public void reset() {
        this.isValid = true;
        this.m_146912_();
    }

    private ServerLevel getLevel() {
        Level level = this.owner.m_58904_();
        if (!(level instanceof ServerLevel)) {
            throw new IllegalStateException("CameraBoundFakePlayer must be used in a ServerLevel context");
        }
        ServerLevel level2 = (ServerLevel)level;
        return level2;
    }

    public void activate(ServerPlayer user) {
        this.liveCounter = 30;
        ServerCameraManager.updateCachedCameraPosition(user, ValkyrienSkies.toMinecraft((Vector3dc)this.owner.getCameraPosition()));
        if (!this.getLevel().m_6907_().contains((Object)this)) {
            this.addToLevel(user);
        }
    }

    public boolean m_5833_() {
        return false;
    }

    public void addToLevel(ServerPlayer user) {
        this.reset();
        this.getLevel().m_7967_((Entity)this);
        this.owner.tracker.setLastSectionPos(user.m_8965_());
    }

    public boolean valid() {
        return this.isValid;
    }

    public void dump() {
        this.isValid = false;
        this.m_142687_(Entity.RemovalReason.DISCARDED);
    }

    public void m_8119_() {
        if (this.liveCounter < -1) {
            return;
        }
        if (this.liveCounter-- < 0) {
            this.dump();
        }
        if (this.getLevel().m_6907_().contains((Object)this)) {
            Vector3d p = this.owner.getCameraPosition();
            this.m_6027_(p.x, p.y, p.z);
            this.getLevel().m_7726_().m_8385_((ServerPlayer)this);
        }
    }

    @NotNull
    public String getDimension() {
        return this.owner.getDimensionID();
    }

    @NotNull
    public Vector3d getPosition(@NotNull Vector3d dest) {
        Vector3d camPos = this.owner.getCameraPosition();
        return dest.set((Vector3dc)camPos);
    }

    @NotNull
    public PlayerState getPlayerState() {
        return new PlayerState((Vector3dc)this.owner.getCameraPosition(), this.owner.readSelf().velocity(), this.owner.getDimensionID(), Long.valueOf(this.owner.getShipOrGroundID()), (Vector3dc)ValkyrienSkies.toJOML(this.owner.m_58899_().m_252807_()));
    }

    @NotNull
    public UUID getUuid() {
        return this.m_20148_();
    }

    public boolean isAdmin() {
        return false;
    }

    public MinecraftPlayer toMinecraftPlayer() {
        return new MinecraftPlayer((Player)this);
    }
}

