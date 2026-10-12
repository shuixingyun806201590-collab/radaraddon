package com.yourname.radaraddon.display;

import java.util.ArrayDeque;
import java.util.Random;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;

/**
 * TAC-OS 小游戏 + RADIO 墙屏叠加。独立顶层类，供 C2S/S2C / 服务端模拟共用。
 */
public final class TacOsPlaySnap {

    public static final int KIND_REACT = 0;
    public static final int KIND_MINE = 1;
    public static final int KIND_SNAKE = 2;

    public static final byte REACT_IDLE = 0;
    public static final byte REACT_WAIT = 1;
    public static final byte REACT_GO = 2;
    public static final byte REACT_RESULT = 3;
    public static final byte REACT_FAIL = 4;

    public static final int MINE_N = 8;
    public static final int MINE_CELLS = MINE_N * MINE_N;
    public static final int MINE_BOMBS = 10;

    public static final int SNAKE_GW = 12;
    public static final int SNAKE_GH = 10;
    public static final int SNAKE_CELLS = SNAKE_GW * SNAKE_GH;
    public static final int SNAKE_STEP_MS = 150;

    public byte reactPhase;
    public long reactWaitUntilMs;
    public long reactGoAtMs;
    public int reactLastMs = -1;
    public int reactBestMs = -1;
    public int reactTries;

    public boolean mineInited;
    public boolean mineFlagMode;
    public boolean mineDead;
    public boolean mineWon;
    public final boolean[] mineBomb = new boolean[MINE_CELLS];
    public final boolean[] mineOpen = new boolean[MINE_CELLS];
    public final boolean[] mineFlag = new boolean[MINE_CELLS];
    public final int[] mineNear = new int[MINE_CELLS];

    public final int[] snakeBody = new int[SNAKE_CELLS];
    public int snakeLen;
    public int snakeDir;
    public int snakeNextDir;
    public int snakeFood;
    public int snakeScore;
    public boolean snakeAlive;
    public boolean snakePaused;
    public boolean snakeStarted;
    public long snakeLastStepMs;

    public boolean crtOpen;
    public String crtName = "";
    public int radioFreq;

    private final Random rng = new Random();

    public boolean snakeLive() {
        return snakeStarted && snakeAlive && !snakePaused;
    }

    public static void write(FriendlyByteBuf buf, TacOsPlaySnap s) {
        if (s == null) {
            buf.writeBoolean(false);
            return;
        }
        buf.writeBoolean(true);
        buf.writeByte(s.reactPhase);
        buf.writeLong(s.reactWaitUntilMs);
        buf.writeLong(s.reactGoAtMs);
        buf.writeShort(Mth.clamp(s.reactLastMs, -1, 9999));
        buf.writeShort(Mth.clamp(s.reactBestMs, -1, 9999));
        buf.writeVarInt(Mth.clamp(s.reactTries, 0, 99999));

        int mineFlags = (s.mineInited ? 1 : 0) | (s.mineFlagMode ? 2 : 0)
                | (s.mineDead ? 4 : 0) | (s.mineWon ? 8 : 0);
        buf.writeByte(mineFlags);
        writeBits(buf, s.mineBomb);
        writeBits(buf, s.mineOpen);
        writeBits(buf, s.mineFlag);

        int snakeFlags = (s.snakeAlive ? 1 : 0) | (s.snakePaused ? 2 : 0) | (s.snakeStarted ? 4 : 0);
        buf.writeByte(snakeFlags);
        buf.writeByte(Mth.clamp(s.snakeLen, 0, SNAKE_CELLS));
        buf.writeByte(s.snakeDir & 3);
        buf.writeByte(s.snakeNextDir & 3);
        buf.writeByte(Mth.clamp(s.snakeFood, 0, SNAKE_CELLS - 1));
        buf.writeByte(Mth.clamp(s.snakeScore, 0, 250));
        buf.writeLong(s.snakeLastStepMs);
        int n = Mth.clamp(s.snakeLen, 0, SNAKE_CELLS);
        for (int i = 0; i < n; i++) {
            buf.writeByte(Mth.clamp(s.snakeBody[i], 0, SNAKE_CELLS - 1));
        }

        buf.writeBoolean(s.crtOpen);
        String name = s.crtName == null ? "" : s.crtName;
        if (name.length() > 16) name = name.substring(0, 16);
        buf.writeUtf(name, 16);
        buf.writeByte(Mth.clamp(s.radioFreq, 0, 99));
    }

