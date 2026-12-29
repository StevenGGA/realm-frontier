package mcc.live;

/** Static guide to ArtPractice.apply. ArtBuild.card holds the actual cast values and caps. */
final class CodexLinks {
    private CodexLinks() {}

    private static final String SWORDS = "天地一线、刹那千击、万剑归宗";
    private static final String MAGIC = "术法驱动的奥义（万家灯火除外）";
    private static final String LIGHTS = "万家灯火的治疗与护盾";
    private static final String BOW = "主手持弩时，落日贯城冷却缩短 5%。";
    private static final String SUMMON = "百鬼渡河、万家灯火冷却缩短 4%。";
    private static final String MANA = "法力达到上限的 75% 时，" + MAGIC;

    // One lineage contributes only its highest active entry to each power/infuse group.
    // Independent effects of an ancestor require that ancestor to have been learned.
    private static String power(int level,String arts,int base){
        return arts+"威力提高 "+(base+Math.clamp(level-1,0,4))+"%。";
    }
    private static String infuse(int level,String arts,String effect,int rank){
        return arts+"附带 "+Math.min(3,rank+(level>=4?1:0))+" 级"+effect+"。";
    }

    static String book(int n,int level,int seaLevel) {
        return switch (n) {
            case 0 -> "天地一线冷却缩短 3%。刹那千击起手获得 1 级急速。";
            case 1, 2, 3 -> power(level,"刹那千击", 4 + n - 1);
            case 4 -> power(level,"刹那千击", 7) + "收招时可触发 1 级追击。";
            case 9 -> level>=4?"天地一线获得 2 级会心，完美拔刀倍率提高 0.2。":"天地一线获得 1 级会心，完美拔刀倍率提高 0.1。";
            case 10, 11 -> infuse(level,SWORDS, "破甲", 1 + n - 10);
            case 13, 14 -> power(level,"主手持木剑或石剑时，" + SWORDS, 8 + n - 13);
            case 15 -> "星海无岸起手获得 1 级疾行。";
            case 16 -> "若已学走桩步，星海无岸起手获得 1 级疾行。";
            case 19 -> "法天象地起手获得 1 级坚守。";
            case 20, 21, 22 -> infuse(level,"主手空着时，法天象地", "破甲", 1 + n - 20);
            case 23, 24, 25 -> power(level,"法天象地", 6 + n - 23);
            case 28 -> "法天象地、神机降世起手获得 1 级坚守。";
            case 29 -> "若已学金刚不坏功，法天象地、神机降世起手获得 1 级坚守。";
            case 30, 31, 32 -> power(level,"生命低于一半时，物理驱动的奥义", 8)
                    + (n >= 31 ? "此时还附带 1 级汲取。" : "");
            case 38, 39, 40 -> power(level,SWORDS, 4 + n - 38);
            case 41 -> power(level,"落日贯城", 4);
            case 42, 43, 44, 45 -> power(level,"落日贯城", 4 + n - 41)
                    + (n == 42 ? "附带 1 级会心。" : "若已学鹰眼诀，还附带 1 级会心。");
            case 52 -> "百鬼渡河、万家灯火起手获得 1 级急速。";
            case 54 -> power(level,"神机降世", 6) + BOW;
            case 55, 56, 57 -> power(level,"神机降世", 6 + n - 54)
                    + (n == 55 ? "神机降世冷却缩短 4%。" : "若已学百机诀，神机降世冷却缩短 4%。")
                    + "若已学机括术，" + BOW;
            case 58 -> "术法驱动的奥义冷却缩短 4%，包括万家灯火。";
            case 63 -> power(level,MANA, 5);
            case 64, 65 -> seaLevel>0?power(seaLevel,MANA,5):"先学沧海经才能继承其高法力增伤。";
            case 66 -> power(level,"星海无岸", 8);
            case 67, 68, 69, 70 -> infuse(level,MAGIC, "燃烧", 1 + n - 67);
            case 71, 72, 73, 74 -> power(level,"千里冰封", 4 + n - 71) + infuse(level,MAGIC, "寒霜", 1 + n - 71);
            case 75, 76, 77 -> power(level,"九霄神雷", 4 + n - 75) + infuse(level,MAGIC, "连锁雷", 1 + n - 75);
            case 79 -> power(level,"归墟", 6);
            case 80, 81, 82, 83 -> "归墟冷却缩短 " + (4 + n - 80) + "%。"
                    + (n == 80 ? "" : "若已学移形诀，") + "九霄神雷起手获得 1 级疾行。";
            case 84 -> power(level,"万剑归宗", 6);
            case 85 -> power(level,"万剑归宗", 7) + "附带 1 级追击。";
            case 86 -> power(level,"百鬼渡河", 6);
            case 88, 89 -> power(level,"百鬼渡河", 5 + n - 88);
            case 90 -> SUMMON;
            case 91 -> "施放时百鬼渡河至少存有 1 魂，附带 1 级追击。此魂与功法储魂分开计算。";
            case 92 -> "若已学万灵谱，" + SUMMON;
            case 93 -> "领地人口至少 1 人时，" + LIGHTS + "提高 12%。若已学万灵谱，" + SUMMON;
            case 94 -> LIGHTS + "提高 10%。";
            case 95, 96, 97 -> LIGHTS + "提高 " + (8+2*(n-95)+Math.clamp(level-1,0,4)) + "%。";
            case 98 -> "法力低于上限的 25% 时，" + MAGIC + "附带 1 级汲取。";
            case 99 -> MAGIC + "附带 1 级汲取，不限法力，不与血河经叠加。";
            default -> "";
        };
    }

    static String legacy(int n) {
        return switch (n) {
            case 1 -> "离地时施放法天象地，威力提高 10%。";
            case 2 -> "归墟、星海无岸威力提高 8%。";
            case 3 -> "天地一线、刹那千击、落日贯城、神机降世、万剑归宗附带 1 级燃烧。";
            case 4 -> "刹那千击、神机降世收招时可触发 1 级追击。万剑归宗命中后可触发 1 级追击。";
            case 5 -> "生命低于一半时，除万家灯火外的奥义附带 1 级汲取。";
            case 6 -> "万家灯火起手获得 1 级再生。";
            case 7 -> "九霄神雷、归墟、星海无岸起手获得 1 级疾行。";
            case 8 -> "主手持带有本人制作标记的匠魂装备时，天地一线、法天象地、刹那千击、落日贯城、神机降世、万剑归宗威力提高 7%。";
            case 9 -> "天地一线、法天象地、神机降世起手获得 1 级坚守。";
            case 10 -> "领地人口至少 1 人时，" + LIGHTS + "提高 10%。";
            case 11 -> "万家灯火冷却缩短 5%。";
            case 12 -> "施放前已有再生效果时，" + LIGHTS + "提高 8%。";
            default -> "";
        };
    }
}
