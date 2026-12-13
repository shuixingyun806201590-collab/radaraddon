import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.campaign.CampaignKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.util.UUID;

/** Executes the full production CampaignUnit with real Minecraft NBT serialization. */
public final class CampaignGuardBudgetChecks {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static CampaignUnit unit(String model) {
        CampaignUnit u = new CampaignUnit(UUID.randomUUID(), 3, 0, 0, CampaignKind.T72, new Vec3(2, 70, 4));
        u.blueprint = "radaraddon:" + model;
        return u;
    }
    private static CampaignUnit reload(CampaignUnit u) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(u.save(), out);
        return CampaignUnit.load(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
    }
    public static void main(String[] args) throws Exception {
        // This case uses only the old public API, so the exact old production source compiles and fails behaviorally.
        CompoundTag old = unit("n90m").save();
        old.putInt("guardApsRemaining", 0);
        CampaignUnit exhausted = CampaignUnit.load(old);
        CompoundTag roundtrip = reload(exhausted).save();
        check(roundtrip.contains("guardApsRemaining") && roundtrip.getInt("guardApsRemaining") == 0,
                "exhausted same campaign tank must preserve zero across native NBT save/load");
        if (args.length > 0 && args[0].equals("baseline")) return;
        Method retain = CampaignUnit.class.getMethod("keepGuardApsBudget", int.class);
        for (String model : new String[]{"n90m", "z90m"}) {
            CampaignUnit u = unit(model);
            check(!u.save().contains("guardApsRemaining"), "legacy unknown budget stays optional");
            check(((Integer) retain.invoke(u, 3)) == 3, "legacy live three rounds never filled to four");
            UUID identity = u.id;
            for (int remaining = 3; remaining >= 0; remaining--) {
                check(((Integer) retain.invoke(u, remaining)) == remaining, "successful interceptions consume monotonically");
                u.shipId = 0;
                u.representation = "VIRTUAL";
                u = reload(u);
                check(u.id.equals(identity), "virtual travel retains campaign identity");
                u.shipId = 17;
                u.representation = "LIVE";
                check(((Integer) retain.invoke(u, 4)) == remaining, "fresh blueprint cannot refill same unit");
                check(u.save().getInt("guardApsRemaining") == remaining, "saved budget equals retained amount");
            }
            check(((Integer) retain.invoke(u, 999)) == 0, "invalid large inventory cannot refill exhausted budget");
            CompoundTag capped = unit(model).save();
            capped.putInt("guardApsRemaining", 999);
            check(CampaignUnit.load(capped).save().getInt("guardApsRemaining") == 4, "saved upper bound clamps to four");
            capped.putInt("guardApsRemaining", -4);
            check(CampaignUnit.load(capped).save().getInt("guardApsRemaining") == 0, "negative saved count cannot reset unknown state");
        }
        System.out.println("CampaignGuardBudgetChecks: " + checks + " assertions PASS (real Minecraft NBT)");
    }
}
