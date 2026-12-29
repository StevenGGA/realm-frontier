package mcc.live;

/** Rows follow the item order in /mccdata/starts.json. */
final class StartGuide {
    private StartGuide() {}

    static String gear(int n, int origin) {
        return switch (n) {
            case 1 -> "铁斧×1「老树的年轮」效率 I\n剪刀×1\n棕色皮革外套×1";
            case 2 -> "铁锄×1「丰收之约」时运 I\n水桶×1\n黄色皮革帽子×1";
            case 3 -> "铁镐×1「师傅的旧镐」耐久 I\n铁剑×1\n旅行者背心×1";
            case 4 -> "扳手×1「第七号扳手」\n望远镜×1\n工程师护目镜×1";
            // Two real stacks. Keep the embedded spell on the book's row even in two-row views.
            case 5 -> "初学者日志×1 魔法飞弹 I" + (origin == 1 ? "（禁施放）" : "")
                    + "\n流浪法师兜帽×1\n日志名「未完成的毕业论文」";
            case 6 -> "钓鱼竿×1「老船长的馈赠」海之眷顾 I\n橡木船×1\n海盗帽×1 水下呼吸 I";
            case 7 -> "弓×1「归途」力量 I\n普通箭×24\n皮革靴子×1 摔落保护 II";
            default -> "";
        };
    }

    static String tip(int n, int origin) {
        return switch (n) {
            case 1 -> origin == 10 ? "用铁斧取木，再剪羊毛做床。" : "先砍原木，再用斧击中敌怪可悟樵夫斧法。";
            case 2 -> "用水桶灌溉，在水边用铁锄开田。";
            case 3 -> "持铁剑右击普通书架登记剑谱，剑会保留。";
            case 4 -> "戴上工程师护目镜，用扳手调整机器朝向。";
            case 5 -> origin == 1 ? "天厌无法施法，日志可留下或交易。"
                    : "装备日志，施放魔法飞弹可悟养气诀。";
            case 6 -> "划船沿河找村庄，靠岸后抛竿钓鱼。";
            case 7 -> origin == 10 ? "灵箭每发耗 12 点法力，留 1 点保命。"
                    : "把弓和箭取到物品栏，拉满弓再松手。";
            default -> "";
        };
    }
}
