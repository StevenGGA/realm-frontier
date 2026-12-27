package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;
import static dev.realm.frontier.world.WarFront.*;

import dev.realm.frontier.Panel;
import dev.realm.frontier.city.Apprentices;
import dev.realm.frontier.magic.Lineage;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Public hand-book entry point. All mutable state is keyed by the authenticated player. */
public final class Banners {
    private Banners() {}

    public static int seals(ServerPlayer player) {
        return view(sim(player), player.getUUID()).stamps();
    }

    static void invite(ServerPlayer player, Panel panel) {
        WarFront f=view(sim(player),player.getUUID());
        panel.add(Lineage.WAR_SEAL.get(),"六国烽火 · "+f.stamps()+" 印",
            "新旅人点最近一城导航。到场望星破阵，首胜得星墨。\n"
            +(f.battle!=null?"战役进行中，点击发布军令。":f.ink>0?"有 "+f.ink+" 份星墨待领。":"建立商贸首府后可号令千军。"),
            Banners::open);
    }

    public static void open(ServerPlayer player) {
        Panel.open(player,"六国烽火 · 山河行卷",Banners::page);
    }
    private static void page(ServerPlayer p, Panel u) {
        back(u);
        if (p.serverLevel()!=p.server.overworld()) {
            u.info(Items.BARRIER,"回到主世界","六国试炼与战役位于主世界。");
            return;
        }
        WorldLedger a=sim(p);
        WarFront f=view(a,p.getUUID());
        Town h=state(a,p.getUUID());
        u.info(Lineage.WAR_SEAL.get(),f.rank()+" · "+f.stamps()+"/6 印",
            "每城有一枚传承印，亲临点亮。各城首胜得一份星墨，重游可续两分钟祝福。\n"
            +"举兵另计。六处亲试并赢遍六关，成就「六国共主」。");
        if (f.ink>0) u.add(Lineage.INK.get(),"领取星墨 · "+f.ink,"背包留位，每次领一份。",Banners::claim);
        if (h!=null) {
            WarFront.Battle b=f.battle;
            u.add(Items.RED_BANNER,b==null?"整备边军 · "+f.reserve+" 人":"传令 · "+a.towns.get(b.target).name,
                (b==null?"在首府投粮募兵。每 100 人出发另备 1 小麦。":"查看敌阵、发军令或前往前线破阵。")+"\n"+f.report,Banners::army);
        } else u.info(Items.CHEST,"千军从何来","领主手册 → 列国 → 登记商贸首府。需 1 箱子与 8 橡木板，可独自开国。\n现在就能启程收印，无须先建城。");
        u.info(Items.SPYGLASS,"第一步 · 去最近的城",
            "点城名开始导航。进入 28 格后再点该城挑战。\n"
            +"约 15 秒，一共五颗星。转动视角对准星心，青色松开潜行，金色按住潜行。破三颗即胜。");
        a.towns.stream().limit(6).sorted(Comparator.comparingInt(t->range(p,t))).forEach(t->{
            boolean here=near(p,t);
            String war=f.battle!=null&&f.battle.target==t.id?" · 前线":"";
            u.add(f.marked(t.id)?Items.NETHER_STAR:here?Items.AMETHYST_SHARD:Items.COMPASS,
                (here?"破阵 · ":"赴 ")+t.name+war,
                bearing(p,t)+"\n"+LANDS[t.id]+" · "+StarTrial.BOONS[t.id]+"\n"
                +(f.marked(t.id)?"已获传承印。":"首胜可得传承印和星墨。")+(f.won(t.id)?"战旗已立。":"战旗未立。")+"\n"
                +(here?"正对开阔处，点击开阵。无须装备或消耗。":"导航到 X "+t.x+" Z "+t.z+"。"),
                q->{ if(near(q,t)) StarTrial.start(q,t); else navigate(q,t); });
        });
        u.info(Items.PAPER,"边关战绩 · "+f.banners()+"/6 旗",
            "三处告捷，各领地可多开一条生产线。六处再加一条，仍需劳力和原料。\n"
            +"远征 "+f.wins+" 胜，累计招募 "+f.hired+" 人，阵亡 "+f.fallen+" 人。\n"+f.report);
    }

