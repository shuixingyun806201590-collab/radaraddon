package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.CarrierBlock;
import com.yourname.radaraddon.carrier.CarrierCommandMode;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierPlaneState;
import com.yourname.radaraddon.carrier.CarrierSession;
import com.yourname.radaraddon.carrier.CarrierSessionManager;
import com.yourname.radaraddon.carrier.CarrierSquadron;
import com.yourname.radaraddon.carrier.CarrierStrikeTarget;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 航母指挥台：机位容量 / 弹药库 / 周转 / 编队持久化。
 */
public class CarrierBlockEntity extends BlockEntity {

    public static final int DEFAULT_PLANES = 4;
    public static final int STRIKE_CROSSHAIR = 0;
    public static final int STRIKE_RADAR = 1;

    public int planeCount = DEFAULT_PLANES;
    public String modelId = CarrierConfig.DEFAULT_MODEL;
    public String bombKind = CarrierConfig.BOMB_HE;
    public int fuzeMode = CarrierConfig.FUZE_IMPACT;
    public int commandMode = CarrierCommandMode.STANDBY.id;
    public int waveSize = 2;
    public int strikeSource = STRIKE_CROSSHAIR;
    public int bombStock = CarrierConfig.BOMB_STOCK_DEFAULT;
    public String lastMessage = "";

    /** 组装目标总架数（甲板+空中合计上限） */
    public int assembleTarget = DEFAULT_PLANES;
    /** 渐进组装：剩余待装架数；冷却 tick（4秒=80） */
    public int assemblePending;
    public int assembleCooldown;
    public static final int ASSEMBLE_INTERVAL = 80;

    /** 4 个中队槽（起飞前可编辑挂载/人数） */
    public final java.util.ArrayList<CarrierSquadron> squadrons = new java.util.ArrayList<>();

    /** 绑定的飞行甲板方块（同船或 50 格内自动寻找） */
    @javax.annotation.Nullable
    public BlockPos boundDeckPos;
    private int deckBindCooldown;

    /** 区块加载后待恢复的编队 */
    private CompoundTag pendingFleet;
    private boolean fleetDirty;
    private int saveCooldown;

