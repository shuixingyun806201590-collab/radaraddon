import com.seibel.distanthorizons.core.util.objects.quadTree.QuadTree;
import com.seibel.distanthorizons.core.pos.blockPos.DhBlockPos2D;

/** Run with 2.4.5b, first unmodified, then with the woven iterator ahead of DH. */
public class DhShiftCheck {
    public static void main(String[] args) {
        for (int i = 1; i <= 24; ++i) {
            var tree = new QuadTree<Integer>(2048, new DhBlockPos2D(-i, 2*i), (byte)6);
            var roots = tree.rootNodePosIterator();
            int count = 0;
            long pos = 0;
            while (roots.hasNext()) {
                pos = roots.nextLong();
                tree.setValue(pos, ++count);
            }
            if (count < 2) throw new AssertionError();
            int seen = 0;
            var stable = tree.nodeIterator();
            while (stable.hasNext()) { stable.next(); seen++; }
            if (seen != count) throw new AssertionError(seen+" != "+count);
            var it = tree.nodeIterator();
            if (!it.hasNext()) throw new AssertionError();
            it.next();
            tree.setCenterBlockPos(new DhBlockPos2D(i*8192, -8192));
            try {
                while (it.hasNext()) it.next();
                if (args.length > 0) throw new AssertionError("baseline did not reproduce");
            } catch (IndexOutOfBoundsException e) {
                if (args.length == 0 || !e.getMessage().contains("Position out of bounds")) throw e;
            }
            try { tree.getNode(pos); throw new AssertionError("unguarded read"); }
            catch (IndexOutOfBoundsException expected) {}
            try { tree.setValue(pos, 0); throw new AssertionError("unguarded write"); }
            catch (IndexOutOfBoundsException expected) {}
        }
        System.out.println("PASS DH 24 shifts " + (args.length > 0 ? "baseline reproduced" : "woven"));
    }
}
