/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.contraptions.AbstractContraptionEntity
 *  com.simibubi.create.content.contraptions.AssemblyException
 *  javax.annotation.Nullable
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Pseudo
 *  org.spongepowered.asm.mixin.Shadow
 *  rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption
 *  rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity
 *  rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption
 *  rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity
 */
package com.verr1.controlcraft.mixin.cbc;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.mixinducks.ICannonDuck;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

@Pseudo
@Mixin(value={CannonMountBlockEntity.class})
public abstract class MixinCannonMountBlockEntity
implements ICannonDuck {
    @Shadow(remap=false)
    private float cannonYaw;
    @Shadow(remap=false)
    private float cannonPitch;
    @Shadow(remap=false)
    protected PitchOrientedContraptionEntity mountedContraption;

    @Shadow(remap=false)
    public abstract void setYaw(float var1);

    @Shadow(remap=false)
    public abstract void setPitch(float var1);

    @Shadow(remap=false)
    protected abstract void assemble() throws AssemblyException;

    @Shadow(remap=false)
    public abstract void disassemble();

    @Shadow(remap=false)
    @Nullable
    public abstract PitchOrientedContraptionEntity getContraption();

    @Shadow(remap=false)
    public abstract CannonMountBlockEntity getCannonMount();

    @Override
    public void controlCraft$setYaw(float value) {
        this.setYaw(value);
    }

    @Override
    public float controlCraft$getYaw() {
        return this.cannonYaw;
    }

    @Override
    public void controlCraft$setPitch(float value) {
        this.setPitch(value);
    }

    @Override
    public float controlCraft$getPitch() {
        return this.cannonPitch;
    }

    private void tryAssemble() {
        try {
            this.assemble();
        }
        catch (AssemblyException assemblyException) {
            // empty catch block
        }
    }

    private void tryDisassemble() {
        this.disassemble();
    }

    @Override
    public void controlCraft$assemble() {
        if (ControlCraftServer.onMainThread()) {
            this.tryAssemble();
        } else {
            ControlCraftServer.SERVER_EXECUTOR.executeLater(this::tryAssemble, 1);
        }
    }

    @Override
    public void controlCraft$fire(int strength, boolean fireChanged) {
        CannonMountBlockEntity self = this.getCannonMount();
        if (self == null) {
            return;
        }
        ServerLevel sLevel = (ServerLevel)self.m_58904_();
        if (sLevel == null) {
            return;
        }
        Optional.ofNullable(this.mountedContraption).map(AbstractContraptionEntity::getContraption).filter(AbstractMountedCannonContraption.class::isInstance).map(AbstractMountedCannonContraption.class::cast).ifPresent(contraption -> contraption.onRedstoneUpdate(sLevel, this.mountedContraption, fireChanged, strength, (ControlPitchContraption)self));
    }

    @Override
    public void controlCraft$disassemble() {
        if (ControlCraftServer.onMainThread()) {
            this.tryDisassemble();
        } else {
            ControlCraftServer.SERVER_EXECUTOR.executeLater(this::tryDisassemble, 1);
        }
    }

    @Override
    public BlockPos controlCraft$getBlockPos() {
        return this.getCannonMount().m_58899_();
    }
}

