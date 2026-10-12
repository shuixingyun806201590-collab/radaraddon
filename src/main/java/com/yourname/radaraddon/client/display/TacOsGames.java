package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.display.TacOsPlaySnap;

/**
 * TAC-OS 轻量小游戏绘制。模拟在 {@link TacOsPlaySnap}（服务端权威）。
 */
public final class TacOsGames {

    private TacOsGames() {}

    public static void paint(App app, PixelCanvas c, int x, int y, int x1, int y1,
                             TacOsPlaySnap g, long now) {
        if (g == null) return;
        switch (app) {
            case REACT -> paintReact(c, x, y, x1, y1, g);
            case MINE -> paintMine(c, x, y, x1, y1, g);
            case SNAKE -> paintSnake(c, x, y, x1, y1, g);
            default -> {}
        }
    }

    private static void paintReact(PixelCanvas c, int x, int y, int x1, int y1, TacOsPlaySnap r) {
        int h = y1 - y;
        c.fill(x, y, x1, y1, 0xFF08140E);
        PpiText.drawTiny(c, "REACT", x + 2, y + 2, 0xFFE8C060);

        int pad = 4;
        int boxY = y + 14;
        int boxH = Math.max(20, h - 36);
        int col = switch (r.reactPhase) {
            case TacOsPlaySnap.REACT_IDLE -> 0xFF2A4030;
            case TacOsPlaySnap.REACT_WAIT -> 0xFF664422;
            case TacOsPlaySnap.REACT_GO -> 0xFF22CC66;
            case TacOsPlaySnap.REACT_RESULT -> 0xFF226644;
            case TacOsPlaySnap.REACT_FAIL -> 0xFFAA3322;
            default -> 0xFF2A4030;
        };
        c.fill(x + pad, boxY, x1 - pad, boxY + boxH, col);

        String tip = switch (r.reactPhase) {
            case TacOsPlaySnap.REACT_IDLE -> "TAP START";
            case TacOsPlaySnap.REACT_WAIT -> "WAIT...";
            case TacOsPlaySnap.REACT_GO -> "TAP NOW!";
            case TacOsPlaySnap.REACT_RESULT -> r.reactLastMs + " MS";
            case TacOsPlaySnap.REACT_FAIL -> "TOO SOON";
            default -> "TAP START";
        };
        PpiText.drawTiny(c, tip, x + pad + 2, boxY + boxH / 2 - 2, 0xFFE8FFE0);

        String foot = "BEST " + (r.reactBestMs < 0 ? "--" : r.reactBestMs) + "  N" + r.reactTries;
        PpiText.drawTiny(c, foot, x + 2, y1 - 10, 0xFF6A8878);
        PpiText.drawTiny(c, "TAP BODY", x + 2, y1 - 18, 0xFF4A7060);
    }

    private static void paintMine(PixelCanvas c, int x, int y, int x1, int y1, TacOsPlaySnap m) {
        int w = x1 - x;
        c.fill(x, y, x1, y1, 0xFF08140E);
        PpiText.drawTiny(c, "MINE", x + 2, y + 2, 0xFFE8C060);

        int btnW = 28;
        int btnX = x1 - btnW - 2;
        c.fill(btnX, y + 1, x1 - 2, y + 10, m.mineFlagMode ? 0xFFAA6644 : 0xFF2A6040);
        PpiText.drawTiny(c, m.mineFlagMode ? "FLG" : "DIG", btnX + 2, y + 2, 0xFFE8FFE0);

        String st;
        if (!m.mineInited) st = "NEW";
        else if (m.mineDead) st = "BOOM";
        else if (m.mineWon) st = "CLEAR";
        else st = m.mineFlagMode ? "FLAG" : "OPEN";
        PpiText.drawTiny(c, st, x + 28, y + 2, m.mineDead ? 0xFFFF6644 : (m.mineWon ? 0xFF3CFF9A : 0xFF6A8878));

        int gridTop = y + 12;
        int gridH = Math.max(16, y1 - gridTop - 2);
        int gridW = Math.max(16, w - 4);
        int cell = Math.min(gridW / TacOsPlaySnap.MINE_N, gridH / TacOsPlaySnap.MINE_N);
        if (cell < 4) cell = 4;
        int ox = x + 2 + (gridW - cell * TacOsPlaySnap.MINE_N) / 2;
        int oy = gridTop;

        for (int gy = 0; gy < TacOsPlaySnap.MINE_N; gy++) {
            for (int gx = 0; gx < TacOsPlaySnap.MINE_N; gx++) {
                int i = gy * TacOsPlaySnap.MINE_N + gx;
                int cx0 = ox + gx * cell;
                int cy0 = oy + gy * cell;
                int cx1 = cx0 + cell - 1;
                int cy1 = cy0 + cell - 1;
                if (m.mineInited && m.mineOpen[i]) {
                    c.fill(cx0, cy0, cx1, cy1, 0xFF1A2A20);
                    if (m.mineBomb[i]) {
                        c.fill(cx0 + 1, cy0 + 1, cx1 - 1, cy1 - 1, 0xFFFF4422);
                    } else if (m.mineNear[i] > 0 && cell >= 6) {
                        int nc = switch (m.mineNear[i]) {
                            case 1 -> 0xFF66AADD;
                            case 2 -> 0xFF3CFF9A;
                            case 3 -> 0xFFFF6644;
                            default -> 0xFFE8C060;
                        };
                        PpiText.drawTiny(c, String.valueOf(m.mineNear[i]), cx0 + 1, cy0 + 1, nc);
                    }
                } else {
                    c.fill(cx0, cy0, cx1, cy1, 0xFF3A5848);
                    c.hLine(cx0, cx1, cy0, 0xFF5A8870);
                    if (m.mineInited && m.mineFlag[i]) {
                        c.fill(cx0 + 1, cy0 + 1, cx1 - 1, cy1 - 1, 0xFFCC5533);
                    }
                }
            }
        }
        PpiText.drawTiny(c, "NEW=TAP TITLE FLG", x + 2, y1 - 9, 0xFF4A7060);
    }