    public CarrierBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.CARRIER_BE.get(), pos, state);
        ensureSquadrons();
    }

    public void ensureSquadrons() {
        while (squadrons.size() < CarrierSquadron.MAX) {
            int id = squadrons.size() + 1;
            squadrons.add(new CarrierSquadron(id, Math.max(1, Math.min(8, waveSize)), bombKind, fuzeMode));
        }
        while (squadrons.size() > CarrierSquadron.MAX) {
            squadrons.remove(squadrons.size() - 1);
        }
    }

    public CarrierSquadron getSquadron(int id) {
        ensureSquadrons();
        for (CarrierSquadron s : squadrons) {
            if (s.id == id) return s;
        }
        return null;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        try {
            serverTickInner(sl);
        } catch (Throwable t) {
            // 避免单次组装/会话异常拖垮整个整合服（历史上出现过嵌套类 ClassNotFound）
            assemblePending = 0;
            assembleCooldown = 0;
            lastMessage = "§c[Carrier] 异常已拦截 · 见日志";
            setChanged();
            RadarAddonMod.LOGGER.error("[Carrier] tick failed at {}", worldPosition, t);
        }
    }

    private void serverTickInner(ServerLevel sl) {
        if (--deckBindCooldown <= 0) {
            deckBindCooldown = 40;
            refreshDeckBinding(sl);
        }
        if (pendingFleet != null) {
            String deckErr = applyBoundDeckToSession(sl);
            CarrierSession s = session(sl);
            if (!s.isActive()) {
                if (deckErr == null && boundDeckPos != null) {
                    s.loadFleetNbt(sl, boundDeckPos, deckFacing(sl), pendingFleet);
                    // loadFleet uses setupDeckFromFacing without anchor — rebind
                    s.setupDeckFromFacing(sl, boundDeckPos, deckFacing(sl), true);
                    lastMessage = "§a[Carrier] 已恢复编队 " + s.planeCount() + " 架";
                } else {
                    lastMessage = deckErr != null ? deckErr : "§e等待飞行甲板以恢复编队";
                }
            }
            pendingFleet = null;
            setChanged();
        }
        // 渐进组装：每 4 秒上一架，总机数不超过 assembleTarget（空中机占名额）
        if (assemblePending > 0) {
            if (assembleCooldown > 0) assembleCooldown--;
            else {
                String deckErr = applyBoundDeckToSession(sl);
                if (deckErr != null) {
                    assemblePending = 0;
                    assembleCooldown = 0;
                    lastMessage = deckErr;
                    setChanged();
                } else {
                    CarrierSession s = session(sl);
                    int cap = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, assembleTarget));
                    int r = s.assembleOnePlane(sl, boundDeckPos, deckFacing(sl),
                            CarrierSession.parseModel(modelId), cap);
                    if (r > 0) {
                        assemblePending--;
                        assembleCooldown = ASSEMBLE_INTERVAL;
                        fleetDirty = true;
                        lastMessage = "§a组装 +1 · 舰队 " + s.planeCount() + "/" + cap
                                + (assemblePending > 0 ? (" · 排队 " + assemblePending) : " · 完成");
                        setChanged();
                        pushTacticalStatus(sl, s);
                    } else {
                        assemblePending = 0;
                        assembleCooldown = 0;
                    }
                }
            }
        }
        // 测试：弹库保持满
        if (CarrierConfig.BOMB_STOCK_INFINITE && bombStock < CarrierConfig.BOMB_STOCK_MAX) {
            bombStock = CarrierConfig.BOMB_STOCK_MAX;
        }
        // 甲板补弹：3 秒一枚，从弹库扣到机上（每机最多 2）
        CarrierSession reloadS = CarrierSessionManager.getIfPresent(sl, worldPosition);
        if (reloadS != null && reloadS.tickDeckReload(this)) {
            fleetDirty = true;
            pushTacticalStatus(sl, reloadS);
        }
        CarrierSession s = CarrierSessionManager.getIfPresent(sl, worldPosition);
        if (s != null && s.isActive()) {
            // 着舰完成 / 状态变化 → 刷新 RTS HUD；否则每秒推一次给俯视中的玩家
            boolean needHud = s.consumeHudDirty() || (sl.getGameTime() % 20 == 0);
            if (needHud) pushTacticalStatus(sl, s);
            if (fleetDirty || --saveCooldown <= 0) {
                fleetDirty = true;
                saveCooldown = 40;
                setChanged();
            }
        }
    }

    private void pushTacticalStatus(ServerLevel sl, CarrierSession session) {
        if (sl.getServer() == null) return;
        long myKey = worldPosition.asLong();
        for (ServerPlayer sp : sl.getServer().getPlayerList().getPlayers()) {
            if (!sp.getPersistentData().getBoolean("carrier_rts_mode")) continue;
            // RTS 中以绑定方块为准，避免船上距离判定抖掉 HUD
            long bound = sp.getPersistentData().getLong("carrier_rts_block");
            if (bound != myKey && !isPlayerInRange(sp)) continue;
            com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.send(
                    net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> sp),
                    com.yourname.radaraddon.network.CarrierTacticalStatusPacket.from(this, session));
        }
    }

    /** RTS：设定组装目标架数；低于现有舰队时拆掉多余甲板机 */
    public void setAssembleTarget(int n) {
        assembleTarget = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, n));
        planeCount = assembleTarget;
        if (level instanceof ServerLevel sl) {
            CarrierSession s = CarrierSessionManager.getIfPresent(sl, worldPosition);
            if (s != null && s.isBoundTo(worldPosition)) {
                int removed = s.trimToCapacity(assembleTarget);
                int cap = assembleTarget;
                int overPending = Math.max(0, s.planeCount() + assemblePending - cap);
                if (overPending > 0) {
                    assemblePending = Math.max(0, assemblePending - overPending);
                }
                if (removed > 0) {
                    fleetDirty = true;
                    s.syncAll(sl.getServer());
                }
                lastMessage = "§7组装目标 → " + assembleTarget + " 架"
                        + (removed > 0 ? (" · 拆除甲板机 " + removed) : "");
            } else {
                lastMessage = "§7组装目标 → " + assembleTarget + " 架";
            }
        } else {
            lastMessage = "§7组装目标 → " + assembleTarget + " 架";
        }
        setChanged();
    }

    /** 开始渐进组装（只补到目标总数，已上天的不挤占甲板名额之外再造） */
    public String startAssembleQueue() {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        String deckErr = applyBoundDeckToSession(sl);
        if (deckErr != null) {
            lastMessage = deckErr;
            return lastMessage;
        }
        CarrierSession s = session(sl);
        int cap = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, assembleTarget));
        int need = Math.max(0, cap - s.planeCount());
        if (need <= 0) {
            lastMessage = "§e舰队已满 " + s.planeCount() + "/" + cap;
            return lastMessage;
        }
        assemblePending = need;
        assembleCooldown = 0; // 立刻装第一架
        lastMessage = "§a开始组装 · 计划 +" + need + " · 间隔 4s · 甲板 "
                + boundDeckPos.getX() + "," + boundDeckPos.getY() + "," + boundDeckPos.getZ();
        setChanged();
        return lastMessage;
    }

    /** @return null=已绑定并应用到会话；否则错误信息 */
    public String applyBoundDeckToSession(ServerLevel sl) {
        refreshDeckBinding(sl);
        if (boundDeckPos == null) {
            return "§c未找到飞行甲板 · 请在同船或 " + (int) CarrierConfig.DECK_BIND_RANGE + " 格内放置";
        }
        CarrierSession s = session(sl);
        s.setupDeckFromFacing(sl, boundDeckPos, deckFacing(sl), true);
        return null;
    }

    public Direction deckFacing(ServerLevel sl) {
        if (boundDeckPos != null) {
            BlockState st = sl.getBlockState(boundDeckPos);
            if (st.hasProperty(com.yourname.radaraddon.block.CarrierDeckBlock.FACING)) {
                return st.getValue(com.yourname.radaraddon.block.CarrierDeckBlock.FACING);
            }
        }
        return facing();
    }

    public void refreshDeckBinding(ServerLevel sl) {
        if (boundDeckPos != null) {
            BlockState st = sl.getBlockState(boundDeckPos);
            if (st.is(RadarAddonMod.CARRIER_DECK.get())) return;
            boundDeckPos = null;
            setChanged();
        }
        BlockPos found = findNearbyDeck(sl);
        if (found != null) {
            boundDeckPos = found.immutable();
            setChanged();
            lastMessage = "§a已绑定飞行甲板 @" + found.getX() + "," + found.getY() + "," + found.getZ();
        }
    }

    @javax.annotation.Nullable
    private BlockPos findNearbyDeck(ServerLevel sl) {
        long myShip = 0;
        if (com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) myShip = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
        }
        Vec3 myWorld = VsShipCache.getBlockWorldPos(sl, worldPosition);
        double range = CarrierConfig.DECK_BIND_RANGE;
        double bestD = range * range;
        BlockPos best = null;
        // 船上：船坞局部 ±50 内的甲板即同船，不必每格查 shipId（否则右键卡死像打不开 RTS）
        int r = (int) Math.ceil(range);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -16; dy <= 32; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    // 粗步进加速扫描
                    if ((dx & 1) != 0 && Math.abs(dx) > 8) continue;
                    if ((dz & 1) != 0 && Math.abs(dz) > 8) continue;
                    m.set(worldPosition.getX() + dx, worldPosition.getY() + dy, worldPosition.getZ() + dz);
                    if (!sl.getBlockState(m).is(RadarAddonMod.CARRIER_DECK.get())) continue;
                    if (myShip != 0) {
                        double ld = dx * (double) dx + dy * (double) dy + dz * (double) dz;
                        if (ld < bestD) {
                            bestD = ld;
                            best = m.immutable();
                        }
                    } else {
                        Vec3 w = VsShipCache.getBlockWorldPos(sl, m);
                        double d = w.distanceToSqr(myWorld);
                        if (d < bestD) {
                            bestD = d;
                            best = m.immutable();
                        }
                    }
                }
            }
        }
        return best;
    }

    public Direction facing() {
        BlockState st = getBlockState();
        if (st.hasProperty(CarrierBlock.FACING)) {
            return st.getValue(CarrierBlock.FACING);
        }
        return Direction.NORTH;
    }

    private CarrierSession session(ServerLevel sl) {
        CarrierSession s = CarrierSessionManager.forBlock(sl, worldPosition);
        s.setBombKind(bombKind);
        s.setFuzeMode(fuzeMode);
        return s;
    }

    public void writeMenuData(ContainerData data) {
        CarrierSession s = null;
        if (level instanceof ServerLevel sl) {
            s = CarrierSessionManager.getIfPresent(sl, worldPosition);
        }
        boolean bound = s != null && s.isBoundTo(worldPosition);
        boolean active = s != null && s.isActive();
        data.set(0, bound && active ? 1 : 0);
        data.set(1, s != null ? s.planeCount() : 0);
        data.set(2, planeCount);
        data.set(3, bound ? 1 : 0);
        data.set(4, s != null ? s.slotMask() : 0);
        data.set(5, CarrierConfig.modelIndexOf(modelId));
        data.set(6, s != null && s.isShipBound() ? 1 : 0);
        data.set(7, CarrierConfig.BOMB_APHE.equals(bombKind) ? 1 : 0);
        data.set(8, fuzeMode == CarrierConfig.FUZE_TIMED ? 1 : 0);
        data.set(9, commandMode);
        data.set(10, Math.max(1, Math.min(8, waveSize)));
        data.set(11, strikeSource == STRIKE_RADAR ? 1 : 0);
        data.set(12, s != null ? s.countState(CarrierPlaneState.DECK) : 0);
        data.set(13, s != null ? s.countState(CarrierPlaneState.LAUNCH) + s.countState(CarrierPlaneState.CRUISE) : 0);
        data.set(14, s != null ? s.countState(CarrierPlaneState.ATTACK) : 0);
        data.set(15, s != null ? s.countLanding() : 0);
        data.set(16, s != null ? s.countPendingRecall() : 0);
        data.set(17, hasNearbyRadarLock() ? 1 : 0);
        data.set(18, CarrierConfig.BOMB_STOCK_INFINITE
                ? CarrierConfig.BOMB_STOCK_MAX
                : Math.max(0, Math.min(CarrierConfig.BOMB_STOCK_MAX, bombStock)));
        data.set(19, s != null ? s.countReadyToLaunch() : 0);
        int cooling = 0;
        if (s != null) {
            cooling = Math.max(0, s.countState(CarrierPlaneState.DECK) - s.countReadyToLaunch());
        }
        data.set(20, cooling);
    }

    public boolean hasNearbyRadarLock() {
        if (!(level instanceof ServerLevel sl)) return false;
        var map = com.yourname.radaraddon.RadarRegistry.getTrackingRadars(sl);
        if (map.isEmpty()) return false;
        Vec3 carrierWorld = VsShipCache.getBlockWorldPos(sl, worldPosition);
        double r2 = CarrierStrikeTarget.RADAR_SEARCH * CarrierStrikeTarget.RADAR_SEARCH;
        for (var e : map.entrySet()) {
            if (e.getValue() == null || e.getValue() == 0) continue;
            if (VsShipCache.getBlockWorldPos(sl, e.getKey()).distanceToSqr(carrierWorld) > r2) continue;
            if (CarrierStrikeTarget.resolvePos(sl, e.getValue()).isPresent()) return true;
        }
        return false;
    }

    public String assemble(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        ResourceLocation model = CarrierSession.parseModel(modelId);
        int n = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, planeCount));
        CarrierSession s = session(sl);
        String msg = s.spawnDeckFromBlock(sl, worldPosition, facing(), model, n);
        commandMode = CarrierCommandMode.STANDBY.id;
        fleetDirty = true;
        lastMessage = msg;
        setChanged();
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    /** 不拆编队，向空机位补机 */
    public String topUp(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        ResourceLocation model = CarrierSession.parseModel(modelId);
        int n = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, planeCount));
        CarrierSession s = session(sl);
        String msg = s.topUpDeck(sl, worldPosition, facing(), model, n);
        fleetDirty = true;
        lastMessage = msg;
        setChanged();
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    public String launch(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        CarrierSession s = session(sl);
        s.ensureDeckFrame(sl);
        commandMode = CarrierCommandMode.LAUNCH.id;
        String msg = s.launchWave(waveSize);
        fleetDirty = true;
        lastMessage = msg;
        setChanged();
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    public String recall(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        CarrierSession s = session(sl);
        s.ensureDeckFrame(sl);
        commandMode = CarrierCommandMode.RECALL.id;
        String msg = s.recallWave(waveSize);
        fleetDirty = true;
        lastMessage = msg;
        setChanged();
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    public String strike(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        CarrierSession s = session(sl);
        s.ensureDeckFrame(sl);
        commandMode = CarrierCommandMode.STRIKE.id;
        Vec3 target;
        String srcNote;
        if (strikeSource == STRIKE_RADAR) {
            var opt = CarrierStrikeTarget.fromNearbyTrackingLock(sl, worldPosition);
            if (opt.isEmpty()) {
                String msg = "§c无附近火控锁定 · 请先锁定目标或改用准星";
                lastMessage = msg;
                player.sendSystemMessage(Component.literal(msg));
                return msg;
            }
            target = opt.get().pos();
            srcNote = "雷达#" + opt.get().targetId();
        } else {
            target = resolveCrosshairTarget(player);
            srcNote = "准星";
        }
        CarrierSession.StrikeResult r = s.strikeWave(target, waveSize, bombStock);
        // 出击扣机弹，不扣弹库（弹库只负责甲板补弹）
        String msg = r.message() + "\n§7装定=" + srcNote + " · 弹库 " + bombStock + " · 机弹已扣 " + r.ammoUsed();
        fleetDirty = true;
        lastMessage = msg;
        setChanged();
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    public String abort(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return "§c仅服务端";
        CarrierSession s = session(sl);
        int refund = s.abortMissionsRefundAmmo();
        // 机弹已退回机上，不改弹库
        commandMode = CarrierCommandMode.PATROL.id;
        String msg = "§a[Carrier] 已中止 · 回盘旋/取消进场"
                + (refund > 0 ? (" · 机弹归还 " + refund) : "")
                + " · 弹库 " + bombStock;
        fleetDirty = true;
        lastMessage = msg;
        setChanged();
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    public String clearFleet(ServerPlayer player) {
        if (level instanceof ServerLevel sl) {
            CarrierSession s = CarrierSessionManager.getIfPresent(sl, worldPosition);
            if (s != null) {
                bombStock = Math.min(CarrierConfig.BOMB_STOCK_MAX, bombStock + s.reclaimReservedAmmo());
                s.clearAndNotify(sl.getServer());
            }
        }
        pendingFleet = null;
        commandMode = CarrierCommandMode.STANDBY.id;
        fleetDirty = true;
        String msg = "§a[Carrier] 已清空编队（机位释放） · 库余 " + bombStock;
        lastMessage = msg;
        player.sendSystemMessage(Component.literal(msg));
        setChanged();
        return msg;
    }

    public String status(ServerPlayer player) {
        CarrierSession s = level instanceof ServerLevel sl
                ? CarrierSessionManager.getIfPresent(sl, worldPosition) : null;
        String bind = s != null && s.isBoundTo(worldPosition) ? "已绑定本方块" : "未绑定（先组装甲板）";
        String ship = s != null && s.isShipBound() ? ("VS舰#" + s.getCarrierShipId()) : "陆地";
        String line = s != null ? s.statusLine() : "planes=0";
        String mode = CarrierCommandMode.byId(commandMode).label;
        String src = strikeSource == STRIKE_RADAR ? "火控锁定" : "准星";
        int ready = s != null ? s.countReadyToLaunch() : 0;
        String msg = "§b[Carrier] " + line
                + "\n§7" + bind + " · " + ship
                + " · 模式 " + mode + " · 分波 " + waveSize
                + " · 装定 " + src
                + " · 库弹 " + (CarrierConfig.BOMB_STOCK_INFINITE ? "∞" : (bombStock + "/" + CarrierConfig.BOMB_STOCK_MAX))
                + " · 可飞 " + ready
                + " · 机型 " + CarrierConfig.shortModelName(modelId)
                + " · " + (CarrierConfig.BOMB_APHE.equals(bombKind) ? "穿甲航弹" : "高爆航弹")
                + " · " + (fuzeMode == CarrierConfig.FUZE_TIMED ? "延时引信" : "碰炸引信");
        lastMessage = msg;
        player.sendSystemMessage(Component.literal(msg));
        return msg;
    }

    public void setModelIndex(int index) {
        modelId = CarrierConfig.modelAt(index);
        setChanged();
    }

    public void setBombKindIndex(int index) {
        bombKind = index == 3 ? CarrierConfig.BOMB_GUN
                : (index == 2 ? CarrierConfig.BOMB_TORPEDO
                : (index == 1 ? CarrierConfig.BOMB_APHE : CarrierConfig.BOMB_HE));
        if (level instanceof ServerLevel sl) {
            CarrierSession s = CarrierSessionManager.getIfPresent(sl, worldPosition);
            if (s != null) s.setBombKind(bombKind);
        }
        setChanged();
    }

    public void setFuzeModeIndex(int index) {
        fuzeMode = index == 1 ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
        if (level instanceof ServerLevel sl) {
            CarrierSession s = CarrierSessionManager.getIfPresent(sl, worldPosition);
            if (s != null) s.setFuzeMode(fuzeMode);
        }
        setChanged();
    }

    public void setCommandMode(int mode) {
        commandMode = CarrierCommandMode.byId(mode).id;
        setChanged();
    }

    public void setWaveSize(int size) {
        waveSize = Math.max(1, Math.min(8, size));
        ensureSquadrons();
        for (CarrierSquadron sq : squadrons) {
            if (sq.status == CarrierSquadron.ST_READY || sq.liveCount == 0) {
                sq.size = waveSize;
            }
        }
        setChanged();
    }

    public void setStrikeSource(int src) {
        strikeSource = src == STRIKE_RADAR ? STRIKE_RADAR : STRIKE_CROSSHAIR;
        setChanged();
    }

    public void adjustBombStock(int delta) {
        if (CarrierConfig.BOMB_STOCK_INFINITE) {
            bombStock = CarrierConfig.BOMB_STOCK_MAX;
        } else {
            bombStock = Math.max(0, Math.min(CarrierConfig.BOMB_STOCK_MAX, bombStock + delta));
        }
        setChanged();
    }

    private Vec3 resolveCrosshairTarget(ServerPlayer player) {
        HitResult hit = player.pick(120.0, 0f, false);
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation();
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        return eye.add(look.scale(80.0));
    }

    public boolean isPlayerInRange(ServerPlayer player) {
        Vec3 center;
        if (level instanceof ServerLevel sl) {
            center = VsShipCache.getBlockWorldPos(sl, worldPosition);
        } else {
            center = Vec3.atCenterOf(worldPosition);
        }
        return player.distanceToSqr(center) < 64 * 64;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("planeCount", planeCount);
        tag.putString("modelId", modelId == null ? CarrierConfig.DEFAULT_MODEL : modelId);
        tag.putString("bombKind", bombKind == null ? CarrierConfig.BOMB_HE : bombKind);
        tag.putInt("fuzeMode", fuzeMode);
        tag.putInt("commandMode", commandMode);
        tag.putInt("waveSize", waveSize);
        tag.putInt("strikeSource", strikeSource);
        tag.putInt("bombStock", bombStock);
        tag.putInt("assembleTarget", assembleTarget);
        tag.putInt("assemblePending", assemblePending);
        if (boundDeckPos != null) {
            tag.putInt("deckX", boundDeckPos.getX());
            tag.putInt("deckY", boundDeckPos.getY());
            tag.putInt("deckZ", boundDeckPos.getZ());
        }
        ensureSquadrons();
        net.minecraft.nbt.ListTag sqList = new net.minecraft.nbt.ListTag();
        for (CarrierSquadron sq : squadrons) sqList.add(sq.save());
        tag.put("squadrons", sqList);
        if (level instanceof ServerLevel sl) {
            CarrierSession s = CarrierSessionManager.getIfPresent(sl, worldPosition);
            if (s != null && s.isActive() && s.isBoundTo(worldPosition)) {
                tag.put("fleet", s.saveFleetNbt());
                fleetDirty = false;
            } else if (pendingFleet != null) {
                tag.put("fleet", pendingFleet);
            }
        } else if (pendingFleet != null) {
            tag.put("fleet", pendingFleet);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("planeCount")) planeCount = Math.max(1, Math.min(8, tag.getInt("planeCount")));
        if (tag.contains("modelId")) modelId = tag.getString("modelId");
        if (tag.contains("bombKind")) bombKind = tag.getString("bombKind");
        if (tag.contains("fuzeMode")) fuzeMode = tag.getInt("fuzeMode");
        if (tag.contains("commandMode")) commandMode = CarrierCommandMode.byId(tag.getInt("commandMode")).id;
        if (tag.contains("waveSize")) waveSize = Math.max(1, Math.min(8, tag.getInt("waveSize")));
        if (tag.contains("strikeSource")) strikeSource = tag.getInt("strikeSource") == STRIKE_RADAR ? STRIKE_RADAR : STRIKE_CROSSHAIR;
        if (tag.contains("bombStock")) {
            bombStock = Math.max(0, Math.min(CarrierConfig.BOMB_STOCK_MAX, tag.getInt("bombStock")));
        }
        if (tag.contains("assembleTarget")) {
            assembleTarget = Math.max(1, Math.min(8, tag.getInt("assembleTarget")));
            planeCount = assembleTarget;
        } else {
            assembleTarget = planeCount;
        }
        if (tag.contains("assemblePending")) assemblePending = Math.max(0, tag.getInt("assemblePending"));
        if (tag.contains("deckX")) {
            boundDeckPos = new BlockPos(tag.getInt("deckX"), tag.getInt("deckY"), tag.getInt("deckZ"));
        }
        squadrons.clear();
        if (tag.contains("squadrons", 9)) {
            var list = tag.getList("squadrons", 10);
            for (int i = 0; i < list.size(); i++) {
                squadrons.add(CarrierSquadron.load(list.getCompound(i)));
            }
        }
        ensureSquadrons();
        if (tag.contains("fleet")) {
            pendingFleet = tag.getCompound("fleet").copy();
        }
    }
}
