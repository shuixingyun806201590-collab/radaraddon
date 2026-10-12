package com.yourname.radaraddon.radionet;

import java.util.ArrayList;
import java.util.List;

/** APP-6 单位目录（中文名 + 功能码）。顶层类。 */
public final class RadioNatoCatalog {

    public static final byte CAT_AD = 0;
    public static final byte CAT_ARMOR = 1;
    public static final byte CAT_AIR = 2;
    public static final byte CAT_RW = 3;
    public static final byte CAT_UAV = 4;
    public static final byte CAT_INF = 5;
    public static final byte CAT_ENGR = 6;
    public static final byte CAT_ARTY = 7;
    public static final byte CAT_RKT = 8;
    public static final byte CAT_SURV = 9;
    public static final byte CAT_MOR = 10;
    public static final byte CAT_CAV = 11;
    public static final byte CAT_SSM = 12;
    public static final byte CAT_SEC = 13;
    public static final byte CAT_NBC = 14;
    public static final byte CAT_MI = 15;
    public static final byte CAT_EW = 16;
    public static final byte CAT_CSS = 17;

    public static final RadioNatoType[] ALL = {
            t(RadioMarkSnap.FN_AD, CAT_AD, "防空部队"),
            t(RadioMarkSnap.FN_AD_GUN, CAT_AD, "防空机枪"),
            t(RadioMarkSnap.FN_AD_MSL, CAT_AD, "防空导弹"),
            t(RadioMarkSnap.FN_HIMAD, CAT_AD, "中高空防空"),
            t(RadioMarkSnap.FN_AD_COMP, CAT_AD, "混合防空"),
            t(RadioMarkSnap.FN_AD_TGT, CAT_AD, "防空指示"),
            t(RadioMarkSnap.FN_TMD, CAT_AD, "战区导弹防御"),
            t(RadioMarkSnap.FN_AT, CAT_ARMOR, "反装甲"),
            t(RadioMarkSnap.FN_ARMOR, CAT_ARMOR, "装甲部队"),
            t(RadioMarkSnap.FN_ARMOR_AMPH, CAT_ARMOR, "两栖装甲"),
            t(RadioMarkSnap.FN_ARMOR_AMPH_REC, CAT_ARMOR, "两栖装甲维修"),
            t(RadioMarkSnap.FN_TRACK_REC, CAT_ARMOR, "履带维修"),
            t(RadioMarkSnap.FN_WHEEL_ARM, CAT_ARMOR, "轮式装甲"),
            t(RadioMarkSnap.FN_WHEEL_ARM_REC, CAT_ARMOR, "轮式装甲维修"),
            t(RadioMarkSnap.FN_WHEEL_ARM_AMPH, CAT_ARMOR, "两栖轮式装甲"),
            t(RadioMarkSnap.FN_WHEEL_ARM_AMPH_REC, CAT_ARMOR, "两栖轮式维修"),
            t(RadioMarkSnap.FN_AIR, CAT_AIR, "航空部队"),
            t(RadioMarkSnap.FN_AIR_RW, CAT_AIR, "旋翼航空"),
            t(RadioMarkSnap.FN_AIR_FW, CAT_AIR, "固定翼飞机"),
            t(RadioMarkSnap.FN_FW_U, CAT_AIR, "固定翼多用途"),
            t(RadioMarkSnap.FN_FW_A, CAT_AIR, "固定翼攻击机"),
            t(RadioMarkSnap.FN_FW_R, CAT_AIR, "固定翼侦察机"),
            t(RadioMarkSnap.FN_VSTOL, CAT_AIR, "空中速降"),
            t(RadioMarkSnap.FN_RW_A, CAT_RW, "攻击直升机"),
            t(RadioMarkSnap.FN_RW_R, CAT_RW, "侦察直升机"),
            t(RadioMarkSnap.FN_RW_CAV, CAT_RW, "空中侦察直升机"),
            t(RadioMarkSnap.FN_RW_ASW, CAT_RW, "反潜直升机"),
            t(RadioMarkSnap.FN_RW_U, CAT_RW, "多用途直升机"),
            t(RadioMarkSnap.FN_RW_UL, CAT_RW, "轻型多用途直升机"),
            t(RadioMarkSnap.FN_RW_UM, CAT_RW, "中型多用途直升机"),
            t(RadioMarkSnap.FN_RW_UH, CAT_RW, "重型多用途直升机"),
            t(RadioMarkSnap.FN_RW_C2, CAT_RW, "直升机指挥"),
            t(RadioMarkSnap.FN_RW_MED, CAT_RW, "直升机医疗"),
            t(RadioMarkSnap.FN_RW_MCM, CAT_RW, "直升机排雷"),
            t(RadioMarkSnap.FN_RW_SAR, CAT_RW, "直升机搜救"),
            t(RadioMarkSnap.FN_RW_COMP, CAT_RW, "直升机固定翼混合"),
            t(RadioMarkSnap.FN_UAV, CAT_UAV, "无人机部队"),
            t(RadioMarkSnap.FN_UAV_FW, CAT_UAV, "固定翼无人机"),
            t(RadioMarkSnap.FN_UAV_RW, CAT_UAV, "旋翼无人机"),
            t(RadioMarkSnap.FN_INF, CAT_INF, "步兵"),
            t(RadioMarkSnap.FN_INF_L, CAT_INF, "轻步兵"),
            t(RadioMarkSnap.FN_INF_MOT, CAT_INF, "摩托化步兵"),
            t(RadioMarkSnap.FN_INF_MTN, CAT_INF, "山地步兵"),
            t(RadioMarkSnap.FN_INF_ABN, CAT_INF, "空降兵"),
            t(RadioMarkSnap.FN_INF_AASLT, CAT_INF, "空中突击步兵"),
            t(RadioMarkSnap.FN_INF_MECH, CAT_INF, "机械化步兵"),
            t(RadioMarkSnap.FN_INF_NAV, CAT_INF, "海军陆战队"),
            t(RadioMarkSnap.FN_INF_IFV, CAT_INF, "步兵战车"),
            t(RadioMarkSnap.FN_INF_ARC, CAT_INF, "雪地步兵"),
            t(RadioMarkSnap.FN_ENGR, CAT_ENGR, "工兵"),
            t(RadioMarkSnap.FN_ENGR_BR, CAT_ENGR, "桥梁工兵"),
            t(RadioMarkSnap.FN_ENGR_CBT, CAT_ENGR, "战斗工兵"),
            t(RadioMarkSnap.FN_ENGR_CONST, CAT_ENGR, "建筑工兵"),
            t(RadioMarkSnap.FN_ENGR_DIV, CAT_ENGR, "水下工兵"),
            t(RadioMarkSnap.FN_ENGR_DRL, CAT_ENGR, "钻凿工兵"),
            t(RadioMarkSnap.FN_ENGR_NAV, CAT_ENGR, "海军工兵"),
            t(RadioMarkSnap.FN_ENGR_TOPO, CAT_ENGR, "制图工兵"),
            t(RadioMarkSnap.FN_ARTY, CAT_ARTY, "火炮部队"),
            t(RadioMarkSnap.FN_ARTY_SP, CAT_ARTY, "自走火炮"),
            t(RadioMarkSnap.FN_ARTY_AMPH, CAT_ARTY, "两栖火炮"),
            t(RadioMarkSnap.FN_RKT, CAT_RKT, "单管火箭炮"),
            t(RadioMarkSnap.FN_RKT_SP, CAT_RKT, "自走单管火箭"),
            t(RadioMarkSnap.FN_RKT_TRK, CAT_RKT, "车载单管火箭"),
            t(RadioMarkSnap.FN_RKT_TOW, CAT_RKT, "拖运单管火箭"),
            t(RadioMarkSnap.FN_MRL, CAT_RKT, "多管火箭炮"),
            t(RadioMarkSnap.FN_MRL_SP, CAT_RKT, "自走多管火箭"),
            t(RadioMarkSnap.FN_MRL_TRK, CAT_RKT, "车载多管火箭"),
            t(RadioMarkSnap.FN_MRL_TOW, CAT_RKT, "拖运多管火箭"),
            t(RadioMarkSnap.FN_SURVEY, CAT_SURV, "火炮测量"),
            t(RadioMarkSnap.FN_MET, CAT_SURV, "气象观测"),
            t(RadioMarkSnap.FN_TA, CAT_SURV, "目标定位"),
            t(RadioMarkSnap.FN_SOUND, CAT_SURV, "声音定位"),
            t(RadioMarkSnap.FN_OPT, CAT_SURV, "光学定位"),
            t(RadioMarkSnap.FN_RADAR_TA, CAT_SURV, "雷达定位"),
            t(RadioMarkSnap.FN_FIST, CAT_SURV, "侦察定位"),
            t(RadioMarkSnap.FN_FIST_TRK, CAT_SURV, "车载侦察定位"),
            t(RadioMarkSnap.FN_ANGLICO, CAT_SURV, "空中定位"),
            t(RadioMarkSnap.FN_MORTAR, CAT_MOR, "迫击炮"),
            t(RadioMarkSnap.FN_MORTAR_SP, CAT_MOR, "自走迫击炮"),
            t(RadioMarkSnap.FN_MORTAR_TOW, CAT_MOR, "拖运迫击炮"),
            t(RadioMarkSnap.FN_MORTAR_AMPH, CAT_MOR, "两栖迫击炮"),
            t(RadioMarkSnap.FN_CAV, CAT_CAV, "侦察骑兵"),
            t(RadioMarkSnap.FN_CAV_ARM, CAT_CAV, "装甲化侦察"),
            t(RadioMarkSnap.FN_CAV_AMPH, CAT_CAV, "两栖侦察"),
            t(RadioMarkSnap.FN_CAV_D, CAT_CAV, "海上侦察D"),
            t(RadioMarkSnap.FN_CAV_F, CAT_CAV, "海上侦察F"),
            t(RadioMarkSnap.FN_CAV_WHEEL, CAT_CAV, "轮式侦察装甲"),
            t(RadioMarkSnap.FN_LAR, CAT_CAV, "轻型侦察装甲"),
            t(RadioMarkSnap.FN_LRS, CAT_CAV, "远程监控侦察"),
            t(RadioMarkSnap.FN_SSM, CAT_SSM, "地地导弹"),
            t(RadioMarkSnap.FN_SSM_T, CAT_SSM, "战术地地导弹"),
            t(RadioMarkSnap.FN_SSM_S, CAT_SSM, "战略地地导弹"),
            t(RadioMarkSnap.FN_SEC, CAT_SEC, "国内防卫"),
            t(RadioMarkSnap.FN_SEC_RIV, CAT_SEC, "河流防卫"),
            t(RadioMarkSnap.FN_SEC_RR, CAT_SEC, "铁路防卫"),
            t(RadioMarkSnap.FN_SEC_AV, CAT_SEC, "航空防卫"),
            t(RadioMarkSnap.FN_NBC, CAT_NBC, "核生化部队"),
            t(RadioMarkSnap.FN_NBC_D, CAT_NBC, "核生化消除"),
            t(RadioMarkSnap.FN_CHEM, CAT_NBC, "化学部队"),
            t(RadioMarkSnap.FN_CHEM_SD, CAT_NBC, "毒气及消除"),
            t(RadioMarkSnap.FN_CHEM_S, CAT_NBC, "毒气部队"),
            t(RadioMarkSnap.FN_CHEM_R, CAT_NBC, "化学侦察"),
            t(RadioMarkSnap.FN_CHEM_RW, CAT_NBC, "轮式化学侦察"),
            t(RadioMarkSnap.FN_NUC, CAT_NBC, "核武部队"),
            t(RadioMarkSnap.FN_BIO, CAT_NBC, "生化部队"),
            t(RadioMarkSnap.FN_BIO_MOT, CAT_NBC, "摩托化生化侦察"),
            t(RadioMarkSnap.FN_MI, CAT_MI, "情报部队"),
            t(RadioMarkSnap.FN_MI_AE, CAT_MI, "无人机情报"),
            t(RadioMarkSnap.FN_MI_SIG, CAT_MI, "无线电情报"),
            t(RadioMarkSnap.FN_CI, CAT_MI, "情报反制"),
            t(RadioMarkSnap.FN_MI_GSR, CAT_MI, "地面雷达情报"),
            t(RadioMarkSnap.FN_MI_SNS, CAT_MI, "情报传递"),
            t(RadioMarkSnap.FN_MI_SCM, CAT_MI, "情报中控"),
            t(RadioMarkSnap.FN_MI_GSM, CAT_MI, "地面站情报"),
            t(RadioMarkSnap.FN_MI_MET, CAT_MI, "天气情报"),
            t(RadioMarkSnap.FN_MI_OPS, CAT_MI, "行动情报"),
            t(RadioMarkSnap.FN_MI_TE, CAT_MI, "战术情报"),
            t(RadioMarkSnap.FN_JIC, CAT_MI, "联合情报中心"),
            t(RadioMarkSnap.FN_EW, CAT_EW, "电子战"),
            t(RadioMarkSnap.FN_EW_WHEEL, CAT_EW, "电子干扰装甲车"),
            t(RadioMarkSnap.FN_EW_DF, CAT_EW, "电子干扰测向"),
            t(RadioMarkSnap.FN_EW_INT, CAT_EW, "电子干扰拦截"),
            t(RadioMarkSnap.FN_EW_JAM, CAT_EW, "电子干扰台"),
            t(RadioMarkSnap.FN_EW_THE, CAT_EW, "电子战战区支援"),
            t(RadioMarkSnap.FN_EW_CORPS, CAT_EW, "电子战军支援"),
            t(RadioMarkSnap.FN_SIG, CAT_CSS, "通讯"),
            t(RadioMarkSnap.FN_MED, CAT_CSS, "医疗"),
            t(RadioMarkSnap.FN_SUPPLY, CAT_CSS, "补给"),
            t(RadioMarkSnap.FN_TRANS, CAT_CSS, "后勤运输"),
            t(RadioMarkSnap.FN_MAINT, CAT_CSS, "维修"),
            t(RadioMarkSnap.FN_C2, CAT_CSS, "指挥控制"),
            t(RadioMarkSnap.FN_SHIP, CAT_CSS, "舰艇"),
            t(RadioMarkSnap.FN_BUNKER, CAT_CSS, "工事"),
            t(RadioMarkSnap.FN_CONVOY, CAT_CSS, "车队"),
            t(RadioMarkSnap.FN_LASER, CAT_CSS, "激光指示")
    };

