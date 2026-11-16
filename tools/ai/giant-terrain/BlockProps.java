import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.nio.file.*;
import java.util.*;

/** stdin-free: args[0] = file with one block state string per line; prints "air solid fluid be hardness top" per line (vanilla 1.20.1 values). */
public class BlockProps {
  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    for (String s : Files.readAllLines(Path.of(a[0]))) {
      if (s.isBlank()) continue;
      BlockState st = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState();
      VoxelShape sh = st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
      boolean solid = !st.isAir() && !sh.isEmpty();
      System.out.println((st.isAir() ? 1 : 0) + " " + (solid ? 1 : 0) + " " + (st.getFluidState().isEmpty() ? 0 : 1) + " " + (st.hasBlockEntity() ? 1 : 0)
          + " " + st.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) + " " + (solid ? sh.max(Direction.Axis.Y) : 0.0));
    }
  }
}
