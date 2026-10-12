package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.CopycatPreviewModelData;
import com.yourname.radaraddon.client.CreatePreviewModelData;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

import java.util.Collections;
import java.util.Map;

/** 思索格子。必须顶层类，禁止内部 record。 */
public final class LessonCell {
    public final int x;
    public final int y;
    public final int z;
    public final BlockState state;
    public final Map<String, BlockState> materials;
    public final String role;
    public final boolean spin;
    private ModelData baked;

    public LessonCell(int x, int y, int z, BlockState state) {
        this(x, y, z, state, Collections.emptyMap(), "", false);
    }

    public LessonCell(int x, int y, int z, BlockState state, Map<String, BlockState> materials) {
        this(x, y, z, state, materials, "", false);
    }

    public LessonCell(int x, int y, int z, BlockState state, Map<String, BlockState> materials,
                      String role, boolean spin) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.state = state;
        this.materials = materials == null || materials.isEmpty()
                ? Collections.emptyMap() : materials;
        this.role = role == null ? "" : role;
        this.spin = spin;
    }

    public LessonCell tagged(String role, boolean spin) {
        return new LessonCell(x, y, z, state, materials, role, spin);
    }

    public ModelData modelData() {
        if (baked != null) return baked;
        if (state == null) {
            baked = ModelData.EMPTY;
            return baked;
        }
        if (!materials.isEmpty()) {
            baked = CopycatPreviewModelData.forCopycat(state, materials);
        } else if (CreatePreviewModelData.needsVirtualModelData(state)) {
            baked = CreatePreviewModelData.virtualData();
        } else {
            baked = ModelData.EMPTY;
        }
        return baked;
    }
}
