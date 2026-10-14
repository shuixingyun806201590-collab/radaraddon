package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.menu.AIArtilleryMenu;
import com.yourname.radaraddon.network.AIArtilleryDataPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

public class AIArtilleryBlockEntity extends BlockEntity implements MenuProvider {
    private boolean powered = true;
    private int tickCounter = 0;
    private int state = 0; // 0=待机 1=锁定中 2=炮击中 3=冷却中
    private int lockTimer = 0;
    private int cooldownTimer = 0;
    private int fireTimer = 0;
    private int barrageTimer = 0;

    // 可配置参数
    private int detectRange = 200;
    private int cooldownTicks = 600;       // 30秒
    private int barrageDuration = 200;   // 10秒
    private int shellInterval = 20;        // 1秒
    private int lockTimeTicks = 40;        // 2秒
    private int dropHeight = 50;             // 目标头顶生成高度
    private double spread = 0.0;           // 水平散布半径（格），0=精准
    private String shellEntityId = "minecraft:tnt";
    private String shellNbt = "{}";
    private int targetMode = 0; // 0=玩家, 1=VS2舰船

    private Vec3 currentTargetPos = Vec3.ZERO;
    private long targetShipId = 0;

    private static final int SCAN_INTERVAL = 20;

    public AIArtilleryBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AI_ARTILLERY_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AIArtilleryBlockEntity entity) {
        if (level.isClientSide || !entity.powered) return;
        entity.tickCounter++;
        ServerLevel sl = (ServerLevel) level;

        switch (entity.state) {
            case 0: // 待机/搜索
                if (entity.tickCounter % SCAN_INTERVAL == 0) {
                    entity.scanForTarget(sl);
                    if (entity.state == 1) {
                        entity.markUpdated();
                        entity.setChanged();
                    }
                }
                break;
            case 1: // 锁定中
                entity.lockTimer--;
                entity.updateTargetTracking(sl);
                if (entity.lockTimer <= 0 && entity.currentTargetPos != Vec3.ZERO) {
                    entity.state = 2;
                    entity.barrageTimer = entity.barrageDuration;
                    entity.fireTimer = 0;
                    entity.markUpdated();
                    entity.setChanged();
                } else if (entity.currentTargetPos == Vec3.ZERO) {
                    entity.state = 0;
                    entity.lockTimer = 0;
                    entity.markUpdated();
                    entity.setChanged();
                }
                break;
            case 2: // 炮击中
                entity.updateTargetTracking(sl);
                entity.barrageTimer--;
                entity.fireTimer--;
                if (entity.fireTimer <= 0) {
                    entity.fireShell(sl);
                    entity.fireTimer = entity.shellInterval;
                }
                if (entity.barrageTimer <= 0 || entity.currentTargetPos == Vec3.ZERO) {
                    entity.state = 3;
                    entity.cooldownTimer = entity.cooldownTicks;
                    entity.markUpdated();
                    entity.setChanged();
                }
                break;
            case 3: // 冷却中
                entity.cooldownTimer--;
                if (entity.cooldownTimer <= 0) {
                    entity.state = 0;
                    entity.cooldownTimer = 0;
                    entity.currentTargetPos = Vec3.ZERO;
                    entity.targetShipId = 0;
                    entity.markUpdated();
                    entity.setChanged();
                }
                break;
        }
        if (entity.state != 0 && (entity.tickCounter % 10) == 0) {
            entity.markUpdated();
            entity.syncOpenMenus(sl);
        }
    }

    private void syncOpenMenus(ServerLevel sl) {
        for (ServerPlayer p : sl.players()) {
            if (p.containerMenu instanceof AIArtilleryMenu menu && worldPosition.equals(menu.getBlockPos())) {
                syncConfigToClient(p);
            }
        }
    }

    private void scanForTarget(ServerLevel level) {
        Vec3 origin = VsShipCache.getRadarWorldPos(level, this.worldPosition);
        this.currentTargetPos = Vec3.ZERO;
        this.targetShipId = 0;

        if (this.targetMode == 0) {
            AABB box = new AABB(
                    origin.x - detectRange, origin.y - detectRange, origin.z - detectRange,
                    origin.x + detectRange, origin.y + detectRange, origin.z + detectRange);
            List<Player> players = level.getEntitiesOfClass(Player.class, box,
                    p -> p != null && p.isAlive() && !p.isCreative() && !p.isSpectator()
                            && p.position().distanceTo(origin) <= detectRange);
            if (!players.isEmpty()) {
                Player nearest = null;
                double nearestDist = Double.MAX_VALUE;
                for (Player p : players) {
                    double d = p.position().distanceTo(origin);
                    if (d < nearestDist) {
                        nearestDist = d;
                        nearest = p;
                    }
                }
                if (nearest != null) {
                    this.currentTargetPos = nearest.position();
                    this.state = 1;
                    this.lockTimer = this.lockTimeTicks;
                }
            }
        } else {
            long myShipId = getMyShipId(level, this.worldPosition);
            Object nearestShip = null;
            double nearestDist = Double.MAX_VALUE;
            for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id == myShipId || id <= 0) continue;
                Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
                if (shipPos == null) continue;
                double dist = shipPos.distanceTo(origin);
                if (dist > detectRange) continue;
                if (dist < nearestDist) {
                    nearestDist = dist;
                    nearestShip = ship;
                }
            }
            if (nearestShip != null) {
                this.targetShipId = VS2ReflectionHelper.getShipId(nearestShip);
                this.currentTargetPos = VS2ReflectionHelper.getShipPos(nearestShip);
                this.state = 1;
                this.lockTimer = this.lockTimeTicks;
            }
        }
    }

    private void updateTargetTracking(ServerLevel level) {
        if (this.targetMode == 0 && this.currentTargetPos != Vec3.ZERO) {
            Vec3 origin = VsShipCache.getRadarWorldPos(level, this.worldPosition);
            AABB box = new AABB(
                    origin.x - detectRange, origin.y - detectRange, origin.z - detectRange,
                    origin.x + detectRange, origin.y + detectRange, origin.z + detectRange);
            List<Player> players = level.getEntitiesOfClass(Player.class, box,
                    p -> p != null && p.isAlive() && !p.isCreative() && !p.isSpectator()
                            && p.position().distanceTo(origin) <= detectRange);
            if (players.isEmpty()) {
                this.currentTargetPos = Vec3.ZERO;
                return;
            }
            Player nearest = null;
            double nearestDist = Double.MAX_VALUE;
            for (Player p : players) {
                double d = p.position().distanceTo(origin);
                if (d < nearestDist) {
                    nearestDist = d;
                    nearest = p;
                }
            }
            if (nearest != null) {
                this.currentTargetPos = nearest.position();
            } else {
                this.currentTargetPos = Vec3.ZERO;
            }
        } else if (this.targetMode == 1 && this.targetShipId != 0) {
            var opt = VsShipCache.get(level, this.targetShipId);
            if (opt.isPresent()) {
                this.currentTargetPos = opt.get().pos();
                Vec3 origin = VsShipCache.getRadarWorldPos(level, this.worldPosition);
                if (this.currentTargetPos.distanceTo(origin) > detectRange) {
                    this.currentTargetPos = Vec3.ZERO;
                    this.targetShipId = 0;
                }
            } else {
                this.currentTargetPos = Vec3.ZERO;
                this.targetShipId = 0;
            }
        }
    }

    /**
     * 炮击发射：在目标头顶（+散布）生成炮弹，从天而降。
     */
    private void fireShell(ServerLevel level) {
        if (this.currentTargetPos == Vec3.ZERO) return;

        // 1. 计算散布偏移：在目标水平位置周围随机偏移
        double offsetX = 0, offsetZ = 0;
        if (this.spread > 0.001) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double radius = level.random.nextDouble() * this.spread;
            offsetX = Math.cos(angle) * radius;
            offsetZ = Math.sin(angle) * radius;
        }

        // 2. 生成位置：目标头顶 + 散布 + 下落高度
        Vec3 target = this.currentTargetPos;
        Vec3 spawnPos = new Vec3(target.x + offsetX, target.y + this.dropHeight, target.z + offsetZ);

        // 3. 创建实体 —— 多层回退，增加对特殊模组的兼容性
        Entity shell = createEntityRobust(level, this.shellEntityId);
        if (shell == null) {
            System.err.println("[AI-Artillery] 无法创建实体: " + this.shellEntityId + "，尝试回退到 TNT");
            shell = createEntityRobust(level, "minecraft:tnt");
            if (shell == null) return;
        }

        // 4. 设置位置和初速度（从天而降，带一点随机偏移模拟自然下落）
        shell.setPos(spawnPos.x, spawnPos.y, spawnPos.z);
        double velY = -1.5 - level.random.nextDouble() * 2.0; // -1.5 ~ -3.5
        double velX = (level.random.nextDouble() - 0.5) * 0.3;
        double velZ = (level.random.nextDouble() - 0.5) * 0.3;
        shell.setDeltaMovement(velX, velY, velZ);
        shell.setNoGravity(false); // 确保受重力影响

        // 5. 应用用户自定义 NBT（如果解析成功）
        applyCustomNbt(shell, this.shellNbt);

        // 6. 写入 AI 炮击标记和目标坐标（兼容 MCreator 式字段）
        CompoundTag nbt = shell.getPersistentData();
        nbt.putBoolean("ai_artillery_shell", true);
        nbt.putDouble("target_x", target.x);
        nbt.putDouble("target_y", target.y);
        nbt.putDouble("target_z", target.z);
        nbt.putDouble("x_target", target.x);
        nbt.putDouble("y_target", target.y);
        nbt.putDouble("z_target", target.z);
        nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);

        // 7. 写入散布/命中信息，供外部调试或 trail procedure 使用
        nbt.putDouble("ai_drop_height", this.dropHeight);
        nbt.putDouble("ai_spread", this.spread);

        level.addFreshEntity(shell);
    }

    /**
     * 鲁棒实体创建：尝试多种方式创建实体，兼容 CreateBigCannons 等特殊实体。
     * 同时自动清理用户输入中的指令前缀（如 /summon ）和多余空格。
     */
    private Entity createEntityRobust(ServerLevel level, String entityId) {
        // 1. 清理输入：去除前后空格、常见前缀
        String cleaned = entityId.trim();
        if (cleaned.toLowerCase().startsWith("/summon ")) {
            cleaned = cleaned.substring(8).trim();
        } else if (cleaned.toLowerCase().startsWith("summon ")) {
            cleaned = cleaned.substring(7).trim();
        }
        // 去除可能存在的引号
        cleaned = cleaned.replace("\"", "").replace("'", "");

        // 2. 安全解析 ResourceLocation
        ResourceLocation loc;
        try {
            loc = new ResourceLocation(cleaned);
        } catch (Exception e) {
            System.err.println("[AI-Artillery] 无效的实体ID格式: '" + entityId + "'，清理后: '" + cleaned + "'，请使用格式: namespace:name");
            return null;
        }

        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(loc);
        if (type == null) {
            System.err.println("[AI-Artillery] 未知实体类型: " + cleaned + "，请检查实体注册名是否正确。");
            return null;
        }

        // 方式 1：标准 create()
        Entity entity = type.create(level);
        if (entity != null) return entity;

        // 方式 2：尝试通过 EntityType 的构造器反射创建（某些模组实体没有正确注册 factory）
        try {
            java.lang.reflect.Constructor<?> ctor = type.getClass().getDeclaredConstructor(EntityType.class, Level.class);
            ctor.setAccessible(true);
            entity = (Entity) ctor.newInstance(type, level);
            if (entity != null) return entity;
        } catch (Exception e) {
            // 静默失败，继续尝试
        }

        // 方式 3：通过 NBT 加载方式 spawn（某些实体需要初始化 NBT 才能正确构造）
        try {
            CompoundTag initTag = new CompoundTag();
            initTag.putString("id", cleaned);
            entity = EntityType.loadEntityRecursive(initTag, level, e -> {
                e.moveTo(0, 200, 0);
                return e;
            });
            if (entity != null) return entity;
        } catch (Exception e) {
            // 静默失败
        }

        System.err.println("[AI-Artillery] 所有实体创建方式均失败: " + cleaned);
        return null;
    }

    private void applyCustomNbt(Entity shell, String nbtJson) {
        if (nbtJson == null || nbtJson.isEmpty() || nbtJson.equals("{}")) return;
        try {
            JsonElement json = JsonParser.parseString(nbtJson);
            if (json.isJsonObject()) {
                CompoundTag nbt = shell.getPersistentData();
                JsonObject obj = json.getAsJsonObject();
                for (String key : obj.keySet()) {
                    JsonElement val = obj.get(key);
                    if (val.isJsonPrimitive()) {
                        if (val.getAsJsonPrimitive().isBoolean()) {
                            nbt.putBoolean(key, val.getAsBoolean());
                        } else if (val.getAsJsonPrimitive().isNumber()) {
                            double d = val.getAsDouble();
                            if (d == (int) d) {
                                nbt.putInt(key, val.getAsInt());
                            } else {
                                nbt.putDouble(key, d);
                            }
                        } else {
                            nbt.putString(key, val.getAsString());
                        }
                    } else if (val.isJsonArray()) {
                        nbt.putString(key, val.toString());
                    }
                }
            }
        } catch (JsonSyntaxException e) {
            System.err.println("[AI-Artillery] NBT JSON 解析失败: " + e.getMessage());
        }
    }

    private static long getMyShipId(Level level, BlockPos pos) {
        if (!VS2ReflectionHelper.isVS2Present()) return 0;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        return ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
    }

    public void applyConfig(int detectRange, int cooldownTicks, int barrageDuration, int shellInterval,
                            int lockTimeTicks, int dropHeight, double spread, String shellEntityId, String shellNbt, int targetMode) {
        this.detectRange = Math.max(10, Math.min(3000, detectRange));
        this.cooldownTicks = Math.max(20, cooldownTicks);
        this.barrageDuration = Math.max(20, barrageDuration);
        this.shellInterval = Math.max(1, Math.min(200, shellInterval));
        this.lockTimeTicks = Math.max(0, lockTimeTicks);
        this.dropHeight = Math.max(5, Math.min(500, dropHeight));
        this.spread = Math.max(0.0, spread);
        this.shellEntityId = (shellEntityId == null || shellEntityId.isEmpty()) ? "minecraft:tnt" : shellEntityId;
        this.shellNbt = (shellNbt == null) ? "{}" : shellNbt;
        this.targetMode = Math.max(0, Math.min(1, targetMode));
        setChanged();
    }

    public void syncConfigToClient(net.minecraft.server.level.ServerPlayer player) {
        RadarAddonNetwork.INSTANCE.send(
                net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                new com.yourname.radaraddon.network.AIArtilleryDataPacket(
                        worldPosition, detectRange, cooldownTicks, barrageDuration, shellInterval,
                        lockTimeTicks, dropHeight, spread, shellEntityId, shellNbt, targetMode, state, cooldownTimer, barrageTimer, lockTimer));
    }

    private void markUpdated() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag tag = pkt.getTag();
        if (tag != null) {
            handleUpdateTag(tag);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putInt("state", state);
        tag.putInt("cdTimer", cooldownTimer);
        tag.putInt("barrageTimer", barrageTimer);
        tag.putInt("lockTimer", lockTimer);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        super.handleUpdateTag(tag);
        if (tag.contains("state")) this.state = tag.getInt("state");
        if (tag.contains("cdTimer")) this.cooldownTimer = tag.getInt("cdTimer");
        if (tag.contains("barrageTimer")) this.barrageTimer = tag.getInt("barrageTimer");
        if (tag.contains("lockTimer")) this.lockTimer = tag.getInt("lockTimer");
    }

    @Override public Component getDisplayName() { return Component.literal("AI炮击方块"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
        return new AIArtilleryMenu(id, this.worldPosition);
    }

    // Getters
    public boolean isPowered() { return powered; }
    public void setPowered(boolean v) { this.powered = v; setChanged(); }
    public int getState() { return state; }
    public int getCooldownTimer() { return cooldownTimer; }
    public int getBarrageTimer() { return barrageTimer; }
    public int getLockTimer() { return lockTimer; }
    public int getTickCounter() { return tickCounter; }
    public void applyClientStatus(int st, int cd, int barrage, int lock) {
        this.state = st;
        this.cooldownTimer = cd;
        this.barrageTimer = barrage;
        this.lockTimer = lock;
    }
    public int getDetectRange() { return detectRange; }
    public int getCooldownTicks() { return cooldownTicks; }
    public int getBarrageDuration() { return barrageDuration; }
    public int getShellInterval() { return shellInterval; }
    public int getLockTimeTicks() { return lockTimeTicks; }
    public int getDropHeight() { return dropHeight; }
    public double getSpread() { return spread; }
    public String getShellEntityId() { return shellEntityId; }
    public String getShellNbt() { return shellNbt; }
    public int getTargetMode() { return targetMode; }

    @Override protected void saveAdditional(CompoundTag t) {
        super.saveAdditional(t);
        t.putBoolean("powered", powered);
        t.putInt("state", state);
        t.putInt("lockTimer", lockTimer);
        t.putInt("cdTimer", cooldownTimer);
        t.putInt("fireTimer", fireTimer);
        t.putInt("barrageTimer", barrageTimer);
        t.putInt("detectRange", detectRange);
        t.putInt("cooldown", cooldownTicks);
        t.putInt("barrageDuration", barrageDuration);
        t.putInt("shellInterval", shellInterval);
        t.putInt("lockTime", lockTimeTicks);
        t.putInt("dropHeight", dropHeight);
        t.putDouble("spread", spread);
        t.putString("shellId", shellEntityId);
        t.putString("shellNbt", shellNbt);
        t.putInt("targetMode", targetMode);
        t.putDouble("targetX", currentTargetPos.x);
        t.putDouble("targetY", currentTargetPos.y);
        t.putDouble("targetZ", currentTargetPos.z);
        t.putLong("targetShip", targetShipId);
    }
    @Override public void load(CompoundTag t) {
        super.load(t);
        powered = t.getBoolean("powered");
        state = t.getInt("state");
        lockTimer = t.getInt("lockTimer");
        cooldownTimer = t.getInt("cdTimer");
        fireTimer = t.getInt("fireTimer");
        barrageTimer = t.getInt("barrageTimer");
        detectRange = t.getInt("detectRange"); if (detectRange == 0) detectRange = 200;
        cooldownTicks = t.getInt("cooldown"); if (cooldownTicks == 0) cooldownTicks = 600;
        barrageDuration = t.getInt("barrageDuration"); if (barrageDuration == 0) barrageDuration = 200;
        shellInterval = t.getInt("shellInterval"); if (shellInterval == 0) shellInterval = 20;
        lockTimeTicks = t.getInt("lockTime"); if (lockTimeTicks == 0) lockTimeTicks = 40;
        dropHeight = t.getInt("dropHeight"); if (dropHeight == 0) dropHeight = 50;
        spread = t.getDouble("spread");
        if (t.contains("shellId")) shellEntityId = t.getString("shellId");
        if (t.contains("shellNbt")) shellNbt = t.getString("shellNbt");
        targetMode = t.getInt("targetMode");
        double tx = t.getDouble("targetX");
        double ty = t.getDouble("targetY");
        double tz = t.getDouble("targetZ");
        currentTargetPos = new Vec3(tx, ty, tz);
        targetShipId = t.getLong("targetShip");
    }
}
