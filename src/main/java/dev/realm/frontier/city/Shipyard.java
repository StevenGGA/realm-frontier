package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import dev.realm.frontier.fleet.Fleet;
import dev.realm.frontier.fleet.FleetPlans;
import dev.realm.frontier.fleet.Hulls;
import dev.realm.frontier.fleet.YardPlans;
import dev.realm.frontier.fleet.ShipClass;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;

/** One north-facing dry slip per wharf. The ledger holds a cursor, never cargo or prepaid credit. */
final class Shipyard {
    private Shipyard(){}
    private static final int BATCH=64,SURVEY_COLUMNS=256;
    static boolean accepts(Plot plot,String id){
        var type=ShipClass.of(id);
        return type!=null&&plot.zone==Zone.WHARF&&plot.built&&!plot.upgrading&&!Dock.pending(plot)&&type.accepts(plot.stage);
    }
    static Hulls.Design find(String id){
        var d=FleetPlans.get(id);
        return d!=null?d:YardPlans.get(id);
    }
    private static final String TAG="Shipyard";
    record Layout(List<Map.Entry<BlockPos,BlockState>> cells,int stamp,String bill) {}
    private static final Map<String,Layout> PLANS=new java.util.concurrent.ConcurrentHashMap<>();
    static Layout layout(Hulls.Design d){
        return PLANS.computeIfAbsent(d.id(),key->{
            var cells=List.copyOf(YardPlans.blocks(d).entrySet());
            var totals=new LinkedHashMap<Item,Integer>();
            int stamp=YardPlans.stampSeed(d);
            for(var e:cells){
                Item item=YardPlans.material(e.getValue());
                if(item!=Items.AIR)totals.merge(item,1,Integer::sum);
                stamp=31*stamp+Long.hashCode(e.getKey().asLong());
                stamp=31*stamp+e.getValue().toString().hashCode();
            }
            return new Layout(cells,stamp,YardPlans.freight(d)?totals.size()+" 种材料，港务图册可分项查看":bill(totals));
        });
    }
    private static String bill(Map<Item,Integer> counts){
        StringJoiner parts=new StringJoiner("、");
        counts.forEach((item,n)->parts.add(n+" "+item.getDescription().getString()));
        return parts.toString();
    }
    static final class Order {
        final String id;
        final BlockPos origin;
        final int stamp;
        int done;
        // No payment until the entire footprint has been checked. Reloading an
        // untouched order always restarts the survey against the current water.
        int scanned;
        boolean surveyed;
        boolean pendingSurvey(){return done==0&&!surveyed;}
        boolean paused=true,manual;
        long next;
        String note="";
        Order(String id,BlockPos origin,int stamp){
            this.id=id;this.origin=origin.immutable();this.stamp=stamp;
        }
        boolean matches(Hulls.Design design){
            if(design==null||!id.equals(design.id()))return false;
            var plan=layout(design);
            if(stamp!=plan.stamp||done<0||done>plan.cells.size())return false;
            if(done==0||done==plan.cells.size())return true;
            // A cursor may never split a bed or the final water fill.
            var previous=plan.cells.get(done-1).getValue();
            return !YardPlans.paired(previous)&&!previous.is(Blocks.WATER);
        }
    }
    static void save(Plot plot,CompoundTag tag){
        Order o=plot.ship;
        if(o==null){tag.remove(TAG);return;}
        CompoundTag data=new CompoundTag();
        data.putString("Hull",o.id);data.putLong("Origin",o.origin.asLong());
        data.putInt("Stamp",o.stamp);data.putInt("Done",o.done);
        data.putBoolean("Paused",o.paused);data.putBoolean("Manual",o.manual);
        tag.put(TAG,data);
    }
    static void load(Plot plot,CompoundTag tag){
        plot.ship=null;
        if(!tag.contains(TAG)||plot.zone!=Zone.WHARF||!plot.built)return;
        var data=tag.getCompound(TAG);
        var o=new Order(data.getString("Hull"),BlockPos.of(data.getLong("Origin")),data.getInt("Stamp"));
        o.done=data.getInt("Done");o.manual=data.getBoolean("Manual");
        o.paused=!data.contains("Paused")||data.getBoolean("Paused");
        plot.ship=o;
    }

