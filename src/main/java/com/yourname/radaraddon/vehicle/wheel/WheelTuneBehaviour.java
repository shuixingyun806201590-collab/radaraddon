package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

/**
 * TU-1 车轮调校数值框（履带格 / 汽车轮胎）：机械动力自己的数值框（保留 {@link ScrollValueBehaviour#TYPE}，所以框、悬停提示、
 * 按住右键的面板、{@code ValueSettingsPacket} 都是机械动力的；一个方块实体只能有一个——服务端把 (行, 值) 交给第一个接受的行为）。
 * 面板 = {@link WheelTune} 的各项，每行 0..{@link WheelTune#STEPS} 档：汽车胎 4 行（抓地 / 刹车力 / 硬度 / 高度 = 预载）；
 * 履带 3 行（没有高度：负重轮整组上下移走扳手点格底面，量程不封顶，面板放不下——用户 10-31 选的）。改哪行由方块实体
 * {@link WheelBlockEntityBase#onTuneChanged} 落地（履带整排同改）。
 * 存档只写自己的 4 个键（不是默认值才写），不写 {@code ScrollValue}；没有键 = 默认。顶层类。
 */
public class WheelTuneBehaviour extends ScrollValueBehaviour {
	public static final String KEY_GRIP = "TuneGrip", KEY_BRAKE = "TuneBrake", KEY_STIFF = "TuneStiff", KEY_HEIGHT = "TuneHeight";
	private static final String[] KEYS = {KEY_GRIP, KEY_BRAKE, KEY_STIFF, KEY_HEIGHT};
	private static final String[] ROW_KEYS = {"grip", "brake", "stiff", "height"};

	private WheelTune tune = WheelTune.DEFAULT;
	private int lastRow = WheelTune.GRIP;

	/** 机械动力在 {@code SmartBlockEntity} 构造里就挂行为（子类字段还没赋值）：种类用到时再从方块实体读（{@link #kind}）。 */
	public WheelTuneBehaviour(SmartBlockEntity be, ValueBoxTransform slot) {
		super(Component.translatable("radaraddon.tune.title"), be, slot);
		between(0, WheelTune.STEPS);
		requiresWrench();  // 只拿扳手时出框 / 响应：顶面中心常要往上放车体方块，别的物品右键不拦
		value = tune.step(lastRow);
		refreshLabel();
	}

	public WheelTune tune() {
		return tune;
	}

	/** 构造时方块实体的种类还没赋值（悬停提示要分履带 / 汽车胎）：加载完再刷一次。 */
	@Override
	public void initialize() {
		super.initialize();
		refreshLabel();
	}

	/** 设本格调校（不再往外传）：存盘、同步客户端（整份 NBT，事件类同步）。 */
	public void setTune(WheelTune next) {
		if (next == null || next.equals(tune)) return;
		tune = next;
		value = tune.step(lastRow);
		refreshLabel();
		blockEntity.setChanged();
		blockEntity.sendData();
	}

