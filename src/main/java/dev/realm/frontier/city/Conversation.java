package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static net.minecraft.commands.Commands.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Private, read-only questions answered from the server's current records, never from chat history. */
final class Conversation {
    private record Contact(Town town,Person resident) {}
    private static Contact contact(ServerPlayer p,Villager v) {
        if (p.serverLevel()!=p.server.overworld() || p.isSpectator() || p.isFakePlayer() || !p.isAlive() ||
            !v.getPersistentData().hasUUID(Works.STAMP) || p.distanceToSqr(v)>36 || !p.hasLineOfSight(v)) return null;
        Town t=TownBook.get(p.server).towns.get(v.getPersistentData().getUUID(Works.STAMP));
        if (t==null) return null;
        Person r=t.people.get(v.getUUID());
        return r!=null && Residents.present(p.serverLevel(),t,r)==v ? new Contact(t,r) : null;
    }

    static void meet(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Villager v) || !(event.getEntity() instanceof ServerPlayer p)
            || !v.getPersistentData().hasUUID(Works.STAMP)) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        Contact c=contact(p,v);
        if (c==null) return;
        if (!p.getItemInHand(event.getHand()).is(Frontier.FOLIO.get())) {
            p.sendSystemMessage(Component.literal(c.resident.name+"说，请手持领主手册与我交谈。"));
            return;
        }
        Panel.open(p,c.resident.name+" · 交谈",(user,ui) -> {
            Contact here=contact(user,v);
            if (here==null) { ui.info(Items.COMPASS,"对方已走远","请回到居民身旁。"); return; }
            Town t=here.town; Person r=here.resident;
            if (!City.local(user,t)) {
                ui.info(Items.PAPER,"你好，旅人","我是"+t.name+"的"+r.name+"。镇务由本地领主和代管人查阅。");
                return;
            }
            if (t.owner.equals(user.getUUID()))
                ui.add(dev.realm.frontier.magic.Lineage.JADE.get(),"传功与演武 · "+Apprentices.stage(user,t,r),
                    "亲传已悟招式，见证镇民修习、护镇与出师。可用星墨请出师弟子代授同门。",
                    x -> Apprentices.open(x,t,r));
            ui.add(Items.CLOCK,"什么时候完工？ · 查工单",answer(user,t,r,Topic.PROGRESS),u -> City.orders(u,t));
            ui.add(Items.BARREL,"还缺什么？ · 查清单",answer(user,t,r,Topic.STOCK),u -> City.orders(u,t));
            ui.add(Items.IRON_AXE,"你在忙什么？ · 查岗位",answer(user,t,r,Topic.WORK),u -> City.person(u,t,r));
            ui.info(Items.WHITE_BED,"空床和扩建",housing(user,t,r));
            ui.info(Items.CRAFTING_TABLE,"工坊能做几份？",workshops(user,t));
            ui.add(Items.POPPY,"家里还好吗？ · 查家系",answer(user,t,r,Topic.FAMILY),u -> City.person(u,t,r));
            if (user.getUUID().equals(t.owner)) ui.add(Items.MAP,"本地政策 · 调整治理",
                "镇长 "+t.personName(t.governor)+"，"+(t.autonomy?"按需求自行选址派工":"按现有工单和岗位工作"),u -> City.government(u,t));
            ui.info(Items.WRITABLE_BOOK,"也可当面提问","输入 /问 现在有几张床、/问 谁在扩建 或 /问 工坊产量。按本地关键词查询。");
        });
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(literal("问").executes(c -> ask(c.getSource().getPlayerOrException(),""))
            .then(argument("问题",StringArgumentType.greedyString()).executes(c -> ask(c.getSource().getPlayerOrException(),
                StringArgumentType.getString(c,"问题")))));
    }

    private static int ask(ServerPlayer p,String text) {
        Contact c=p.serverLevel().getEntitiesOfClass(Villager.class,p.getBoundingBox().inflate(6))
            .stream().filter(v -> contact(p,v)!=null).min(Comparator.comparingDouble(v -> p.distanceToSqr(v)))
            .map(v -> contact(p,v)).orElse(null);
        if (c==null) {
            p.sendSystemMessage(Component.literal("请走到自由镇居民6格内，保持看得见对方。"));
            return 0;
        }
        String reply="镇务只向本地领主和代管人开放。";
        if (City.local(p,c.town)) {
            Topic kind=topic(text);
            if (text.length()<=96 && kind!=Topic.STOCK) {
                if (text.contains("床") || text.contains("住哪") || text.contains("睡哪")) reply=housing(p,c.town,c.resident);
                else if (text.contains("工坊产量") || text.contains("做几份") || text.contains("加工效率")) reply=workshops(p,c.town);
                else if (text.contains("升级") || text.contains("扩建") || text.contains("派工")) reply=answer(p,c.town,c.resident,Topic.PROGRESS);
                else reply=answer(p,c.town,c.resident,kind);
            } else reply=answer(p,c.town,c.resident,kind);
        }
        p.sendSystemMessage(Component.literal(c.resident.name+"说，"+reply));
        return 1;
    }

    private static String housing(ServerPlayer p,Town t,Person resident) {
        var beds=Residents.beds(p.serverLevel(),t);
        int index=0;
        for (Person person:t.people.values()) {
            if (person==resident) break;
            if (person.alive()) index++;
        }
        String personal=index<beds.size() ? "我的床在 "+beds.get(index).toShortString()+"。" : "我还没分到可用床。";
        long work=t.plots.values().stream().filter(plot -> plot.zone==Zone.HOME && plot.pending()).count();
        return personal+"镇中可用床 "+beds.size()+" 张，居民 "+t.living()+" 人，尚余 "+Math.max(0,beds.size()-t.living())
            +" 张。"+(work>0?"还有 "+work+" 笔住宅工单，完工后才计入新增床位。":
            t.stride==17?"镇级、地基与材料允许时可扩建现有住宅。":"旧街区可新建住宅补床。");
    }

    private static String workshops(ServerPlayer p,Town t) {
        int count=0,capacity=0;
        for (var e:t.plots.entrySet()) {
            Plot plot=e.getValue();
            if (plot.zone!=Zone.MILL || plot.plant!=null || !plot.built || !Works.intact(p.serverLevel(),t,e.getKey(),Zone.MILL)) continue;
            count++;
            capacity=Math.max(capacity,plot.stage);
        }
        return count==0?"没有可用的加工坊。请检查建筑、工单或区块加载。":
            "有 "+count+" 间可用加工坊，最大一间每批可做 "+capacity+" 份。每份原木一根锯成四块板，或用三份小麦烤一个面包。物料不足时按可做的份数开工。";
    }

    private static String answer(ServerPlayer p,Town t,Person r,Topic topic) {
        ServerLevel level=p.serverLevel();
        long now=level.getGameTime();
        if (topic==Topic.HELP) return "可以问我工期、缺什么材料、家庭或工作。手持手册右击我能打开对应页面。";
        if (topic==Topic.WORK) {
            long shift=shiftDelay(level.getDayTime(),r.night);
            return (r.age(now)<18?"我还在学习。":"我在"+(r.night?"夜班":"日班")+"做"+r.job.title+"，手艺等级"+r.level()+"。")+
                r.task+"。"+(shift==0?"":"距上班还有"+shift+"昼夜刻。")+(r.sick?"我需要面包和蜂蜜瓶。":r.missed>0?"我需要面包。":"");
        }
        if (topic==Topic.FAMILY) {
            String children=t.people.values().stream().filter(a -> r.id.equals(a.parentA)||r.id.equals(a.parentB))
                .map(a -> a.name+(a.alive()?"":"（已故）")).limit(6).collect(Collectors.joining("、"));
            return "我"+r.age(now)+"岁。双亲 "+t.personName(r.parentA)+"、"+t.personName(r.parentB)+"。伴侣 "+t.personName(r.spouse)
                +"。子女 "+(children.isEmpty()?"无":children)+"。";
        }
        var box=Works.depot(level,t);
        if (box==null) return "镇仓停用，先去仓址检查一下。";
        List<Integer> orders=t.plots.entrySet().stream().filter(a -> a.getValue().pending()).map(Map.Entry::getKey).toList();
        if (topic==Topic.STOCK) {
            int bread=Works.stock(box,Items.BREAD);
            StringBuilder reply=new StringBuilder("仓里有"+bread+"面包、"+Works.stock(box,Items.WHEAT)+"小麦。每天约需"+t.living()+"面包。");
            for (int tile:orders) {
                Zone zone=t.plots.get(tile).zone;
                Works.Design plan=Works.plan(t,tile,zone);
                if (!Works.canAfford(box,plan)) return reply+Residents.label(t.plots.get(tile))+"这笔单独还"+Works.shortage(box,plan)+"。";
            }
            return reply+(orders.isEmpty()?"没有待建项目。":"各工单单独看备料都够，材料尚未预扣。");
        }
        if (orders.isEmpty()) return "当前没有待建工单。"+t.notice;
        int tile=orders.getFirst();
        Optional<Integer> active=orders.stream().filter(i -> {
            Person worker=Residents.worker(t,i);
            return worker!=null && worker.job==Job.BUILD;
        }).findFirst();
        if (active.isPresent()) tile=active.get();
        else for (int i:orders) {
            Zone zone=t.plots.get(i).zone;
            if (Works.canAfford(box,Works.plan(t,i,zone)) && Works.survey(level,t,i,zone,p)==null) { tile=i; break; }
        }
        Zone zone=t.plots.get(tile).zone;
        String reason=Works.survey(level,t,tile,zone,p);
        String state="有"+orders.size()+"笔新建或扩建。"+Residents.label(t.plots.get(tile))+" "+t.spot(tile).toShortString()+"，";
        if (reason!=null) return state+reason;
        Works.Design plan=Works.plan(t,tile,zone);
        if (!Works.canAfford(box,plan)) return state+Works.shortage(box,plan);
        if (plan.blocks().keySet().stream().anyMatch(pos -> Works.protectsSpawn(level,pos))) return state+"出生地保护内无法派工。";
        var owner=p.server.getPlayerList().getPlayer(t.owner);
        if (owner==null || owner.serverLevel()!=level || !owner.mayBuild()) return state+"领主需在主世界并有建造权限，居民才能施工。";
        Person assigned=Residents.worker(t,tile);
        if (assigned!=null && assigned.job==Job.BUILD)
            return state+assigned.name+"已接手。"+assigned.task+"。";
        Optional<Person> builder=t.people.values().stream().filter(a -> a.job==Job.BUILD && a.age(now)>=18 &&
            !a.sick && a.missed==0 && Residents.present(level,t,a)!=null)
            .min(Comparator.comparingLong(a -> Math.max(a.nextWork-now,shiftDelay(level.getDayTime(),a.night))));
        if (builder.isEmpty()) {
            long available=t.people.values().stream().filter(a -> a.age(now)>=18 && !a.sick && a.missed==0
                && working(level.getDayTime(),a.night) && Residents.present(level,t,a)!=null).count();
            if (available==0) return state+"当班缺人。请检查成年居民的班次、健康、粮食和所在区块。";
            return state+(t.autonomy?"还没有营造工，请检查锁定岗位和镇长状态，或靠近地块中心12格内亲建。":"请安排营造工或靠近地块中心12格内亲建。");
        }
        Person b=builder.get();
        long wait=Math.max(b.nextWork-now,shiftDelay(level.getDayTime(),b.night));
        return state+"可用营造工 "+b.name+"，"+b.task+"。"+(wait>0?"预计至少再等"+wait+"刻。":"待分派并到场。");
    }

    private Conversation() {}
}
