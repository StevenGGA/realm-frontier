package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A registered pier follows the shore yard. Existing hand-built piers are never inferred from shape. */
final class Dock {
    private Dock(){}
    private static final String KEY="Pier";
    static final class Job {
        int stage,done;
        final int waterDrop;
        boolean paused,checked,invalid,ordered;
        long next;
        String note="";
        final Set<BlockPos> water=new HashSet<>(),lost=new HashSet<>();
        Job(int stage,int waterDrop){this.stage=stage;this.waterDrop=waterDrop;}
    }
    private static DockPlan plan(Plot p){
        return DockPlan.of(p.dock.stage,p.stage,p.quarterTurns,p.dock.waterDrop);
    }
    static boolean pending(Plot p){
        return p.dock!=null&&(p.dock.invalid||p.dock.stage<p.stage);
    }
    private static boolean open(Plot p){
        return pending(p)&&!p.dock.invalid&&!p.dock.paused&&!p.upgrading&&p.ship==null&&p.built&&p.zone==Zone.WHARF;
    }
    static Map<Item,Integer> needed(Plot p){
        return pending(p)&&!p.dock.invalid?plan(p).batch(p.dock.done).take():Map.of();
    }
    private static int drop(ServerLevel w,Town t,int tile,Plot p){
        var centre=t.spot(tile);
        var b=Landing.berth(w,centre,p);
        return b==null?-1:centre.getY()-b.getY();
    }
    static void follow(ServerLevel w,Town t,int tile,Plot p){
        if(p.zone!=Zone.WHARF||!p.built||p.ship!=null||p.detached)return;
        if(p.dock==null){
            int water=drop(w,t,tile,p);
            if(water<0||water>1)return;
            p.dock=new Job(0,water);
        }
        p.dock.checked=false;p.dock.next=0;
        p.dock.note="待营造工检查水位与工地";
    }
    static void save(Plot p,CompoundTag tag){
        if(p.detached)tag.putBoolean("PierDetached",true);else tag.remove("PierDetached");
        Job job=p.dock;
        if(job==null){tag.remove(KEY);return;}
        var data=new CompoundTag();
        data.putInt("Stage",job.stage);data.putInt("Done",job.done);
        data.putInt("Drop",job.waterDrop);data.putBoolean("Paused",job.paused);
        data.putBoolean("VesselOrdered",job.ordered);
        data.putInt("Plan",plan(p).stamp);data.putBoolean("Invalid",job.invalid);
        data.putLongArray("Water",job.water.stream().mapToLong(BlockPos::asLong).toArray());
        data.putLongArray("Lost",job.lost.stream().mapToLong(BlockPos::asLong).toArray());
        tag.put(KEY,data);
    }
    static void load(Plot p,CompoundTag tag){
        p.dock=null;p.detached=false;
        if(p.zone!=Zone.WHARF||!p.built)return;
        p.detached=tag.getBoolean("PierDetached");
        if(!tag.contains(KEY))return;
        var data=tag.getCompound(KEY);
        int stage=data.getInt("Stage"),drop=data.getInt("Drop"),done=data.getInt("Done");
        Job job=p.dock=new Job(Math.clamp(stage,0,p.stage),Math.clamp(drop,0,1));
        job.ordered=data.getBoolean("VesselOrdered");
        var template=plan(p);
        job.invalid=stage!=job.stage||drop!=job.waterDrop||data.getBoolean("Invalid")||p.detached||
            !data.contains("Plan",Tag.TAG_INT)||data.getInt("Plan")!=template.stamp||
            done<0||done%DockPlan.LIMIT!=0||done>=template.steps.size()&&done!=0;
        job.done=job.invalid?0:done;
        if(!job.invalid){
            for(String name:List.of("Water","Lost")){
                long[] cells=data.getLongArray(name);
                var dest=name.equals("Water")?job.water:job.lost;
                if(cells.length>template.old.size()+template.target.size()){job.invalid=true;break;}
                for(long packed:cells){
                    var pos=BlockPos.of(packed);
                    if(template.built(pos,done)==null||!dest.add(pos)||(name.equals("Water")&&pos.getY()>-drop)){
                        job.invalid=true;break;
                    }
                }
            }
        }
        job.paused=job.invalid||!data.contains("Paused")||data.getBoolean("Paused");
        if(job.invalid)job.note="船坞登记与图纸不符，已停工，请解除托管后检查";
    }