    public static TacOsPlaySnap read(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        TacOsPlaySnap s = new TacOsPlaySnap();
        s.reactPhase = buf.readByte();
        s.reactWaitUntilMs = buf.readLong();
        s.reactGoAtMs = buf.readLong();
        s.reactLastMs = buf.readShort();
        s.reactBestMs = buf.readShort();
        s.reactTries = buf.readVarInt();

        int mineFlags = buf.readUnsignedByte();
        s.mineInited = (mineFlags & 1) != 0;
        s.mineFlagMode = (mineFlags & 2) != 0;
        s.mineDead = (mineFlags & 4) != 0;
        s.mineWon = (mineFlags & 8) != 0;
        readBits(buf, s.mineBomb);
        readBits(buf, s.mineOpen);
        readBits(buf, s.mineFlag);
        s.recomputeMineNear();

        int snakeFlags = buf.readUnsignedByte();
        s.snakeAlive = (snakeFlags & 1) != 0;
        s.snakePaused = (snakeFlags & 2) != 0;
        s.snakeStarted = (snakeFlags & 4) != 0;
        s.snakeLen = Mth.clamp(buf.readUnsignedByte(), 0, SNAKE_CELLS);
        s.snakeDir = buf.readUnsignedByte() & 3;
        s.snakeNextDir = buf.readUnsignedByte() & 3;
        s.snakeFood = Mth.clamp(buf.readUnsignedByte(), 0, SNAKE_CELLS - 1);
        s.snakeScore = buf.readUnsignedByte();
        s.snakeLastStepMs = buf.readLong();
        for (int i = 0; i < s.snakeLen; i++) {
            s.snakeBody[i] = Mth.clamp(buf.readUnsignedByte(), 0, SNAKE_CELLS - 1);
        }

        s.crtOpen = buf.readBoolean();
        s.crtName = buf.readUtf(16);
        s.radioFreq = buf.readUnsignedByte();
        return s;
    }

    public void applyFrom(TacOsPlaySnap src) {
        if (src == null) return;
        reactPhase = src.reactPhase;
        reactWaitUntilMs = src.reactWaitUntilMs;
        reactGoAtMs = src.reactGoAtMs;
        reactLastMs = src.reactLastMs;
        reactBestMs = src.reactBestMs;
        reactTries = src.reactTries;
        mineInited = src.mineInited;
        mineFlagMode = src.mineFlagMode;
        mineDead = src.mineDead;
        mineWon = src.mineWon;
        System.arraycopy(src.mineBomb, 0, mineBomb, 0, MINE_CELLS);
        System.arraycopy(src.mineOpen, 0, mineOpen, 0, MINE_CELLS);
        System.arraycopy(src.mineFlag, 0, mineFlag, 0, MINE_CELLS);
        System.arraycopy(src.mineNear, 0, mineNear, 0, MINE_CELLS);
        snakeLen = src.snakeLen;
        snakeDir = src.snakeDir;
        snakeNextDir = src.snakeNextDir;
        snakeFood = src.snakeFood;
        snakeScore = src.snakeScore;
        snakeAlive = src.snakeAlive;
        snakePaused = src.snakePaused;
        snakeStarted = src.snakeStarted;
        snakeLastStepMs = src.snakeLastStepMs;
        System.arraycopy(src.snakeBody, 0, snakeBody, 0, SNAKE_CELLS);
        crtOpen = src.crtOpen;
        crtName = src.crtName == null ? "" : src.crtName;
        radioFreq = src.radioFreq;
    }

    /** @return true 若状态变化 */
    public boolean click(int kind, int lx, int ly, int bw, int bh, long now, int extraMs) {
        return switch (kind) {
            case KIND_REACT -> clickReact(now, extraMs);
            case KIND_MINE -> clickMine(lx, ly, bw, bh);
            case KIND_SNAKE -> clickSnake(lx, ly, bw, bh, now);
            default -> false;
        };
    }

    /** WAIT→GO；贪吃蛇步进。 */
    public boolean tick(long now) {
        boolean dirty = false;
        if (reactPhase == REACT_WAIT && now >= reactWaitUntilMs) {
            reactPhase = REACT_GO;
            reactGoAtMs = now;
            dirty = true;
        }
        if (snakeLive()) {
            if (snakeLastStepMs == 0L) snakeLastStepMs = now;
            if (now - snakeLastStepMs >= SNAKE_STEP_MS) {
                snakeLastStepMs = now;
                snakeStep();
                dirty = true;
            }
        }
        return dirty;
    }

