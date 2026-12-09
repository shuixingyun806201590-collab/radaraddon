import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import net.minecraft.server.level.ServerLevel;
import org.valkyrienskies.core.api.ships.ServerShip;
import java.util.*;

public class Probe {
    static int checks;
    static final Set<String> failures = new LinkedHashSet<>();
    static void check(String label, boolean ok) {
        checks++;
        if (!ok) failures.add(label);
    }
    static boolean flight(ServerLevel level) {
        try {
            return (boolean) TaovAllyIff.class.getMethod("hasFlightController", ServerLevel.class, long.class).invoke(null, level, 7L);
        } catch (NoSuchMethodException oldVersion) {
            return false;
        } catch (ReflectiveOperationException broken) {
            throw new AssertionError(broken);
        }
    }
    public static void main(String[] args) {
        ServerLevel level = new ServerLevel();
        var network = level.ship.net;
        network.objects.add(new AIFlightBlockEntity());
        check("default ship with live flight", TaovAllyIff.isAircraft(level, 7));
        check("raw metadata preserved", "taov_core:ship".equals(TaovAllyIff.aiType(level, 7)));
        check("controller predicate", flight(level));
        check("same tick network reuse", network.scans == 1);
        check("default blackboard not rewritten", "taov_core:ship".equals(network.data.info.type));
        network.objects.clear();
        check("one tick snapshot", TaovAllyIff.isAircraft(level, 7));
        level.server.tick++;
        check("removed controller no longer aircraft", !TaovAllyIff.isAircraft(level, 7));
        check("removed controller predicate", !flight(level));
        check("next tick refresh", network.scans == 2);

        level.ship = new ServerShip();
        level.ship.net.objects.add(new AIFlightBlockEntity());
        level.server.tick++;
        check("same id new ship attachment", TaovAllyIff.isAircraft(level, 7));
        ServerLevel other = new ServerLevel();
        other.server.tick = level.server.tick;
        check("same id same tick other dimension", !TaovAllyIff.isAircraft(other, 7));
        check("original dimension aircraft", TaovAllyIff.isAircraft(level, 7));

        network = level.ship.net;
        network.data.info = null;
        level.server.tick++;
        check("flight with absent blackboard", TaovAllyIff.isAircraft(level, 7));
        check("absent blackboard raw null", TaovAllyIff.aiType(level, 7) == null);
        check("absent blackboard controller", flight(level));
        network.objects.clear();
        level.server.tick++;
        check("no controller no board", !TaovAllyIff.isAircraft(level, 7));

        network.data.info = new AIVehicleBlackboard();
        network.data.info.type = "taov_core:aircraft";
        level.server.tick++;
        check("declared aircraft", TaovAllyIff.isAircraft(level, 7));
        network.data.info.type = "taov_core:bomber";
        level.server.tick++;
        check("declared native bomber", TaovAllyIff.isAircraft(level, 7));
        network.data.info.type = "taov_core:ship";
        level.server.tick++;
        check("surface ship stays surface", !TaovAllyIff.isAircraft(level, 7));
        network.objects.add(new com.verr1.taov.blocks.ai_air.AIAirBlockEntity());
        level.server.tick++;
        check("nonflight object is insufficient", !TaovAllyIff.isAircraft(level, 7));
        level.ship = null;
        level.server.tick++;
        check("unloaded aircraft identity expires", !TaovAllyIff.isAircraft(level, 7));
        check("null level safe", !TaovAllyIff.isAircraft(null, 7));
        check("zero id safe", !TaovAllyIff.isAircraft(level, 0));
        check("helicopter type", TaovAllyIff.isAircraftType("taov_core:helicopter"));
        check("land vehicle type", !TaovAllyIff.isAircraftType("taov_core:ship"));
        Set<String> expected = args[0].equals("baseline") ? Set.of(
                "default ship with live flight", "controller predicate", "same tick network reuse", "one tick snapshot",
                "next tick refresh", "same id new ship attachment", "original dimension aircraft",
                "flight with absent blackboard", "absent blackboard controller", "declared native bomber") : Set.of();
        System.out.printf("TAOV identity %d/%d; failures=%s%n", checks-failures.size(), checks, failures);
        if (!failures.equals(expected)) throw new AssertionError("Unexpected TAOV identity results");
    }
}
