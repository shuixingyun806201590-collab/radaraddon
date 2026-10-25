/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation
 *  net.minecraft.ChatFormatting
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.MutableComponent
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.fml.DistExecutor
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.links;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.compact.vmod.version.CimulinkSerializations;
import com.verr1.controlcraft.content.compact.vmod.version.VSchematicCompactCimulinkV1;
import com.verr1.controlcraft.content.links.CimulinkRenderer;
import com.verr1.controlcraft.content.links.IRenderer;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ILinkableBlock;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.ConnectionStatus;
import com.verr1.controlcraft.foundation.data.links.ValueStatus;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class CimulinkBlockEntity<T extends BlockLinkPort>
extends OnShipBlockEntity
implements ILinkableBlock,
IHaveGoggleInformation {
    private final T linkPort = this.create();
    private boolean isInitialized = false;
    private IRenderer renderer;

    protected void initializeEarly() {
    }

    protected void initializeExtra() {
    }

    @Override
    protected void readExtra(CompoundTag compound) {
        CimulinkSerializations.INSTANCE.finalize(this, compound);
    }

    public void m_142339_(@NotNull Level level) {
        super.m_142339_(level);
        ((BlockLinkPort)this.linkPort).setWorldBlockPos(WorldBlockPos.of(level, this.m_58899_()));
    }

    @Override
    public final void initializeServer() {
        super.initializeServer();
        this.initializeEarly();
        this.linkStorage().ifPresent(s -> s.set(this.getWorldBlockPos(), this.deviceName()));
        this.initializeExtra();
        this.isInitialized = true;
        this.syncForNear(false, SharedKeys.CONNECTION_STATUS, SharedKeys.VALUE_STATUS);
        ControlCraft.LOGGER.debug("be at {} finish initialization", (Object)this.m_58899_().m_123344_());
        ((BlockLinkPort)this.linkPort).setInitialized();
    }

    public boolean initialized() {
        return this.isInitialized;
    }

    public IRenderer renderer() {
        return this.renderer;
    }

    protected abstract T create();

    public CimulinkBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(SharedKeys.BLP).withBasic(CompoundTagPort.of(() -> ((BlockLinkPort)this.linkPort()).serialize(), tag -> ((BlockLinkPort)this.linkPort()).deserialize((CompoundTag)tag))).register();
        this.registerPartial(SharedKeys.CONNECTION_STATUS, () -> ConnectionStatus.summarize(this.linkPort()), ConnectionStatus::deserialize, ConnectionStatus.class);
        this.registerPartial(SharedKeys.VALUE_STATUS, () -> ValueStatus.summarize(this.linkPort()), ValueStatus::deserialize, ValueStatus.class);
        DistExecutor.unsafeRunWhenOn((Dist)Dist.CLIENT, () -> () -> {
            this.renderer = new CimulinkRenderer(this);
        });
    }

    public List<VSchematicCompactCimulinkV1.CenterAndId> collectVModCompact() {
        return ((BlockLinkPort)this.linkPort()).collectVModCompact();
    }

    private <R> void registerPartial(NetworkKey key, Supplier<CompoundTag> ser, Function<CompoundTag, R> d_ser, Class<R> clazz) {
        this.buildRegistry(key).withBasic(CompoundTagPort.of(ser, $ -> {})).withClient(new ClientBuffer<Object>(SerializeUtils.of($ -> new CompoundTag(), d_ser), clazz)).dispatchToSync().runtimeOnly().register();
    }

    @OnlyIn(value=Dist.CLIENT)
    private void requestConnectionStatusOnFocus() {
        if (this.beingLookedAt()) {
            this.handler().request(SharedKeys.CONNECTION_STATUS);
        }
    }

    @OnlyIn(value=Dist.CLIENT)
    boolean beingLookedAt() {
        BlockPos p = MinecraftUtils.lookingAtPos();
        return p != null && p.equals((Object)this.m_58899_());
    }

    @OnlyIn(value=Dist.CLIENT)
    private void requestValueStatusOnFocus() {
        if (this.beingLookedAt()) {
            this.handler().request(SharedKeys.VALUE_STATUS);
        }
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.requestValueStatusOnFocus();
        this.renderer().tick();
    }

    @Override
    public void removeServer() {
        super.removeServer();
        ((BlockLinkPort)this.linkPort()).quit();
        this.linkStorage().ifPresent(s -> s.remove(this.getWorldBlockPos()));
    }

    @Override
    public void lazyTickClient() {
        super.lazyTickClient();
        this.requestConnectionStatusOnFocus();
    }

    @Override
    public void setDeviceName(String name) {
        ((BlockLinkPort)this.linkPort()).setName(name);
    }

    @Override
    public String deviceName() {
        return ((BlockLinkPort)this.linkPort()).name();
    }

    @Override
    public void tickServer() {
        super.tickServer();
        if (BlockPropertyConfig._ALWAYS_REQUEST_PORT_INFO) {
            this.sendPortValueUpdate();
        }
    }

    public void sendPortValueUpdate() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.syncForNear(false, SharedKeys.VALUE_STATUS);
    }

    public void sendPortConnectUpdate() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.syncForNear(false, SharedKeys.CONNECTION_STATUS);
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        if (this.linkPort() == null) {
            return;
        }
        ((BlockLinkPort)this.linkPort()).removeInvalid();
        this.linkStorage().ifPresent(s -> s.set(this.getWorldBlockPos(), this.deviceName()));
        this.syncForNear(false, SharedKeys.COMPONENT_NAME);
    }

    @Nullable
    public ConnectionStatus readClientConnectionStatus() {
        return this.handler().readClientBuffer(SharedKeys.CONNECTION_STATUS, ConnectionStatus.class);
    }

    public boolean isValueStatusDirty() {
        return this.handler().isAnyDirty(SharedKeys.VALUE_STATUS);
    }

    public boolean isConnectionStatusDirty() {
        return this.handler().isAnyDirty(SharedKeys.VALUE_STATUS);
    }

    public void setValueStatueDirty() {
        this.handler().setDirty(SharedKeys.VALUE_STATUS);
    }

    public void setConnectionStatusDirty() {
        this.handler().setDirty(SharedKeys.CONNECTION_STATUS);
    }

    @Nullable
    public ValueStatus readClientValueStatus() {
        return this.handler().readClientBuffer(SharedKeys.VALUE_STATUS, ValueStatus.class);
    }

    public String readClientComponentName() {
        return this.handler().readClientBuffer(SharedKeys.COMPONENT_NAME, String.class);
    }

    public Direction getVertical() {
        Direction dir = this.getDirection();
        return MinecraftUtils.getVerticalDirectionSimple(dir);
    }

    public Direction getHorizontal() {
        return this.getVertical().m_175362_(this.getDirection().m_122434_());
    }

    public T linkPort() {
        return (T)((BlockLinkPort)Objects.requireNonNull(this.linkPort));
    }

    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        if (this.f_58857_ == null) {
            return false;
        }
        if (isPlayerSneaking) {
            tooltip.addAll(CimulinkBlockEntity.makeDetailedToolTip(this.readClientConnectionStatus(), this.f_58857_));
        } else {
            tooltip.addAll(CimulinkBlockEntity.makeToolTip(this.readClientValueStatus(), this.readClientConnectionStatus()));
        }
        return true;
    }

    public static List<Component> makeToolTip(ValueStatus vs, ConnectionStatus cs) {
        if (vs == null || cs == null) {
            return List.of();
        }
        int inSize = Math.min(vs.inputValues.size(), cs.inputs.size());
        int outSize = Math.min(vs.outputValues.size(), cs.outputs.size());
        MutableComponent inTitle = Component.m_237113_((String)"Inputs").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_BLUE));
        MutableComponent outTitle = Component.m_237113_((String)"Outputs").m_130938_(s -> s.m_131140_(ChatFormatting.DARK_RED));
        ArrayList inputComponents = new ArrayList();
        IntStream.range(0, inSize).forEach(i -> inputComponents.add(Component.m_237113_((String)(cs.inputs.get(i) + ": [" + "%.2f".formatted(vs.inputValues.get(i)) + "]"))));
        ArrayList outputComponents = new ArrayList();
        IntStream.range(0, outSize).forEach(i -> outputComponents.add(Component.m_237113_((String)(cs.outputs.get(i) + ": [" + "%.2f".formatted(vs.outputValues.get(i)) + "]"))));
        ArrayList<Component> result = new ArrayList<Component>();
        result.add((Component)Component.m_237113_((String)"    Values:").m_130940_(ChatFormatting.GOLD));
        result.add((Component)inTitle);
        result.addAll(inputComponents);
        result.add((Component)outTitle);
        result.addAll(outputComponents);
        return result;
    }

    public static List<Component> makeDetailedToolTip(ConnectionStatus cs, Level world) {
        if (cs == null) {
            return List.of();
        }
        MutableComponent in = Component.m_237113_((String)"in:").m_130938_(s -> s.m_131140_(ChatFormatting.BLUE).m_131136_(Boolean.valueOf(true)));
        ArrayList inputComponents = new ArrayList();
        cs.inputPorts.forEach((inName, outBp) -> inputComponents.add(Component.m_237113_((String)("  " + inName + " <-")).m_130938_(s -> s.m_131140_(ChatFormatting.BLUE)).m_7220_((Component)Component.m_237113_((String)("[" + ConnectionStatus.mapToName(outBp.pos().pos(), world) + ":" + outBp.portName() + "]")).m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA).m_131162_(Boolean.valueOf(true))))));
        MutableComponent out = Component.m_237113_((String)"out: ").m_130938_(s -> s.m_131140_(ChatFormatting.RED).m_131136_(Boolean.valueOf(true)));
        ArrayList outputComponents = new ArrayList();
        cs.outputPorts.forEach((outName, inBps) -> {
            outputComponents.add(Component.m_237113_((String)("  " + outName + "->")).m_130938_(s -> s.m_131140_(ChatFormatting.RED)));
            inBps.forEach(inBp -> outputComponents.add(Component.m_237113_((String)("    [" + ConnectionStatus.mapToName(inBp.pos().pos(), world) + ":" + inBp.portName() + "]")).m_130938_(s -> s.m_131140_(ChatFormatting.DARK_AQUA).m_131162_(Boolean.valueOf(true)))));
        });
        ArrayList<Component> result = new ArrayList<Component>();
        result.add((Component)Component.m_237113_((String)"    Connection Status").m_130940_(ChatFormatting.GOLD));
        result.add((Component)in);
        result.addAll(inputComponents);
        result.add((Component)out);
        result.addAll(outputComponents);
        return result;
    }
}

