package mcc.live;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import static mcc.live.Practice.*;

/** Personal trial -> FTB reward -> signed inventory item -> learned technique.
 * A team tick alone never permits delivery. Old gf_XX ranks remain authoritative. */
public final class Folios {
    private Folios(){}
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("mcc");
    private static final java.util.function.Supplier<Item> BOOK=ITEMS.register("manual",Manual::new);
    private record Open(int number,int serial,InteractionHand hand,long at){}
    private static final Map<ServerPlayer,Open> open=new WeakHashMap<>();
    private static final Map<ServerPlayer,BitSet> pending=new WeakHashMap<>();

    static void register(IEventBus bus){
        ITEMS.register(bus);
        NeoForge.EVENT_BUS.register(Folios.class);
    }
    private static CompoundTag shelf(ServerPlayer p){
        var d=Mcc.data(p);
        if(!d.contains("folios",10))d.put("folios",new CompoundTag());
        return d.getCompound("folios");
    }
    static boolean earned(ServerPlayer p,int n){
        return n>=0 && n<100 && (level(p,n)>0 || Mcc.data(p).getCompound("folios").getBoolean("earned"+n));
    }
    private static boolean canStudy(ServerPlayer p,int n){
        return eligible(p) && permitted(p,gf(n)) && level(p,n)==0 && earned(p,n) && DStudy.readyToRead(p,n);
    }
    private static String title(int n){return "《"+name(gf(n))+"》";}
    private static void log(ServerPlayer p,int n,String what){
        System.out.println("[MCC] folio "+what+" "+p.getScoreboardName()+" "+gf(n));
    }
    static void qualify(ServerPlayer p,int n){
        if(earned(p,n)||!eligible(p)||!permitted(p,gf(n))||!DStudy.readyToRead(p,n))return;
        shelf(p).putBoolean("earned"+n,true);
        boolean ok=FolioQuests.sync(p,n);
        if(!ok)pending.computeIfAbsent(p,k->new BitSet(100)).set(n);
        log(p,n,"earned ftb="+ok);
        Mcc.sync(p);
        p.sendSystemMessage(Component.literal("§6试炼已成 "+title(n)+"  §e[打开任务领书]")
            .withStyle(s->s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/mcc manual "+n))));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof ServerPlayer p)replay(p);
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){
        if(e.getEntity() instanceof ServerPlayer p)replay(p);
    }
    private static void replay(ServerPlayer p){
        BitSet bits=new BitSet(100);
        for(int i=0;i<100;i++)if(earned(p,i))bits.set(i);
        if(!bits.isEmpty())pending.put(p,bits);
    }
    @SubscribeEvent public static void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p)||p.tickCount%20!=0||!eligible(p))return;
        // Reconcile occasional team changes while online, with a bounded retry queue.
        if(p.tickCount%1200==0)replay(p);
        BitSet bits=pending.get(p);
        if(bits==null)return;
        for(int n=bits.nextSetBit(0);n>=0;n=bits.nextSetBit(n+1))
            if(FolioQuests.sync(p,n))bits.clear(n);
        if(bits.isEmpty())pending.remove(p);
    }
    static void showQuest(ServerPlayer p,int n){
        var signal=new CompoundTag();
        signal.putInt("viewFolioQuest",n);
        PacketDistributor.sendToPlayer(p,new Bridge.State(signal));
    }
    private static ItemStack manual(ServerPlayer p,int n,int serial){
        var tag=new CompoundTag();
        tag.putInt("index",n);
        tag.putInt("serial",serial);
        tag.putUUID("reader",p.getUUID());
        var stack=new ItemStack(BOOK.get());
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(n+1));
        stack.set(DataComponents.ITEM_NAME,Component.literal("§6"+title(n)));
        stack.set(DataComponents.LORE,new ItemLore(List.of(
            Component.literal("§7授予 "+p.getScoreboardName()+"  ·  第 "+serial+" 印"),
            Component.literal("§e手持右键翻阅，末页研读并收录"),
            Component.literal("§7按 I 在藏经阁装备或重读"))));
        return stack;
    }
    private static int identify(ServerPlayer p,ItemStack stack){
        if(!stack.is(BOOK.get())||stack.isEmpty())return -1;
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        int n=tag.getInt("index");
        return tag.contains("index",3)&&n>=0&&n<100&&tag.hasUUID("reader")
            &&tag.getUUID("reader").equals(p.getUUID())&&tag.getInt("serial")>0
            &&tag.getInt("serial")==shelf(p).getInt("serial"+n)?n:-1;
    }
    private static boolean deliver(ServerPlayer p,int n){
        var d=shelf(p);
        int serial=d.getInt("serial"+n)+1;
        if(serial<1||p.getInventory().getFreeSlot()<0||!p.getInventory().add(manual(p,n,serial)))return false;
        d.putInt("serial"+n,serial);
        d.putLong("issued"+n,now(p));
        open.remove(p);
        p.containerMenu.broadcastChanges();
        Mcc.sync(p);
        log(p,n,"issued #"+serial);
        return true;
    }
    // Called by the FTB pre-claim event. A veto preserves the reward.
    static boolean claim(ServerPlayer p,int n){
        if(level(p,n)>0||shelf(p).getInt("serial"+n)>0)return true;
        if(!canStudy(p,n)){
            Mcc.tell(p,"队伍已达标，请先在生存模式完成个人试炼 "+title(n)+"。");
            return false;
        }
        if(!deliver(p,n)){
            Mcc.tell(p,"请腾出一格背包，再回来领取 "+title(n)+"。");
            return false;
        }
        Mcc.tell(p,"已领 "+title(n)+" · 手持右键翻阅，末页研读。");
        return true;
    }
    static String reissue(ServerPlayer p,int n){
        if(!canStudy(p,n))return level(p,n)>0?"已收录，直接重读即可":"请先完成个人试炼";
        var d=shelf(p);
        int serial=d.getInt("serial"+n);
        if(serial==0){
            var file=ServerQuestFile.getInstance().orElse(null);
            var reward=file==null?null:file.getReward(0x5900000000010000L+n);
            if(reward==null||!TeamData.get(p).isRewardClaimed(p.getUUID(),reward))
                return "请先在 FTB 任务中领取功法书";
        }
        for(int i=0;i<p.getInventory().getContainerSize();i++)
            if(identify(p,p.getInventory().getItem(i))==n)return "功法书就在物品栏，手持右键翻阅";
        if(identify(p,p.containerMenu.getCarried())==n)return "请先放下手中物品";
        if(serial>0&&now(p)-d.getLong("issued"+n)<200)return "请在上一册签发 10 秒后再补领";
        return deliver(p,n)?"已补领 "+title(n)+"，旧册失效":"请先腾出一格背包";
    }
    static boolean study(ServerPlayer p,int n){
        Open seen=open.remove(p);
        if(seen==null||n!=seen.number()||now(p)-seen.at()>24000||!canStudy(p,n)
                ||seen.serial()!=shelf(p).getInt("serial"+n)||identify(p,p.getItemInHand(seen.hand()))!=n){
            Mcc.tell(p,"请手持本人有效的功法书，右键重新翻阅。");
            return false;
        }
        p.getItemInHand(seen.hand()).shrink(1);
        Mcc.data(p).putInt(key(gf(n)),1);
        Training.learned(p,n);
        refresh(p);
        p.containerMenu.broadcastChanges();
        Mcc.sync(p);
        log(p,n,"studied");
        Mcc.tell(p,"已收录 "+title(n)+" · 入门。按 I 进入藏经阁，装备后开始实修。");
        return true;
    }
    private static final class Manual extends Item {
        Manual(){super(new Item.Properties().stacksTo(1));}
        @Override public InteractionResultHolder<ItemStack> use(Level world,Player who,InteractionHand hand){
            ItemStack stack=who.getItemInHand(hand);
            if(who instanceof ServerPlayer p){
                int n=identify(p,stack);
                if(n<0||!canStudy(p,n)){
                    Mcc.tell(p,"这册书已失效、已收录或不属于你。请按 I 查看个人进度。");
                    return InteractionResultHolder.fail(stack);
                }
                open.put(p,new Open(n,shelf(p).getInt("serial"+n),hand,now(p)));
                var signal=new CompoundTag();
                signal.putInt("openFolio",n);
                PacketDistributor.sendToPlayer(p,new Bridge.State(signal));
                log(p,n,"opened");
            }
            return InteractionResultHolder.sidedSuccess(stack,world.isClientSide());
        }
    }
}
