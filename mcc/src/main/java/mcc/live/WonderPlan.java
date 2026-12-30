package mcc.live;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** V2 planning envelopes, measured from the centre of the entrance floor, south side.
 * These are drawing dimensions only. Surveying neither places blocks nor grants completion. */
record WonderPlan(String code, String title, int width, int depth, int bottom, int top,
                  String terrain, String silhouette, String focalPoint, String reference) {
    private static final WonderPlan[] INDEX = {
        new WonderPlan("W01", "悬印书院", 161, 141, -5, 83, "缓坡水台", "双飞檐托一枚悬印，余白倒映墨池", "印下第一张符纸", "Pagoda 染坊、机械师"),
        new WonderPlan("W02", "九霄钟庭", 205, 161, -5, 119, "高台/河岸", "向天扬起的钟翼，九钟悬于不同高度", "主钟钟槌与长射靶轴", "Pagoda 附魔师、配送站"),
        new WonderPlan("W03", "补天阙", 261, 225, -8, 223, "云崖/平原", "长身应龙衔石，爪扣天阙，裂口透空", "石与裂口之间一格天光", "南侧观云坛"),
        new WonderPlan("W04", "慈悲之手", 173, 145, -6, 95, "缓坡", "两掌擎白色修道院，指间通光", "拇指下的救济窗口", "Fortress 食堂、医院、主厨厨房"),
        new WonderPlan("W05", "千圣大教堂", 201, 193, -6, 141, "城北高台", "针尖双塔之间一朵巨大玫瑰窗", "居民名字与彩窗光廊", "Fortress 图书馆"),
        new WonderPlan("W06", "神之遗骸", 281, 249, -6, 235, "北部山丘", "坐地巨神空胸，圣狼三对翼守火", "胸腔悬心与膝下守狼", "南方瞻仰阶"),
        new WonderPlan("W07", "地狱之喉", 181, 165, -51, 92, "山口/人工岩壁", "獠牙颅骨张口吞山", "齿间矿石分流", "Cavern 矿场、冶炼厂"),
        new WonderPlan("W08", "狱心熔炉", 185, 169, -25, 132, "峡谷/人工坑", "八链拽住开裂心脏，悬于深渊", "浇铸模具与心脏液位", "Cavern 铁匠铺、冶炼厂"),
        new WonderPlan("W09", "焚世巨神", 321, 275, -12, 204, "山脊", "疣猪巨兽前蹄跨脊，驮负神殿", "巨獠与背殿之间天光", "山脊南仰望台"),
        new WonderPlan("W10", "尼罗之眼", 181, 151, -8, 90, "沙崖+阶池", "砂崖横向金眼泪落绿洲", "蓝泪与分水盘", "Desert Oasis 种植园、炼金师"),
        new WonderPlan("W11", "冥界之门", 193, 177, -55, 85, "沙台", "地表烈阳巨门，地下反转黑金天平", "天平与名字铭牌", "Desert Oasis 墓园、筛沙工"),
        new WonderPlan("W12", "永恒日轮", 301, 191, -8, 217, "开阔沙台", "两尊黑猫首神像托悬空日冕", "直径181格太阳环透天空", "南侧太阳轴"),
        new WonderPlan("W13", "萤火花冠", 171, 151, -6, 106, "溪边林地", "巨大透明五瓣花举起发光花心", "花心蜂群与装瓶", "Jungle Treehouse 花匠、养蜂人"),
        new WonderPlan("W14", "万兽圣庭", 221, 197, -7, 112, "林间缓坡", "斜向弯曲的远古兽肋，开放天窗", "检疫到缔约观礼轴", "Jungle Treehouse 牧羊人、养牛人"),
        new WonderPlan("W15", "世界树", 441, 401, -20, 420, "开阔山谷", "偏斜巨干分杈，两层森林托月", "透空树冠与月亮", "南根台/树冠安全阶道"),
        new WonderPlan("W16", "万机母巢", 205, 169, -6, 122, "平坦港口", "巨型立体机架咬住动力脊柱", "循环装配近观窗", "Caledonia 机械师、Create Shop"),
        new WonderPlan("W17", "巴别演算机", 221, 193, -6, 147, "港城高台", "阶梯式差分机，穿孔卡穿过数字鼓", "两条争用订单轨", "Caledonia 仓库、配送站、大学"),
        new WonderPlan("W18", "机械利维坦号", 381, 209, -10, 210, "海湾", "双托架承起长378格机械海兽，尾轮下垂", "舰首眼、鳃、背脊", "岸边高台/舰桥"),
        new WonderPlan("W19", "虚空织机", 193, 177, -5, 127, "平坦空谷", "八根黑针对拉紫银悬织框", "回到眼前的垂纱", "Urban Birch 牧羊人、染坊、玻璃工坊"),
        new WonderPlan("W20", "莫比乌斯宫", 221, 201, -6, 136, "丘陵/平地", "双交织带廊从内翻到外", "可见自己刚走过的屋顶", "Urban Birch 大学"),
        new WonderPlan("W21", "万界之匣", 281, 261, -8, 245, "空谷/城市北广场", "六面解开的180格匣，内悬微缩世界", "不同深度的星海裂缝", "地面星轨庭/侧面观景台")
    };
    static WonderPlan of(int nation, int site) {
        return INDEX[nation * 3 + site];
    }
    String size() {
        return width+"×"+depth+"×"+(top-bottom+1);
    }
    String heightProblem(Level level, BlockPos pos) {
        int above=pos.getY()+top+1-level.getMaxBuildHeight();
        int below=level.getMinBuildHeight()-pos.getY()-bottom;
        if(above>0)return "超出世界顶端 "+above+" 格，请降低入口";
        if(below>0)return "地基超出世界底部 "+below+" 格，请抬高入口";
        return "";
    }
    String extent(BlockPos pos) {
        int west=pos.getX()-width/2;
        return "X "+west+"…"+(west+width-1)+"   Z "+(pos.getZ()-depth+1)+"…"+pos.getZ()
             +"   Y "+(pos.getY()+bottom)+"…"+(pos.getY()+top);
    }
}
