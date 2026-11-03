package com.yourname.radaraddon.ai.ground.body;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * GV-12 炮塔移植（用户 11-03："用 TAOV 的蓝图保存块保存后炮塔消失"）：TAOV 的 {@code ai_schematic} 拍下的是船体方块；炮塔组装后炮身在 CBC 装配体、
 * 炮塔壳在 companion 的 bearing 装配体里，都不在船上 → 存出来的蓝图只剩炮座 + companion（日志：{@code no cannon block at mount}，造车 40 次组装失败）。
 * 造车时炮座 + 2 没有 CBC 炮块就从<strong>随包参考</strong> {@code data/radaraddon/ground_ai/t72_turret_ref.nbt}（原版 T-72 蓝图的受保护副本：
 * {@code ai_schematics/default-T72.nbt} 会被 {@code jar_ai_blueprint.py sync} 换成玩家另存的版本，参考不跟着变）取出炮塔：炮身 = 炮座 + 2 起沿炮座朝向的一排 CBC 炮块，炮塔壳 = 从 companion 锚点（炮座 + companion FACING）沿强力胶泛洪
 * （与 {@code test_ground_blueprint.py taov:*} 同一判定），连同它们的方块实体数据（坐标改写）和碰到的胶盒，按炮座平移放到目标船坞里——
 * 只放在空气格上（不覆盖玩家改过的方块），炮座 / companion 朝向与参考不同就不移植（不旋转）。之后照常 {@link GroundTaovTurret#bringUp}。
 * 服务端主线程。顶层类；参考蓝图每次开服读一次。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundTurretGraft {
	static final ResourceLocation REF = new ResourceLocation(RadarAddonMod.MOD_ID, "ground_ai/t72_turret_ref.nbt");
	static final String MOUNT_ID = "createbigcannons:cannon_mount", COMPANION_ID = "taov_core:cannon_companion";
	private static GroundTurretGraftRef ref;
	private static String refWhy;

	private GroundTurretGraft() {
	}

	/** True when the block two over the mount is a CBC cannon block (the gun is there to assemble). */
	public static boolean gunPresent(ServerLevel yard, BlockPos mount) {
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(yard.getBlockState(mount.above(2)).getBlock());
		return id != null && "createbigcannons".equals(id.getNamespace()) && !yard.getBlockState(mount.above(2)).isAir();
	}

	/**
	 * Places the reference turret on the hull whose mount is at {@code mount} (shipyard). Returns a one-line summary, or a reason starting
	 * with "!" when nothing was placed.
	 */
	public static String graft(ServerLevel yard, BlockPos mount) {
		GroundTurretGraftRef r = reference(yard);
		if (r == null) return "!" + refWhy;
		BlockState ms = yard.getBlockState(mount);
		String facing = prop(ms, "facing");
		if (!r.mountFacing.equals(facing)) return "!mount faces " + facing + ", reference " + r.mountFacing;
		BlockPos comp = mount.offset(r.companionRel);
		ResourceLocation cid = ForgeRegistries.BLOCKS.getKey(yard.getBlockState(comp).getBlock());
		if (cid == null || !COMPANION_ID.equals(cid.toString())) return "!no cannon_companion at " + comp.toShortString();
		int placed = 0, kept = 0;
		for (int i = 0; i < r.rel.size(); i++) {
			BlockPos p = mount.offset(r.rel.get(i));
			if (!yard.getBlockState(p).isAir()) {
				kept++;
				continue;
			}
			yard.setBlock(p, r.states.get(i), 3);
			CompoundTag tag = r.be.get(i);
			if (tag != null) {
				BlockEntity be = yard.getBlockEntity(p);
				if (be != null) {
					CompoundTag t = tag.copy();
					t.putInt("x", p.getX());
					t.putInt("y", p.getY());
					t.putInt("z", p.getZ());
					be.load(t);
					be.setChanged();
				}
			}
			placed++;
		}
		int glued = 0;
		for (AABB g : r.glue) {
			AABB box = g.move(mount.getX(), mount.getY(), mount.getZ());
			if (!SuperGlueEntity.collectCropped(yard, box).isEmpty()) continue;
			SuperGlueEntity e = new SuperGlueEntity(yard, box);
			if (yard.addFreshEntity(e)) glued++;
		}
		return placed + " blocks (gun " + r.gunBlocks + ", shell " + r.shellBlocks + "; " + kept + " cells already filled), " + glued + " glue boxes";
	}

	/** The reference turret, read once per server from the jar's own default-T72.nbt. */
	static GroundTurretGraftRef reference(ServerLevel level) {
		if (ref != null || refWhy != null) return ref;
		try {
			Optional<Resource> res = level.getServer().getResourceManager().getResource(REF);
			if (res.isEmpty()) {
				refWhy = "reference " + REF + " not in the data packs";
				return null;
			}
			CompoundTag root;
			try (InputStream in = res.get().open()) {
				root = NbtIo.readCompressed(in);
			}
			ref = parse(root.getCompound("schematicsContent"), level.holderLookup(Registries.BLOCK));
			if (ref == null) refWhy = "reference has no mount / companion / gun";
			else RadarAddonMod.LOGGER.info("[GV-12] reference turret from {}: {} gun + {} shell blocks, {} glue boxes", REF, ref.gunBlocks, ref.shellBlocks, ref.glue.size());
		} catch (Exception e) {
			refWhy = "reference unreadable: " + e;
			RadarAddonMod.LOGGER.warn("[GV-12] reference turret {} unreadable", REF, e);
		}
		return ref;
	}

	static GroundTurretGraftRef parse(CompoundTag c, HolderGetter<Block> blocks) {
		CompoundTag pal = c.getCompound("offset_palette"), data = c.getCompound("block_data"), beTags = c.getCompound("saved_be_tags");
		Map<BlockPos, BlockState> cells = new HashMap<>();
		Map<BlockPos, CompoundTag> be = new HashMap<>();
		for (String k : data.getAllKeys()) {
			if (data.getTagType(k) != Tag.TAG_COMPOUND) continue;
			CompoundTag b = data.getCompound(k);
			BlockPos p = BlockPos.of(b.getLong("pos"));
			CompoundTag st = pal.getCompound(String.valueOf(b.getInt("paletteId")));
			cells.put(p, NbtUtils.readBlockState(blocks, st));
			int extra = b.contains("extraDataId") ? b.getInt("extraDataId") : -1;
			if (extra >= 0 && beTags.contains("element_" + extra)) be.put(p, beTags.getCompound("element_" + extra));
		}
		List<AABB> glue = new ArrayList<>();
		CompoundTag g = c.getCompound("super_glue");
		long n = g.getLong("count");
		for (int i = 0; i < n; i++) {
			CompoundTag e = g.getCompound("element_" + i);
			glue.add(new AABB(e.getDouble("minX"), e.getDouble("minY"), e.getDouble("minZ"), e.getDouble("maxX"), e.getDouble("maxY"), e.getDouble("maxZ")));
		}
		BlockPos mount = null, comp = null;
		for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
			ResourceLocation id = ForgeRegistries.BLOCKS.getKey(e.getValue().getBlock());
			if (id == null) continue;
			if (MOUNT_ID.equals(id.toString())) mount = e.getKey();
			if (COMPANION_ID.equals(id.toString())) comp = e.getKey();
		}
		if (mount == null || comp == null) return null;
		GroundTurretGraftRef r = new GroundTurretGraftRef();
		r.mountFacing = prop(cells.get(mount), "facing");
		r.companionFacing = prop(cells.get(comp), "facing");
		r.companionRel = comp.subtract(mount);
		Direction mf = Direction.byName(r.mountFacing);
		if (mf == null) return null;
		// the gun: CBC blocks in line with mount + 2 along the mount's facing axis
		BlockPos two = mount.above(2);
		Set<BlockPos> gun = new HashSet<>();
		for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
			BlockPos p = e.getKey();
			ResourceLocation id = ForgeRegistries.BLOCKS.getKey(e.getValue().getBlock());
			if (id == null || !"createbigcannons".equals(id.getNamespace()) || p.equals(mount)) continue;
			boolean inLine = mf.getAxis() == Direction.Axis.X ? p.getY() == two.getY() && p.getZ() == two.getZ()
					: mf.getAxis() == Direction.Axis.Z ? p.getY() == two.getY() && p.getX() == two.getX() : p.getX() == two.getX() && p.getZ() == two.getZ();
			if (inLine) gun.add(p);
		}
		if (!gun.contains(two)) return null;
		// the shell: glue flood from the companion's anchor (mount + companion FACING), never into the gun, the mount or the companion
		Direction cf = Direction.byName(r.companionFacing);
		BlockPos anchor = cf == null ? mount.above() : mount.relative(cf);
		Set<BlockPos> shell = new HashSet<>();
		if (cells.containsKey(anchor)) {
			ArrayDeque<BlockPos> todo = new ArrayDeque<>();
			shell.add(anchor);
			todo.add(anchor);
			while (!todo.isEmpty()) {
				BlockPos q = todo.poll();
				for (Direction d : Direction.values()) {
					BlockPos s = q.relative(d);
					if (shell.contains(s) || !cells.containsKey(s) || gun.contains(s) || s.equals(mount) || s.equals(comp) || !glued(glue, q, s)) continue;
					shell.add(s);
					todo.add(s);
				}
			}
		}
		for (BlockPos p : gun) add(r, p, mount, cells, be);
		for (BlockPos p : shell) add(r, p, mount, cells, be);
		r.gunBlocks = gun.size();
		r.shellBlocks = shell.size();
		for (AABB box : glue) {
			boolean touches = false;
			for (BlockPos p : r.rel) {
				BlockPos a = p.offset(mount);
				if (box.contains(a.getX() + 0.5, a.getY() + 0.5, a.getZ() + 0.5)) touches = true;
			}
			if (touches) r.glue.add(box.move(-mount.getX(), -mount.getY(), -mount.getZ()));
		}
		return r;
	}

	private static void add(GroundTurretGraftRef r, BlockPos p, BlockPos mount, Map<BlockPos, BlockState> cells, Map<BlockPos, CompoundTag> be) {
		r.rel.add(p.subtract(mount));
		r.states.add(cells.get(p));
		r.be.add(be.get(p));
	}

	/** Both block centres inside one glue box (edges inclusive), as Create's glue reads it for a contraption. */
	static boolean glued(List<AABB> glue, BlockPos a, BlockPos b) {
		for (AABB box : glue) {
			if (in(box, a) && in(box, b)) return true;
		}
		return false;
	}

	private static boolean in(AABB box, BlockPos p) {
		double x = p.getX() + 0.5, y = p.getY() + 0.5, z = p.getZ() + 0.5;
		return box.minX <= x && x <= box.maxX && box.minY <= y && y <= box.maxY && box.minZ <= z && z <= box.maxZ;
	}

	static String prop(BlockState s, String name) {
		for (net.minecraft.world.level.block.state.properties.Property<?> p : s.getProperties()) {
			if (p.getName().equals(name)) return String.valueOf(s.getValue(p));
		}
		return "";
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		ref = null;
		refWhy = null;
	}
}
