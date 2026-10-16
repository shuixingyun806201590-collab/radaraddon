package com.yourname.radaraddon.munition.stress;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.munition.runtime.MunitionRecord;
import com.yourname.radaraddon.munition.runtime.MunitionSavedData;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reads SavedData only. ServerStoppingEvent on Forge 47.2.0 runs after the tick loop and before saveAllChunks.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MunitionSaveCheckEvents {
    private static final Logger LOGGER = LogManager.getLogger("radaraddon/munition-stress");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneId.systemDefault());
    private static boolean armed;
    private static String lastLine;

    private MunitionSaveCheckEvents() {}

    public static void arm() {
        armed = true;
    }

    public static String lastLine() {
        return lastLine;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("savecheck")
                .executes(c -> {
                    arm();
                    c.getSource().sendSuccess(() -> Component.literal("现在保存并退出，再进同一个存档"), false);
                    return 1;
                })
                .then(Commands.literal("result").executes(c -> {
                    String line = lastLine();
                    if (line == null) {
                        c.getSource().sendFailure(Component.literal("没有"));
                        return 0;
                    }
                    c.getSource().sendSuccess(() -> Component.literal(line), false);
                    return 1;
                }));
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        if (!armed) return;
        MinecraftServer server = event.getServer();
        List<MunitionSaveRow> rows = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
            rows.addAll(rowsOf(level));
        }
        try {
            Path file = file(server, "before.csv");
            Files.createDirectories(file.getParent());
            Files.writeString(file, MunitionSaveCheck.toCsv(rows), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            LOGGER.error("savecheck before write failed", failure);
            lastLine = "MUNSAVE error=" + failure.getClass().getSimpleName();
        }
        armed = false;
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        Path before = file(server, "before.csv");
        if (!Files.isRegularFile(before)) return;
        List<MunitionSaveRow> afterRows = new ArrayList<>();
        int quarantine = 0;
        for (ServerLevel level : server.getAllLevels()) {
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
            afterRows.addAll(rowsOf(level));
            quarantine += MunitionSavedData.get(level).unread.size();
        }
        try {
            List<MunitionSaveRow> beforeRows = MunitionSaveCheck.fromCsv(Files.readString(before, StandardCharsets.UTF_8));
            String line = MunitionSaveCheck.compare(beforeRows, afterRows).line(quarantine);
            Path after = file(server, "after.csv");
            Path result = file(server, "result.txt");
            Files.createDirectories(after.getParent());
            Files.writeString(after, MunitionSaveCheck.toCsv(afterRows), StandardCharsets.UTF_8);
            Files.writeString(result, line + "\n", StandardCharsets.UTF_8);
            lastLine = line;
            LOGGER.info(line);
            String stamp = STAMP.format(Instant.now());
            Path archived = before.resolveSibling(stem(before) + "-" + stamp + ".csv");
            if (Files.exists(archived)) archived = before.resolveSibling(stem(before) + "-" + System.currentTimeMillis() + ".csv");
            try {
                Files.move(before, archived, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(before, archived, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception failure) {
            LOGGER.error("savecheck compare failed", failure);
            lastLine = "MUNSAVE error=" + failure.getClass().getSimpleName();
            retireBad(before);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        armed = false;
        lastLine = null;
    }

    private static List<MunitionSaveRow> rowsOf(ServerLevel level) {
        String dim = level.dimension().location().toString();
        List<MunitionSaveRow> rows = new ArrayList<>();
        MunitionSavedData data = MunitionSavedData.get(level);
        for (MunitionRecord record : data.records.values()) {
            if (record.terminated) continue;
            rows.add(new MunitionSaveRow(dim, record.id, record.kind, record.generation,
                    record.state.positionX, record.state.positionY, record.state.positionZ,
                    record.state.velocityX, record.state.velocityY, record.state.velocityZ,
                    record.state.elapsedSeconds, record.state.fuelMassKg,
                    record.dudTicks, record.pendingImpact));
        }
        return rows;
    }

    private static Path file(MinecraftServer server, String suffix) {
        Path dir = server.getServerDirectory().toPath().resolve("logs").resolve("radar_munition");
        return dir.resolve("savecheck-" + worldFolder(server) + "-" + suffix);
    }

    private static String worldFolder(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT);
        if (root == null) return "world";
        Path name = root.toAbsolutePath().normalize().getFileName();
        String raw = name == null ? "world" : name.toString();
        if (raw.isBlank() || ".".equals(raw) || "..".equals(raw)) raw = "world";
        return raw.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static void retireBad(Path before) {
        try {
            if (before == null || !Files.isRegularFile(before)) return;
            String stamp = STAMP.format(Instant.now());
            Path bad = before.resolveSibling(stem(before) + "-bad-" + stamp + ".csv");
            if (Files.exists(bad)) {
                bad = before.resolveSibling(stem(before) + "-bad-" + System.currentTimeMillis() + ".csv");
            }
            try {
                Files.move(before, bad, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(before, bad, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception moveFail) {
            LOGGER.error("savecheck bad-file rename failed", moveFail);
        }
    }

    private static String stem(Path before) {
        String name = before.getFileName().toString();
        return name.endsWith(".csv") ? name.substring(0, name.length() - 4) : name;
    }
}
