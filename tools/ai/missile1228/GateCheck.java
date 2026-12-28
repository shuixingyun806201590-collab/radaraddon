package com.yourname.radaraddon.campaign.road;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

public class GateCheck {
    static void require(boolean ok) { if(!ok) throw new AssertionError(); }

    public static void main(String[] args) throws Exception {
        Thread main = Thread.currentThread();
        AtomicInteger calls = new AtomicInteger();
        RoadTerrain live = new RoadTerrain() {
            public boolean blocked(int x,int z) {return false;}
            public int floor(int x,int z) {throw new AssertionError();}
            public int surface(int x,int z) {throw new AssertionError();}
            public int[] column(int x,int z) {
                require(Thread.currentThread() == main);
                calls.incrementAndGet();
                long end=System.nanoTime()+1_050_000;
                while(System.nanoTime()<end)Thread.onSpinWait();
                return new int[]{x,z};
            }
        };
        RoadColumnGate[] gate = new RoadColumnGate[1];
        AtomicInteger done = new AtomicInteger();
        Thread worker = new Thread(() -> {
            try {
                RoadHeights h = new RoadHeights(gate[0], 4);
                for(int i=0;i<10000;i++){
                    int[] a=h.fine(i,-i);
                    require(a[0]==i && a[1]==-i && h.fine(i,-i)[1]==-i);
                    done.incrementAndGet();
                }
            } catch(CancellationException expected) {done.incrementAndGet();}
        });
        worker.setDaemon(true);
        RoadColumnGate g=gate[0]=new RoadColumnGate(RoadArea.open(),worker);
        for(int i=0;i<1200;i++)g.serve(live);
        require(calls.get()==0);
        worker.start();
        for(int i=0;i<1200;i++) {
            long deadline=System.nanoTime()+2_000_000;
            while (worker.getState()!=Thread.State.WAITING && System.nanoTime()<deadline) Thread.onSpinWait();
            int before=calls.get();
            g.serve(live);
            require(calls.get()-before<=1);
            if (calls.get()!=before) {
                while (done.get()<calls.get() && System.nanoTime()<deadline) Thread.onSpinWait();
            }
        }
        worker.interrupt();
        worker.join(2000);
        System.out.println("done="+done.get()+" calls="+calls.get()+" ns="+g.costNanos());
        require(!worker.isAlive() && calls.get()>20 && calls.get()<=300 && done.get()==calls.get()+1);
        require(g.costNanos()<325_000_000L);
        System.out.println("PASS idle=0 ticks=1200 live="+calls.get()+" ns="+g.costNanos()+" one/tick, cached duplicates, interrupted");
    }
}
