package dev.realm.frontier;

import dev.realm.frontier.magic.Magic;
import dev.realm.industry.StampingPressBlockEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;

public final class Workshop {
    static boolean pressSpeed(int rpm) {
        return Math.abs(rpm)>=StampingPressBlockEntity.MIN_RPM;
    }
    private static int masterRPM(ServerPlayer p) {
        for(var stack:p.getInventory().items){
            int rpm=MotorBlock.rpm(stack);
            if(rpm!=0)return rpm;
        }
        return 0;
    }
    private static String use(int rpm) {
        if(rpm==0)return "";
        return pressSpeed(rpm)?"\n满足直驱冲压的最低转速，仍需足够应力。"
            :"\n可低速传动，或给引炁炉座供热 5 分钟。直驱冲压至少需 16 RPM。";
    }
    static void page(ServerPlayer p,Panel ui) {
        int speed=Magic.motorRPM(p);
        int master=masterRPM(p);
        ui.info(Frontier.CRYSTAL.get(),"固化 · "+(speed==0?"尚无转向":speed+" RPM"),
            "用紫水晶碎片与铜锭合成空白晶体。先在悟道页试演并保存术式，再选中有转向的术式。\n每块晶体只保留运动方向与转速，可交给其他玩家。");
        ui.add(Items.AMETHYST_SHARD,"刻录至空白晶体","将已选术式写入一块空白晶体。晶体可从动力座取回。"+use(speed),x->record(x,false,speed));
        ui.add(Items.COPPER_INGOT,"母版转印 · "+(master==0?"缺少母版":master+" RPM"),
            "复制主背包第一块已刻录晶体的转速与方向。把想复制的放到快捷栏首格。另需 1 块空白晶体和 1 个铜锭。"+use(master),
            x->record(x,true,master));
        ui.add(Frontier.MOTOR_ITEM.get(),"动力座 · 安装与拆除","合成台上排铜、玻璃、铜；中排安山岩、传动杆、安山岩；下排三个铁锭。\n手持晶体右击装入，空手取回，连接铜环两端。不要并接相反的动力。",x->Panel.open(x,"机械传动",Workshop::factory));
        ui.info(dev.realm.frontier.boiler.ArcaneHeating.HEATER.get().asItem(),"引炁炉座 · 蒸汽锅炉",
            "原生流体储罐底面贴炉座。任意一座右击消耗一枚已刻录晶体，给同一储罐下的炉座续热。空手查看。\n"
            +"每档 5 分钟，每座供热 2 级，最多累积 60 分钟。停机仍耗时。给水泵需独立供能。");
        ui.add(Items.IRON_SWORD,"冲压与锻造","手动值守或让居民接班。无需雇人也能完成两道工艺。",x->Panel.open(x,"工位与生产",Workshop::factory));
        ui.add(Items.POTION,"草药与炼制","同一份草药可以在合成格或 Create 搅拌机完成。",x->Panel.open(x,"配方 · 草药",Workshop::brewing));
        ui.add(Items.AMETHYST_BLOCK,"悟道与试演","返回悟道页选择术式。",x->Frontier.tab(x,3));
    }
    private static void record(ServerPlayer p,boolean copy,int displayed) {
        ItemStack blank=ItemStack.EMPTY,copper=ItemStack.EMPTY;
        int rpm=copy?masterRPM(p):Magic.motorRPM(p);
        var ingot=new ItemStack(Items.COPPER_INGOT);
        for(var stack:p.getInventory().items){
            if(blank.isEmpty()&&stack.is(Frontier.CRYSTAL.get())&&stack.getCount()==1&&MotorBlock.rpm(stack)==0)
                blank=stack;
            if(copy&&ItemStack.isSameItemSameComponents(stack,ingot))copper=stack;
        }
        if(!p.mayBuild())return;
        String result;
        if(rpm!=displayed)result="转速或方向已变化，未扣料。请核对刷新后的工坊页面。";
        else if(rpm==0)result=copy?"缺少已刻录母版":"请选中有转向的已保存术式";
        else if(blank.isEmpty())result="缺少空白晶体";
        else if(copy&&copper.isEmpty())result="转印需要一个铜锭";
        else{
            int value=rpm;
            CustomData.update(DataComponents.CUSTOM_DATA,blank,tag->tag.putInt("rpm",value));
            if(copy)copper.shrink(1);
            p.getInventory().setChanged();
            result="刻录完成  "+value+" RPM";
        }
        p.displayClientMessage(Component.literal(result),true);
    }
    private static void factory(ServerPlayer p,Panel ui){
        ui.info(Items.PAPER,"工厂蓝图","1 张纸合成蓝图。在自己的殖民地里备齐所需物料，选 5×5 平地，右击西北角。面向东方与南方留出空间。");
        ui.info(Items.WATER_BUCKET,"水力路线","蓝图需要冲压机、工棚、小水轮、大小齿轮、传动杆各一件，水桶和 8 圆石。也可自搭水轮传动。");
        ui.info(Frontier.MOTOR_ITEM.get(),"魔力路线","用晶体驱动动力座。对准铜环接传动杆，两端同轴。直驱居民冲压机至少需 16 RPM，留意应力上限。");
        ui.info(Items.IRON_INGOT,"从铁锭到刀坯","6 铁锭＋2 安山岩＋1 传动杆合成居民冲压机。靠近打开面板投料、接过值守并保持面板开启。\n取出铁坯、结束值守再切到刀坯工艺。");
        ui.info(Items.IRON_SWORD,"装柄","工作台或随身合成格中，刀坯＋木棍得到装柄铁刀。刀坯也可用于城际贸易。");
        ui.info(Items.BELL,"招工接班","工棚用上排木板、中排圆石/铁锭/圆石、下排圆石。\n在殖民地登记工棚，选同城空闲居民和机台，授权仓库配送。");
    }
    private static void brewing(ServerPlayer p,Panel ui) {
        ui.info(Items.GLASS_BOTTLE,"手工与机器通用","合成台首行依次摆空瓶、冰块、蜜脾。第二行左、中两格按下列顺序放药材。也可将五样投入动力搅拌机的工作盆。");
        ui.info(Items.GLISTERING_MELON_SLICE,"治疗","加入闪烁的西瓜片与金粒。");
        ui.info(Items.SUGAR,"迅捷","加入糖与羽毛。");
        ui.info(Items.GOLDEN_CARROT,"夜视","加入金胡萝卜与萤石粉。");
        ui.info(Items.MAGMA_CREAM,"抗火","加入岩浆膏与烈焰粉。");
    }
}
