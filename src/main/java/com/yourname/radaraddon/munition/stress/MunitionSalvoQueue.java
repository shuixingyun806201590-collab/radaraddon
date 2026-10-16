package com.yourname.radaraddon.munition.stress;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.munition.runtime.MunitionDefinition;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** At most 25 spawns per level tick. Queues and failure counts clear on unload and server stop. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MunitionSalvoQueue {
    public static final int PER_TICK = 25;
    private static final Logger LOGGER = LogManager.getLogger("radaraddon/munition-stress");
    private static final Map<ResourceKey<Level>, Deque<MunitionSalvoPending>> QUEUES = new HashMap<>();
    private static final Map<ResourceKey<Level>, Integer> FAILED = new HashMap<>();

    private MunitionSalvoQueue() {}

    public static int queued(ResourceKey<Level> dimension) {
        Deque<MunitionSalvoPending> queue = QUEUES.get(dimension);
        return queue == null ? 0 : queue.size();
    }

    public static int failed(ResourceKey<Level> dimension) {
        Integer n = FAILED.get(dimension);
        return n == null ? 0 : n;
    }

    public static void resetFailed(ServerLevel level) {
        if (level != null) FAILED.remove(level.dimension());
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("salvo")
                .then(Commands.literal("mix").then(countArgument(true)))
                .then(Commands.argument("kind", IntegerArgumentType.integer(0, 5))
                        .then(countArgument(false)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> countArgument(boolean mix) {
        return Commands.argument("count", IntegerArgumentType.integer(1, 500))
                .executes(c -> fire(c, mix, 4, 60, 1001L))
                .then(Commands.argument("spread", DoubleArgumentType.doubleArg(0, 64))
                        .executes(c -> fire(c, mix, DoubleArgumentType.getDouble(c, "spread"), 60, 1001L))
                        .then(Commands.argument("speed", DoubleArgumentType.doubleArg(0, 400))
                                .executes(c -> fire(c, mix, DoubleArgumentType.getDouble(c, "spread"),
                                        DoubleArgumentType.getDouble(c, "speed"), 1001L))
                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                        .executes(c -> fire(c, mix, DoubleArgumentType.getDouble(c, "spread"),
                                                DoubleArgumentType.getDouble(c, "speed"),
                                                LongArgumentType.getLong(c, "seed"))))));
    }

    private static int fire(CommandContext<CommandSourceStack> context, boolean mix, double spread, double speed, long seed) {
        CommandSourceStack source = context.getSource();
        Entity actor = source.getEntity();
        if (!(actor instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("执行者不是玩家"));
            return 0;
        }
        int kind = mix ? 0 : IntegerArgumentType.getInteger(context, "kind");
        if (!mix && kind == 5) {
            source.sendFailure(Component.literal("组装导弹需要装配快照，本入口不支持"));
            return 0;
        }
        ServerLevel level = source.getLevel();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !MunitionRuntime.get(level).enabled()) {
            source.sendFailure(Component.literal("本维度弹药原型未开启，先执行 /radar_munition prototype_on"));
            return 0;
        }
        Deque<MunitionSalvoPending> existing = QUEUES.get(level.dimension());
        if (existing != null && !existing.isEmpty()) {
            source.sendFailure(Component.literal("本维度已有未发完的齐射"));
            return 0;
        }
        int count = IntegerArgumentType.getInteger(context, "count");
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        int[] kinds = mix ? new int[] {0, 1, 2, 3, 4} : new int[] {kind};
        List<MunitionSalvoShot> shots = MunitionSalvoPlan.plan(
                eye.x, eye.y, eye.z, look.x, look.y, look.z, kinds, count, spread, speed, seed);
        ArrayDeque<MunitionSalvoPending> queue = new ArrayDeque<>(shots.size());
        UUID owner = player.getUUID();
        for (MunitionSalvoShot shot : shots) queue.add(new MunitionSalvoPending(shot, owner));
        QUEUES.put(level.dimension(), queue);
        FAILED.remove(level.dimension());
        String line = String.format(Locale.ROOT,
                "MUNSALVO kind=%s count=%d spread=%s speed=%s seed=%d origin=%s,%s,%s look=%s,%s,%s perTick=%d",
                mix ? "mix" : Integer.toString(kind), count, Double.toString(spread), Double.toString(speed), seed,
                Double.toString(eye.x), Double.toString(eye.y), Double.toString(eye.z),
                Double.toString(look.x), Double.toString(look.y), Double.toString(look.z), PER_TICK);
        LOGGER.info(line);
        source.sendSuccess(() -> Component.literal(line), true);
        return 1;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        Deque<MunitionSalvoPending> queue = QUEUES.get(level.dimension());
        if (queue == null || queue.isEmpty()) return;
        int spawned = 0;
        while (spawned < PER_TICK && !queue.isEmpty()) {
            MunitionSalvoPending pending = queue.pollFirst();
            spawned++;
            try {
                spawn(level, pending);
            } catch (Exception failure) {
                LOGGER.warn("munition salvo spawn failed kind=" + pending.shot.kind(), failure);
                FAILED.merge(level.dimension(), 1, Integer::sum);
            }
        }
        if (queue.isEmpty()) QUEUES.remove(level.dimension());
    }

    private static void spawn(ServerLevel level, MunitionSalvoPending pending) {
        MunitionSalvoShot shot = pending.shot;
        MunitionDefinition definition = MunitionTypes.CATALOG.requireKind(shot.kind());
        Entity entity = definition.create(level);
        double vx = shot.vx(), vy = shot.vy(), vz = shot.vz();
        float yRot = (float) Math.toDegrees(Math.atan2(vx, vz));
        float xRot = (float) Math.toDegrees(Math.atan2(vy, Math.hypot(vx, vz)));
        entity.moveTo(shot.x(), shot.y(), shot.z(), yRot, xRot);
        entity.setDeltaMovement(vx / 20.0, vy / 20.0, vz / 20.0);
        entity.setYRot(yRot);
        entity.setXRot(xRot);
        if (entity instanceof Projectile projectile) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(pending.owner);
            if (owner != null) projectile.setOwner(owner);
        }
        if (!level.addFreshEntity(entity)) throw new IllegalStateException("addFreshEntity rejected kind=" + shot.kind());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            QUEUES.remove(level.dimension());
            FAILED.remove(level.dimension());
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        QUEUES.clear();
        FAILED.clear();
    }
}
