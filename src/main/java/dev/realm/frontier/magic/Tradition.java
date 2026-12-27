package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Challenges judge measured motion, never a list of official layouts. */
enum Tradition {
    FIELD(1, "分禾", "农垦领", "收割时要把一垄拨向左仓。向左移至少 1 格。"),
    MINE(2, "提斗", "铁矿镇", "矿斗越过井沿，向上移至少 1.5 格。"),
    COAL(4, "回风", "煤谷", "借回风让煤筐靠近自己。向后移至少 2 格。"),
    STEEL(8, "直轧", "轧钢城", "沿轧道向前移至少 3 格，左右偏移不超过 0.3 格。"),
    CAST(16, "合模", "铸胚镇", "把坯料对准模心。终点距准星不超过 0.6 格。"),
    PORT(32, "引航", "锻造港", "避开岸桩。向右和向前各移至少 2 格。");

    final int bit;
    final String name;
    final String place;
    final String goal;

    Tradition(int bit, String name, String place, String goal) {
        this.bit = bit;
        this.name = name;
        this.place = place;
        this.goal = goal;
    }

    boolean accepts(Weave.V moved) {
        return switch (this) {
            case FIELD -> moved.x() <= -1;
            case MINE -> moved.y() >= 1.5;
            case COAL -> moved.z() <= -2;
            case STEEL -> moved.z() >= 3 && Math.abs(moved.x()) <= 0.3;
            case CAST -> moved.sub(new Weave.V(-1, 0, 1)).length2() <= 0.36;
            case PORT -> moved.x() >= 2 && moved.z() >= 2;
        };
    }

    static void open(ServerPlayer p) {
        Panel.open(p, "异乡见闻 · 用选中的术式演示", (player, ui) -> {
            Practice path = Practice.of(player);
            ui.info(Items.SPYGLASS, "半秒试算", "与九宫试算使用同一情境。圆石在面前三格、右偏一格，准星对准正前方四格。\n用术库选中的作品作答，每地首次成功获得六点性修为。");
            for (Tradition craft : values()) {
                if (!path.heard(craft)) {
                    ui.info(Items.MAP, craft.place + " · 未闻", "到该地市集拜访工匠。");
                } else if (path.solved(craft)) {
                    ui.info(Items.EMERALD, craft.name + " · 已成", craft.place + "\n" + craft.goal);
                } else {
                    String note = "请在术库选用已收录的术式。";
                    if (path.motorRPM() != 0) {
                        Weave.V v = path.active().displacement(path.focus(), path.body());
                        note = String.format(java.util.Locale.ROOT, "向右 %.2f，向上 %.2f，向前 %.2f 格。", v.x(), v.y(), v.z())
                            + (craft.accepts(v) ? "符合要求，点击演示。" : "还需调整。");
                    }
                    ui.add(Items.FEATHER, craft.place + " · " + craft.name, craft.goal + "\n" + note,
                        x -> Practice.of(x).demonstrate(craft));
                }
            }
        });
    }
}