    static boolean claim(ServerPlayer p) {
        if (!p.isAlive() || p.isFakePlayer() || p.isSpectator() || p.serverLevel()!=p.server.overworld()) return false;
        WarFront f=sim(p).fronts.get(p.getUUID());
        if (f==null || f.ink<=0) return false;
        if (!fits(p,Lineage.INK.get(),1)) {
            say(p,"背包已满。星墨已寄存，可在「六国烽火」领取。");
            return false;
        }
        f.ink--;
        dirty(p);
        give(p,Lineage.INK.get(),1);
        return true;
    }

    static void army(ServerPlayer p) { Panel.open(p,"山河军令 · 边军",Banners::armyPage); }

    private static void armyPage(ServerPlayer p,Panel u) {
        u.add(Items.MAP,"六国行卷","返回传承印与个人试炼。",Banners::open);
        if (p.serverLevel()!=p.server.overworld()) return;
        WorldLedger a=sim(p);
        UUID who=p.getUUID();
        WarFront f=view(a,who);
        Town h=state(a,who);
        if (h==null) { u.info(Items.CHEST,"尚未立国","请先在列国页登记商贸首府。");return; }
        u.info(Lineage.WAR_SEAL.get(),"在营 "+f.reserve+" · 出阵 "+f.deployed(),
            "边军是受雇的野战兵团，单独记账。铁卫归军团页调遣。\n"
            +"上限 "+MAX+" 人。每胜得一份星墨，重复远征仍可获得。\n"+f.report);
        if (f.ink>0) u.add(Lineage.INK.get(),"领取星墨 · "+f.ink,"每次领一份。",Banners::claim);
        if (f.battle!=null) {
            battlePage(p,u,a,f.battle);
            return;
        }
        if (near(p,h)) {
            u.add(Items.BARREL,"筹备粮械 · 开城库",
                "在治理页存入普通小麦和铁锭，已有刀坯也可替代铁。\n"
                +"首府存粮 "+h.units(Goods.WHEAT)+"，铁 "+h.units(Goods.IRON)+"，刀坯 "+h.units(Goods.BLADE)+"。",q->govern(q,h));
            for (int n:new int[]{1,5}) for (boolean blade:new boolean[]{false,true}) {
                local(u,blade?Items.IRON_SWORD:Items.IRON_INGOT,
                    (blade?"刀坯":"铁锭")+"募兵 · "+n*100,
                    "雇 "+(n*100)+" 人，耗首府 "+(n*8)+" 小麦与 "+(blade?n+" 刀坯。":4*n+" 铁锭。")+"\n出征另需 "+n+" 小麦。",
                    h,q->say(q,hire(sim(q),h,q.getUUID(),n,blade)
                        ?"军号已响，边军增员 "+(100*n)+" 人。":"首府粮械不足、军额不足或印信已变。"));
            }
            u.add(Items.WRITABLE_BOOK,"邦交与宣战","援军保卫通商友城。攻取须先对独立城宣战。",q->Guild.relations(q,0));
        } else u.add(Items.COMPASS,"回首府募兵",bearing(p,h)+"。在首府城库备足 9 小麦及 4 铁锭，即可首次出征。",q->navigate(q,h));
        u.info(Items.SHIELD,"选一处边关 · "+f.banners()+"/6",
            "守关讨伐流寇，保留当地归属。攻取只限宣战后的独立城。\n"
            +"胜负由最多四阵决定。军粮出发时付清，可在远方指挥。战败时幸存者归营。");
        for (int i=0;i<6;i++) {
            Town target=a.towns.get(i);
            boolean attack=WarRules.attackable(a,h,target,who);
            String why=unavailable(a,who,h,target,attack);
            u.add(f.won(i)?Items.YELLOW_BANNER:Items.WHITE_BANNER,
                (attack?"攻取 ":"驰援 ")+target.name+" · "+host(target,attack),
                LANDS[i]+" · 敌 "+host(target,attack)+" 人\n"
                +(why.isEmpty()?"点此核对兵力和军粮，再决定是否出发。":why),q->preview(q,target,attack));
        }
    }

