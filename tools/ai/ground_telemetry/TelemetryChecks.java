import com.yourname.radaraddon.ai.ground.*;
import com.yourname.radaraddon.ai.ground.gun.GroundGunEntry;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.debug.WorldTelemetry;

public class TelemetryChecks {
    static int checks;
    static void tick(GroundTacUnit unit, long time, String reason, int ammo, String event) {
        WorldTelemetry.line = null;
        if (!unit.tick(null,time,null,0,null,null,null,null,0,null,null,0,null,null,0))
            throw new AssertionError("tick failed");
        String line = WorldTelemetry.line;
        if (event == null) {
            if (line != null) throw new AssertionError("unexpected telemetry");
        } else if (line == null || !line.contains("\"gun\":\""+reason+"\"")
                || !line.contains("\"ammo\":"+ammo+",") || !line.contains("\"ev\":\""+event+"\"")
                || !line.contains("\"ship\":86,")) throw new AssertionError(line);
        if (unit.status().isBlank()) throw new AssertionError("empty command result");
        checks++;
    }

    static void exercise(GroundTacUnit unit, String reason, int ammo) {
        tick(unit,1,reason,ammo,"mode");
        tick(unit,2,reason,ammo,null);
        tick(unit,34,reason,ammo,"tick");
        unit.picture.hitTick=35;
        tick(unit,35,reason,ammo,"hit");
        unit.tac.shots++;
        tick(unit,36,reason,ammo,"shot");
        WorldTelemetry.active=false;
        tick(unit,74,reason,ammo,null);
        WorldTelemetry.active=true;
        tick(unit,114,reason,ammo,"tick");
    }

    public static void main(String[] args) {
        GroundNavPilot nav = new GroundNavPilot();
        GroundTacRules rules = new GroundTacRules();
        exercise(GroundTacUnit.driver(86,0,nav,rules,null),"driver-only",0);
        exercise(new GroundTacUnit(86,0,nav,rules,(GroundGunEntry)null,null),"no turret",0);
        exercise(new GroundTacUnit(86,0,nav,rules,new GroundGunEntry(),null),"local",17);
        exercise(new GroundTacUnit(86,0,nav,rules,new GroundRcwsGun(),null),"rcws",43);
        System.out.println("Telemetry and status checks passed: " + checks);
    }
}