    // A player replacing even an identical block has not donated it to a future demolition.
    static boolean protects(ServerLevel w,Town t,BlockPos pos){
        for(var e:t.plots.entrySet()){
            var p=e.getValue();
            var j=p.dock;
            if(j==null||j.invalid)continue;
            var relative=pos.subtract(t.spot(e.getKey()));
            if(relative.getY()<-2||relative.getY()>6||j.lost.contains(relative))continue;
            var built=plan(p).built(relative,j.done);
            if(built!=null&&w.getBlockState(pos).is(built.getBlock()))return true;
        }
        return false;
    }
    static void edited(ServerLevel level,BlockPos pos){
        if(level!=level.getServer().overworld()||PierPlacement.editing(pos))return;
        var book=TownBook.get(level.getServer());
        for(var t:book.towns.values())for(var e:t.plots.entrySet()){
            Plot p=e.getValue();
            Job j=p.dock;
            if(j==null||j.invalid)continue;
            var local=pos.subtract(t.spot(e.getKey()));
            if(local.getY()<-2||local.getY()>6||plan(p).built(local,j.done)==null)continue;
            j.lost.add(local.immutable());j.checked=false;
            j.note="船坞有人工改动 · "+pos.toShortString();
            book.setDirty();
        }
    }
    private static String checkCell(ServerLevel w,ServerPlayer owner,BlockPos pos,BlockState expected,int waterY){
        if(!Works.free(w,pos)||!Frontier.allowed(owner,pos)||w.getBlockEntity(pos)!=null)
            return "施工格受保护、未加载或有设备 · "+pos.toShortString();
        var state=w.getBlockState(pos);
        if(expected!=null)return state==expected?null:"原栈桥已变化，请修复 · "+pos.toShortString();
        boolean water=state.is(Blocks.WATER)&&state.getFluidState().isSource();
        if(pos.getY()<=waterY&&water)return null;
        if(pos.getY()>=waterY&&state.isAir())return null;
        return "保留原有地形和建筑，请清理或恢复静水 · "+pos.toShortString();
    }
    private static String survey(ServerLevel w,ServerPlayer owner,BlockPos centre,Job job,DockPlan plan){
        // Preflight the whole expansion before taking down the first lamp.
        for(var local:plan.old.keySet()){
            var expected=plan.built(local,job.done);
            if(expected==null)continue;
            String issue=checkCell(w,owner,centre.offset(local),expected,centre.getY()-job.waterDrop);
            if(issue!=null)return issue;
        }
        for(var local:plan.target.keySet()){
            if(plan.old.containsKey(local))continue;
            String issue=checkCell(w,owner,centre.offset(local),plan.built(local,job.done),centre.getY()-job.waterDrop);
            if(issue!=null)return issue;
        }
        job.checked=true;
        return null;
    }
    private static String step(ServerLevel w,Town t,int tile,Plot p,ServerPlayer owner,Entity actor,long now){
        var j=p.dock;
        if(!open(p)||t.plots.get(tile)!=p||Shipyard.owner(w,t)!=owner)return "工单或授权已变更";
        var centre=t.spot(tile);
        if(!Works.intact(w,t,tile,Zone.WHARF)||!Frontier.allowed(owner,centre))return "检查岸厂完整性和施工权限";
        if(drop(w,t,tile,p)!=j.waterDrop)return "原泊位水面已变，请恢复水位和通道";
        if(!j.lost.isEmpty())return "玩家改动过栈桥 · "+centre.offset(j.lost.iterator().next()).toShortString()+"，请先修复并确认";
        var template=plan(p);
        if(!w.hasChunksAt(centre.offset(template.low),centre.offset(template.high))){
            j.checked=false;
            return "须加载船坞 "+centre.offset(template.low).toShortString()+" 至 "+centre.offset(template.high).toShortString();
        }
        if(!j.checked){
            String issue=survey(w,owner,centre,j,template);
            if(issue!=null)return issue;
        }
        var batch=template.batch(j.done);
        if(batch.steps().isEmpty())return "船坞进度异常，暂停施工";
        var before=new LinkedHashMap<BlockPos,BlockState>();
        var after=new LinkedHashMap<BlockPos,BlockState>();
        for(var change:batch.steps()){
            var local=change.pos();
            var at=centre.offset(local);
            String issue=checkCell(w,owner,at,change.from(),centre.getY()-j.waterDrop);
            if(issue!=null)return issue;
            before.put(at,w.getBlockState(at));
            after.put(at,change.to()!=null?change.to():(j.water.contains(local)?Blocks.WATER:Blocks.AIR).defaultBlockState());
        }
        var depot=Works.depot(w,t);
        if(depot==null)return "镇仓未加载";
        String problem=PierPlacement.apply(w,owner,actor,depot,before,after,batch.take(),batch.give());
        if(problem!=null)return problem;
        for(var change:batch.steps()){
            var local=change.pos();
            if(change.to()==null)j.water.remove(local);
            else if(change.from()==null&&before.get(centre.offset(local)).is(Blocks.WATER))j.water.add(local);
        }
        j.done+=batch.steps().size();
        TownBook.get(w.getServer()).setDirty();
        if(j.done==template.steps.size()){
            j.stage=p.stage;j.done=0;j.checked=false;
            t.log(now,j.stage+" 级船坞竣工 · "+centre.toShortString());
            owner.sendSystemMessage(Component.literal(t.notice));
            return "栈桥已完工，可在船厂选船";
        }
        return "已处理 "+j.done+"/"+template.steps.size()+" 格";
    }

