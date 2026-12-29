package com.yourname.radaraddon.radionet;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 同 IFF 网标记。末尾 affiliation/function/source 为协议 316。 */
public final class RadioMarkSnap {

    public static final byte AFF_HOSTILE = 0;
    public static final byte AFF_FRIEND = 1;
    public static final byte AFF_UNKNOWN = 2;
    public static final byte AFF_NEUTRAL = 3;

    public static final byte FN_UNKNOWN = 0;
    public static final byte FN_INF = 1;
    public static final byte FN_ARMOR = 2;
    public static final byte FN_ARTY = 3;
    public static final byte FN_SHIP = 4;
    public static final byte FN_BUNKER = 5;
    public static final byte FN_CONVOY = 6;
    public static final byte FN_AIR = 7;
    public static final byte FN_C2 = 8;
    public static final byte FN_LASER = 9;
    public static final byte FN_AD = 10;
    public static final byte FN_AD_GUN = 11;
    public static final byte FN_AD_MSL = 12;
    public static final byte FN_HIMAD = 13;
    public static final byte FN_AD_COMP = 14;
    public static final byte FN_AD_TGT = 15;
    public static final byte FN_TMD = 16;
    public static final byte FN_AT = 17;
    public static final byte FN_ARMOR_AMPH = 19;
    public static final byte FN_ARMOR_AMPH_REC = 20;
    public static final byte FN_TRACK_REC = 21;
    public static final byte FN_WHEEL_ARM = 22;
    public static final byte FN_WHEEL_ARM_REC = 23;
    public static final byte FN_WHEEL_ARM_AMPH = 24;
    public static final byte FN_WHEEL_ARM_AMPH_REC = 25;
    public static final byte FN_AIR_RW = 26;
    public static final byte FN_AIR_FW = 27;
    public static final byte FN_FW_U = 28;
    public static final byte FN_FW_A = 29;
    public static final byte FN_FW_R = 30;
    public static final byte FN_RW_A = 31;
    public static final byte FN_RW_R = 32;
    public static final byte FN_RW_CAV = 33;
    public static final byte FN_RW_ASW = 34;
    public static final byte FN_RW_U = 35;
    public static final byte FN_RW_UL = 36;
    public static final byte FN_RW_UM = 37;
    public static final byte FN_RW_UH = 38;
    public static final byte FN_RW_C2 = 39;
    public static final byte FN_RW_MED = 40;
    public static final byte FN_RW_MCM = 41;
    public static final byte FN_RW_SAR = 42;
    public static final byte FN_RW_COMP = 43;
    public static final byte FN_VSTOL = 44;
    public static final byte FN_UAV = 45;
    public static final byte FN_UAV_FW = 46;
    public static final byte FN_UAV_RW = 47;
    public static final byte FN_INF_L = 48;
    public static final byte FN_INF_MOT = 49;
    public static final byte FN_INF_MTN = 50;
    public static final byte FN_INF_ABN = 51;
    public static final byte FN_INF_AASLT = 52;
    public static final byte FN_INF_MECH = 53;
    public static final byte FN_INF_NAV = 54;
    public static final byte FN_INF_IFV = 55;
    public static final byte FN_INF_ARC = 56;
    public static final byte FN_ENGR = 57;
    public static final byte FN_ENGR_BR = 58;
    public static final byte FN_ENGR_CBT = 59;
    public static final byte FN_ENGR_CONST = 60;
    public static final byte FN_ENGR_DIV = 61;
    public static final byte FN_ENGR_DRL = 62;
    public static final byte FN_ENGR_NAV = 63;
    public static final byte FN_ENGR_TOPO = 64;
    public static final byte FN_ARTY_SP = 66;
    public static final byte FN_ARTY_AMPH = 67;
    public static final byte FN_RKT = 68;
    public static final byte FN_RKT_SP = 69;
    public static final byte FN_RKT_TRK = 70;
    public static final byte FN_RKT_TOW = 71;
    public static final byte FN_MRL = 72;
    public static final byte FN_MRL_SP = 73;
    public static final byte FN_MRL_TRK = 74;
    public static final byte FN_MRL_TOW = 75;
    public static final byte FN_SURVEY = 76;
    public static final byte FN_MET = 77;
    public static final byte FN_TA = 78;
    public static final byte FN_SOUND = 79;
    public static final byte FN_OPT = 80;
    public static final byte FN_RADAR_TA = 81;
    public static final byte FN_FIST = 82;
    public static final byte FN_FIST_TRK = 83;
    public static final byte FN_ANGLICO = 84;
    public static final byte FN_MORTAR = 85;
    public static final byte FN_MORTAR_SP = 86;
    public static final byte FN_MORTAR_TOW = 87;
    public static final byte FN_MORTAR_AMPH = 88;
    public static final byte FN_CAV = 89;
    public static final byte FN_CAV_ARM = 90;
    public static final byte FN_CAV_AMPH = 91;
    public static final byte FN_CAV_D = 92;
    public static final byte FN_CAV_F = 93;
    public static final byte FN_CAV_WHEEL = 94;
    public static final byte FN_LAR = 95;
    public static final byte FN_LRS = 96;
    public static final byte FN_SSM = 97;
    public static final byte FN_SSM_T = 98;
    public static final byte FN_SSM_S = 99;
    public static final byte FN_SEC = 100;
    public static final byte FN_SEC_RIV = 101;
    public static final byte FN_SEC_RR = 102;
    public static final byte FN_SEC_AV = 103;
    public static final byte FN_NBC = 104;
    public static final byte FN_NBC_D = 105;
    public static final byte FN_CHEM = 106;
    public static final byte FN_CHEM_SD = 107;
    public static final byte FN_CHEM_S = 108;
    public static final byte FN_CHEM_R = 109;
    public static final byte FN_CHEM_RW = 110;
    public static final byte FN_NUC = 111;
    public static final byte FN_BIO = 112;
    public static final byte FN_BIO_MOT = 113;
    public static final byte FN_MI = 114;
    public static final byte FN_MI_AE = 115;
    public static final byte FN_MI_SIG = 116;
    public static final byte FN_CI = 117;
    public static final byte FN_MI_GSR = 118;
    public static final byte FN_MI_SNS = 119;
    public static final byte FN_MI_SCM = 120;
    public static final byte FN_MI_GSM = 121;
    public static final byte FN_MI_MET = 122;
    public static final byte FN_MI_OPS = 123;
    public static final byte FN_MI_TE = 124;
    public static final byte FN_JIC = 125;
    public static final byte FN_EW = 126;
    public static final byte FN_EW_WHEEL = 127;
    public static final byte FN_EW_DF = (byte) 128;
    public static final byte FN_EW_INT = (byte) 129;
    public static final byte FN_EW_JAM = (byte) 130;
    public static final byte FN_EW_THE = (byte) 131;
    public static final byte FN_EW_CORPS = (byte) 132;
    public static final byte FN_SIG = (byte) 133;
    public static final byte FN_MED = (byte) 134;
    public static final byte FN_SUPPLY = (byte) 135;
    public static final byte FN_TRANS = (byte) 136;
    public static final byte FN_MAINT = (byte) 137;

