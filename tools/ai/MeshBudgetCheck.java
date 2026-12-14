import com.yourname.radaraddon.client.perf.MeshBudget;
import java.util.ArrayDeque;

public class MeshBudgetCheck {
    private static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        MeshBudget b = new MeshBudget();
        for (boolean stress : new boolean[]{true,false}) {
            ArrayDeque<Integer> jobs = new ArrayDeque<>();
            for (int i=0;i<127;i++) jobs.add(i);
            int next=0;
            while (!jobs.isEmpty()) {
                b.begin(10,false,stress);
                int count=0;
                while (!jobs.isEmpty() && !b.defer(true,false,11)) {
                    check(jobs.remove()==next++);
                    b.prepared(true,false);
                    count++;
                    check(count <= (stress?4:8));
                }
                check(count>0);
            }
            check(next==127);
            b.begin(10,false,stress);
            for (int i=0;i<3;i++) {
                for (int j=0;j<2;j++) {
                    check(!b.defer(i==0,i==2,4_000_010L));
                    b.prepared(i==0,i==2);
                }
                check(b.defer(i==0,i==2,4_000_010L));
                check(b.defer(i==0,i==2,2_000_010L)==stress);
            }
            b.begin(10,true,stress);
            for (int j=0;j<100;j++) {
                check(!b.defer(true,false,100_000_000L));
                b.prepared(true,false);
            }
        }
        System.out.println("PASS FIFO, progress, pressure, lane isolation, forced rebuild");
    }
}