	@Override
	public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
		List<Component> rows = kind().isTrack() ? List.of(rowLabel(WheelTune.GRIP), rowLabel(WheelTune.BRAKE), rowLabel(WheelTune.STIFF))
				: List.of(rowLabel(WheelTune.GRIP), rowLabel(WheelTune.BRAKE), rowLabel(WheelTune.STIFF), rowLabel(WheelTune.HEIGHT));
		return new ValueSettingsBoard(label, WheelTune.STEPS, WheelTune.MILESTONE, rows, new ValueSettingsFormatter(this::formatSetting));
	}

	@Override
	public void setValueSettings(Player player, ValueSettings settings, boolean ctrlDown) {
		int row = settings.row();
		if (row < 0 || row >= rows()) return;
		lastRow = row;
		int step = WheelTune.clamp(settings.value());
		if (tune.step(row) == step) return;
		WheelTune next = tune.with(row, step);
		if (blockEntity instanceof WheelBlockEntityBase w) w.onTuneChanged(row, next);
		else setTune(next);
		playFeedbackSound(this);
	}

	/** 客户端面板里移到哪行就记哪行（服务端那份不同步过来）：框里的字 / 下次打开面板停在上次改的那行。 */
	@Override
	public void newSettingHovered(ValueSettings settings) {
		if (settings != null && settings.row() >= 0 && settings.row() < rows()) lastRow = settings.row();
	}

	@Override
	public ValueSettings getValueSettings() {
		return new ValueSettings(lastRow, tune.step(lastRow));
	}

	/** 框里的字：上次改的那一项的值。 */
	@Override
	public String formatValue() {
		return format(lastRow, tune.step(lastRow));
	}

	@Override
	public void write(CompoundTag nbt, boolean clientPacket) {
		for (int r = 0; r < WheelTune.ROWS; r++) {
			if (tune.step(r) != WheelTune.defaultStep(r)) nbt.putInt(KEYS[r], tune.step(r));
		}
	}

	@Override
	public void read(CompoundTag nbt, boolean clientPacket) {
		int[] s = new int[WheelTune.ROWS];
		for (int r = 0; r < WheelTune.ROWS; r++) s[r] = nbt.contains(KEYS[r]) ? nbt.getInt(KEYS[r]) : WheelTune.defaultStep(r);
		tune = new WheelTune(s[0], s[1], s[2], s[3]);
		value = tune.step(lastRow);
		refreshLabel();
	}

	@Override
	public String getClipboardKey() {
		return "WheelTune";
	}

	/** 机械动力剪贴板：一次抄 / 贴 4 项（贴的时候照常走 {@link WheelBlockEntityBase#onTuneChanged}，履带整排同改）。 */
	@Override
	public boolean writeToClipboard(CompoundTag tag, Direction side) {
		for (int r = 0; r < WheelTune.ROWS; r++) tag.putInt(KEYS[r], tune.step(r));
		return true;
	}

	@Override
	public boolean readFromClipboard(CompoundTag tag, Player player, Direction side, boolean simulate) {
		for (String k : KEYS) if (!tag.contains(k)) return false;
		if (simulate) return true;
		WheelTune next = new WheelTune(tag.getInt(KEY_GRIP), tag.getInt(KEY_BRAKE), tag.getInt(KEY_STIFF), tag.getInt(KEY_HEIGHT));
		for (int r = 0; r < rows(); r++) {
			if (next.step(r) == tune.step(r)) continue;
			if (blockEntity instanceof WheelBlockEntityBase w) w.onTuneChanged(r, tune.with(r, next.step(r)));
			else setTune(tune.with(r, next.step(r)));
		}
		playFeedbackSound(this);
		return true;
	}

	/** 面板几行：履带没有高度行。 */
	private int rows() {
		return kind().isTrack() ? WheelTune.HEIGHT : WheelTune.ROWS;
	}

	private MutableComponent formatSetting(ValueSettings s) {
		return Component.literal(format(s.row(), s.value()));
	}

	private Component rowLabel(int row) {
		return Component.translatable("radaraddon.tune." + ROW_KEYS[row], format(row, tune.step(row)));
	}

	private void refreshLabel() {
		if (kind().isTrack()) {
			label = Component.translatable("radaraddon.tune.summary_track", format(WheelTune.GRIP, tune.step(WheelTune.GRIP)),
					format(WheelTune.BRAKE, tune.step(WheelTune.BRAKE)), format(WheelTune.STIFF, tune.step(WheelTune.STIFF)));
			return;
		}
		label = Component.translatable("radaraddon.tune.summary", format(WheelTune.GRIP, tune.step(WheelTune.GRIP)),
				format(WheelTune.BRAKE, tune.step(WheelTune.BRAKE)), format(WheelTune.STIFF, tune.step(WheelTune.STIFF)),
				format(WheelTune.HEIGHT, tune.step(WheelTune.HEIGHT)));
	}

	private WheelKind kind() {
		WheelKind k = blockEntity instanceof WheelBlockEntityBase w ? w.kind() : null;
		return k == null ? WheelKind.STANDARD : k;
	}

	/** 某一行某一档的显示值：抓地 / 刹车力百分比、硬度倍数、高度 px（履带 = 整排下沉；汽车胎 = 预载抬高多少 px）。 */
	String format(int row, int step) {
		WheelTune t = WheelTune.DEFAULT.with(row, step);
		WheelKind kind = kind();
		return switch (row) {
			case WheelTune.GRIP -> Math.round(t.grip() * 100) + "%";
			case WheelTune.BRAKE -> Math.round(t.brake() * 100) + "%";
			case WheelTune.STIFF -> String.format(Locale.ROOT, "×%.1f", t.stiff());
			case WheelTune.HEIGHT -> Math.round(t.dropPx(kind)) + " px";
			default -> "";
		};
	}
}