    private static void paintSnake(PixelCanvas c, int x, int y, int x1, int y1, TacOsPlaySnap s) {
        int h = y1 - y;
        c.fill(x, y, x1, y1, 0xFF08140E);
        PpiText.drawTiny(c, "SNAKE", x + 2, y + 2, 0xFFE8C060);
        PpiText.drawTiny(c, "S" + s.snakeScore, x + 36, y + 2, 0xFF3CFF9A);
        if (!s.snakeStarted) {
            PpiText.drawTiny(c, "TAP PLAY", x + 2, y + h / 2, 0xFFA8E0C0);
            return;
        }
        if (!s.snakeAlive) {
            PpiText.drawTiny(c, "DEAD TAP", x + 60, y + 2, 0xFFFF6644);
        } else if (s.snakePaused) {
            PpiText.drawTiny(c, "PAUSE", x + 60, y + 2, 0xFFFFCC66);
        }

        int pad = 18;
        int padX = x1 - pad - 2;
        int padY = y + 14;
        drawPad(c, padX, padY, pad);

        int gridLeft = x + 2;
        int gridTop = y + 12;
        int gridRight = padX - 4;
        int gridBot = y1 - 2;
        int gw = Math.max(8, gridRight - gridLeft);
        int gh = Math.max(8, gridBot - gridTop);
        int cell = Math.min(gw / TacOsPlaySnap.SNAKE_GW, gh / TacOsPlaySnap.SNAKE_GH);
        if (cell < 2) cell = 2;
        int ox = gridLeft;
        int oy = gridTop;

        c.fill(ox, oy, ox + cell * TacOsPlaySnap.SNAKE_GW, oy + cell * TacOsPlaySnap.SNAKE_GH, 0xFF0C1C14);
        int fx = s.snakeFood % TacOsPlaySnap.SNAKE_GW, fy = s.snakeFood / TacOsPlaySnap.SNAKE_GW;
        c.fill(ox + fx * cell, oy + fy * cell, ox + fx * cell + cell - 1, oy + fy * cell + cell - 1, 0xFFFF6644);
        for (int i = 0; i < s.snakeLen; i++) {
            int bx = s.snakeBody[i] % TacOsPlaySnap.SNAKE_GW, by = s.snakeBody[i] / TacOsPlaySnap.SNAKE_GW;
            int col = i == 0 ? 0xFF3CFF9A : 0xFF2A8860;
            c.fill(ox + bx * cell, oy + by * cell, ox + bx * cell + cell - 1, oy + by * cell + cell - 1, col);
        }
    }

    private static void drawPad(PixelCanvas c, int x, int y, int s) {
        int m = s / 3;
        c.fill(x + m, y, x + 2 * m, y + m, 0xFF2A4838);
        c.fill(x, y + m, x + m, y + 2 * m, 0xFF2A4838);
        c.fill(x + m, y + m, x + 2 * m, y + 2 * m, 0xFF3A5848);
        c.fill(x + 2 * m, y + m, x + 3 * m, y + 2 * m, 0xFF2A4838);
        c.fill(x + m, y + 2 * m, x + 2 * m, y + 3 * m, 0xFF2A4838);
        PpiText.drawTiny(c, "^", x + m + 1, y + 1, 0xFFB8FFE0);
        PpiText.drawTiny(c, "<", x + 1, y + m + 1, 0xFFB8FFE0);
        PpiText.drawTiny(c, ">", x + 2 * m + 1, y + m + 1, 0xFFB8FFE0);
        PpiText.drawTiny(c, "v", x + m + 1, y + 2 * m + 1, 0xFFB8FFE0);
    }
}
