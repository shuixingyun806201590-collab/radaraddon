package com.yourname.radaraddon.art;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * VART-1 精细伪装块的方块实体：材质（一个方块状态）+ 形状零件（{@link FineShapeParts}）。顶层类。
 * NBT（新键，只在本方块实体里）：{@code Material}（{@link NbtUtils#writeBlockState} 格式）、{@code Parts}（int 数组）。
 * 结构模板 / 蓝图直接写这两个键；客户端由方块更新包同步，模型按 {@link #snapshot()} 烘焙。
 */
public class FineShapeBlockEntity extends BlockEntity {
	private BlockState material = Blocks.STONE.defaultBlockState();
	private int[] parts = new int[0];
	private VoxelShape shape;
	private FineShapeSnapshot snapshot;

	public FineShapeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public BlockState material() {
		return material;
	}

	/** 渲染用的不可变快照（材质 + 零件副本）；数据变了才换新对象。 */
	public FineShapeSnapshot snapshot() {
		FineShapeSnapshot s = snapshot;
		if (s == null) {
			s = new FineShapeSnapshot(material, parts.clone());
			snapshot = s;
		}
		return s;
	}

	/** 碰撞 / 轮廓：零件外包盒的并（楔按外包盒）；没有零件 = 整格。 */
	public VoxelShape shape() {
		VoxelShape s = shape;
		if (s == null) {
			int n = FineShapeParts.count(parts);
			if (n == 0) {
				s = Shapes.block();
			} else {
				s = Shapes.empty();
				for (int i = 0; i < n; i++) {
					double[] b = FineShapeParts.bounds(parts, i);
					s = Shapes.or(s, Shapes.box(b[0], b[1], b[2], b[3], b[4], b[5]));
				}
				s = s.optimize();
			}
			shape = s;
		}
		return s;
	}

	/** 玩家手持方块右键换材质（服务端调）。 */
	public void setMaterial(BlockState state) {
		if (state == null || state.equals(material)) {
			return;
		}
		material = state;
		changed();
	}

	private void changed() {
		shape = null;
		snapshot = null;
		setChanged();
		if (level != null && !level.isClientSide) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("Material", 10)) {
			BlockState m = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Material"));
			material = m.isAir() ? Blocks.STONE.defaultBlockState() : m;
		}
		parts = FineShapeParts.sanitize(tag.getIntArray("Parts"));
		shape = null;
		snapshot = null;
		if (level != null && level.isClientSide) {
			requestModelDataUpdate();
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.put("Material", NbtUtils.writeBlockState(material));
		tag.putIntArray("Parts", parts);
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithoutMetadata();
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
