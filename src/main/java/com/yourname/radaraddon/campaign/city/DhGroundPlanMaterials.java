package com.yourname.radaraddon.campaign.city;

/** Sample a few already committed template cells. Never run the CityLights patch generator from a view. */
public final class DhGroundPlanMaterials {
    private DhGroundPlanMaterials() {}

    /** Low byte: actual house height. Bits 8..10: wall family. Bit 11: observed doorway lamp. */
    public static short sample(CityPlan plan, CityPlan.House h) {
        int family = 0, lamp = 0;
        int x = (h.rect[0] + h.rect[2]) >> 1, z = h.rect[1];
        String block = plan.get(x, h.floor + 1, z);
        if (block != null) {
            String id = CityBlocks.fallback(block);
            if (id != null) {
                if (id.contains("quartz") || id.contains("calcite") || id.contains("sandstone")) family = 1;
                else if (id.contains("nether") || id.contains("brick") && !id.contains("stone")) family = 2;
                else if (id.contains("stone") || id.contains("andesite")) family = 3;
            }
        }
        for (int i = 2; i <= 4; i++) {
            int y = h.doorY + i;
            if (CityLights.emits(plan.get(h.doorX, y, h.doorZ)) >= 10
                    || CityLights.emits(plan.get(h.outX, y, h.outZ)) >= 10) {
                lamp = 0x800;
                break;
            }
        }
        return (short) (Math.max(1, Math.min(120, h.height)) | family << 8 | lamp);
    }
}
