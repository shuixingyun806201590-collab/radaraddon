/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.cache.CacheBuilder
 *  com.google.common.cache.CacheLoader
 *  com.google.common.cache.LoadingCache
 *  com.google.common.util.concurrent.ListenableFuture
 *  com.google.common.util.concurrent.ListenableFutureTask
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.core.Vec3i
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.core.particles.ParticleTypes
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.sounds.SoundEvents
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3dc
 *  org.luaj.vm2.LuaError
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.foundation.cimulink.game.port;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListenableFutureTask;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.compact.vmod.version.VSchematicCompactCimulinkV1;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkBus;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.SignalGenerator;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.debug.Debug;
import com.verr1.controlcraft.foundation.cimulink.game.debug.TestEnvBlockLinkWorld;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.EncloseLoopException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.port.CimulinkProfiler;
import com.verr1.controlcraft.foundation.cimulink.game.port.ILinkableBlock;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.DebugUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.controlcraft.utils.VSAccessUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaError;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public abstract class BlockLinkPort {
    public static boolean RUN_AT_PHYSICS_THREAD = false;
    public static boolean DEBUG_STEPPING_MODE = false;
    public static final Set<WorldBlockPos> ALL_BLP = ConcurrentHashMap.newKeySet();
    public static final CimulinkProfiler PROFILER = new CimulinkProfiler();
    private static final LoadingCache<WorldBlockPos, Optional<BlockLinkPort>> CACHE = CacheBuilder.newBuilder().maximumSize(1024L).refreshAfterWrite(2L, TimeUnit.SECONDS).expireAfterAccess(4L, TimeUnit.SECONDS).build((CacheLoader)new CacheLoader<WorldBlockPos, Optional<BlockLinkPort>>(){

        @NotNull
        public ListenableFuture<Optional<BlockLinkPort>> reload(@NotNull WorldBlockPos key, @NotNull Optional<BlockLinkPort> oldValue) {
            ListenableFutureTask task = ListenableFutureTask.create(() -> this.load(key));
            ControlCraftServer.getMainThreadExecutor().execute((Runnable)task);
            return task;
        }

        @NotNull
        public Optional<BlockLinkPort> load(@NotNull WorldBlockPos pos) {
            return BlockEntityGetter.INSTANCE.getBlockEntityAt(pos.globalPos(), ILinkableBlock.class).map(ILinkableBlock::linkPort);
        }
    });
    public static final Serializer<Map<BlockPos, String>> POS_NAME_MAP = SerializeUtils.ofMap(SerializeUtils.BLOCK_POS, SerializeUtils.STRING);
    public static final Serializer<Map<String, BlockPort>> BACKWARD = SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.BLOCK_PORT);
    public static final Serializer<Map<String, Set<BlockPort>>> FORWARD = SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.ofSet(SerializeUtils.BLOCK_PORT));
    private static final Set<BlockPort> EMPTY = new HashSet<BlockPort>();
    private final HashMap<String, Set<BlockPort>> forwardLinks = new HashMap();
    private final HashMap<String, BlockPort> backwardLinks = new HashMap();
    private final Map<String, Set<BlockPort>> forwardView = Collections.unmodifiableMap(this.forwardLinks);
    private final Map<String, BlockPort> backwardView = Collections.unmodifiableMap(this.backwardLinks);
    private WorldBlockPos worldPosition;
    private NamedComponent realTimeComponent;
    private boolean initialized = false;

    public static Optional<BlockLinkPort> get(@NotNull WorldBlockPos pos) {
        Optional cachedValue = (Optional)CACHE.getIfPresent((Object)pos);
        if (cachedValue != null) {
            return cachedValue;
        }
        ControlCraftServer.INSTANCE.execute(() -> {
            try {
                CACHE.get((Object)pos);
            }
            catch (Exception e) {
                DebugUtils.stackTrace(e);
            }
        });
        return Optional.empty();
    }

    private static boolean onMainThread() {
        return ControlCraftServer.onMainThread();
    }

    public static Optional<CimulinkBlockEntity<?>> ofBlockEntity(WorldBlockPos pos) {
        return BlockEntityGetter.get().getBlockEntityAt(pos, CimulinkBlockEntity.class).map(be -> be);
    }

    public static Optional<BlockLinkPort> of(WorldBlockPos pos) {
        if (Debug.TEST_ENVIRONMENT) {
            return BlockLinkPort.ofDebug(pos);
        }
        if (BlockLinkPort.onMainThread()) {
            BlockLinkPort.ofCache(pos);
            return BlockLinkPort.ofActual(pos);
        }
        return BlockLinkPort.ofCache(pos);
    }

    private static Optional<BlockLinkPort> ofDebug(WorldBlockPos pos) {
        return TestEnvBlockLinkWorld.get(pos);
    }

    private static Optional<BlockLinkPort> ofActual(WorldBlockPos pos) {
        return BlockEntityGetter.get().getBlockEntityAt(pos, ILinkableBlock.class).map(ILinkableBlock::linkPort);
    }

    private static Optional<BlockLinkPort> ofCache(WorldBlockPos pos) {
        try {
            return BlockLinkPort.get(pos);
        }
        catch (Exception e) {
            ControlCraft.LOGGER.error("Error loading BlockLinkPort at {}: {}", (Object)pos, (Object)e.getMessage());
            return Optional.empty();
        }
    }

    protected BlockLinkPort(NamedComponent initial) {
        this.realTimeComponent = initial;
    }

    public void setWorldBlockPos(WorldBlockPos portPos) {
        if (this.worldPosition != null) {
            return;
        }
        this.worldPosition = portPos;
        BlockLinkPort.add(portPos);
    }

    protected void schedulePortRefresh() {
        ControlCraftServer.SERVER_EXECUTOR.executeIfAbsent((Object)this.pos(), () -> BlockLinkPort.ofBlockEntity(this.pos()).ifPresent(cbe -> {
            cbe.sendPortConnectUpdate();
            cbe.m_6596_();
        }));
    }

    public String name() {
        return this.realTimeComponent.name();
    }

    public void setName(String name) {
        try {
            this.realTimeComponent.withName(name);
        }
        catch (IllegalArgumentException illegalArgumentException) {
            // empty catch block
        }
    }

    public static void propagateOutput(PropagateContext watcher, BlockLinkPort blp) {
        blp.changedOutput().forEach(changedOutput -> {
            double value = blp.retrieveOutput((Integer)changedOutput);
            String changedOutputName = blp.outputsNames().get((int)changedOutput);
            blp.forwardLinks().getOrDefault(changedOutputName, EMPTY).stream().collect(Collectors.groupingBy(BlockPort::pos, HashMap::new, Collectors.mapping(BlockPort::portName, Collectors.toList()))).forEach((worldBlockPos, portNames) -> BlockLinkPort.of(worldBlockPos).filter(BlockLinkPort::isInitialized).ifPresent(nextBlp -> {
                try {
                    portNames.forEach(n -> nextBlp.input((String)n, value));
                    if (nextBlp.isCombinational()) {
                        BlockLinkPort.propagateCombinational(watcher.visit(blp.pos()), nextBlp);
                    }
                }
                catch (IllegalArgumentException e) {
                    ControlCraft.LOGGER.error("Error during propagation when trying propagate to:{}, exception: {}", nextBlp, (Object)e);
                }
                catch (EncloseLoopException e) {
                    ControlCraft.LOGGER.error("Enclosed loop detected: ", (Throwable)e);
                    BlockEntityGetter.playerAround(blp.pos(), 5.0).forEach(s -> s.m_213846_((Component)Component.m_237113_((String)"Enclosed Loop Detected, A loop must contain at least one temporal circuit (shifter, ff etc)")));
                    blp.removeAllLinks();
                }
            }));
        });
    }

    public String toString() {
        return "[" + this.pos().pos().m_123344_() + "| " + this.name() + "]";
    }

    public static void propagateInput(BlockLinkPort blp) {
        blp.onInputChange(blp.changedInputName().toArray(new String[0]));
    }

    public static void propagateCombinational(PropagateContext watcher, BlockLinkPort blp) {
        if (!blp.isInitialized()) {
            return;
        }
        BlockLinkPort.propagateInput(blp);
        BlockLinkPort.propagateOutput(watcher, blp);
    }

    public static void propagateGlobalInput() {
        ALL_BLP.forEach(wbp -> BlockLinkPort.of(wbp).filter(BlockLinkPort::isInitialized).ifPresent(blp -> BlockLinkPort.propagateCombinational(new PropagateContext(), blp)));
    }

    private static String sanitizeLuaError(String message, String code) {
        return LuaUtils.sanitizeLuaError(message);
    }

    private static String getSuspectedLuaCode(BlockLinkPort raw) {
        NamedComponent namedComponent = raw.__raw();
        if (namedComponent instanceof Luacuit) {
            Luacuit lc = (Luacuit)namedComponent;
            return lc.script().code();
        }
        return null;
    }

    private static void alarmPlayers(Vec3 position) {
        MinecraftUtils.spawnParticleAt(position, (ParticleOptions)ParticleTypes.f_123813_);
        MinecraftUtils.playSoundAt(position, SoundEvents.f_11913_, 10.0f, 10.0f);
    }

    private static void tellNearby(Level level, Vec3 position, String message) {
        Vec3 actualPosition = position;
        Ship s = VSGameUtilsKt.getShipManagingPos((Level)level, (Position)position);
        if (s != null) {
            actualPosition = ValkyrienSkies.toMinecraft((Vector3dc)s.getShipToWorld().transformPosition(ValkyrienSkies.toJOML(position)));
        }
        MinecraftUtils.broadcastMessage(message, actualPosition, 32.0);
    }

    public static void propagateTemporal() {
        ALL_BLP.stream().map(BlockLinkPort::of).forEach(blpOpt -> blpOpt.ifPresent(blp -> {
            try {
                PROFILER.track(blp.pos());
                blp.onPositiveEdge();
                PROFILER.untrack();
            }
            catch (LuaError le) {
                ServerLevel world = blp.pos().level(ControlCraftServer.INSTANCE);
                Vec3 position = Vec3.m_82512_((Vec3i)blp.pos().pos());
                String sus = BlockLinkPort.getSuspectedLuaCode(blp);
                String sanitized = BlockLinkPort.sanitizeLuaError(le.getMessage(), sus);
                ControlCraft.LOGGER.error("Lua Execution Exception at {}: {}, sus code: {}", new Object[]{blp.pos(), sanitized, sus});
                BlockLinkPort.tellNearby((Level)world, position, sanitized);
                BlockLinkPort.alarmPlayers(position);
            }
            catch (LuaOvertimeException loe) {
                ServerLevel world = blp.pos().level(ControlCraftServer.INSTANCE);
                Vec3 position = Vec3.m_82512_((Vec3i)blp.pos().pos());
                String sus = BlockLinkPort.getSuspectedLuaCode(blp);
                String sanitized = BlockLinkPort.sanitizeLuaError(loe.getMessage(), sus);
                ControlCraft.LOGGER.error("Lua Execution Overtime at {}: {}, sus code: {}", new Object[]{blp.pos(), sanitized, sus});
                BlockLinkPort.tellNearby((Level)world, position, sanitized);
                BlockLinkPort.alarmPlayers(position);
            }
            catch (RuntimeException re) {
                DebugUtils.printStackTrace();
                ControlCraft.LOGGER.error("Unexpected Exception during temporal propagation at {}: {}", (Object)blp.pos(), (Object)re.getMessage());
            }
        }));
        VSAccessUtils.getAllShips().stream().map(CimulinkBus::get).filter(Objects::nonNull).forEach(CimulinkBus::onPositiveEdge);
        ALL_BLP.forEach(wbp -> BlockLinkPort.of(wbp).filter(BlockLinkPort::isInitialized).ifPresent(blp -> BlockLinkPort.propagateCombinational(new PropagateContext(), blp)));
    }

    public boolean anyOutputChanged() {
        return this.realTimeComponent.anyOutputChanged();
    }

    public boolean anyInputChanged() {
        return this.realTimeComponent.anyInputChanged();
    }

    public static void remove(WorldBlockPos pos) {
        ALL_BLP.remove(pos);
    }

    public static void add(WorldBlockPos pos) {
        ALL_BLP.add(pos);
    }

    public static void validate() {
        List<WorldBlockPos> toRemove = ALL_BLP.stream().filter(wbp -> BlockLinkPort.of(wbp).isEmpty()).toList();
        toRemove.forEach(BlockLinkPort::remove);
        ALL_BLP.forEach(wbp -> BlockLinkPort.of(wbp).ifPresent(BlockLinkPort::removeInvalid));
    }

    public boolean isCombinational() {
        return !(this.__raw() instanceof Temporal);
    }

    public boolean isNotSignal() {
        return !(this.__raw() instanceof SignalGenerator);
    }

    public static void postMainTick() {
        if (RUN_AT_PHYSICS_THREAD) {
            return;
        }
        if (DEBUG_STEPPING_MODE) {
            return;
        }
        BlockLinkPort.propagateTemporal();
    }

    public static void preMainTick() {
        if (RUN_AT_PHYSICS_THREAD) {
            return;
        }
        if (DEBUG_STEPPING_MODE) {
            return;
        }
        BlockLinkPort.propagateGlobalInput();
    }

    public static void prePhysicsTick() {
        if (!RUN_AT_PHYSICS_THREAD) {
            return;
        }
        try {
            BlockLinkPort.propagateGlobalInput();
            BlockLinkPort.propagateTemporal();
        }
        catch (Exception e) {
            ControlCraft.LOGGER.error("Error during physics tick propagation: {}", (Object)e.getMessage());
        }
    }

    public boolean isInitialized() {
        return this.initialized;
    }

    public void setInitialized() {
        this.initialized = true;
    }

    public int n() {
        return this.realTimeComponent.n();
    }

    public int m() {
        return this.realTimeComponent.m();
    }

    public void reset() {
        this.realTimeComponent.reset();
    }

    public Map<String, Set<BlockPort>> forwardLinks() {
        return this.forwardView;
    }

    public Map<String, BlockPort> backwardLinks() {
        return this.backwardView;
    }

    public final BlockPort __in(int index) {
        return new BlockPort(this.pos(), this.realTimeComponent.in(index));
    }

    public final BlockPort __out(int index) {
        return new BlockPort(this.pos(), this.realTimeComponent.out(index));
    }

    public final String in(int index) {
        return this.realTimeComponent.in(index);
    }

    public final int in(String name) {
        return this.realTimeComponent.in(name);
    }

    public final String out(int index) {
        return this.realTimeComponent.out(index);
    }

    public final List<String> inputsNames() {
        return this.realTimeComponent.inputs();
    }

    public final List<String> inputsNamesExcludeSignals() {
        return this.realTimeComponent.inputsExcludeSignals();
    }

    public final List<String> outputsNames() {
        return this.realTimeComponent.outputs();
    }

    public final List<Double> inputs() {
        return this.realTimeComponent.peekInput();
    }

    public final List<Double> outputs() {
        return this.realTimeComponent.peekOutput();
    }

    public final Map<String, Integer> nameOutputs() {
        return this.realTimeComponent.namedOutputs();
    }

    public final Map<String, Integer> nameInputs() {
        return this.realTimeComponent.namedInputs();
    }

    public void onPositiveEdge() {
        this.realTimeComponent.onPositiveEdge();
    }

    public List<Integer> changedOutput() {
        return this.realTimeComponent.changedOutput();
    }

    public List<String> changedOutputName() {
        return this.realTimeComponent.changedOutputName();
    }

    protected List<Integer> changedInput() {
        return this.realTimeComponent.changedInput();
    }

    public List<String> changedInputName() {
        return this.realTimeComponent.changedInputName();
    }

    public void input(String inputPortName, double value) {
        this.realTimeComponent.input(inputPortName, value);
    }

    public double output(String outputPortName) {
        return this.realTimeComponent.output(outputPortName);
    }

    public void onInputDisconnection(String inputPortName) {
        this.schedulePortRefresh();
        try {
            this.input(inputPortName, 0.0);
        }
        catch (Exception exception) {
            // empty catch block
        }
    }

    public void onOutputDisconnection(String outputPortName) {
        this.schedulePortRefresh();
    }

    protected void deleteInput(String name) {
        ControlCraft.LOGGER.debug("deleting input: {} at: {}", (Object)name, (Object)this.pos());
        this.backwardLinks.remove(name);
        this.onInputDisconnection(name);
    }

    public void disconnectInput(String inputPortName) {
        if (!this.backwardLinks.containsKey(inputPortName)) {
            return;
        }
        BlockPort linked = this.backwardLinks.get(inputPortName);
        BlockLinkPort.of(linked.pos()).ifPresent(p -> p.deleteOutput(inputPortName, new BlockPort(this.pos(), inputPortName)));
        this.deleteInput(inputPortName);
    }

    public void disconnectOutput(String outputPortName) {
        this.forwardLinks.getOrDefault(outputPortName, EMPTY).forEach(blockPort -> BlockLinkPort.of(blockPort.pos()).ifPresent(p -> p.deleteInput(blockPort.portName())));
        this.deleteOutput(outputPortName);
    }

    public void disconnectOutput(String outputPortName, BlockPort forwardPort) {
        if (!this.forwardLinks.getOrDefault(outputPortName, EMPTY).contains(forwardPort)) {
            return;
        }
        BlockLinkPort.of(forwardPort.pos()).ifPresent(p -> p.deleteInput(forwardPort.portName()));
        this.deleteOutput(outputPortName);
    }

    protected void deleteOutput(String name, BlockPort forwardPort) {
        ControlCraft.LOGGER.debug("deleting output: {} -> {} at: {}", new Object[]{name, forwardPort, this.pos()});
        this.forwardLinks.getOrDefault(name, EMPTY).remove(forwardPort);
        if (this.forwardLinks.getOrDefault(name, EMPTY).isEmpty()) {
            this.forwardLinks.remove(name);
        }
        this.onOutputDisconnection(name);
    }

    public void deleteOutput(String name) {
        ControlCraft.LOGGER.debug("deleting all output: {} at: {}", (Object)name, (Object)this.pos());
        this.forwardLinks.remove(name);
        this.onOutputDisconnection(name);
    }

    public void removeAllLinks() {
        this.inputsNames().forEach(this::disconnectInput);
        this.outputsNames().forEach(this::disconnectOutput);
    }

    public void removeInvalidOutputKey() {
        this.forwardLinks.keySet().stream().filter(k -> !this.outputsNames().contains(k)).toList().forEach(this::deleteOutput);
    }

    public void removeInvalidOutput() {
        this.removeInvalidOutputKey();
        this.forwardLinks.entrySet().stream().flatMap(e -> ((Set)e.getValue()).stream().map(bp -> new Pair((Object)((String)e.getKey()), bp))).filter(e -> {
            boolean test;
            if (!BlockLinkPort.ready(((BlockPort)e.getSecond()).pos())) {
                ControlCraft.LOGGER.debug("block at: {} is not loaded fully, output: {} -> {}, skipping output check", new Object[]{this.pos(), e.getFirst(), e.getSecond()});
                return false;
            }
            String outputName = (String)e.getFirst();
            BlockPort bp = (BlockPort)e.getSecond();
            BlockLinkPort blp = BlockLinkPort.of(bp.pos()).orElse(null);
            if (blp == null) {
                ControlCraft.LOGGER.debug("found null blp at: {} output: {} bp: {}", new Object[]{this.pos(), outputName, bp});
                return true;
            }
            boolean bl = test = !blp.backwardLinks().getOrDefault(bp.portName(), BlockPort.EMPTY).equals(new BlockPort(this.pos(), outputName));
            if (test) {
                ControlCraft.LOGGER.debug("output: {} -> {} is invalid, blp links: {}", new Object[]{new BlockPort(this.pos(), outputName), bp, blp.backwardLinks()});
                return true;
            }
            return false;
        }).toList().forEach(e -> {
            ControlCraft.LOGGER.debug("call delete output from validation: {}", e);
            this.deleteOutput((String)e.getFirst(), (BlockPort)e.getSecond());
        });
    }

    public void removeInvalidInputKey() {
        this.backwardLinks.keySet().stream().filter(k -> !this.inputsNames().contains(k)).toList().forEach(this::deleteInput);
    }

    public void removeInvalidInput() {
        this.removeInvalidInputKey();
        this.backwardLinks.entrySet().stream().filter(e -> {
            boolean test;
            if (!BlockLinkPort.ready(((BlockPort)e.getValue()).pos())) {
                ControlCraft.LOGGER.debug("block at: {} is not loaded fully, skipping input check", (Object)((BlockPort)e.getValue()).pos());
                return false;
            }
            String inputName = (String)e.getKey();
            BlockPort bp = (BlockPort)e.getValue();
            BlockLinkPort blp = BlockLinkPort.of(bp.pos()).orElse(null);
            if (blp == null) {
                ControlCraft.LOGGER.debug("found null blp at: {} input: {} bp: {} when checking {}", new Object[]{bp.pos(), inputName, bp, this.pos()});
                return true;
            }
            boolean bl = test = !blp.forwardLinks().getOrDefault(bp.portName(), EMPTY).contains(new BlockPort(this.pos(), inputName));
            if (test) {
                ControlCraft.LOGGER.debug("input: {} -> {} is invalid, blp links: {}", new Object[]{bp, new BlockPort(this.pos(), inputName), blp.forwardLinks()});
                return true;
            }
            return false;
        }).toList().forEach(e -> {
            ControlCraft.LOGGER.debug("call delete input from validation: {}", e.getKey());
            this.deleteInput((String)e.getKey());
        });
    }

    public static boolean ready(WorldBlockPos wbp) {
        if (!BlockEntityGetter.INSTANCE.isLoaded(wbp)) {
            ControlCraft.LOGGER.debug("ready() call --> state: unloaded at: {}", (Object)wbp);
            return false;
        }
        Optional<CimulinkBlockEntity<?>> oc = BlockLinkPort.ofBlockEntity(wbp);
        if (oc.isPresent()) {
            boolean initialized = oc.get().initialized();
            if (!initialized) {
                ControlCraft.LOGGER.debug("ready() call --> state: uninitialized at: {}", (Object)wbp);
            }
            return initialized;
        }
        return true;
    }

    @NotNull
    public WorldBlockPos pos() {
        if (this.worldPosition == null) {
            return WorldBlockPos.of((Level)ControlCraftServer.OVERWORLD, BlockPos.f_121853_);
        }
        return this.worldPosition;
    }

    public void quit() {
        BlockLinkPort.remove(this.pos());
        this.removeAllLinks();
    }

    public void removeInvalid() {
        if (!this.isInitialized()) {
            return;
        }
        this.removeInvalidInput();
        this.removeInvalidOutput();
    }

    public NamedComponent __raw() {
        return this.realTimeComponent;
    }

    public final void connectTo(String outputPort, WorldBlockPos pos, String inputName) throws IllegalArgumentException {
        ArrayUtils.AssertPresence(this.outputsNames(), outputPort);
        BlockLinkPort blp = BlockLinkPort.of(pos).orElse(null);
        if (blp == null) {
            return;
        }
        blp.connectBy(this.pos(), outputPort, inputName);
        this.schedulePortRefresh();
        this.forwardLinks.computeIfAbsent(outputPort, $ -> new HashSet()).add(new BlockPort(pos, inputName));
    }

    public final void connectBy(WorldBlockPos pos, String outputPort, String inputName) throws IllegalArgumentException {
        ArrayUtils.AssertPresence(this.inputsNamesExcludeSignals(), inputName);
        ArrayUtils.AssertAbsence(this.backwardLinks.keySet(), inputName);
        this.schedulePortRefresh();
        this.backwardLinks.put(inputName, new BlockPort(pos, outputPort));
    }

    public abstract NamedComponent create();

    public final void recreate() {
        String oldName = this.name();
        this.realTimeComponent = this.create();
        this.setName(oldName);
        ControlCraft.LOGGER.debug("calling recreate() at: {}", (Object)this.pos());
        this.removeInvalid();
    }

    public void onInputChange(String ... changedInput) {
        this.realTimeComponent.onInputChange(changedInput);
    }

    public double retrieveOutput(Integer changedOutput) {
        return this.realTimeComponent.retrieveOutput(changedOutput);
    }

    public CompoundTag serializeLinks() {
        return CompoundTagBuilder.create().withCompound("forward", this.serializeForward()).withCompound("backward", this.serializeBackward()).withCompound("name", SerializeUtils.STRING.serialize(this.name())).build();
    }

    public CompoundTag serialize() {
        return this.serializeLinks();
    }

    public void deserialize(CompoundTag tag) {
        this.deserializeLinks(tag);
    }

    public CompoundTag serializeForward() {
        return FORWARD.serialize(this.forwardLinks);
    }

    public void modifyWithOffset(BlockPos offset) {
        this.modifyWithOffset((BlockPos $) -> offset);
    }

    public void modifyWithOffset(Function<BlockPos, BlockPos> offsetComputer) {
        HashMap backwardLinksNew = new HashMap();
        HashMap forwardLinksNew = new HashMap();
        this.backwardLinks.forEach((k, v) -> backwardLinksNew.put(k, v.offset(offsetComputer)));
        this.forwardLinks.forEach((k, vs) -> forwardLinksNew.put(k, vs.stream().map(v -> v.offset(offsetComputer)).collect(Collectors.toSet())));
        this.backwardLinks.clear();
        this.forwardLinks.clear();
        this.backwardLinks.putAll(backwardLinksNew);
        this.forwardLinks.putAll(forwardLinksNew);
    }

    public List<VSchematicCompactCimulinkV1.CenterAndId> collectVModCompact() {
        ArrayList<VSchematicCompactCimulinkV1.CenterAndId> result = new ArrayList<VSchematicCompactCimulinkV1.CenterAndId>();
        this.forwardLinks.values().stream().flatMap(Collection::stream).forEach(bp -> result.add(VSchematicCompactCimulinkV1.CenterAndId.of(bp)));
        this.backwardLinks.values().forEach(bp -> result.add(VSchematicCompactCimulinkV1.CenterAndId.of(bp)));
        return result;
    }

    public static Map<String, Set<BlockPort>> deserializeForward(CompoundTag tag) {
        return FORWARD.deserialize(tag);
    }

    public static Map<String, BlockPort> deserializeBackward(CompoundTag tag) {
        return BACKWARD.deserialize(tag);
    }

    public CompoundTag serializeBackward() {
        return BACKWARD.serialize(this.backwardLinks);
    }

    public void deserializeLinks(CompoundTag tag) {
        this.forwardLinks.clear();
        this.backwardLinks.clear();
        this.forwardLinks.putAll(BlockLinkPort.deserializeForward(tag.m_128469_("forward")));
        this.backwardLinks.putAll(BlockLinkPort.deserializeBackward(tag.m_128469_("backward")));
        this.setName(SerializeUtils.STRING.deserializeOrElse(tag.m_128469_("name"), Optional.of(this.realTimeComponent.getClass().getSimpleName()).filter(s -> !s.isEmpty()).orElse(this.realTimeComponent.getClass().getSuperclass().getSimpleName())));
    }

    public static void onClose() {
        ALL_BLP.clear();
        CACHE.invalidateAll();
        RUN_AT_PHYSICS_THREAD = false;
    }

    public static class PropagateContext {
        private final int MAX_DEPTH = 128;
        private final ArrayList<WorldBlockPos> visited = new ArrayList();
        public int depth = 0;

        public PropagateContext(List<WorldBlockPos> visited, WorldBlockPos newPos) {
            this.visited.addAll(visited);
            this.visited.add(newPos);
        }

        public PropagateContext() {
        }

        public PropagateContext visit(WorldBlockPos pos) {
            this.EncloseLoopDetection(pos);
            this.AssertValidPos(pos);
            return new PropagateContext(this.visited, pos);
        }

        public void AssertValidPos(WorldBlockPos pos) {
            if (pos.equals(WorldBlockPos.NULL)) {
                throw new IllegalArgumentException("Invalid WorldBlockPos When Propagating: " + String.valueOf(pos));
            }
        }

        private String visitedMessage() {
            StringBuilder sb = new StringBuilder();
            this.visited.stream().map(BlockLinkPort::of).forEach(sb::append);
            return sb.toString();
        }

        public void EncloseLoopDetection(WorldBlockPos pos) {
            try {
                ArrayUtils.AssertAbsence(this.visited, pos);
            }
            catch (Exception e) {
                this.visited.add(pos);
                throw new EncloseLoopException("Enclosed Loop Detected: |" + this.visitedMessage());
            }
        }
    }
}