    /** Preserve the plan's dependency order. Never debit a substitute timber species. */
    private static Works.Design batch(Hulls.Design d,Order o){
        return batch(layout(d).cells,o);
    }
    static Works.Design batch(List<Map.Entry<BlockPos,BlockState>> cells,Order o){
        var blocks=new LinkedHashMap<BlockPos,BlockState>();
        var cost=new LinkedHashMap<Item,Integer>();
        int slots=0;
        boolean filling=o.done<cells.size()&&cells.get(o.done).getValue().is(Blocks.WATER);
        for(int i=o.done;i<cells.size()&&blocks.size()<BATCH;i++){
            var e=cells.get(i);
            var state=e.getValue();
            if(filling!=state.is(Blocks.WATER))break;
            if(YardPlans.paired(state)&&blocks.size()+2>BATCH)break;
            var item=YardPlans.material(state);
            if(item!=Items.AIR){
                int previous=cost.getOrDefault(item,0);
                if(previous%item.getDefaultMaxStackSize()==0&&++slots>27)break;
                cost.put(item,previous+1);
            }
            blocks.put(o.origin.offset(e.getKey()),state);
        }
        return new Works.Design(blocks,cost,filling?Items.BUCKET:null);
    }

    private record Slip(BlockPos origin,BlockPos min,BlockPos max,int depth) {
        String bounds(){return min.toShortString()+" 至 "+max.toShortString();}
        BlockPos low(){return min.offset(-1,-1,-1);}
        BlockPos high(){return max.offset(1,1,1);}
    }
    private static Slip slip(ServerLevel w,Town t,int tile,Plot p,Hulls.Design d){
        BlockPos b=Landing.berth(w,t.spot(tile),p);
        if(b==null)return null;
        var sea=Direction.from2DDataValue(p.quarterTurns).getOpposite();
        BlockPos origin=FleetPlans.origin(b,sea,d);
        return footprint(origin,d);
    }
    private static Slip footprint(BlockPos origin,Hulls.Design d){
        return new Slip(origin,origin.offset(YardPlans.min(d)),origin.offset(YardPlans.max(d)),ShipClass.of(d.id()).depth);
    }
    // Adjacent wharves may survey the same water before either places its first block.
    static boolean overlaps(BlockPos a,Hulls.Design first,BlockPos b,Hulls.Design second){
        var here=footprint(a,first);
        var other=footprint(b,second);
        return AABB.encapsulatingFullBlocks(here.low(),here.high())
            .intersects(AABB.encapsulatingFullBlocks(other.min,other.max));
    }
    private static boolean reserved(ServerLevel w,BlockPos origin,Hulls.Design d){
        for(var town:TownBook.get(w.getServer()).towns.values())for(var plot:town.plots.values()){
            var order=plot.ship;
            if(order==null||!accepts(plot,order.id))continue;
            var other=find(order.id);
            if(other!=null&&overlaps(origin,d,order.origin,other))return true;
        }
        return false;
    }
    private static boolean atWharf(ServerPlayer owner,Town t,int tile){
        return owner.distanceToSqr(t.spot(tile).getCenter())<=144;
    }
    static ServerPlayer owner(ServerLevel w,Town t){
        var p=w.getServer().getPlayerList().getPlayer(t.owner);
        if(p==null||p.serverLevel()!=w||w!=w.getServer().overworld()||!p.isAlive()||p.isFakePlayer()
            ||p.isSpectator()||!p.mayBuild()||TownBook.get(w.getServer()).towns.get(t.seal)!=t
            ||Works.depot(w,t)==null||!w.mayInteract(p,t.centre))return null;
        return p;
    }
    private static String clear(ServerLevel w,ServerPlayer p,Town t,int tile,Slip s,Order o){
        if(s==null||!o.origin.equals(s.origin))return "原泊位已变化，请检查水位、结冰和净空";
        if(!Works.intact(w,t,tile,Zone.WHARF)||!Frontier.allowed(p,t.spot(tile)))return "请修复或加载货亭并检查权限";
        var low=s.low().below(s.depth);
        if(w.isOutsideBuildHeight(low)||w.isOutsideBuildHeight(s.high())||!w.getWorldBorder().isWithinBounds(low)
            ||!w.getWorldBorder().isWithinBounds(s.high()))return "船坞超出世界边界";
        if(!w.hasChunksAt(low,s.high()))return "请加载整片船坞及边缘 "+s.bounds();
        var box=AABB.encapsulatingFullBlocks(s.low(),s.high());
        if(!w.getEntities((Entity)null,box,e->e instanceof Player||e instanceof SuperGlueEntity||e instanceof HoneyGlueEntity).isEmpty())
            return "请让玩家离开船坞并清除额外胶盒";
        return null;
    }
    private static String water(ServerLevel w,BlockPos top,int depth){
        if(!w.isEmptyBlock(top.above()))return "须在水面上方留空一格 · "+top.above().toShortString();
        for(int i=0;i<depth;i++){
            var b=top.below(i);
            var state=w.getBlockState(b);
            if(!state.is(Blocks.WATER)||!state.getFluidState().isSource())
                return "须至少 "+depth+" 格深静水 · "+b.toShortString();
        }
        return null;
    }
    /** Bound the cost of checking a 209-block hull. Never request new chunks. */
    private static String survey(ServerLevel w,ServerPlayer p,Slip s,Order o){
        int width=s.high().getX()-s.low().getX()+1;
        int columns=width*(s.high().getZ()-s.low().getZ()+1);
        int limit=Math.min(columns,o.scanned+SURVEY_COLUMNS);
        for(;o.scanned<limit;o.scanned++){
            var b=s.low().offset(o.scanned%width,0,o.scanned/width);
            var probe=b.mutable();
            for(int y=b.getY();y<=s.high().getY();y++){
                probe.setY(y);
                if(!w.isEmptyBlock(probe))return "请清空船坞 · "+probe.toShortString();
            }
            if(b.getX()<s.min.getX()||b.getX()>s.max.getX()||b.getZ()<s.min.getZ()||b.getZ()>s.max.getZ())continue;
            var keel=b.above();
            if(!Works.free(w,keel)||!Frontier.allowed(p,keel))return "船坞受保护 · "+keel.toShortString();
            String issue=water(w,keel.below(2),s.depth);
            if(issue!=null)return issue;
        }
        o.surveyed=o.scanned==columns;
        return o.surveyed?"勘测通过，等候首批施工":"检查净空与水深 "+o.scanned+"/"+columns+" 列，尚未扣料";
    }
    private static String build(ServerLevel w,Town t,int tile,Plot plot,Order o,ServerPlayer p,Entity builder,long now){
        var d=find(o.id);
        if(!accepts(plot,o.id)||o.pendingSurvey()||!o.matches(d))return "船图版本已变，请取消工单后手工处理原船体";
        var s=slip(w,t,tile,plot,d);
        String issue=clear(w,p,t,tile,s,o);
        if(issue!=null)return issue;
        if(builder instanceof Villager&&!EventHooks.canEntityGrief(w,builder))return "此处禁止居民施工";
        var depot=Works.depot(w,t);
        var part=batch(d,o);
        if(depot==null||part.blocks().isEmpty())return "镇仓或进度已变化";
        if(!Works.canAffordExact(depot,part))return Works.shortageExact(depot,part);
        for(BlockPos b:part.blocks().keySet()){
            if(!w.isEmptyBlock(b)||!Frontier.allowed(p,b))return "工位被占或受保护 · "+b.toShortString();
            issue=water(w,b.atY(o.origin.getY()-2),s.depth);
            if(issue!=null)return issue;
        }
        if(plot.ship!=o||o.paused||!accepts(plot,o.id)||t.plots.get(tile)!=plot)return "工单已变更";
        issue=Works.placeExact(w,builder,depot,part);
        if(issue!=null)return issue;
        o.done+=part.blocks().size();
        TownBook.get(w.getServer()).setDirty();
        if(YardPlans.freight(d))for(var pos:part.blocks().keySet())
            YardPlans.configure(w,o.origin,d,pos.subtract(o.origin));
        if(o.done==layout(d).cells.size()){
            o.paused=true;
            t.log(now,d.title()+"已完工，回货亭点组装下水");
            p.sendSystemMessage(Component.literal(t.notice));
        }
        return "已建 "+o.done+" / "+layout(d).cells.size();
    }