    private RadioNatoCatalog() {}

    private static RadioNatoType t(byte fn, byte cat, String zh) {
        return new RadioNatoType(fn, cat, zh);
    }

    public static String catZh(byte cat) {
        return switch (cat) {
            case CAT_AD -> "防空";
            case CAT_ARMOR -> "装甲";
            case CAT_AIR -> "航空";
            case CAT_RW -> "直升机";
            case CAT_UAV -> "无人机";
            case CAT_INF -> "步兵";
            case CAT_ENGR -> "工兵";
            case CAT_ARTY -> "火炮";
            case CAT_RKT -> "火箭";
            case CAT_SURV -> "测量定位";
            case CAT_MOR -> "迫击炮";
            case CAT_CAV -> "侦察";
            case CAT_SSM -> "地地导弹";
            case CAT_SEC -> "国内防卫";
            case CAT_NBC -> "核生化";
            case CAT_MI -> "情报";
            case CAT_EW -> "电子战";
            default -> "支援";
        };
    }

    public static byte[] cats() {
        return new byte[]{
                CAT_AD, CAT_ARMOR, CAT_AIR, CAT_RW, CAT_UAV, CAT_INF, CAT_ENGR, CAT_ARTY,
                CAT_RKT, CAT_SURV, CAT_MOR, CAT_CAV, CAT_SSM, CAT_SEC, CAT_NBC, CAT_MI, CAT_EW, CAT_CSS
        };
    }

    public static List<RadioNatoType> ofCat(byte cat) {
        List<RadioNatoType> out = new ArrayList<>();
        for (RadioNatoType t : ALL) {
            if (t.cat == cat) out.add(t);
        }
        return out;
    }

    public static RadioNatoType byFn(byte fn) {
        int want = fn & 0xFF;
        for (RadioNatoType t : ALL) {
            if ((t.fn & 0xFF) == want) return t;
        }
        return null;
    }
}
