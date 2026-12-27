package dev.realm.frontier;

import com.steven.realmcore.domain.WorldCalendar;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

final class Chronicle {
    // Never write a future date into a world. Machines, mobs and logistics get every real simulation tick.
    private record Session(long deadline, float originalRate, boolean originallyFrozen) {}
    private static final WeakHashMap<MinecraftServer,Session> sessions=new WeakHashMap<>();
    private static boolean privateWorld(MinecraftServer s) {
        return s.isSingleplayer()&&!s.isPublished()&&s.getPlayerCount()==1;
    }
    private static boolean can(ServerPlayer p) {
        return privateWorld(p.server)&&p.server.isSingleplayerOwner(p.getGameProfile());
    }
    static void register(){NeoForge.EVENT_BUS.addListener(Chronicle::tick);}
    private static void tick(ServerTickEvent.Post e) {
        var s=e.getServer();
        var entry=sessions.get(s);
        if(entry!=null&&(!privateWorld(s)||s.overworld().getGameTime()>=entry.deadline))restore(s);
    }
    private static void restore(MinecraftServer s){
        var a=sessions.remove(s);
        if(a==null)return;
        var clock=s.tickRateManager();
        clock.stopStepping();clock.setFrozen(a.originallyFrozen);clock.setTickRate(a.originalRate);
    }
    private static void select(ServerPlayer p,long length,float speed){
        if(!can(p))return;
        var s=p.server;var clock=s.tickRateManager();
        if(length==0){restore(s);return;}
        if(clock.isSprinting())return;
        var last=sessions.get(s);
        if(last==null&&(clock.isFrozen()||clock.isSteppingForward()||clock.tickrate()!=20f))return;
        sessions.put(s,new Session(s.overworld().getGameTime()+length,
            last==null?clock.tickrate():last.originalRate,last==null?clock.isFrozen():last.originallyFrozen));
        clock.stopStepping();
        clock.setTickRate(speed==0?20:speed);
        clock.setFrozen(speed==0);
    }
    static void open(ServerPlayer p){Panel.open(p,"历法 · 观世",Chronicle::page);}
    private static void page(ServerPlayer p,Panel ui){
        var s=p.server;var mgr=s.tickRateManager();long now=s.overworld().getGameTime();
        var date=new WorldCalendar(now).snapshot();
        var run=sessions.get(s);
        ui.info(Items.CLOCK,"历法 · 第 "+date.year()+" 年 "+"春夏秋冬".charAt(date.season()-1)+" "+date.dayOfSeason()+" 日",
            "一日 24,000 刻，一季 12 日，一年 48 日。按实际模拟刻计时。睡眠跳过的天色不会凭空补齐工时。");
        ui.info(Items.SPYGLASS,mgr.isFrozen()?"观察中 · 已暂停":"目标 "+mgr.tickrate()+" 刻 / 秒",
            "观世使用同一存档和真实机器。加速会同时影响饥饿、怪物、农作物与生产，先找安全处。关闭手册仍会生效。"+
            (run!=null&&!mgr.isFrozen()?"\n剩余 "+Math.max(0,run.deadline-now)+" 刻。":""));
        if(can(p)){
            if(run!=null||(!mgr.isFrozen()&&!mgr.isSprinting()&&mgr.tickrate()==20)){
                ui.add(Items.CLOCK,"恢复普通速度","结束观世并恢复正常运行。",x->select(x,0,20));
                ui.add(Items.SNOWBALL,"暂停世界","暂停大部分实体与世界逻辑。玩家仍可移动。点击恢复普通速度即可继续。",x->select(x,1,0));
                ui.add(Items.SUNFLOWER,"观察半日 · 二倍速","逐刻运行 12,000 刻后恢复。现实时间约五分钟，卡顿时更久。",x->select(x,12000,40));
                ui.add(Items.COMPASS,"观察一日 · 三倍速","逐刻运行 24,000 刻。不会主动加载远方区块。",x->select(x,24000,60));
                ui.add(Items.WRITABLE_BOOK,"观察一年 · 三倍速","逐刻运行 48 个整日，理论上需要五小时二十分。会消耗物资。",x->Panel.open(x,"确认演进一年",(q,v)->{
                    v.add(Items.REDSTONE,"确认观世","生存风险仍在。可在历法里随时停止，退出世界也会停止加速。",y->{select(y,1152000,60);open(y);});
                    v.add(Items.ARROW,"取消","回到历法。",Chronicle::open);
                }));
            }else ui.info(Items.BARRIER,"另有时间控制生效","请先解除外部的变速或暂停。");
        }else ui.info(Items.CHAIN,"共享世界时间","仅未开放局域网的单人世界可以使用观世。");
        ui.add(Items.BOOK,"回到手册","启程",x->Frontier.tab(x,0));
    }
}
