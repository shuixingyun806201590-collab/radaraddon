import com.yourname.radaraddon.debug.AirCombatProbe;

public final class AirCombatProbeTest {
    private static String sample() {
        long[] row = new long[AirCombatProbe.WORDS+2];
        row[0] = row[row.length-1] = -7;
        AirCombatProbe.drain(row,1);
        if (row[0]!=-7 || row[row.length-1]!=-7) throw new AssertionError("width");
        StringBuilder b = new StringBuilder();
        for (int k=0;k<AirCombatProbe.WORDS;k++) AirCombatProbe.append(b,row[k+1],k);
        if (b.toString().split(",").length != AirCombatProbe.CSV.split(",").length+1)
            throw new AssertionError("CSV/header mismatch");
        return b.substring(1);
    }

    private static void expect(String a, String b) {
        if (!a.equals(b)) throw new AssertionError(a+" expected "+b);
    }

    public static void main(String[] args) throws InterruptedException {
        String zero = "0,0,0,0,0,0,0,-1,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0"+",0".repeat(16);
        AirCombatProbe.smoke(8,3);
        expect(sample(),zero);
        AirCombatProbe.enable(true);
        AirCombatProbe.smoke(20,4);
        AirCombatProbe.cbcTick(1123);
        AirCombatProbe.cbcTick(2901);
        AirCombatProbe.cbcDraw(5020);
        AirCombatProbe.newInfraredTrack();
        AirCombatProbe.untrackedInfrared(5,0,-9);
        AirCombatProbe.infrared(0,3,4);
        AirCombatProbe.infrared(Double.NaN,0,0);
        AirCombatProbe.model(6000);
        AirCombatProbe.display(7700,2,1);
        AirCombatProbe.effects(8421);
        AirCombatProbe.trail(9001,3,8,4);
        AirCombatProbe.plume(100,7);
        Thread t = new Thread(() -> {
            AirCombatProbe.cityShot(true,false);
            AirCombatProbe.cityShot(false,true);
            AirCombatProbe.aircraftRounds(true,6);
            AirCombatProbe.aircraftRounds(false,3);
            AirCombatProbe.pilotDeferred();
            AirCombatProbe.projectileQueue(6,1,10010);
        });
        AirCombatProbe.batch(17);
        AirCombatProbe.visualTick();
        AirCombatProbe.visualDraw();
        AirCombatProbe.visualRejected();
        AirCombatProbe.visualExpired();
        AirCombatProbe.chunkBytes(456);
        AirCombatProbe.roundBytes(321);
        AirCombatProbe.mapBytes(654);
        t.start();
        t.join();
        expect(sample(),"20,4,2,4,1,5,2,500,1,6,2,1,7,8,3,8,4,9,100,7,1,1,6,10,1,1,1,0,0,1,456,321,654,0,6,3,1,17,1,1,1,1");
        expect(sample(),zero);
        AirCombatProbe.infrared(0,0,0);
        AirCombatProbe.pilotDeferred();
        AirCombatProbe.enable(false);
        AirCombatProbe.projectileQueue(6,4,30);
        AirCombatProbe.enable(true);
        expect(sample(),zero);
        com.yourname.radaraddon.debug.AirCombatReport report = new com.yourname.radaraddon.debug.AirCombatReport(9);
        long[] row = new long[AirCombatProbe.WORDS];
        AirCombatProbe.cbcTick(1000);
        AirCombatProbe.drain(row,0);
        report.frame(0,10_000_000,0,row,0);
        AirCombatProbe.newInfraredTrack();
        AirCombatProbe.infrared(0,0,112);
        AirCombatProbe.drain(row,0);
        report.frame(10_000_000,10_000_000,0,row,0);
        report.frame(110_000_000,20_000_000,0,row,0);
        AirCombatProbe.infrared(0,0,96);
        AirCombatProbe.drain(row,0);
        report.frame(130_000_000,60_000_000,0,row,0);
        report.frame(190_000_000,100_000_000,1,row,0);
        AirCombatProbe.drain(row,0);
        report.frame(290_000_000,10_000_000,0,row,0);
        StringBuilder out = new StringBuilder();
        report.append(out);
        for (String part : new String[]{"other n=1","CBC only n=1","IR + CBC n=1","IR >96m n=1",
                "IR <=96m n=1 fps=16.7 p99_ms=60.00 max_ms=60.00 over50=1","first seen (overlap) n=3"})
            if (!out.toString().contains(part)) throw new AssertionError(out);
        System.out.println("PASS 42 column mapping, nearest, disabled, per-frame drain, session reset");
    }
}