    private static void preview(ServerPlayer player, Town t, boolean invasion) {
        Panel.open(player,(invasion?"攻取 ":"驰援 ")+t.name,(p,u)->{
            u.add(Items.ARROW,"返回军令","取消筹备。",Banners::army);
            WorldLedger a=sim(p);
            UUID id=p.getUUID();
            Town h=state(a,id);
            WarFront f=view(a,id);
            String why=unavailable(a,id,h,t,invasion);
            if (!why.isEmpty()) { u.info(Items.BARRIER,"暂不可出征",why);return; }
            String ruler=t.ruler;
            int school=Math.clamp(Apprentices.schoolPower(p),0,12);
            u.info(Items.SPYGLASS,LANDS[t.id]+" · 敌 "+host(t,invasion)+" 人",
                (invasion?"此战会改变独立城归属，收押存活守军。不会夺走玩家领地或原生建筑。":"当地求援。守住边关可立旗，不变更归属。")
                +"\n在营 "+f.reserve+" 人，首府小麦 "+h.units(Goods.WHEAT)+"。"
                +"\n亲传弟子助阵 +"+school+"，六印 +"+f.stamps()+"。发兵时结算。");
            if (!near(p,h)) {u.add(Items.COMPASS,"须在首府出征",bearing(p,h),q->navigate(q,h));return;}
            if (f.reserve==0) {u.info(Items.BREAD,"还没有边军","先返回军令页募兵。");return;}
            for (int n:new TreeSet<>(List.of(100,500,1000,f.reserve))) {
                if (n>f.reserve) continue;
                local(u,Lineage.WAR_SEAL.get(),"发兵 "+n+" 人 · "+rations(n)+" 粮",
                    "立即扣首府 "+rations(n)+" 小麦。约 "+(3+Math.min(3,distance(h,t)/300))+" 班后交锋。撤军不退军粮。",
                    h,q->{
                        if (!march(sim(q),q.getUUID(),h,t,ruler,n,invasion,Apprentices.schoolPower(q))) {
                            say(q,"战局、兵员或首府储粮有变，未发兵。");return;
                        }
                        dirty(q);say(q,"军旗已发。传令后可点「前往前线」，亲自破阵。");army(q);
                    });
            }
        });
    }

    private static void battlePage(ServerPlayer p, Panel u, WorldLedger a, WarFront.Battle b) {
        Town t=a.towns.get(b.target);
        int wave=b.wave;
        long number=b.number;
        u.info(Items.CLOCK,LANDS[t.id]+" · 第"+(wave+1)+"阵",
            "我军 "+b.army+" 人，敌军 "+b.enemy+" 人。\n"
            +"还有 "+(b.next-a.step)+" 班交锋。每班约 30 秒，军报按「刷新」查看。\n"
            +"敌军摆出"+FOES[b.danger()]+"，宜用"+ORDERS[b.danger()]+"。"
            +"\n军令 "+(b.order<0?"未下":ORDERS[b.order])+"，"+(b.guided?"已破阵眼。":"可到场破阵。"));
        for (int i=0;i<3;i++) {
            int order=i;
            u.add(i==0?Items.SHIELD:i==1?Items.FEATHER:Items.IRON_SWORD,
                (b.order==i?"已令 ":"传令 ")+ORDERS[i],
                "克制"+FOES[i]+"。破敌阵可多退敌、少折兵。每阵重选，交锋前可改。",q->{
                    if (!WarFront.order(sim(q),q.getUUID(),number,wave,order)) {say(q,"阵势已变，请刷新。");return;}
                    dirty(q);
                });
        }
        u.add(Items.COMPASS,near(p,t)?"亲临破阵":"前往前线",bearing(p,t)
            +"。每阵可破一次阵眼，本阵额外退敌三成兵力、减轻损失。",q->{
                WarFront.Battle live=view(sim(q),q.getUUID()).battle;
                if (live==null||live.number!=number) return;
                if (near(q,t)) StarTrial.start(q,t); else navigate(q,t);
            });
        u.add(Items.WHITE_BANNER,"鸣金撤军","立刻撤回幸存者。已耗粮械和阵亡士兵无法收回。",q->{
            if (withdraw(sim(q),q.getUUID(),number)) {dirty(q);say(q,"已鸣金，幸存者归营。");army(q);}
        });
    }
}
