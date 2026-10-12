package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;

/**
 * 手办体素。渲染网格在客户端，不把 VertexBuffer 放进这个类。
 */
public class DsFigurineBlockEntity extends BlockEntity {

	public long sourceShip;
	public int gen;
	public int spanX = 1;
	public int spanY = 1;
	public int spanZ = 1;
	public int count;
	public short[] xs = new short[0];
	public short[] ys = new short[0];
	public short[] zs = new short[0];
	public int[] rgb = new int[0];
	/** 格内原点与尺寸，见 {@link DsFigurineShape}。旧拓印才用。 */
	public int[] ext = new int[0];
	/** 为 true 时每格是调色板下标，客户端按方块模型画。 */
	public boolean modeled;
	public BlockState[] palette = new BlockState[0];
	public int[] shell = new int[0];
	public int[] mat = new int[0];
	/** 拓印时站在这艘船上的玩家，相对船坞最小角，单位是方块。 */
	public int crewCount;
	public long[] crewMost = new long[0];
	public long[] crewLeast = new long[0];
	public float[] crewX = new float[0];
	public float[] crewY = new float[0];
	public float[] crewZ = new float[0];
	public float[] crewYaw = new float[0];
	/** 拓印铭牌。空名字表示还没拓成。稀有度 0 是灰色摆设。 */
	public String plaqueName = "";
	public String plaqueWho = "";
	public int plaqueRare;
	public int plaqueKind;
	/** 拓印当天的公历月、日。0 表示旧档还没记日期。 */
	public int plaqueMon;
	public int plaqueDay;
	public int revision;
	/** 0 固定，1 旋转悬浮。 */
	public int displayMode;
	/** 100 是原来的大小。 */
	public int zoom = DsFigurineZoomPacket.NORMAL;
	/** 扳手水平朝向，0 到 359 度。 */
	public int yawDeg;
	/** 模型相对底座的像素偏移，1 像素是 1/16 格。 */
	public int nudgeX;
	public int nudgeY;
	public int nudgeZ;

	boolean baking;
	int phase;
	long jobShip;
	UUID who;
	int minX;
	int minY;
	int minZ;
	int maxX;
	int maxY;
	int maxZ;
	int cx0;
	int cz0;
	int cx1;
	int cz1;
	int cx;
	int cz;
	int lx;
	int ly;
	int lz;
	boolean cursorReady;
	int surfaceSeen;
	int walkIndex;
	int stored;
	int stride = 1;
	int dbgChunks;
	int dbgSolids;
	short[] accX;
	short[] accY;
	short[] accZ;
	int[] accRgb;
	int[] accExt;
	int[] accShell;
	int[] accMat;
	ArrayList<BlockState> palList;
	HashMap<BlockState, Integer> palMap;
	int[] boxScratch;
	int dbgFull;
	int dbgPart;
	int dbgBarrel;
	String dbgSample;

	int buildGen = Integer.MIN_VALUE;
	int buildTotal;
	int buildParts;
	int buildGot;
	short[] buildX;
	short[] buildY;
	short[] buildZ;
	int[] buildRgb;
	int[] buildExt;
	int[] buildShell;
	int[] buildMat;
	BlockState[] buildPalette;
	int buildCrew;
	long[] buildCrewMost = new long[0];
	long[] buildCrewLeast = new long[0];
	float[] buildCrewX = new float[0];
	float[] buildCrewY = new float[0];
	float[] buildCrewZ = new float[0];
	float[] buildCrewYaw = new float[0];
	boolean[] buildSeen;
	int buildSpanX;
	int buildSpanY;
	int buildSpanZ;
	long buildShip;

	public DsFigurineBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.DS_FIGURINE_BE.get(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, DsFigurineBlockEntity be) {
		if (level == null || level.isClientSide || be == null || !be.baking) {
			return;
		}
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		DsFigurineBake.step(be, sl);
	}

	public void clearVoxels() {
		baking = false;
		count = 0;
		spanX = 1;
		spanY = 1;
		spanZ = 1;
		xs = new short[0];
		ys = new short[0];
		zs = new short[0];
		rgb = new int[0];
		ext = new int[0];
		modeled = false;
		palette = new BlockState[0];
		shell = new int[0];
		mat = new int[0];
		crewCount = 0;
		crewMost = new long[0];
		crewLeast = new long[0];
		crewX = new float[0];
		crewY = new float[0];
		crewZ = new float[0];
		crewYaw = new float[0];
		sourceShip = 0L;
		plaqueName = "";
		plaqueWho = "";
		plaqueRare = 0;
		plaqueKind = 0;
		plaqueMon = 0;
		plaqueDay = 0;
		gen++;
		revision++;
		DsFigurineLuckyIndex.sync(this);
	}

	@Override
	public void onLoad() {
		super.onLoad();
		DsFigurineLuckyIndex.sync(this);
	}

	@Override
	public void setRemoved() {
		DsFigurineLuckyIndex.remove(this);
		super.setRemoved();
	}