    public boolean setCrt(boolean open, String name) {
        String n = name == null ? "" : name;
        if (n.length() > 16) n = n.substring(0, 16);
        if (crtOpen == open && n.equals(crtName)) return false;
        crtOpen = open;
        crtName = open ? n : "";
        return true;
    }

    public boolean setRadio(boolean open, String name, int freq) {
        boolean dirty = setCrt(open, name);
        int f = Mth.clamp(freq, 0, 99);
        if (radioFreq != f) {
            radioFreq = f;
            dirty = true;
        }
        return dirty;
    }

    private boolean clickReact(long now, int extraMs) {
        switch (reactPhase) {
            case REACT_IDLE, REACT_RESULT, REACT_FAIL -> {
                reactPhase = REACT_WAIT;
                reactWaitUntilMs = now + 800 + rng.nextInt(2200);
                return true;
            }
            case REACT_WAIT -> {
                reactPhase = REACT_FAIL;
                reactTries++;
                return true;
            }
            case REACT_GO -> {
                int ms = extraMs > 0 ? extraMs : (int) Math.min(9999, now - reactGoAtMs);
                ms = Mth.clamp(ms, 0, 9999);
                reactLastMs = ms;
                reactTries++;
                if (reactBestMs < 0 || ms < reactBestMs) reactBestMs = ms;
                reactPhase = REACT_RESULT;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private boolean clickMine(int lx, int ly, int bw, int bh) {
        if (!mineInited) {
            newMine();
            return true;
        }
        if (ly < 11) {
            int btnW = 28;
            if (lx >= bw - btnW - 2) {
                mineFlagMode = !mineFlagMode;
                return true;
            }
            if (lx < 40) {
                newMine();
                return true;
            }
            return true;
        }
        if (mineDead || mineWon) {
            newMine();
            return true;
        }
        int gridTop = 12;
        int gridH = Math.max(16, bh - gridTop - 2);
        int gridW = Math.max(16, bw - 4);
        int cell = Math.min(gridW / MINE_N, gridH / MINE_N);
        if (cell < 4) cell = 4;
        int ox = 2 + (gridW - cell * MINE_N) / 2;
        int oy = gridTop;
        int gx = (lx - ox) / cell;
        int gy = (ly - oy) / cell;
        if (gx < 0 || gy < 0 || gx >= MINE_N || gy >= MINE_N) return true;
        int i = gy * MINE_N + gx;
        if (mineFlagMode) {
            if (!mineOpen[i]) mineFlag[i] = !mineFlag[i];
            return true;
        }
        if (mineFlag[i] || mineOpen[i]) return true;
        if (mineBomb[i]) {
            mineOpen[i] = true;
            mineDead = true;
            for (int j = 0; j < MINE_CELLS; j++) {
                if (mineBomb[j]) mineOpen[j] = true;
            }
            return true;
        }
        floodMine(gx, gy);
        checkMineWin();
        return true;
    }

    private boolean clickSnake(int lx, int ly, int bw, int bh, long now) {
        if (!snakeStarted || !snakeAlive) {
            resetSnake();
            snakeLastStepMs = now;
            return true;
        }
        int pad = 18;
        int padX = bw - pad - 2;
        int padY = 14;
        if (lx >= padX && ly >= padY && lx < padX + pad && ly < padY + pad) {
            int m = pad / 3;
            if (m < 1) m = 1;
            int cx = (lx - padX) / m;
            int cy = (ly - padY) / m;
            if (cx == 1 && cy == 0) setSnakeDir(0);
            else if (cx == 0 && cy == 1) setSnakeDir(3);
            else if (cx == 2 && cy == 1) setSnakeDir(1);
            else if (cx == 1 && cy == 2) setSnakeDir(2);
            else if (cx == 1 && cy == 1) snakePaused = !snakePaused;
            return true;
        }
        if (ly > 12) snakePaused = !snakePaused;
        return true;
    }

    private void newMine() {
        for (int i = 0; i < MINE_CELLS; i++) {
            mineBomb[i] = mineOpen[i] = mineFlag[i] = false;
            mineNear[i] = 0;
        }
        int left = MINE_BOMBS;
        while (left > 0) {
            int i = rng.nextInt(MINE_CELLS);
            if (mineBomb[i]) continue;
            mineBomb[i] = true;
            left--;
        }
        recomputeMineNear();
        mineFlagMode = false;
        mineDead = false;
        mineWon = false;
        mineInited = true;
    }

    private void recomputeMineNear() {
        for (int y = 0; y < MINE_N; y++) {
            for (int x = 0; x < MINE_N; x++) {
                int i = y * MINE_N + x;
                if (mineBomb[i]) {
                    mineNear[i] = 0;
                    continue;
                }
                int c = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= MINE_N || ny >= MINE_N) continue;
                        if (mineBomb[ny * MINE_N + nx]) c++;
                    }
                }
                mineNear[i] = c;
            }
        }
    }