    private static String supplies(ServerLevel w,Town t,Plot p){
        var depot=Works.depot(w,t);
        if(depot==null)return "镇仓未加载";
        var batch=plan(p).batch(p.dock.done);
        return PierPlacement.shortage(depot,batch.take(),batch.give());
    }
    static boolean ready(ServerLevel w,Town t){
        for(var p:t.plots.values())if(open(p)&&p.dock.lost.isEmpty()&&supplies(w,t,p)==null&&Shipyard.owner(w,t)!=null)return true;
        return false;
    }
    static boolean work(ServerLevel w,Town t,Person worker,Villager v,long now){
        return work(w,t,worker,v,now,-1);
    }
    static boolean work(ServerLevel w,Town t,Person worker,Villager v,long now,int onlyTile){
        if(worker.job!=CivicRules.Job.BUILD||worker.sick||worker.missed>0||!worker.alive()||!v.isAlive()||v.level()!=w)return false;
        for(var entry:t.plots.entrySet()){
            if(onlyTile>=0&&entry.getKey()!=onlyTile)continue;
            Plot p=entry.getValue();
            if(!open(p)||p.dock.next>now)continue;
            Job job=p.dock;
            if(!job.lost.isEmpty())continue;
            var owner=Shipyard.owner(w,t);
            if(owner==null){job.note="等领主在主世界上线";return false;}
            if(supplies(w,t,p)!=null)continue;
            int tile=entry.getKey();
            var gate=t.spot(tile).above();
            if(!w.hasChunkAt(gate)){job.note="请加载岸厂";continue;}
            if(v.distanceToSqr(gate.getCenter())>16){
                if(!Residents.travel(v,Set.of(gate,gate.north(),gate.south(),gate.east(),gate.west()))){
                    job.note="营造工无法到达岸厂，请检查通道";continue;
                }
                job.next=now+20;
                worker.task="去船厂搭栈桥 · "+gate.toShortString();
                job.note=worker.name+"正在赶往船厂";
                return true;
            }
            v.getNavigation().stop();
            job.next=now+20;
            int previous=job.done;
            job.note=step(w,t,tile,p,owner,v,now);
            if(job.done==previous&&pending(p))continue;
            worker.nextWork=now+20;
            worker.task="船坞 · "+job.note;
            return true;
        }
        return false;
    }
    static String bill(Map<Item,Integer> items){
        var result=new StringJoiner("、","","");result.setEmptyValue("无");
        items.forEach((item,n)->result.add(n+" "+name(item)));
        return result.toString();
    }
    private static String name(Item item){
        if(item==Items.SPRUCE_LOG)return "云杉原木";
        if(item==Items.STRIPPED_SPRUCE_LOG)return "去皮云杉原木";
        if(item==Items.SPRUCE_SLAB)return "云杉木台阶";
        if(item==Items.POLISHED_BLACKSTONE_SLAB)return "磨制黑石台阶";
        if(item==Items.LANTERN)return "灯笼";
        if(item==Items.LIME_WOOL)return "黄绿色羊毛";
        if(item==Items.OAK_PLANKS)return "橡木木板";
        return Wharf.name(item);
    }
    private static boolean authorized(ServerPlayer u,Town t,int tile,Plot p,Job job){
        return City.local(u,t)&&Shipyard.owner(u.serverLevel(),t)==u&&t.plots.get(tile)==p&&p.built&&
            p.zone==Zone.WHARF&&!p.upgrading&&p.ship==null&&p.dock==job;
    }
    private static void announce(ServerPlayer u,Town t,String text){
        t.log(u.serverLevel().getGameTime(),text);
        TownBook.get(u.server).setDirty();
        u.sendSystemMessage(Component.literal(text));
    }
    static String progress(Plot p){
        if(!pending(p))return "";
        if(p.dock.invalid)return "船坞待核对 · ";
        return "船坞"+(p.dock.paused?"暂停 ":"施工 ")+p.dock.done+"/"+plan(p).steps.size()+" · ";
    }
    static void controls(Panel ui,ServerPlayer u,Town t,int tile,Plot p){
        Job job=p.dock;
        boolean mine=t.owner.equals(u.getUUID())&&p.ship==null&&!p.upgrading;
        if(job==null){
            if(mine)ui.add(Items.SPRUCE_SLAB,"交给居民建配套船坞","按岸厂当前等级下单，今后随厂扩建。已有手搭建筑不会自动接管。",q->{
                if(!authorized(q,t,tile,p,null)||!Works.intact(q.serverLevel(),t,tile,Zone.WHARF))return;
                p.detached=false;follow(q.serverLevel(),t,tile,p);
                if(p.dock==null){p.detached=true;announce(q,t,"请先恢复泊位水面");}
                else announce(q,t,"已委托营造工修建 "+p.stage+" 级船坞");
            });
            return;
        }
        var centre=t.spot(tile);
        if(job.invalid)ui.info(Items.BARRIER,"船坞已停工",job.note);
        else if(pending(p)){
            var template=plan(p);
            var batch=template.batch(job.done);
            var total=template.remaining(job.done);
            var stock=supplies(u.serverLevel(),t,p);
            ui.info(Items.SPRUCE_SLAB,(job.paused?"暂停 · ":"营造 · ")+job.stage+" → "+p.stage+" 级船坞 · "+job.done+"/"+template.steps.size(),
                "下一批领用 "+bill(batch.take())+"\n返还镇仓 "+bill(batch.give())+"\n"+(stock==null?"本批材料与仓位齐备":stock)+"\n"+job.note+
                "\n水上施工范围 "+centre.offset(template.low).toShortString()+" 至 "+centre.offset(template.high).toShortString());
            ui.info(Items.CHEST,"船坞余料清单","扣除预计拆回的材料后，仍需 "+bill(total.take())+"\n预计余下 "+bill(total.give())+
                "\n按批收发，须给返料留仓位。领主在主世界在线，营造工到岸厂后施工。");
            if(mine){
                boolean paused=job.paused;
                ui.add(Items.LEVER,paused?"恢复居民建坞":"暂停居民建坞","暂停保留进度、旧构件及船位。",q->{
                    if(!authorized(q,t,tile,p,job)||!pending(p)||job.paused!=paused)return;
                    job.paused=!paused;job.checked=false;job.next=0;
                    announce(q,t,job.paused?"已暂停船坞施工":"船坞恢复派工");
                });
                if(!paused)ui.add(Items.IRON_AXE,"亲建一批栈桥","领主站在岸厂中心 12 格内，和营造工共用工单、镇仓及进度。",q->{
                    if(!authorized(q,t,tile,p,job)||!open(p)||q.distanceToSqr(centre.getCenter())>144)return;
                    long now=q.serverLevel().getGameTime();
                    if(now<job.next)return;
                    job.next=now+20;
                    job.note=step(q.serverLevel(),t,tile,p,q,q,now);
                    if(pending(p))q.sendSystemMessage(Component.literal(job.note));
                });
            }
        }else ui.info(Items.SPRUCE_SLAB,job.stage+" 级配套船坞 · 已建","下次扩建岸厂时，营造工自动改建栈桥。保留可用结构，拆回材料进镇仓。");
        if(!job.lost.isEmpty()&&!job.invalid){
            var changed=Set.copyOf(job.lost);
            String desc=changed.size()+" 格有过人工改动，首处 "+centre.offset(changed.iterator().next()).toShortString()+"。按原图修复后由领主确认，允许未来拆换并返料。";
            if(mine)ui.add(Items.SMITHING_TABLE,"确认修复并交还托管",desc,q->{
                if(!authorized(q,t,tile,p,job)||!changed.equals(job.lost))return;
                var shape=plan(p);
                for(var pos:changed){
                    var cell=centre.offset(pos);
                    var desired=shape.built(pos,job.done);
                    if(desired==null||checkCell(q.serverLevel(),q,cell,desired,centre.getY()-job.waterDrop)!=null){
                        q.sendSystemMessage(Component.literal("请先按原方向修复 "+cell.toShortString()+" · "+desired));return;
                    }
                }
                job.lost.clear();job.checked=false;job.note="已确认修复";
                announce(q,t,"已恢复船坞托管");
            });
            else ui.info(Items.BARRIER,"栈桥保护中",desc);
        }
        if(mine&&(!pending(p)||job.paused||job.invalid))ui.add(Items.SHEARS,"解除船坞托管","停止自动扩坞并清除栈桥登记。已放构件保留，不退料。再托管须手工腾空栈桥位置。",q->{
            if(!authorized(q,t,tile,p,job)||(pending(p)&&!job.paused&&!job.invalid))return;
            p.dock=null;p.detached=true;
            announce(q,t,"保留现有栈桥，后续由领主自行布置");
        });
    }
}
