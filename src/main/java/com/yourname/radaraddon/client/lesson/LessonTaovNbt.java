package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.blueprint.CopycatMaterialNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 从 TAOV {@code ai_schematics/*.nbt} 抽出方块格子，供思索 3D 用。
 * 不走 FakeLevel，不依赖 taov_core 类。
 */
public final class LessonTaovNbt {

    private LessonTaovNbt() {}

    public static List<LessonCell> loadCached(String fileName, int maxBlocks) {
        return load(fileName, maxBlocks);
    }

    public static List<LessonCell> load(String fileName, int maxBlocks) {
        CompoundTag root = readRoot(fileName);
        if (root == null || !root.contains("schematicsContent")) return List.of();
        CompoundTag content = root.getCompound("schematicsContent");
        CompoundTag palTag = content.getCompound("offset_palette");
        CompoundTag dataTag = content.getCompound("block_data");
        CompoundTag beRoot = content.getCompound("saved_be_tags");
        if (palTag.isEmpty() || dataTag.isEmpty()) return List.of();

        int palCap = 4;
        for (String key : palTag.getAllKeys()) {
            if ("size".equals(key)) continue;
            try {
                palCap = Math.max(palCap, Integer.parseInt(key) + 1);
            } catch (NumberFormatException ignored) {
            }
        }
        BlockState[] palette = new BlockState[palCap];
        for (String key : palTag.getAllKeys()) {
            if ("size".equals(key)) continue;
            int id;
            try {
                id = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                continue;
            }
            if (id < 0 || id >= palCap) continue;
            CompoundTag st = palTag.getCompound(key);
            BlockState parsed = Blocks.AIR.defaultBlockState();
            try {
                parsed = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), st);
            } catch (Throwable ignored) {
            }
            if (parsed == null || parsed.isAir()) {
                parsed = Blocks.IRON_BLOCK.defaultBlockState();
            }
            palette[id] = parsed;
        }

        List<LessonCell> raw = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (String key : dataTag.getAllKeys()) {
            if ("size".equals(key)) continue;
            CompoundTag b = dataTag.getCompound(key);
            if (b.isEmpty()) continue;
            int pid = b.getInt("paletteId");
            if (pid < 0 || pid >= palette.length || palette[pid] == null || palette[pid].isAir()) continue;
            BlockPos pos = BlockPos.of(b.getLong("pos"));
            Map<String, BlockState> mats = Collections.emptyMap();
            int extra = b.contains("extraDataId") ? b.getInt("extraDataId") : -1;
            if (extra >= 0 && beRoot != null && !beRoot.isEmpty()) {
                CompoundTag be = beRoot.getCompound("element_" + extra);
                if (be.isEmpty()) be = beRoot.getCompound(Integer.toString(extra));
                if (!be.isEmpty()) {
                    mats = CopycatMaterialNbt.parse(be);
                }
            }
            raw.add(new LessonCell(pos.getX(), pos.getY(), pos.getZ(), palette[pid], mats));
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
        }
        if (raw.isEmpty()) return List.of();

        int cap = Math.max(80, maxBlocks);
        int stride = raw.size() <= cap ? 1 : (raw.size() + cap - 1) / cap;
        List<LessonCell> out = new ArrayList<>(Math.min(raw.size(), cap));
        for (int i = 0; i < raw.size(); i++) {
            if (stride > 1 && (i % stride) != 0) continue;
            LessonCell c = raw.get(i);
            out.add(new LessonCell(c.x - minX, c.y - minY, c.z - minZ, c.state, c.materials));
        }
        return out;
    }

    private static CompoundTag readRoot(String fileName) {
        File file = find(fileName);
        if (file != null) {
            try (FileInputStream in = new FileInputStream(file)) {
                return NbtIo.readCompressed(in);
            } catch (Exception ignored) {
            }
        }
        // 课程预览图，再退到 jar 内置 AI 蓝图（玩家不必在 ai_schematics 放文件也能预览）
        if (fileName.indexOf('/') >= 0 || fileName.indexOf('\\') >= 0 || fileName.contains("..")) return null;
        for (String res : new String[]{"/assets/radaraddon/lesson/ai/" + fileName, "/data/radaraddon/ai_schematics/" + fileName}) {
            try (InputStream in = LessonTaovNbt.class.getResourceAsStream(res)) {
                if (in != null) return NbtIo.readCompressed(in);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public static File find(String fileName) {
        if (fileName == null || fileName.isBlank()) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameDirectory == null) return null;
        File game = mc.gameDirectory;
        File[] first = {
                new File(game, "ai_schematics/" + fileName),
                new File(game, fileName)
        };
        for (File f : first) {
            if (f.isFile() && f.length() > 64) return f;
        }
        File parent = game.getParentFile();
        if (parent == null) return null;
        File sea = new File(parent, "TAOV2 Sea Power/ai_schematics/" + fileName);
        if (sea.isFile()) return sea;
        File[] kids = parent.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (!k.isDirectory()) continue;
            File f = new File(k, "ai_schematics/" + fileName);
            if (f.isFile() && f.length() > 64) return f;
        }
        return null;
    }
}
