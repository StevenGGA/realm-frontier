package dev.realm.frontier;

import com.steven.realmcore.RealmSavedData;
import com.steven.realmcore.domain.RealmRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

final class Campaign {
    private record Goal(String id,String name,String hint){}
    private static final Goal[] GOALS={
        new Goal("minecraft:stone_pickaxe","开荒","制作一把石镐。"),
        new Goal("realmfrontier:flow_wand","初识浊气","木棍与木板制成引气杖。"),
        new Goal("minecraft:barrel","开仓","用木板与台阶造木桶。"),
        new Goal("minecraft:iron_ingot","冶炼","获取铁锭。"),
        new Goal("realmcore:construction_ledger","建设","纸、木棍与木炭制成施工验收手册。"),
        new Goal("create:shaft","传动","准备 Create 传动杆。"),
        new Goal("realmindustry:stamping_press","起步工厂","准备居民冲压机。"),
        new Goal("realmindustry:stamped_blank","第一次冲压","生产或取得铁坯。"),
        new Goal("realmindustry:forged_knife","第一把铁刀","装柄并持有一把铁刀。"),
        new Goal("realmfrontier:memory_crystal","固化","刻录一块可提供动力的晶体。"),
        new Goal("minecraft:potion","酿造","取得一瓶药水。"),
        new Goal("create:track","架设支线","制作或获取列车轨道。"),
        new Goal("minecraft:chest_boat","启航","备一条运输船。"),
        new Goal("minecraft:blaze_rod","越过界门","取得烈焰棒。"),
        new Goal("minecraft:dragon_breath","末地","收集龙息。")
    };
    static void register(){NeoForge.EVENT_BUS.addListener(Campaign::observe);}
    private static void observe(PlayerTickEvent.Post event) {
        if(!(event.getEntity() instanceof ServerPlayer p)||p.tickCount%40!=0||p.isFakePlayer()||p.isSpectator())return;
        var root=p.getPersistentData();var keep=root.getCompound(Player.PERSISTED_NBT_TAG);
        int flags=keep.getInt("RealmMilestones"),newFlags=flags;
        for(int i=0;i<GOALS.length;i++){
            if((flags&(1<<i))!=0)continue;
            var id=ResourceLocation.parse(GOALS[i].id);
            if(p.getInventory().items.stream().anyMatch(s->!s.isEmpty()&&
                    (id.getPath().equals("chest_boat")?s.getItem() instanceof BoatItem&&BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().contains("chest"):
                    BuiltInRegistries.ITEM.getKey(s.getItem()).equals(id)&&(!s.is(Frontier.CRYSTAL.get())||MotorBlock.rpm(s)!=0)))){
                newFlags|=(1<<i);
            }
        }
        if(flags!=newFlags){
            keep.putInt("RealmMilestones",newFlags);root.put(Player.PERSISTED_NBT_TAG,keep);
            p.displayClientMessage(Component.literal("§6行旅记录  "+GOALS[Integer.numberOfTrailingZeros(newFlags^flags)].name+"  "+Integer.bitCount(newFlags)+"/"+GOALS.length),true);
        }
    }
    static void journey(ServerPlayer p, Panel ui) {
        int bits=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getInt("RealmMilestones");
        ui.info(Items.MAP,"已见 "+Integer.bitCount(bits)+" / "+GOALS.length,"记录曾在背包中见过的物品，约两秒登记一次。可以跳过或交换顺序。翻至末尾对照三条路线。");
        for(int i=0;i<GOALS.length;i++){
            var g=GOALS[i];var item=BuiltInRegistries.ITEM.get(ResourceLocation.parse(g.id));
            ui.info(item==Items.AIR?Items.OAK_CHEST_BOAT:item,((bits&(1<<i))!=0?"✓ ":"· ")+g.name,g.hint);
        }
        FirstDay.routes(ui);
    }
    private static void attempt(ServerPlayer p,Runnable r){
        try {r.run();} catch(RealmRegistry.RealmException ex){p.displayClientMessage(Component.literal("未能完成："+ex.getMessage()),true);}
    }
    static void realm(ServerPlayer p,Panel ui){
        RealmSavedData data=RealmSavedData.get(p.server);
        var kingdom=data.membership(p.getUUID()).flatMap(m->data.kingdom(m.kingdomId()));
        var invite=data.invitation(p.getUUID());
        ui.info(Items.GOLDEN_HELMET,kingdom.map(RealmRegistry.Kingdom::name).orElse("独立开局"),
            kingdom.map(k->"王国人数 "+k.members().size()+"。加入王国后，仍需在市政厅单独取得领地权限。").orElse("首登会收到建城凭证。想走原生殖民地路线，可直接领营地建市政厅，绑定首城时会自动立国。"));
        if(kingdom.isEmpty()&&invite.isEmpty())ui.add(Items.OAK_SIGN,"在此立国","先登记王国，以脚下位置暂记首城。市政厅和自由镇仍需自行选址建造。",x->attempt(x,()->{
            if(x.level().dimension()!=Level.OVERWORLD||!Frontier.allowed(x,x.blockPosition()))return;
            var pos=x.blockPosition();String n=x.getGameProfile().getName();
            data.found(x.getUUID(),n+"的王国",n+"的首城",new RealmRegistry.Anchor("minecraft:overworld",pos.getX(),pos.getY(),pos.getZ()));
        }));
        if(invite.isPresent()){
            var i=invite.get();
            ui.add(Items.LIME_BANNER,"同意邀请","加入 "+data.kingdom(i.kingdomId()).map(RealmRegistry.Kingdom::name).orElse("王国"),x->attempt(x,()->data.accept(x.getUUID(),i.kingdomId())));
            ui.add(Items.RED_BANNER,"拒绝邀请","继续独立开局。",x->attempt(x,()->data.decline(x.getUUID())));
        }
        if(kingdom.isPresent()&&kingdom.get().founder().equals(p.getUUID())){
            var k=kingdom.get();var binding=data.colonyBinding(k.firstTownId());
            ui.info(Items.BELL,"首城",binding.map(b->"殖民地编号 "+b.colony().colonyId()+" · "+(b.retired()?"已停用":"已登记绑定")
                +"\n登记的市政厅坐标 "+b.townHall().x()+" "+b.townHall().y()+" "+b.townHall().z()).orElse("尚未绑定原生殖民地。")
                +"\n详细状态可用 /realm town "+k.firstTownId()+" 查询。");
            p.server.getPlayerList().getPlayers().stream().filter(o->o!=p&&!o.isFakePlayer()&&data.membership(o.getUUID()).isEmpty()).limit(24).forEach(o->{
                var who=o.getUUID();
                ui.add(Items.PAPER,"邀请 "+o.getGameProfile().getName(),"对方在王国页接受后加入。领地授权仍由市政厅管理。",x->attempt(x,()->{
                    if(x.server.getPlayerList().getPlayer(who)==null)return;
                    data.invite(x.getUUID(),who);
                    x.server.getPlayerList().getPlayer(who).sendSystemMessage(Component.literal("收到王国邀请，打开领主手册的王国页答复。"));
                }));
            });
        }
        ui.info(Items.CHEST,"持凭证右键领营地","背包留两格，手持建城凭证对空右击，领取补给营地和起步工厂蓝图。每人每个世界限领一次。"
            +"\n首登背包满、尚未收到凭证时，腾出一格后用 /realm charter 补领。已发放的凭证遗失后，用一张纸和一个普通箱子重新合成。");
        ui.info(Items.GOLDEN_SHOVEL,"安置市政厅","放好补给营地，从箱子里取出建造工具和市政厅。用工具选择市政厅蓝图并放下核心，空手右击核心，在原生界面创建殖民地。");
        ui.info(Items.BOOK,"绑定与权限","建城后重新打开王国页查看首城。若未绑定，由殖民地所有者持凭证潜行右击市政厅核心，或在核心八格内输入 /realm bind <x> <y> <z>，填核心坐标。"
            +"\n用 /realm me 查询身份并点击复制王国编号，再用 /realm kingdom <王国编号> 核对绑定状态。王国创立者和殖民地所有者须为同一人。");
        ui.info(Items.BRICKS,"零雇工路线","尽早关闭市政厅新居民迁入。用纸、木棍、木炭做施工验收手册。按一级蓝图实建，右击检查，潜行右击验收。");
        ui.info(Items.BARREL,"自由镇与殖民地","自由镇要建在殖民地外。两地归同一领主且首城已绑定时，可让原生居民到自由镇工厂上班。"
            +"\n靠近进料桶，打开工业 → 工厂详情 → 选作派驻工厂。十分钟内右击领地内的派驻工棚，登记后选择待业成年人。工棚到主轴最多 64 格，留出步行通道。"
            +"\n不派驻也能照常经营自由镇。");
    }
}
