package com.yourname.radaraddon.client.director;

import net.minecraftforge.fml.loading.FMLPaths;
import java.nio.file.Path;

final class DirectorFiles {
    private DirectorFiles() {}

    static Path root() {
        return FMLPaths.CONFIGDIR.get().resolve("radaraddon/director");
    }

    static Path plan(String file) {
        if (!file.matches("[\\p{L}\\p{N}_-]{1,96}\\.json"))
            throw new IllegalArgumentException("请指定 director 目录下的计划文件名，例如 director_plan.json");
        return root().resolve(file);
    }
}
