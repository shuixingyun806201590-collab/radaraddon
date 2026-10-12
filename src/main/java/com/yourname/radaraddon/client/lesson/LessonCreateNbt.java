package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.blueprint.CopycatMaterialNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 读 Create「原理图和羽毛笔」导出的原版结构 NBT（{@code schematics/*.nbt}）。
 * 不走 FakeLevel，不依赖 Create 类。必须顶层类。
 */
public final class LessonCreateNbt {

    private LessonCreateNbt() {}

    public static List<LessonCell> loadNamed(String name) {
        if (name == null || name.isBlank()) return List.of();
        String fileName = name.endsWith(".nbt") ? name : name + ".nbt";
        File file = find(fileName);
        if (file != null) {
            List<LessonCell> disk = parse(readFile(file));
            if (!disk.isEmpty()) return disk;
        }
        return parse(readResource(fileName));
    }

    public static File find(String fileName) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameDirectory == null) return null;
        File game = mc.gameDirectory;
        File[] first = {
                new File(game, "schematics/" + fileName),
                new File(game, "schematics/uploaded/" + fileName),
                new File(game, "lesson_schematics/" + fileName)
        };
        for (File f : first) {
            if (f.isFile() && f.length() > 32) return f;
        }
        File parent = game.getParentFile();
        if (parent == null) return null;
        File[] kids = parent.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (!k.isDirectory()) continue;
            File f = new File(k, "schematics/" + fileName);
            if (f.isFile() && f.length() > 32) return f;
        }
        return null;
    }

    private static CompoundTag readFile(File file) {
        try {
            byte[] all = Files.readAllBytes(file.toPath());
            return decode(all);
        } catch (Exception e) {
            return null;
        }
    }

    private static CompoundTag readResource(String fileName) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        try {
            ResourceLocation id = new ResourceLocation("radaraddon", "lesson/" + fileName);
            Optional<Resource> res = mc.getResourceManager().getResource(id);
            if (res.isEmpty()) return null;
            try (InputStream in = res.get().open()) {
                return decode(in.readAllBytes());
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static CompoundTag decode(byte[] all) {
        if (all == null || all.length < 8) return null;
        try {
            return NbtIo.readCompressed(new ByteArrayInputStream(all));
        } catch (Exception ignored) {
        }
        try {
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(all)));
        } catch (Exception e) {
            return null;
        }
    }

    public static List<LessonCell> parse(CompoundTag root) {
        if (root == null || root.isEmpty()) return List.of();
        if (root.contains("schematicsContent", Tag.TAG_COMPOUND)) {
            return List.of();
        }
        ListTag palList = root.getList("palette", Tag.TAG_COMPOUND);
        if (palList.isEmpty() && root.contains("palettes", Tag.TAG_LIST)) {
            ListTag pals = root.getList("palettes", Tag.TAG_LIST);
            if (!pals.isEmpty() && pals.get(0) instanceof ListTag inner) {
                palList = inner;
            }
        }
        ListTag blocks = root.getList("blocks", Tag.TAG_COMPOUND);
        if (blocks.isEmpty()) return List.of();

        BlockState[] palette = new BlockState[Math.max(1, palList.size())];
        for (int i = 0; i < palList.size(); i++) {
            BlockState parsed = Blocks.AIR.defaultBlockState();
            try {
                parsed = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palList.getCompound(i));
            } catch (Throwable ignored) {
            }
            palette[i] = parsed == null ? Blocks.AIR.defaultBlockState() : parsed;
        }

        List<LessonCell> out = new ArrayList<>(blocks.size());
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            int[] pos = readPos(b);
            if (pos == null) continue;
            BlockState st;
            if (b.contains("state", Tag.TAG_COMPOUND)) {
                st = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), b.getCompound("state"));
            } else {
                int idx = b.getInt("state");
                st = idx >= 0 && idx < palette.length ? palette[idx] : Blocks.AIR.defaultBlockState();
            }
            if (st == null || st.isAir()) continue;
            CompoundTag be = b.contains("nbt", Tag.TAG_COMPOUND) ? b.getCompound("nbt") : null;
            Map<String, BlockState> mats = be == null ? Collections.emptyMap() : CopycatMaterialNbt.parse(be);
            out.add(new LessonCell(pos[0], pos[1], pos[2], st, mats));
            minX = Math.min(minX, pos[0]);
            minY = Math.min(minY, pos[1]);
            minZ = Math.min(minZ, pos[2]);
        }
        if (out.isEmpty() || minX == Integer.MAX_VALUE) return List.of();
        List<LessonCell> norm = new ArrayList<>(out.size());
        for (LessonCell c : out) {
            norm.add(new LessonCell(c.x - minX, c.y - minY, c.z - minZ, c.state, c.materials));
        }
        return norm;
    }

    private static int[] readPos(CompoundTag b) {
        if (b.contains("pos", Tag.TAG_INT_ARRAY)) {
            int[] a = b.getIntArray("pos");
            if (a.length >= 3) return a;
        }
        if (b.contains("pos", Tag.TAG_LIST)) {
            ListTag p = b.getList("pos", Tag.TAG_INT);
            if (p.size() >= 3) return new int[]{p.getInt(0), p.getInt(1), p.getInt(2)};
        }
        if (b.contains("x") && b.contains("y") && b.contains("z")) {
            return new int[]{b.getInt("x"), b.getInt("y"), b.getInt("z")};
        }
        return null;
    }
}