    private static boolean active(Plot plot,boolean manual){
        var o=plot.ship;
        if(o==null||o.paused||o.manual!=manual||!accepts(plot,o.id))return false;
        var d=find(o.id);
        return o.matches(d)&&o.done<layout(d).cells.size();
    }
    private static boolean supplied(ServerLevel w,Town t,Order o){
        var box=Works.depot(w,t);
        return box!=null&&Works.canAffordExact(box,batch(find(o.id),o));
    }
    static boolean ready(ServerLevel w,Town t){
        for(var p:t.plots.values())if(active(p,false)&&!p.ship.pendingSurvey()&&supplied(w,t,p.ship)&&owner(w,t)!=null)return true;
        return false;
    }
    static void tick(ServerLevel w,Town t,long now){
        tick(w,t,now,-1);
    }
    static void tick(ServerLevel w,Town t,long now,int onlyTile){
        for(var entry:t.plots.entrySet()){
            if(onlyTile>=0&&entry.getKey()!=onlyTile)continue;
            Plot p=entry.getValue();Order o=p.ship;
            if(o==null||o.next>now||(!o.manual&&!o.pendingSurvey())||!active(p,o.manual))continue;
            int tile=entry.getKey();
            var player=owner(w,t);
            if(player==null){o.note="等领主在主世界上线";continue;}
            if(o.manual&&(!City.local(player,t)||!atWharf(player,t,tile))){
                o.note="等领主回到船厂中心 12 格内";continue;
            }
            o.next=now+20;
            if(o.pendingSurvey()){
                var s=slip(w,t,tile,p,find(o.id));
                var issue=clear(w,player,t,tile,s,o);
                o.note=issue==null?survey(w,player,s,o):issue;
                continue;
            }
            o.note=build(w,t,tile,p,o,player,player,now);
            return; // a single operator cannot staff two slips at once
        }
    }
    static boolean work(ServerLevel w,Town t,Person worker,Villager v,long now){
        return work(w,t,worker,v,now,-1);
    }
    static boolean work(ServerLevel w,Town t,Person worker,Villager v,long now,int onlyTile){
        if(worker.job!=Job.BUILD||worker.sick||worker.missed>0||!worker.alive()||!v.isAlive()||v.level()!=w)return false;
        for(var entry:t.plots.entrySet()){
            if(onlyTile>=0&&entry.getKey()!=onlyTile)continue;
            Plot p=entry.getValue();Order o=p.ship;
            if(!active(p,false)||o.pendingSurvey()||o.next>now||!supplied(w,t,o))continue;
            var player=owner(w,t);
            if(player==null){o.note="等领主在主世界上线";return false;}
            int tile=entry.getKey();
            if(!Works.intact(w,t,tile,Zone.WHARF)){o.note="货亭受损或未加载";continue;}
            var gate=t.spot(tile).above();
            if(v.distanceToSqr(gate.getCenter())>16){
                if(!Residents.travel(v,Set.of(gate,gate.north(),gate.south(),gate.east(),gate.west()))){
                    o.note="营造工无法到达货亭，请检查通道";continue;
                }
                o.next=now+20;
                worker.task="前往船坞 · "+gate.toShortString();
                o.note=worker.name+"正在赶往船坞";
                return true;
            }
            v.getNavigation().stop();
            o.next=now+20;
            worker.nextWork=now+20;
            o.note=build(w,t,tile,p,o,player,v,now);
            worker.task="船坞 · "+o.note;
            return true;
        }
        return false;
    }

