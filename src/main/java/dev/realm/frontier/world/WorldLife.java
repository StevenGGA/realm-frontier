package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import dev.realm.frontier.Panel;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.city.City;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class WorldLife {
    private WorldLife() {}
    private static final String MERCHANT = "realm_frontier_market";
    static final int RANGE=28;
    public static void register(IEventBus modBus) {
        CivicSites.register();
        Army.register();
        StarTrial.register();
        NeoForge.EVENT_BUS.addListener(WorldLife::tick);
        NeoForge.EVENT_BUS.addListener(WorldLife::speak);
        NeoForge.EVENT_BUS.addListener(Army::death);
        NeoForge.EVENT_BUS.addListener(Port::placed);
        NeoForge.EVENT_BUS.addListener(Port::border);
    }
    static WorldLedger sim(ServerPlayer p){return WorldStore.get(p.server).sim;}
    static void dirty(ServerPlayer p){WorldStore.get(p.server).setDirty();}
    static void say(ServerPlayer p,String s){p.sendSystemMessage(Component.literal(s));}
    static void home(ServerPlayer p){Panel.open(p,"诸国与商路",WorldLife::page);}
    static void back(Panel ui){ui.add(Items.MAP,"返回诸国","查看商路和导航。",WorldLife::home);}
    static int range(ServerPlayer p,Town t){return (int)Math.ceil(Math.sqrt(distance2(t,p.getBlockX(),p.getBlockZ())));}
    static boolean near(ServerPlayer p,Town t){
        return p.serverLevel()==p.server.overworld() && p.isAlive() && !p.isSpectator() && !p.isFakePlayer() && range(p,t)<=RANGE;
    }
    static Town state(WorldLedger a,UUID id){return a.towns.stream().filter(t->t.id>=6&&t.owns(id)).findFirst().orElse(null);}
    static boolean admitted(WorldLedger a,ServerPlayer p,Town t){
        Town own=WarRules.seat(a,p.getUUID(),false);
        if(own==null)own=WarRules.seat(a,p.getUUID(),true);
        return near(p,t) && (own==null || a.open(own,t));
    }
    static void local(Panel u,Item icon,String title,String line,Town t,Consumer<ServerPlayer> action){
        u.add(icon,title,line,p->{
            if(!admitted(sim(p),p,t)){say(p,"须在当地 28 格内，且通商许可有效。"); return;}
            action.accept(p);
            dirty(p);
        });
    }
    static String bearing(ServerPlayer p,Town t){
        int x=t.x-p.getBlockX(),z=t.z-p.getBlockZ();
        return t.name+" "+range(p,t)+" 格 · "+(x>=0?"东":"西")+Math.abs(x)+" "+(z>=0?"南":"北")+Math.abs(z);
    }
    private static void tick(ServerTickEvent.Post e){
        var server=e.getServer();
        var level=server.overworld();
        if(!server.tickRateManager().runsNormally()||level.getGameTime()%20!=0) return;
        WorldStore book=WorldStore.get(server);
        WorldLedger a=book.sim;
        long before=a.step;
        a.advance(level.getGameTime());
        Army.tick(level,book);
        if(before!=a.step) {
            for(Town t:a.towns)if(t.id>=6&&t.grainPolicy!=0&&t.owner!=null) {
                int n=City.transferGrain(level,t.owner,t.x,t.z,t.units(Goods.WHEAT),t.grainPolicy);
                if(n!=0) {
                    t.add(Goods.WHEAT,n);
                    t.note(a.step,n>0?"自由镇余粮入库 3 小麦":"向自由镇调拨 3 小麦");
                }
            }
            book.setDirty();
        }
        for(ServerPlayer p:level.players()) {
            if(!p.isAlive()||p.isSpectator()||p.isFakePlayer())continue;
            Integer target=a.destinations.get(p.getUUID());
            if(target!=null && target>=0 && target<a.towns.size()){
                Town t=a.towns.get(target);
                if(near(p,t)){
                    a.destinations.remove(p.getUUID());book.setDirty();
                    say(p,"抵达"+t.name+"。打开诸国手册，前往市集或公会。"+(t.id<6?"点「六国烽火」可在此破阵。":""));
                }else p.displayClientMessage(Component.literal(bearing(p,t)),true);
            }
            Army.follow(level,p,a);
            if (before!=a.step) StarTrial.brief(p,a,before);
            if(Freight.track(p,a))book.setDirty();
        }
    }
    private static boolean spawnMerchant(ServerPlayer player,Town t){
        ServerLevel level=player.serverLevel();
        // No edits to terrain, existing structures, containers or chunk tickets.
        if(t.merchant!=null || t.id>=6 || !admitted(sim(player),player,t))return false;
        for(int dx=-3;dx<=3;dx++) for(int dz=-3;dz<=3;dz++) {
            BlockPos at=player.blockPosition().offset(dx,0,dz);
            if(distance2(t,at.getX(),at.getZ())>(RANGE-2)*(RANGE-2))continue;
            if(!level.hasChunkAt(at)||!level.getWorldBorder().isWithinBounds(at))continue;
            at=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,at);
            if(at.distSqr(player.blockPosition())>25||!Frontier.allowed(player,at)||!Frontier.allowed(player,at.above()))continue;
            if(!level.getBlockState(at.below()).isSolidRender(level,at.below()) ||
                level.getBlockEntity(at.below())!=null || !level.isEmptyBlock(at)||!level.isEmptyBlock(at.above()))continue;
            Villager v=EntityType.VILLAGER.create(level);
            if(v==null)return false;
            v.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,0,0);
            if(!level.noCollision(v)||!level.getEntities(v,v.getBoundingBox()).isEmpty())continue;
            v.setPersistenceRequired();v.setNoAi(true); v.setSilent(true);
            Item banner=switch(t.type) {
                case 0->Items.LIME_BANNER;case 1->Items.RED_BANNER;case 2->Items.BLACK_BANNER;
                case 3->Items.CYAN_BANNER;case 4->Items.YELLOW_BANNER;default->Items.BLUE_BANNER;
            };
            v.setItemSlot(EquipmentSlot.HEAD,new ItemStack(banner));
            v.setDropChance(EquipmentSlot.HEAD,0);
            v.setCustomName(Component.literal(t.name+" · 驿商")); v.setCustomNameVisible(true);
            v.getPersistentData().putInt(MERCHANT,t.id+1);
            if(level.addFreshEntity(v)){ t.merchant=v.getUUID();return true; }
        }
        return false;
    }
    private static void invite(ServerPlayer p,Town t){
        if(t.merchant!=null) {
            if(p.serverLevel().getEntity(t.merchant) instanceof Villager v)
                say(p,t.name+"驿商在 "+v.blockPosition().toShortString()+"，右击商人打开市集。");
            else say(p,"已有登记驿商，所在区块尚未加载。仍可从手册进市集。");
            return;
        }
        if(!spawnMerchant(p,t)){say(p,"请走近城心，在半径 5 格内有空地的露天地面再试。海上据点可直接用手册市集。");return;}
        say(p,"驿商已抵达。右击头戴旗帜的商人可交易。");
    }
    private static void speak(PlayerInteractEvent.EntityInteract e){
        if(!(e.getTarget() instanceof Villager v) || !(e.getEntity() instanceof ServerPlayer p))return;
        int id=v.getPersistentData().getInt(MERCHANT)-1;
        if(id<0||id>=6)return;
        Town t=sim(p).towns.get(id);
        if(!v.getUUID().equals(t.merchant))return;
        e.setCanceled(true); e.setCancellationResult(InteractionResult.SUCCESS);
        if(admitted(sim(p),p,t))market(p,t); else say(p,"城门关闭，先恢复通商。");
    }
    static Item item(Goods good){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(good.id));}
    static int count(ServerPlayer p,Item item){
        if(item==Items.AIR)return 0;
        ItemStack plain=new ItemStack(item);
        int n=0;
        for(var s:p.getInventory().items) if(ItemStack.isSameItemSameComponents(s,plain)) n+=s.getCount();
        return n;
    }
    static boolean fits(ServerPlayer p,Item item,int n){
        if(item==Items.AIR||n<1)return false;
        ItemStack plain=new ItemStack(item);
        for(var s:p.getInventory().items){
            if(s.isEmpty()) n-=plain.getMaxStackSize();
            else if(ItemStack.isSameItemSameComponents(s,plain)) n-=s.getMaxStackSize()-s.getCount();
            if(n<=0)return true;
        }
        return false;
    }
    static boolean consume(ServerPlayer p,Item item,int n){
        if(n<1||count(p,item)<n){say(p,"背包需有 "+n+" 件普通"+item.getDescription().getString()+"，不计副手和改名物品。");return false;}
        ItemStack plain=new ItemStack(item);
        for(var s:p.getInventory().items) if(ItemStack.isSameItemSameComponents(s,plain)){
            int take=Math.min(n,s.getCount());s.shrink(take);n-=take;
            if(n==0)break;
        }
        p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        return true;
    }
    static void give(ServerPlayer p,Item item,int n){
        ItemStack s=new ItemStack(item,n);
        if(!p.getInventory().add(s)&&!s.isEmpty())p.drop(s,false);
        p.inventoryMenu.broadcastChanges();
    }
    static void navigate(ServerPlayer p,Town t){
        sim(p).destinations.put(p.getUUID(),t.id); dirty(p);
        p.closeContainer(); say(p,bearing(p,t)+" · X "+t.x+" Z "+t.z);
    }
    public static void page(ServerPlayer p,Panel u){
        if(p.serverLevel()!=p.server.overworld()){
            u.info(Items.COMPASS,"大陆驿站","返回主世界后可查看诸国与商路。"); return;
        }
        WorldLedger a=sim(p);
        Town here=a.nearest(p.getBlockX(),p.getBlockZ());
        Town capital=state(a,p.getUUID());
        u.info(Items.BOOK,"第 "+(a.step/40+1)+" 日 · "+a.towns.size()+" 城",
            "选城导航，进入 28 格内即可办理当地事务。每 600 个模拟刻为一班。驿报只记录发出时的消息。");
        Banners.invite(p,u);
        if(near(p,here)){
            u.add(Items.EMERALD,here.name+" · 市集","用绿宝石买卖普通物品。",q->market(q,here));
            if(here.id<6)u.add(Items.BELL,"走访 · "+here.name,"查找此地的实景街区。首次拜访可勘探营建位置，须有足够空地。",q->CivicSites.menu(q,here));
            if(here.id<6&&(here.merchant!=null||CivicSites.centre(p.serverLevel(),here.id)==null)) local(u,Items.BELL,here.merchant==null?"邀请本地驿商":"寻找驿商",
                "在你附近安全空地上邀请一名常驻驿商。不会放置建筑或改变地形。右击商人打开市集。",here,q->invite(q,here));
            u.add(Items.WRITABLE_BOOK,"冒险公会","独占运输委托，自备货物，送达后按件结算。",q->Guild.open(q,here));
            u.add(Items.CHEST_MINECART,"货站与港口","登记实体木桶、装卸运输矿车或橡木运输船，接驳公会委托。",q->Port.menu(q,here));
            u.add(Items.BARREL,"城库与治理","存取货物、产业和授权。需城主或受任总管。",q->govern(q,here));
        } else u.add(Items.COMPASS,"前往最近驿站",bearing(p,here),q->navigate(q,here));
        u.add(Items.FILLED_MAP,"大陆舆图","查看方位、工艺、产业和归属，点击城市导航。",q->Atlas.show(q,false));
        u.add(Items.SPYGLASS,"城镇与探报","全大陆据点按距离排序，抵达城镇后可付费询问远方。",q->atlas(q,0));
        u.add(Items.PAPER,"驿报与信箱","查看带采集时间的回报。",Guild::mailbox);
        if(a.dispatch.values().stream().anyMatch(m->p.getUUID().equals(m.operator)))
            u.add(Items.WRITTEN_BOOK,"我的运单","查看车船目的地与边境状态。",Port::list);
        u.add(Items.SHIELD,"军团与战报","招募铁卫、补给、带队占领敌对的独立城。",Army::menu);
        u.add(Items.GOLDEN_HELMET,"邦交与封地",capital==null?"设立自己的据点后可管理外交。":"首府 "+capital.name+" · 管理同盟、封锁、战争。",q->Guild.relations(q,0));
        if(a.destinations.containsKey(p.getUUID()))u.add(Items.BARRIER,"停止导航","清除路标。",q->{a.destinations.remove(q.getUUID());dirty(q);});
        if(capital==null)u.add(Items.OAK_SIGN,"登记商贸首府","无需 NPC。消耗 1 箱子、8 橡木木板。优先使用 28 格内已有规划中心。距其他据点至少 64 格。",WorldLife::found);
        else {
            u.add(Items.YELLOW_BANNER,"返回首府",bearing(p,capital),q->navigate(q,capital));
            u.add(Items.OAK_SIGN,"增设商栈","消耗 1 箱子、8 橡木木板，最多三座自建据点。商栈不变更领地权限。",WorldLife::found);
        }
        if(near(p,here))for(String s:here.news)u.info(Items.FEATHER,here.name+"纪事",s);
    }
    private static void found(ServerPlayer p){
        WorldLedger a=sim(p);
        if(p.serverLevel()!=p.server.overworld())return;
        long num=a.towns.stream().filter(t->t.id>=6&&t.owns(p.getUUID())).count();
        if(a.towns.size()>=LIMIT||num>=3){say(p,"商栈已达上限。");return;}
        BlockPos at=p.blockPosition();
        if(num==0)at=City.home(p).filter(b->b.distSqr(p.blockPosition())<=28*28).orElse(at);
        Town near=a.nearest(at.getX(),at.getZ());
        if(!Frontier.allowed(p,at)){say(p,"无权在这里登记商栈。");return;}
        if(distance2(near,at.getX(),at.getZ())<64*64){say(p,"离"+near.name+"太近，至少相距 64 格。");return;}
        if(count(p,Items.CHEST)<1||count(p,Items.OAK_PLANKS)<8){say(p,"需要 1 箱子和 8 橡木木板。");return;}
        consume(p,Items.CHEST,1); consume(p,Items.OAK_PLANKS,8);
        if(num==0)for(Town previous:a.towns){
            if(p.getUUID().equals(previous.marshal))previous.marshal=null;
            if(p.getUUID().equals(previous.envoy))previous.envoy=null;
        }
        Town t=a.make(p.getGameProfile().getName()+(num==0?"领":"商栈"+num),at.getX(),at.getZ(),0,p.getUUID());
        t.note(a.step,"商栈开张，仓库与公款均为零，未启用自动交易。");
        dirty(p);say(p,"已登记"+t.name+"。交易仓与建设镇仓各自记账，不会自动转移居民或物品。");
    }
    static void atlas(ServerPlayer p,int page){
        Panel.open(p,"大陆舆图",(q,u)->{
            WorldLedger a=sim(q);back(u);
            Town here=a.nearest(q.getBlockX(),q.getBlockZ());
            if(page>0)u.add(Items.ARROW,"上一页","",s->atlas(s,page-1));
            if((page+1)*12<a.towns.size())u.add(Items.ARROW,"下一页","",s->atlas(s,page+1));
            a.towns.stream().sorted(Comparator.comparingInt(t->range(q,t))).skip(page*12L).limit(12).forEach(t->{
                u.add(Items.COMPASS,Atlas.label(t),Atlas.detail(q,t)+"点击导航。",s->navigate(s,t));
                if(admitted(a,q,here)&&here!=t) local(u,Items.PAPER,"询问"+t.name,"向本地驿站支付 1 绿宝石，回报随距离延迟。",here,s->Guild.ask(s,here,t));
            });
        });
    }
    static void market(ServerPlayer p,Town t){
        Panel.open(p,t.name+" · 集市",(q,u)->{
            back(u); WorldLedger a=sim(q);
            if(!admitted(a,q,t)){u.info(Items.BARRIER,"不可交易","请靠近城镇，并检查通商权。");return;}
            if(t.owner!=null&&!t.autoTrade&&!t.owns(q.getUUID())){u.info(Items.IRON_BARS,"暂停营业","领主尚未开放对外贸易。");return;}
            // Regional knowledge belongs to the six seeded cultures, not a switchable workshop recipe.
            if(t.id<6)dev.realm.frontier.magic.Magic.inspire(q,t.id,t.name);
            u.info(Items.EMERALD,"城库余款 "+t.treasury,"买卖单位为一件，仅接收未经修改的物品。先留一个背包空位。");
            for(Goods g:GOODS) {
                Item it=item(g);if(it==Items.AIR)continue;
                int cost=t.ask(g), bid=t.bid(g);
                u.info(it,g.label+" · "+t.units(g),"目标储备 "+t.target(g)+"，你持有 "+count(q,it)+"。");
                local(u,it,"买入 "+g.label,"付 "+cost+" 绿宝石。",t,s->{
                    if(t.owner!=null&&!t.autoTrade&&!t.owns(s.getUUID()))return;
                    if(t.ask(g)!=cost||t.units(g)<1||!fits(s,it,1)){say(s,"库存、报价已变或背包已满。");return;}
                    if(!consume(s,Items.EMERALD,cost))return;
                    t.treasury+=cost;t.add(g,-1);give(s,it,1);
                });
                local(u,Items.EMERALD,"卖出 "+g.label,"得 "+bid+" 绿宝石。",t,s->{
                    if(t.owner!=null&&!t.autoTrade&&!t.owns(s.getUUID()))return;
                    if(t.bid(g)!=bid||t.treasury<bid||!fits(s,Items.EMERALD,bid)){say(s,"公款不足、报价已变或背包已满。");return;}
                    if(!consume(s,it,1))return;
                    t.add(g,1); t.treasury-=bid; give(s,Items.EMERALD,bid);
                });
            }
            u.add(Items.WRITABLE_BOOK,"查看委托","本地公会",s->Guild.open(s,t));
        });
    }
    static void govern(ServerPlayer p,Town t){
        Panel.open(p,t.name+" · 治理",(q,u)->{
            back(u);
            if(!near(q,t))return;
            u.info(Items.BELL,TYPES[t.type]+" · 技术 "+t.tier+" 级","产业人口 "+t.people+"，守军 "+t.guards+"，俘虏 "+t.prisoners+"，阵亡 "+t.losses+"。产业人口只服务商贸城库。\n烽火战旗额外生产线 +"+WarFront.production(sim(q),t)+"，仍受劳力限制。");
            if(!t.governs(q.getUUID())){u.info(Items.BARRIER,"未授权","仅城主可提取物资并管理外交。");return;}
            if(t.id>=6&&t.owns(q.getUUID()))local(u,Items.HAY_BLOCK,"粮食调拨 · "+(t.grainPolicy==1?"余粮入市":t.grainPolicy==2?"商栈补粮":"关闭"),
                "点击轮换。须与自己自由镇的镇仓同址。每班最多 3 小麦。镇仓底粮为每人 6 份、最低 9 份。余粮入市只运超出底粮的部分，补粮只运缺口。卸载暂停。",t,s->{
                    if(!t.owns(s.getUUID()))return;
                    t.grainPolicy=(t.grainPolicy+1)%3;
                    t.note(sim(s).step,"粮食调拨改为"+(t.grainPolicy==1?"余粮入市":t.grainPolicy==2?"商栈补粮":"关闭"));
                });
            for(Goods g:GOODS) {
                Item it=item(g);if(it==Items.AIR)continue;
                local(u,it,"存入 "+g.label+" · "+t.units(g),"每次存入最多 8 件。",t,s->{
                    if(!t.governs(s.getUUID()))return;
                    int n=Math.min(8,count(s,it));if(n>0&&consume(s,it,n))t.add(g,n);
                });
                local(u,Items.HOPPER,"取出 "+g.label,"仅城主。每次最多 8 件。",t,s->{
                    int n=Math.min(8,t.units(g)); if(!t.owns(s.getUUID())||n<1||!fits(s,it,n))return;
                    t.add(g,-n);give(s,it,n);
                });
            }
            local(u,Items.BREAD,"招募移民 · "+t.people,"支付 4 小麦和 2 绿宝石，从民间招入 1 名本地产业劳工。最多 25 人，足够支撑五条生产线。",t,s->{
                if(!t.governs(s.getUUID())||t.people>=25||count(s,Items.WHEAT)<4||count(s,Items.EMERALD)<2){say(s,"缺少粮款、权限或名额。");return;}
                consume(s,Items.WHEAT,4);consume(s,Items.EMERALD,2);t.people++;
            });
            industry(q,u,t);
            local(u,Items.ANVIL,"升级工艺","消耗 3 铁板，最多 3 级。每 5 个劳工可再支撑一条生产线。",t,s->{
                if(t.owns(s.getUUID())&&t.tier<3&&t.units(Goods.PLATE)>=3){t.add(Goods.PLATE,-3);t.tier++;}
            });
            local(u,Items.EMERALD,"存公款 · "+t.treasury,"存入 1 绿宝石。",t,s->{if(t.governs(s.getUUID())&&consume(s,Items.EMERALD,1))t.treasury++;});
            local(u,Items.GOLD_INGOT,"提公款","仅城主。取 1 绿宝石。",t,s->{if(t.owns(s.getUUID())&&t.treasury>0&&fits(s,Items.EMERALD,1)){t.treasury--;give(s,Items.EMERALD,1);}});
            local(u,Items.CHEST_MINECART,"对外贸易 · "+on(t.autoTrade),"允许其他玩家买卖，并授权城镇动用公款下单、派遣商队。",t,s->{if(t.owns(s.getUUID()))t.autoTrade=!t.autoTrade;});
            local(u,Items.RAIL,"过境权 · "+on(t.transit),"控制外国商队穿越城域。",t,s->{if(t.owns(s.getUUID()))t.transit=!t.transit;});
            local(u,Items.OAK_BOAT,"泊位 · "+on(t.berth),"控制外来商船停靠。",t,s->{if(t.owns(s.getUUID()))t.berth=!t.berth;});
            Guild.registerStop(u,t);
            if(t.owns(q.getUUID())) {
                local(u,Items.NAME_TAG,"撤销总管","总管可存货、招募，不能提款、外交或调军。",t,s->{if(t.owns(s.getUUID()))t.steward=null;});
                q.serverLevel().players().stream().filter(s->s!=q&&near(s,t)&&!s.isFakePlayer()).limit(6).forEach(candidate->
                    local(u,Items.WRITABLE_BOOK,"任命 "+candidate.getGameProfile().getName(),"替换现有总管。",t,s->{
                        if(t.owns(s.getUUID())&&s.server.getPlayerList().getPlayer(candidate.getUUID())==candidate&&near(candidate,t))t.steward=candidate.getUUID();
                    }));
            }
        });
    }
    private static void industry(ServerPlayer viewer,Panel u,Town t){
        int current=t.type,next=t.nextIndustry();
        Goods mine=t.deposit();
        boolean owner=t.owns(viewer.getUUID());
        if(!owner)u.info(Items.SMITHING_TABLE,"产业 · "+TYPES[current],"仅城主可调整产业。");
        else local(u,Items.SMITHING_TABLE,"切换产业 → "+TYPES[next],
            "当前为"+TYPES[current]+"。点击后按新产业生产，保留现有库存。需产业劳工和城库原料。",
            t,p->changeIndustry(p,t,current,next));
        if(mine==null)return;
        // Keep this slot after resuming so a second click cannot spend plates on the upgrade below it.
        var icon=mine==Goods.IRON?Items.RAW_IRON:Items.COAL;
        String detail="每条生产线每班消耗 1 单位本地矿藏，产出 1 "+mine.label+"。须有劳工和口粮。";
        if(t.ore<=0)u.info(icon,"本地矿藏已耗尽","请改用其他产业。转产不会补充矿藏。");
        else if(!owner||current==mine.ordinal())u.info(icon,TYPES[mine.ordinal()]+" · 余 "+t.ore,
            detail+"\n转产后保留矿藏，城主可恢复采矿。");
        else local(u,icon,"恢复采矿 · 余 "+t.ore,"暂停当前产业，恢复"+TYPES[mine.ordinal()]+"。"+detail,
            t,p->changeIndustry(p,t,current,mine.ordinal()));
    }
    private static void changeIndustry(ServerPlayer p,Town t,int expected,int target){
        if(!t.changeIndustry(p.getUUID(),expected,target)){
            say(p,"产业、矿藏或城主权限已变化，本次未转产。请核对刷新后的治理页。");
            return;
        }
        say(p,t.name+"已转为"+TYPES[target]+"，下一班按新产业结算。");
    }
    static String on(boolean b){return b?"开":"关";}
}
