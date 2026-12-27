package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.*;

final class Guild {
    private Guild() {}
    static void open(ServerPlayer p,Town t){
        Panel.open(p,t.name+" · 冒险公会",(q,u)->{
            back(u);
            var a=sim(q);
            if(!admitted(a,q,t)){u.info(Items.BARRIER,"无法通关","返回驿站，检查通商许可。");return;}
            u.info(Items.BOOK,"独占供货 · 一人一单","买货或自己生产，在目的地交普通物品。报酬已托管。无人接单时商队自动承运，超时未履行部分退款。");
            u.add(Items.EMERALD,"去市集","购买需要的货物。",s->market(s,t));
            u.add(Items.CHEST_MINECART,"车船装卸","真实木桶与箱载矿车、运输船。",s->Port.menu(s,t));
            u.add(Items.MINECART,"随车押运","带自己的货物从领主登记的站点出发。",s->Freight.menu(s,t));
            int displayed=0;
            for(Order o:a.orders){
                boolean mine=q.getUUID().equals(o.carrier);
                if(!mine && t.id!=o.src && t.id!=o.dst)continue;
                if(++displayed>25 && !mine)continue;
                Town src=a.towns.get(o.src),dst=a.towns.get(o.dst);
                String title="#"+o.id+" "+src.name+" → "+dst.name;
                String detail=o.left+" "+o.good.label+"，每件 "+o.rate+" 绿宝石，余 "+Math.max(0,o.expires-a.step)+" 班。";
                if(o.moving()){
                    u.info(Items.LEAD,title,"商队持有 "+o.cargo+" "+o.good.label+"。"+(a.open(src,dst)?"预计 "+Math.max(0,o.eta-a.step)+" 班后抵达。":"因封锁滞留，货款仍在托管。"));continue;
                }
                if(mine){
                    u.info(Items.WRITTEN_BOOK,"你已承接 "+title,detail);
                    if(dst==t) local(u,item(o.good),"提交货物","本次提交背包中最多 "+o.left+" 件。",t,s->{
                        if(!admitted(a,s,dst))return;
                        Item it=item(o.good);
                        int n=Math.min(o.left,count(s,it));
                        if(n==0||!fits(s,Items.EMERALD,n*o.rate)){say(s,"货物不足或背包已满。");return;}
                        int pay=a.deliver(o,s.getUUID(),n);
                        if(pay==0){say(s,"委托失效、封锁或利益冲突。");return;}
                        consume(s,it,n);give(s,Items.EMERALD,pay);
                        say(s,"交货 "+n+" 件，收到 "+pay+" 绿宝石。");
                    });
                    else u.add(Items.COMPASS,"前往收货地",bearing(q,dst),s->navigate(s,dst));
                    u.add(Items.BARRIER,"放弃 #"+o.id,"剩余货款继续托管，合同重新开放。",s->{
                        if(a.orders.contains(o)&&s.getUUID().equals(o.carrier)){o.carrier=null;dirty(s);}
                    });
                }else if(o.carrier!=null) u.info(Items.PAPER,title,"已由其他旅人承接。");
                else local(u,item(o.good),title,detail+"点击接单。",t,s->{
                    if(a.claim(o,s.getUUID()))say(s,"已接单，带货前往"+dst.name+"，在当地公会交货。");
                    else say(s,"委托不可用。查验通商权、身份或已接的委托。");
                });
            }
            if(displayed==0)u.info(Items.CLOCK,"暂无委托","库存充足或缺少供方。可在市集交易。");
        });
    }
    static void mailbox(ServerPlayer p){
        Panel.open(p,"邮驿 · 见闻",(q,u)->{
            back(u);var a=sim(q);
            u.add(Items.FILLED_MAP,"委托探报","在自己所在的驿站选取调查目标。",s->atlas(s,0));
            for(Letter l:a.mail)if(l.to.equals(q.getUUID()))
                u.info(Items.CLOCK,"在途 · "+a.towns.get(l.dst).name,"约 "+Math.max(0,l.due-a.step)+" 班后送达。");
            for(String msg:a.inbox.getOrDefault(q.getUUID(),List.of()))u.info(Items.PAPER,"盖印驿报",msg);
            for(Order o:a.orders)if(q.getUUID().equals(o.carrier)){
                Town dst=a.towns.get(o.dst);
                u.add(Items.COMPASS,"公会 #"+o.id+" → "+dst.name,"须交 "+o.left+" "+o.good.label+"。点击导航。",s->navigate(s,dst));
            }
        });
    }
    static void ask(ServerPlayer p,Town origin,Town target){
        WorldLedger a=sim(p);
        if(a.mail.stream().filter(l->l.to.equals(p.getUUID())).count()>=4){say(p,"已有四封在途驿报。");return;}
        if(!consume(p,Items.EMERALD,1))return;
        origin.treasury++;
        a.report(origin,target,p.getUUID());
        say(p,"已付费，回报稍后送至信箱。");
    }
    static void relations(ServerPlayer p,int page){
        Panel.open(p,"外交 · 战争 · 通行",(q,u)->{
            back(u);var a=sim(q);Town seat=WarRules.seat(a,q.getUUID(),false);
            if(seat==null){u.info(Items.OAK_SIGN,"无印信","先在大陆上登记自己的商贸首府。");return;}
            u.info(Items.BOOK,"外交令适用全境","同盟令双方均确认后生效。宣战和禁运可单方生效。境内继续发车，受影响的跨境货物原地等待。");
            if(seat.owns(q.getUUID()))u.add(Items.GOLDEN_HELMET,"使节与统帅","首府面授职权，外交与行军分开。总管仍由各城在治理页任命。",s->council(s,seat));
            else u.info(Items.NAME_TAG,"受任使节 · "+seat.name,"你可在首府签订盟约、宣战或停战，不得调军、支取城库。");
            if(page>0)u.add(Items.ARROW,"上一页","",s->relations(s,page-1));
            if((page+1)*7<a.towns.size())u.add(Items.ARROW,"下一页","",s->relations(s,page+1));
            for(Town target:a.towns.stream().skip(7L*page).limit(7).toList()){
                u.add(Items.COMPASS,target.name+" · "+a.status(seat,target),bearing(q,target)+"，点击导航。",s->navigate(s,target));
                if(target.ruler.equals(seat.ruler))continue;
                if(!near(q,seat)){u.info(Items.BARRIER,"需返回首府","外交令仅领主或使节在首府签发。");continue;}
                policyButton(u,seat,target,Items.EMERALD,ALLY,"缔结同盟","交付 4 绿宝石作为礼金，开放优先商路。");
                policyButton(u,seat,target,Items.PAPER,NEUTRAL,"恢复通商","撤销己方禁令或停战。对方仍可拒绝。");
                policyButton(u,seat,target,Items.IRON_BARS,EMBARGO,"实施禁运","停止双方交易和跨境运输。");
                policyButton(u,seat,target,Items.IRON_SWORD,WAR,"宣战","中止通商。可带铁卫进攻独立城，玩家领地不能被夺取。");
            }
        });
    }
    private static void policyButton(Panel u,Town seat,Town target, Item icon,int stance,String title,String detail){
        String subject=target.ruler;
        local(u,icon,title+" · "+target.name,detail,seat,p->{
            WorldLedger a=sim(p);
            if(WarRules.seat(a,p.getUUID(),false)!=seat||!subject.equals(target.ruler)||target.ruler.equals(seat.ruler))return;
            if(stance==ALLY){
                if(a.control(seat,target)==ALLY){say(p,"已发出同盟令。");return;}
                if(!consume(p,Items.EMERALD,4))return;
                target.treasury+=4;
            }
            a.orderPolicy(seat,target,stance); say(p,target.name+" · "+a.status(seat,target));
        });
    }
    private static void council(ServerPlayer p,Town seat){
        Panel.open(p,seat.name+" · 议事厅",(q,u)->{
            back(u);
            if(!near(q,seat)||!seat.owns(q.getUUID())){u.info(Items.BARRIER,"领主须在首府","请回到 "+bearing(q,seat));return;}
            u.info(Items.BOOK,"授权前请确认人选","使节可宣战和停战。统帅可消耗军粮、带领现有远征军，接管独立城归领主。只委任尚无商贸领、无其他军政职务的玩家。");
            for(boolean military:new boolean[]{true,false}){
                UUID current=military?seat.marshal:seat.envoy;
                String role=military?"统帅":"使节";
                if(current!=null){
                    var active=q.server.getPlayerList().getPlayer(current);
                    local(u,Items.RED_DYE,"撤销"+role+" · "+(active==null?"离线":active.getGameProfile().getName()),
                        "即时收回职权。撤销统帅会结束其带领的围攻。",seat,s->{
                            if(current.equals(military?seat.marshal:seat.envoy))WarRules.appoint(sim(s),seat,s.getUUID(),null,military);
                        });
                }
                q.serverLevel().players().stream().filter(candidate->candidate!=q&&near(candidate,seat)&&!candidate.isFakePlayer())
                    .limit(16).forEach(candidate->local(u,military?Items.IRON_SWORD:Items.PAPER,
                        "任命"+role+" · "+candidate.getGameProfile().getName(),"替代现任。新官若自行建国，自己的国家优先。",seat,s->{
                            if(candidate!=s&&s.server.getPlayerList().getPlayer(candidate.getUUID())==candidate&&near(candidate,seat)
                                &&WarRules.appoint(sim(s),seat,s.getUUID(),candidate.getUUID(),military)){
                                say(candidate,"获任"+seat.name+role+"，打开"+(military?"军团与战报":"邦交与封地")+"履职。");
                            }else say(s,"候选人已有领地、职务或已离开。");
                        }));
            }
            u.add(Items.PAPER,"回到邦交","查看当前政策。",s->relations(s,0));
        });
    }
    static int stopAt(ServerPlayer p,BlockPos pos){
        var level=p.serverLevel();
        if(!level.hasChunkAt(pos))return 0;
        var b=level.getBlockState(pos);
        if(b.is(BlockTags.RAILS) || BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString().equals("create:track_station"))return 1;
        if(level.getFluidState(pos).is(FluidTags.WATER) && level.getFluidState(pos.below()).is(FluidTags.WATER))return 2;
        return 0;
    }
    static void registerStop(Panel u,Town t){
        local(u,Items.COMPASS,"登记驿站 · "+switch(t.station){case 1->"铁路"; case 2->"码头";default->"未登记";},
            "靠近铁轨、Create 车站或两格深水面，站在 3 格内点击。重复操作迁址。由城主登记与维护。",t,p->{
            if(!t.owns(p.getUUID()))return;
            BlockPos best=null;double min=Double.MAX_VALUE;
            for(BlockPos at:BlockPos.betweenClosed(p.blockPosition().offset(-3,-2,-3),p.blockPosition().offset(3,2,3))){
                double d=at.distSqr(p.blockPosition());
                if(d<min && stopAt(p,at)!=0 && Frontier.allowed(p,at)){min=d;best=at.immutable();}
            }
            if(best==null){say(p,"附近没有可登记的轨道、车站或深水泊位。");return;}
            t.station=stopAt(p,best);t.sx=best.getX();t.sy=best.getY();t.sz=best.getZ();
            say(p,"已登记站点 "+best.toShortString());
        });
    }
}