    private static void say(ServerPlayer p,String s){p.sendSystemMessage(Component.literal(s));}
    private static boolean authorized(ServerPlayer p,Town t,int tile,Plot plot,Order expected){
        return City.local(p,t)&&owner(p.serverLevel(),t)==p&&t.plots.get(tile)==plot
            &&plot.built&&!plot.upgrading&&plot.zone==Zone.WHARF&&plot.ship==expected;
    }
    private static void record(ServerPlayer p,Town t,String line){
        t.log(p.serverLevel().getGameTime(),line);TownBook.get(p.server).setDirty();say(p,line);
    }
    private static void start(ServerPlayer p,Town t,int tile,Plot plot,Hulls.Design d,Slip quoted){
        if(!authorized(p,t,tile,plot,null)||!accepts(plot,d.id())||find(d.id())!=d)return;
        if(!atWharf(p,t,tile)){say(p,"请靠近货亭中心 12 格内下单");return;}
        String issue=register(p,t,tile,plot,d,quoted.origin,false);
        if(issue!=null)say(p,issue);
    }
    /** The steward submits an ordinary resident order. Only the player-facing menu uses a quoted berth. */
    static String residentOrder(ServerLevel w,Town t,int tile,String id){
        var p=owner(w,t);
        var plot=t.plots.get(tile);
        if(p==null||plot==null||plot.ship!=null||!accepts(plot,id))return "检查领主授权、船型与现有工单";
        var d=find(id);
        if(d==null)return "缺少该船型的图纸";
        var berth=slip(w,t,tile,plot,d);
        if(berth==null)return "泊位水面或通道不可用";
        return register(p,t,tile,plot,d,berth.origin,true);
    }
    private static String register(ServerPlayer p,Town t,int tile,Plot plot,Hulls.Design d,BlockPos origin,boolean staffed){
        var w=p.serverLevel();
        var o=new Order(d.id(),origin,layout(d).stamp);
        String issue=clear(w,p,t,tile,slip(w,t,tile,plot,d),o);
        if(issue!=null)return issue;
        if(reserved(w,o.origin,d))return "与另一张造船工单的船坞重叠，须先腾出船位";
        o.paused=!staffed;
        if(plot.dock!=null)plot.dock.ordered=true;
        plot.ship=o;
        record(p,t,d.title()+(staffed?"已交营造工，等待勘测水深与净空":"工单已登记，选择亲自值守或派营造工"));
        return null;
    }
    private static void launch(ServerPlayer p,Town t,int tile,Plot plot,Order o){
        if(!authorized(p,t,tile,plot,o)||!accepts(plot,o.id))return;
        if(!atWharf(p,t,tile)){say(p,"请回货亭中心 12 格内组装");return;}
        var d=find(o.id);
        if(!o.matches(d)||o.done!=layout(d).cells.size())return;
        var w=p.serverLevel();
        String issue=clear(w,p,t,tile,slip(w,t,tile,plot,d),o);
        if(issue==null)issue=Fleet.launch(p,o.origin,d);
        if(issue!=null){say(p,issue);return;}
        plot.ship=null;
        record(p,t,d.title()+"组装下水");
    }
    private static void offer(Panel ui,ServerPlayer p,Town t,int tile,Plot plot,Hulls.Design d,boolean mine){
        if(!accepts(plot,d.id()))return;
        var s=slip(p.serverLevel(),t,tile,plot,d);
        var type=ShipClass.of(d.id());
        var design=layout(d);
        String label=d.title()+" · "+d.role()+" · "+design.cells.size()+" 格";
        String info=type.label()+"\n"+(s==null?"请检查泊位水面与净空":"船体 "+s.bounds()+" · 船底中心 "+s.origin.toShortString())
            +"\n船首朝北，四周与上下留一格空气。下水备"+type.glue()+"。\n总用料 "+design.bill;
        if(mine&&s!=null)ui.add(Items.PAPER,"下单 · "+label,info,q->start(q,t,tile,plot,d,s));
        else ui.info(Items.PAPER,label,info);
    }
    static void controls(Panel ui,ServerPlayer p,Town t,int tile,Plot plot){
        var w=p.serverLevel();
        var box=Works.depot(w,t);
        boolean mine=t.owner.equals(p.getUUID());
        Order o=plot.ship;
        if(plot.upgrading)return;
        if(o==null){
            ui.info(Items.OAK_BOAT,Wharf.title(plot.stage)+" · 船首向北",
                "下单后先暂停。开工先勘测水深与净空，通过后每秒最多扣镇仓一批、放 64 格。\n"
                +"领主在船厂中心 12 格内下单。大型船建议选朝东或朝西的海岸，整片船坞及边缘须保持加载。\n"
                +"从港务图册查看整船材料。");
            if(plot.dock==null)ui.info(Items.SPRUCE_SLAB,"自由泊位","领主可委托营造工配建船坞，也可自行设计栈桥。船首始终朝北。");
            for(var d:FleetPlans.all())offer(ui,p,t,tile,plot,d,mine);
            for(var type:List.of(ShipClass.STEAM,ShipClass.OCEAN)){
                if(!type.accepts(plot.stage)){
                    ui.info(Items.IRON_BARS,type.ships+" · "+type.stage+" 级解锁",Wharf.title(type.stage)+" · 需 "+type.depth+" 格深静水。");
                    continue;
                }
                for(var id:type==ShipClass.STEAM?List.of("lu_jiang","lu_jiang_silk"):List.of("han_yue","han_yue_tea")){
                    var d=YardPlans.get(id);
                    if(d!=null)offer(ui,p,t,tile,plot,d,mine);
                    else ui.info(Items.BARRIER,id+" · 船图不可用","检查整合包的船图与设备版本，其他船型仍可下单。");
                }
            }
            return;
        }
        var d=find(o.id);
        if(!accepts(plot,o.id)||!o.matches(d))ui.info(Items.BARRIER,"船图或船厂等级已变化","请取消订单，手工处理已建部分。");
        else if(o.done==layout(d).cells.size()){
            String info="船底中心 "+o.origin.toShortString()+"。领主站在船厂附近，主背包备"+ShipClass.of(d.id()).glue()+"。"
                +"请先清空船坞内人物和额外胶盒。";
            if(mine)ui.add(Items.OAK_BOAT,d.title()+" · 组装下水",info,q->launch(q,t,tile,plot,o));
            else ui.info(Items.OAK_BOAT,d.title()+" · 待领主组装",info);
        }else{
            var part=batch(d,o);
            String mode=o.paused?"已暂停":o.pendingSurvey()?"勘测中":o.manual?"领主值守":"居民营造";
            ui.add(Items.BOOK,"整船备料清单","查看分项用量。实际施工仅从镇仓扣下一批材料。",q->Fleet.manifest(q,d));
            String issue=box==null?"镇仓不可用":Works.shortageExact(box,part);
            ui.info(Items.CHEST,d.title()+" · "+mode+" · "+o.done+"/"+layout(d).cells.size(),
                "船底中心 "+o.origin.toShortString()+"\n"+o.note+"\n镇仓 "+issue+"\n下一批 "+bill(part.cost()));
            if(mine){
                for(boolean manual:new boolean[]{true,false})if(o.paused||o.manual!=manual){
                    ui.add(manual?Items.IRON_AXE:Items.BELL,manual?"亲自连续值守":"派营造工",
                        (manual?"站在货亭中心 12 格内，离开停工，回来继续。":"安排营造工到场，领主须在主世界在线。")
                        +"每秒最多放 64 格，从镇仓扣料。",q->{
                            if(!authorized(q,t,tile,plot,o)||!accepts(plot,o.id)||!o.matches(d)||o.done>=layout(d).cells.size())return;
                            if(manual&&!atWharf(q,t,tile)){say(q,"请靠近货亭中心 12 格内值守");return;}
                            o.manual=manual;o.paused=false;o.note=o.pendingSurvey()?"等待勘测，不扣料":"";
                            record(q,t,d.title()+(manual?"由领主值守":"交由营造工"));
                        });
                }
                if(!o.paused)ui.add(Items.LEVER,"暂停造船","保留进度，暂停镇仓扣料。",q->{
                    if(!authorized(q,t,tile,plot,o))return;
                    o.paused=true;o.note="";record(q,t,d.title()+"暂停施工");
                });
            }
        }
        if(mine)ui.add(Items.BARRIER,"取消造船工单","已放方块留在原地，不回收、不退款。下次开工前须自行清空船坞。",q->{
            if(!authorized(q,t,tile,plot,o))return;
            plot.ship=null;
            record(q,t,"取消造船 · 保留原处 "+o.done+" 格");
        });
    }
}