	public void accept(DsFigurineBakePacket pkt) {
		if (pkt == null || pkt.pos == null || !pkt.pos.equals(worldPosition)) {
			return;
		}
		if (pkt.gen < gen) {
			return;
		}
		if (pkt.gen == gen && count == pkt.total) {
			return;
		}
		if (pkt.total <= 0) {
			count = 0;
			spanX = Math.max(1, pkt.spanX);
			spanY = Math.max(1, pkt.spanY);
			spanZ = Math.max(1, pkt.spanZ);
			xs = new short[0];
			ys = new short[0];
			zs = new short[0];
			rgb = new int[0];
			ext = new int[0];
			modeled = false;
			palette = new BlockState[0];
			shell = new int[0];
			mat = new int[0];
			crewCount = 0;
			crewMost = new long[0];
			crewLeast = new long[0];
			crewX = new float[0];
			crewY = new float[0];
			crewZ = new float[0];
			crewYaw = new float[0];
			sourceShip = pkt.shipId;
			gen = pkt.gen;
			revision++;
			return;
		}
		if (pkt.parts <= 0 || pkt.parts > 48 || pkt.part < 0 || pkt.part >= pkt.parts) {
			return;
		}
		if (pkt.gen != buildGen || buildX == null || buildTotal != pkt.total) {
			buildGen = pkt.gen;
			buildTotal = pkt.total;
			buildParts = Math.max(1, pkt.parts);
			buildGot = 0;
			buildX = new short[pkt.total];
			buildY = new short[pkt.total];
			buildZ = new short[pkt.total];
			buildRgb = new int[pkt.total];
			buildExt = new int[pkt.total];
			buildShell = new int[pkt.total];
			buildMat = new int[pkt.total];
			buildPalette = null;
			buildCrew = 0;
			buildCrewMost = new long[0];
			buildCrewLeast = new long[0];
			buildCrewX = new float[0];
			buildCrewY = new float[0];
			buildCrewZ = new float[0];
			buildCrewYaw = new float[0];
			buildSeen = new boolean[buildParts];
			buildSpanX = pkt.spanX;
			buildSpanY = pkt.spanY;
			buildSpanZ = pkt.spanZ;
			buildShip = pkt.shipId;
		}
		if (pkt.part < 0 || pkt.part >= buildSeen.length || buildSeen[pkt.part]) {
			return;
		}
		int n = Math.min(pkt.n, pkt.total - pkt.offset);
		if (n < 0) {
			return;
		}
		for (int i = 0; i < n; i++) {
			buildX[pkt.offset + i] = pkt.xs[i];
			buildY[pkt.offset + i] = pkt.ys[i];
			buildZ[pkt.offset + i] = pkt.zs[i];
			buildShell[pkt.offset + i] = pkt.shell != null && i < pkt.shell.length ? pkt.shell[i] : 0;
			buildMat[pkt.offset + i] = pkt.mat != null && i < pkt.mat.length ? pkt.mat[i] : 0;
		}
		if (pkt.part == 0 && pkt.palette != null) {
			buildPalette = pkt.palette;
			buildCrew = Math.max(0, pkt.crew);
			buildCrewMost = pkt.crewMost == null ? new long[0] : pkt.crewMost;
			buildCrewLeast = pkt.crewLeast == null ? new long[0] : pkt.crewLeast;
			buildCrewX = pkt.crewX == null ? new float[0] : pkt.crewX;
			buildCrewY = pkt.crewY == null ? new float[0] : pkt.crewY;
			buildCrewZ = pkt.crewZ == null ? new float[0] : pkt.crewZ;
			buildCrewYaw = pkt.crewYaw == null ? new float[0] : pkt.crewYaw;
		}
		buildSeen[pkt.part] = true;
		buildGot++;
		if (buildGot < buildParts || !allSeen(buildSeen) || buildPalette == null) {
			return;
		}
		count = buildTotal;
		spanX = Math.max(1, buildSpanX);
		spanY = Math.max(1, buildSpanY);
		spanZ = Math.max(1, buildSpanZ);
		xs = buildX;
		ys = buildY;
		zs = buildZ;
		rgb = new int[0];
		ext = new int[0];
		modeled = true;
		palette = buildPalette;
		shell = buildShell;
		mat = buildMat;
		crewCount = Math.min(buildCrew, DsFigurineBakePacket.CREW_MAX);
		crewMost = buildCrewMost == null ? new long[0] : buildCrewMost;
		crewLeast = buildCrewLeast == null ? new long[0] : buildCrewLeast;
		crewX = buildCrewX == null ? new float[0] : buildCrewX;
		crewY = buildCrewY == null ? new float[0] : buildCrewY;
		crewZ = buildCrewZ == null ? new float[0] : buildCrewZ;
		crewYaw = buildCrewYaw == null ? new float[0] : buildCrewYaw;
		sourceShip = buildShip;
		gen = buildGen;
		revision++;
		// #region agent log
		DsNdjson.log("C", "DsFigurineBlockEntity.accept", "committed",
				"{\"gen\":" + gen + ",\"count\":" + count + ",\"rev\":" + revision
						+ ",\"sx\":" + spanX + ",\"sy\":" + spanY + ",\"sz\":" + spanZ + "}");
		// #endregion
	}

	private static boolean allSeen(boolean[] seen) {
		if (seen == null) {
			return false;
		}
		for (boolean bit : seen) {
			if (!bit) {
				return false;
			}
		}
		return true;
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		DsFigurineBake.save(this, tag);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("vox")) {
			DsFigurineBake.load(this, tag);
		}
	}

	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag tag = super.getUpdateTag();
		DsFigurineBake.save(this, tag);
		return tag;
	}

	@Override
	public void handleUpdateTag(CompoundTag tag) {
		load(tag);
	}

	@Nullable
	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public AABB getRenderBoundingBox() {
		BlockPos p = worldPosition;
		return new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + 1.0, p.getY() + 2.0, p.getZ() + 1.0);
	}
}