    public static final byte SRC_WALKIE = 0;
    public static final byte SRC_LASER = 1;

    public UUID owner = new UUID(0, 0);
    public String ownerName = "";
    public int iff;
    public int code;
    public double x;
    public double y;
    public double z;
    public long createdTick;
    public byte affiliation;
    public byte function;
    public byte source;

    /** Display codes indexed by the unsigned protocol ID. Slots 18 and 65 are reserved. */
    private static final String[] SHORT_CODES = {
            "", "INF", "ARM", "ARTY", "SHIP", "BKR", "CNV", "AIR", "C2", "LSR",
            "AD", "AAA", "SAM", "H/M", "G/M", "DIR", "TMD", "AT", "", "AMPH",
            "A/R", "T/R", "W/A", "W/R", "W/AM", "WA/R", "RW", "FW", "FW/U", "FW/A",
            "FW/R", "RW/A", "RW/R", "CAV", "ASW", "RW/U", "UL", "UM", "UH", "C2",
            "MED", "MCM", "SAR", "COMP", "VSTOL", "UAV", "U/FW", "U/RW", "L", "MOT",
            "MTN", "ABN", "AASLT", "MECH", "NAV", "IFV", "ARC", "ENGR", "BR", "CBT",
            "CONST", "DIV", "DRL", "NAV", "TOPO", "", "SP", "AMPH", "RKT", "R/SP",
            "R/TRK", "R/TOW", "MRL", "M/SP", "M/TRK", "M/TOW", "SURV", "MET", "TA", "SND",
            "OPT", "RAD", "FIST", "F/TRK", "ANGL", "MOR", "M/SP", "M/TOW", "M/AM", "CAV",
            "ARM", "AMPH", "D", "F", "WHL", "LAR", "LRS", "SSM", "TAC", "STR",
            "SEC", "RIV", "RR", "AV", "NBC", "NBC/D", "CHEM", "SD", "S", "R",
            "RW", "NUC", "BIO", "B/M", "MI", "AE", "SIG", "CI", "GSR", "SNS",
            "SCM", "GSM", "MET", "OPS", "TE", "JIC", "EW", "WHL", "DF", "INT",
            "JAM", "THE", "CORPS", "SIG", "MED", "SUP", "TRANS", "MAINT"
    };

    public static String shortCode(byte function) {
        int id = function & 255;
        return id < SHORT_CODES.length ? SHORT_CODES[id] : "";
    }

    public static int packMeta(byte affiliation, byte function, byte source) {
        return (affiliation & 0xFF) | ((function & 0xFF) << 8) | ((source & 0xFF) << 16);
    }

    public static byte affOf(int meta) {
        return (byte) (meta & 0xFF);
    }

    public static byte fnOf(int meta) {
        return (byte) ((meta >> 8) & 0xFF);
    }

    public static byte srcOf(int meta) {
        return (byte) ((meta >> 16) & 0xFF);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(owner == null ? new UUID(0, 0) : owner);
        buf.writeUtf(ownerName == null ? "" : ownerName, 32);
        buf.writeVarInt(iff);
        buf.writeVarInt(code);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeLong(createdTick);
        buf.writeByte(affiliation);
        buf.writeByte(function);
        buf.writeByte(source);
    }

    public static RadioMarkSnap read(FriendlyByteBuf buf) {
        RadioMarkSnap s = new RadioMarkSnap();
        s.owner = buf.readUUID();
        s.ownerName = buf.readUtf(32);
        s.iff = buf.readVarInt();
        s.code = buf.readVarInt();
        s.x = buf.readDouble();
        s.y = buf.readDouble();
        s.z = buf.readDouble();
        s.createdTick = buf.readLong();
        s.affiliation = buf.readByte();
        s.function = buf.readByte();
        s.source = buf.readByte();
        return s;
    }
}