    private void checkMineWin() {
        int closedSafe = 0;
        for (int i = 0; i < MINE_CELLS; i++) {
            if (!mineBomb[i] && !mineOpen[i]) closedSafe++;
        }
        if (closedSafe == 0) mineWon = true;
    }

    private void floodMine(int x, int y) {
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(y * MINE_N + x);
        while (!q.isEmpty()) {
            int i = q.removeFirst();
            if (mineOpen[i] || mineFlag[i] || mineBomb[i]) continue;
            mineOpen[i] = true;
            if (mineNear[i] != 0) continue;
            int cx = i % MINE_N, cy = i / MINE_N;
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = cx + dx, ny = cy + dy;
                    if (nx < 0 || ny < 0 || nx >= MINE_N || ny >= MINE_N) continue;
                    int ni = ny * MINE_N + nx;
                    if (!mineOpen[ni] && !mineFlag[ni] && !mineBomb[ni]) q.add(ni);
                }
            }
        }
    }

    private void resetSnake() {
        snakeLen = 3;
        snakeBody[0] = (SNAKE_GH / 2) * SNAKE_GW + SNAKE_GW / 2;
        snakeBody[1] = snakeBody[0] - 1;
        snakeBody[2] = snakeBody[1] - 1;
        snakeDir = 1;
        snakeNextDir = 1;
        snakeAlive = true;
        snakePaused = false;
        snakeStarted = true;
        snakeScore = 0;
        snakeLastStepMs = 0L;
        placeFood();
    }

    private void placeFood() {
        for (int tries = 0; tries < 200; tries++) {
            int f = rng.nextInt(SNAKE_CELLS);
            boolean ok = true;
            for (int i = 0; i < snakeLen; i++) {
                if (snakeBody[i] == f) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                snakeFood = f;
                return;
            }
        }
        snakeFood = 0;
    }

    private void snakeStep() {
        if (!snakeAlive || snakePaused || !snakeStarted) return;
        snakeDir = snakeNextDir;
        int hx = snakeBody[0] % SNAKE_GW;
        int hy = snakeBody[0] / SNAKE_GW;
        int nx = hx + (snakeDir == 1 ? 1 : snakeDir == 3 ? -1 : 0);
        int ny = hy + (snakeDir == 2 ? 1 : snakeDir == 0 ? -1 : 0);
        if (nx < 0 || ny < 0 || nx >= SNAKE_GW || ny >= SNAKE_GH) {
            snakeAlive = false;
            return;
        }
        int nh = ny * SNAKE_GW + nx;
        for (int i = 0; i < snakeLen; i++) {
            if (snakeBody[i] == nh) {
                snakeAlive = false;
                return;
            }
        }
        boolean grow = nh == snakeFood;
        for (int i = snakeLen - (grow ? 0 : 1); i > 0; i--) {
            if (i < snakeBody.length) snakeBody[i] = snakeBody[i - 1];
        }
        snakeBody[0] = nh;
        if (grow) {
            if (snakeLen < snakeBody.length) snakeLen++;
            snakeScore++;
            placeFood();
        }
    }

    private void setSnakeDir(int d) {
        if ((snakeDir + 2) % 4 == d) return;
        snakeNextDir = d;
    }

    private static void writeBits(FriendlyByteBuf buf, boolean[] a) {
        long v = 0L;
        int n = Math.min(64, a.length);
        for (int i = 0; i < n; i++) {
            if (a[i]) v |= 1L << i;
        }
        buf.writeLong(v);
    }

    private static void readBits(FriendlyByteBuf buf, boolean[] a) {
        long v = buf.readLong();
        int n = Math.min(64, a.length);
        for (int i = 0; i < n; i++) {
            a[i] = ((v >>> i) & 1L) != 0L;
        }
    }
}
