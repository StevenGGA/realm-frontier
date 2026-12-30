package mcc.live;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import io.netty.buffer.ByteBuf;
import static mcc.live.Mcc.*;
import java.util.Locale;

@Mod("mcc")
public final class Bridge {
    public record State(CompoundTag value) implements CustomPacketPayload {
        static final Type<State> KEY=new Type<>(ResourceLocation.fromNamespaceAndPath("mcc","state"));
        static final StreamCodec<ByteBuf,State> CODEC=ByteBufCodecs.COMPOUND_TAG.map(State::new,State::value);
        public Type<State> type(){return KEY;}
    }
    public Bridge(IEventBus modBus){
        modBus.addListener(Bridge::packets);
        ExpeditionLoot.register(modBus);
        Folios.register(modBus);
        FolioQuests.init();
        for(Class<?> type:new Class<?>[]{Bridge.class,Growth.class,Town.class,Dominion.class,Kits.class,Gear.class,Practice.class,Arts.class,Fates.class,Expedition.class})
            NeoForge.EVENT_BUS.register(type);
        Mcc.send=p->{
            if(p.connection==null)return;
            var view=data(p).copy();
            if(ready(p)&&p.isAlive())ArtBuild.describe(p,view,false);
            PacketDistributor.sendToPlayer(p,new State(view));
        };
        if(FMLEnvironment.dist==Dist.CLIENT)Keys.setup(modBus);
        System.out.println("[MCC] gameplay bridge live");
    }
    private static void packets(RegisterPayloadHandlersEvent e){
        e.registrar("1").playToClient(BladeSignals.Cue.ID,BladeSignals.Cue.CODEC,(m,ctx)->ctx.enqueueWork(()->BladeShow.receive(m.tag())));
        e.registrar("1").playToClient(State.KEY,State.CODEC,(m,ctx)->ctx.enqueueWork(()->Keys.receive(m.value())));
    }
    @SubscribeEvent public static void clone(PlayerEvent.Clone e){
        if(e.getOriginal() instanceof ServerPlayer prev&&e.getEntity() instanceof ServerPlayer next)
            next.getPersistentData().put("mcc_v1",data(prev).copy());
    }
    @SubscribeEvent public static void onJoin(PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof ServerPlayer p){
            if(ready(p))Mastery.refresh(p);
            sync(p);System.out.println("[MCC] login "+p.getScoreboardName()+" origin="+origin(p));
        }
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){
        if(e.getEntity() instanceof ServerPlayer p){if(ready(p))Mastery.refresh(p);sync(p);}
    }
    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent e){if(e.getEntity() instanceof ServerPlayer p)sync(p);}
    @SubscribeEvent public static void cmds(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("mcc")
            .executes(c->run(c.getSource().getPlayerOrException(),"status"))
            .then(Commands.argument("action",StringArgumentType.greedyString())
            .executes(c->run(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"action")))));
    }
    static String id(String name,int i){return "mcc:"+name+"_"+String.format(Locale.ROOT,"%02d",i);}
    static int num(String[] args,int index,int min,int max){
        if(args.length<=index||!args[index].matches("[0-9]{1,2}"))throw new NumberFormatException();
        int n=Integer.parseInt(args[index]);if(n<min||n>max)throw new NumberFormatException();return n;
    }
    private static void sheet(ServerPlayer p,String notice){
        var view=data(p).copy();
        view.put("sheet",CharacterSheet.read(p));
        view.putString("sheetNote",notice);
        PacketDistributor.sendToPlayer(p,new State(view));
    }
    private static int run(ServerPlayer p,String input){
        var args=input.trim().split("\\s+");
        var d=data(p);
        if(!p.isAlive()||p.isSpectator()||args.length==0)return 0;
        if(input.equals("sync")){sync(p);return 1;}
        try{
            if(!ready(p)){
                if(!args[0].equals("choose")){tell(p,"请先在人物页选择出身与命格");sync(p);return 0;}
                int a=num(args,1,1,7), b=num(args,2,1,10);
                d.putString("start",id("start",a));d.putString("origin",id("origin",b));
                d.putInt("version",1);
                System.out.println("[MCC] selected "+p.getScoreboardName()+" "+a+" "+b);
                Kits.issue(p);Growth.stats(p);
                tell(p,"§e按人物页快捷键查修习与领悟条件。§f 打开行囊，将起装取到物品栏。");
                sync(p);return 1;
            }
            if (Reselection.handle(p, args)) return 1;
            switch(args[0]){
                case "realm" -> {return Dominion.command(p,args);}
                case "sheet" -> {sheet(p,"");return 1;}
                case "study" -> {return Folios.study(p,num(args,1,0,99))?1:0;}
                case "manual" -> {Folios.showQuest(p,num(args,1,0,99));return 1;}
                case "reissue" -> {sheet(p,Folios.reissue(p,num(args,1,0,99)));return 1;}
                case "choose" -> tell(p,"出身与命格已经确定。");
                case "bag" -> Kits.issue(p);
                case "town" -> Town.status(p);
                case "gear" -> {Gear.status(p);Expedition.status(p);}
                case "sets" -> Expedition.status(p);
                case "practice" -> Practice.status(p);
                case "arts" -> Arts.status(p);
                case "bd" -> ArtBuild.describe(p,null,true);
                case "origin" -> Fates.status(p);
                case "book","ult","legacy" -> {
                    boolean book=args[0].equals("book"), legacy=args[0].equals("legacy");
                    int n=num(args,1,book?0:1,book?99:12),slot=args.length<3?1:num(args,2,1,2);
                    if(slot==2&&!origin(p).equals(legacy?"mcc:origin_08":"mcc:origin_09"))return 0;
                    if(book){Practice.equip(p,id("gf",n),slot);Mastery.refresh(p);}
                    else if(legacy)Practice.equip(p,id("legacy",n),slot);
                    else Arts.equip(p,id("ult",n),slot);
                    String field=(book?"book":legacy?"legacy":"skill")+slot;
                    boolean ok=d.getString(field).equals(id(book?"gf":legacy?"legacy":"ult",n));
                    if(book&&ok)System.out.println("[MCC] folio equipped "+p.getScoreboardName()+" "+d.getString(field)+" slot="+slot);
                    sheet(p,ok?"已装备至第 "+slot+" 槽":!book&&!legacy&&Arts.busy(p)?"脱战 10 秒后可以换招":
                            book?"未能装备，请检查同源功法与槽位":"当前无法装备此项");
                    return 1;
                }
                case "press","release" -> {
                    int slot=num(args,1,1,2);
                    if(slot==2&&!origin(p).equals("mcc:origin_09"))return 0;
                    String skill=d.getString("skill"+slot);
                    if(!skill.startsWith("mcc:ult_")||!d.getBoolean(skill.substring(4))){
                        if(args[0].equals("press"))tell(p,"尚未装备奥义。在人物页查看领悟条件。");
                        return 0;
                    }
                    Arts.input(p,slot,args[0].equals("press"));
                }
                default -> tell(p,"性 "+d.getInt("xing")+"   命 "+d.getInt("ming")+"   修为 "+rank(p)+"   /mcc town · gear · practice · arts · bd · origin");
            }
            sync(p);return 1;
        }catch(NumberFormatException bad){tell(p,"请从人物页选择有效编号。");return 0;}
    }
}
