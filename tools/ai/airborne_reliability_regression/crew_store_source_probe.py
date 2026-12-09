"""Exercise HUD inventory selection while a pilot changes Minecraft seats."""
import argparse
import tempfile
from pathlib import Path

from contact_adapter_probe import java_block
from track_probe import compile_probe, run


CASES = """
import java.util.List;
import java.util.Map;

public class CrewStoreProbe {
    record BlockPos(String ship, int block) {}
    static class SensorFeedCache {
        record AirborneFeed(List<Integer> pylons) {}
        static Map<BlockPos, AirborneFeed> feeds;
        static AirborneFeed getAirborne(BlockPos seat) { return feeds.get(seat); }
        static boolean sameAirframe(BlockPos a, BlockPos b) {
            return a != null && b != null &&
                    (a.equals(b) || !a.ship.isEmpty() && a.ship.equals(b.ship));
        }
    }
    static class CrewBusClient { static BlockPos radarPos, fcrPos; }
    /*METHOD*/
    static int failures, cases;
    static void check(String name, BlockPos seat, SensorFeedCache.AirborneFeed expected) {
        if (pylonFeed(seat) != expected) {
            System.out.println("wrong inventory for " + name);
            failures++;
        }
        cases++;
    }
    public static void main(String[] args) {
        var previous = new BlockPos("old-ship",1);
        var seat = new BlockPos("my-ship",1);
        var radar = new BlockPos("my-ship",2);
        var fcr = new BlockPos("my-ship",3);
        var groundRadar = new BlockPos("",4);
        var groundFcr = new BlockPos("",5);
        var unknown = new BlockPos("",6);
        var empty = new SensorFeedCache.AirborneFeed(List.of());
        var own = new SensorFeedCache.AirborneFeed(List.of(1));
        var foreign = new SensorFeedCache.AirborneFeed(List.of(2));
        SensorFeedCache.feeds = Map.of(previous,foreign, seat,empty, radar,own, groundRadar,empty, groundFcr,own);
        CrewBusClient.radarPos = previous;
        check("direct feed first", radar, own);
        check("seat switch with empty own feed", seat, empty);
        check("seat switch before any own feed", unknown, null);
        CrewBusClient.radarPos = null;
        CrewBusClient.fcrPos = previous;
        check("previous FCR", seat, empty);
        CrewBusClient.radarPos = radar;
        CrewBusClient.fcrPos = fcr;
        check("same-ship seat", seat, own);
        check("same-ship FCR before direct feed", fcr, own);
        CrewBusClient.radarPos = groundRadar;
        CrewBusClient.fcrPos = groundFcr;
        check("paired stationary seats", groundRadar, own);
        check("unrelated stationary seat", unknown, null);
        CrewBusClient.radarPos = null;
        CrewBusClient.fcrPos = null;
        check("no crew", seat, empty);
        System.out.printf("inventory checks=%d mismatches=%d%n", cases, failures);
        if (failures != Integer.parseInt(args[0])) throw new AssertionError();
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--baseline", action="store_true", help="require the four cross-seat mismatches")
    args = parser.parse_args()
    hud = args.root / "src/main/java/com/yourname/radaraddon/client/hmd/HudRadarScope.java"
    method = java_block(hud.read_text(encoding="utf-8"), "static SensorFeedCache.AirborneFeed pylonFeed(")
    method = method.replace("com.yourname.radaraddon.client.CrewBusClient.", "CrewBusClient.")
    with tempfile.TemporaryDirectory() as tmp:
        out = compile_probe(Path(tmp), [], {"CrewStoreProbe": CASES.replace("/*METHOD*/", method)})
        print(run(["java", "-cp", str(out), "CrewStoreProbe", "4" if args.baseline else "0"]).stdout.strip())


if __name__ == "__main__":
    main()
