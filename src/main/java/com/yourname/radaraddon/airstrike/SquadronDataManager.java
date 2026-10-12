package com.yourname.radaraddon.airstrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;

import java.io.File;
import java.nio.file.Path;
import java.util.Collection;

/**
 * 飞行中队世界数据管理器——简化NBT持久化
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/SquadronDataManager.java
 */
public class SquadronDataManager {

    private static final String DIR = "data/radaraddon";

    public static void save(ServerLevel level) {
        try {
            CompoundTag root = new CompoundTag();
            ListTag list = new ListTag();
            int saved = 0;
            for (Squadron sq : SquadronRegistry.getAll(level)) {
                if (sq.state == Squadron.State.LOST) continue;
                CompoundTag sqTag = new CompoundTag();
                sq.writeToNBT(sqTag);
                list.add(sqTag);
                saved++;
            }
            root.put("squadrons", list);
            root.putInt("count", saved);

            File file = getFile(level);
            file.getParentFile().mkdirs();
            NbtIo.write(root, file);
        } catch (Exception e) {
            System.err.println("[雷达附属] 保存中队失败: " + e.getMessage());
        }
    }

    public static void load(ServerLevel level) {
        try {
            File file = getFile(level);
            if (!file.exists()) return;
            CompoundTag root = NbtIo.read(file);
            if (root == null || !root.contains("squadrons")) return;

            ListTag list = root.getList("squadrons", 10);
            int loaded = 0;
            for (int i = 0; i < list.size(); i++) {
                Squadron sq = Squadron.readFromNBT(list.getCompound(i), level);
                if (sq != null && sq.state != Squadron.State.LOST
                        && SquadronRegistry.get(level, sq.id) == null) {
                    SquadronRegistry.register(level, sq);
                    loaded++;
                }
            }
            if (loaded > 0) System.out.println("[雷达附属] 已恢复 " + loaded + " 个中队");
        } catch (Exception e) {
            System.err.println("[雷达附属] 加载中队失败: " + e.getMessage());
        }
    }

    private static File getFile(ServerLevel level) {
        Path worldPath = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        String dim = level.dimension().location().toString().replace(":", "_");
        return worldPath.resolve(DIR + "/squadrons_" + dim + ".nbt").toFile();
    }
}
