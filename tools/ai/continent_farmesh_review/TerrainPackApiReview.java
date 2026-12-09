import com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.WorldDataConfiguration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/** Runs the actual adapter and Mixin handler against genuine, officially mapped Minecraft 1.20.1 classes.
 * This is an API/bridge smoke test, not a Forge boot or proof that a Mixin was applied by ModLauncher. */
public final class TerrainPackApiReview {
    private static Method handler;
    private static int checks;

    private static void require(boolean ok, String reason) {
        checks++;
        if (!ok) throw new AssertionError(reason);
    }

    private static DataPackConfig call(DataPackConfig config, boolean safe) throws Throwable {
        try {
            return (DataPackConfig) handler.invoke(null, config, null, config, safe, null);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    public static void main(String[] args) throws Throwable {
        Method target = MinecraftServer.class.getDeclaredMethod("configurePackRepository", PackRepository.class,
                DataPackConfig.class, boolean.class, FeatureFlagSet.class);
        require(target.getReturnType() == WorldDataConfiguration.class, "actual target descriptor changed");
        Class<?> mixin = Class.forName("com.yourname.radaraddon.mixin.MixinMinecraftServerTerrainPacks");
        handler = mixin.getDeclaredMethod("radaraddon$terrainDefaultSelection", DataPackConfig.class,
                PackRepository.class, DataPackConfig.class, boolean.class, FeatureFlagSet.class);
        handler.setAccessible(true);
        String prior = System.getProperty(TerrainPackPolicy.SWITCH);
        try {
            System.clearProperty(TerrainPackPolicy.SWITCH);
            DataPackConfig vanilla = new DataPackConfig(List.of("vanilla"), List.of());
            DataPackConfig next = call(vanilla, false);
            require(next.getEnabled().equals(List.of("vanilla", TerrainPackPolicy.CONTINENT)), "default not selected");
            require(vanilla.getEnabled().equals(List.of("vanilla")), "original actual DataPackConfig was mutated");
            require(call(vanilla, true) == vanilla, "safe mode object changed");
            DataPackConfig disabled = new DataPackConfig(List.of("vanilla"), List.of(TerrainPackPolicy.CONTINENT));
            require(call(disabled, false) == disabled, "explicit disabled world changed");
            DataPackConfig legacy = new DataPackConfig(List.of("vanilla", TerrainPackPolicy.LEGACY), List.of());
            require(call(legacy, false) == legacy, "legacy world switched algorithms");
            DataPackConfig conflicting = new DataPackConfig(List.of(TerrainPackPolicy.CONTINENT, TerrainPackPolicy.LEGACY), List.of());
            boolean rejected = false;
            try { call(conflicting, false); } catch (IllegalStateException expected) { rejected = true; }
            require(rejected, "reflective bridge swallowed configuration failure");
            System.setProperty(TerrainPackPolicy.SWITCH, "false");
            require(call(vanilla, false) == vanilla, "false still auto-selected terrain");
            DataPackConfig continent = new DataPackConfig(List.of("vanilla", TerrainPackPolicy.CONTINENT), List.of());
            require(call(continent, false) == continent, "false removed terrain selected by a saved world");
        } finally {
            if (prior == null) System.clearProperty(TerrainPackPolicy.SWITCH);
            else System.setProperty(TerrainPackPolicy.SWITCH, prior);
        }
        System.out.println("REAL_MC_API_RESULT checks=" + checks + " failed=0; official Minecraft 1.20.1 classes, actual adapter and handler; no Forge injection claim");
    }
}
