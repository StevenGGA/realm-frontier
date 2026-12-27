package dev.realm.frontier.city;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.WrittenBookContent;

/** Standard written book, no custom client and no automatic execution. */
final class CrownGuide {
    private static MutableComponent stop(String name,String coords){
        return Component.literal("◆ "+name+"\n").withStyle(s->s.withColor(ChatFormatting.DARK_AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/tp @s "+coords)));
    }
    static void give(ServerPlayer p){
        Component one=Component.literal("澄港 · 岛城游记\n\n创造模式，点地名传送。\n\n")
            .append(stop("从空中看全城","0 155 57 180 72"))
            .append(stop("五厂与镇仓","53 -23 57 155 32"))
            .append(stop("市集与运河","-36 -38 25 180 0"))
            .append(stop("王宫前庭","-36 -39 -44 180 -12"))
            .append(stop("铜环学宫","14 -9 6 -149 16"))
            .append(stop("西郊风车","-133 -37 50 172 -13"))
            .append(stop("东港与船坞","84 -2 62 -145 18"))
            .append(stop("双船与灯塔","193 13 -133 28 21"));
        Component two=Component.literal("五厂 · 真实生产\n\n东南镇仓附近使用领主手册，查工业与物流。\n\n刷石、磨选、水洗、压锭轧板，沿链路到动力厂的中央库。\n\n飞远后，区块卸载会使产线暂停。");
        Component three=Component.literal("城外 · 建筑展示\n\n西市设原版村民摊位。\n\n王宫、学宫、田园与东港展示终局布局。停船是静态展品，未接航线。\n\n按两次空格切换飞行。");
        ItemStack book=new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,new WrittenBookContent(Filterable.passThrough("澄港游记"),"澄港城务厅",0,
           List.of(Filterable.passThrough(one),Filterable.passThrough(two),Filterable.passThrough(three)),true));
        if(!p.addItem(book))throw new AssertionError("guide");
    }
}
