package mcc.live;
import net.minecraft.client.*;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import net.minecraft.network.chat.Component;

public final class Keys {
    static KeyMapping key(String label,int k){return new KeyMapping("key.mcc."+label,KeyConflictContext.IN_GAME,InputConstants.Type.KEYSYM,k,"key.categories.mcc");}
    static final KeyMapping menu=key("menu",GLFW.GLFW_KEY_I),main=key("first",GLFW.GLFW_KEY_U),second=key("second",GLFW.GLFW_KEY_M);
    static final KeyMapping lens=key("lens",GLFW.GLFW_KEY_F7);
    static final KeyMapping[] buttons={main,second};
    static final boolean[] held=new boolean[2];
    static final int[] charge=new int[2];
    static CompoundTag last;
    static int wait=0;
    static void setup(IEventBus modBus){
        modBus.addListener((RegisterKeyMappingsEvent e)->{e.register(menu);e.register(main);e.register(second);e.register(lens);});
        NeoForge.EVENT_BUS.register(Keys.class);
        NeoForge.EVENT_BUS.register(BladeShow.class);
        NeoForge.EVENT_BUS.register(WorkshopGuide.class);
        NeoForge.EVENT_BUS.register(BladeBody.class);
    }
    public static void receive(CompoundTag n){
        if(n.contains("dominion",10)){
            if(Minecraft.getInstance().screen instanceof DominionScreen page)page.update(n.getCompound("dominion"));
            return;
        }
        if(n.contains("editToken",8)){
            Minecraft mc=Minecraft.getInstance();
            if(mc.player!=null&&mc.player.isAlive()&&mc.getConnection()!=null)
                mc.setScreen(new CodexScreen(n));
            return;
        }
        if(n.contains("openFolio",3)){
            int i=n.getInt("openFolio");
            if(i>=0&&i<100)Minecraft.getInstance().setScreen(new FolioScreen(null,i,false));
            return;
        }
        if(n.contains("viewFolioQuest",3)){FolioClient.quest(n.getInt("viewFolioQuest"));return;}
        last=n;
        if(Minecraft.getInstance().screen instanceof CodexScreen page)page.update(n.copy());
    }
    @SubscribeEvent public static void exit(ClientPlayerNetworkEvent.LoggingOut e){last=null;wait=0;held[0]=held[1]=false;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.getConnection()==null||!mc.player.isAlive())return;
        while(lens.consumeClick())BladeDirector.toggle(mc);
        if(last==null){if(++wait%60==0)mc.getConnection().sendCommand("mcc sync");return;}
        if(mc.screen==null&&mc.getOverlay()==null&&(menu.consumeClick()||last.getString("start").isEmpty()&&++wait>15)){
            wait=0;mc.setScreen(new CodexScreen(last.copy()));
            if(!last.getString("start").isEmpty())mc.getConnection().sendCommand("mcc sheet");
        }
        for(int i=0;i<2;i++){
            boolean tapped=false;
            while(buttons[i].consumeClick())tapped=true;
            boolean now=mc.screen==null&&(buttons[i].isDown()||tapped);
            if(held[i]!=now){
                held[i]=now;charge[i]=0;
                mc.getConnection().sendCommand("mcc "+(now?"press ":"release ")+(i+1));
            }
            if(now&&last.getString("skill"+(i+1)).equals("mcc:ult_01")){
                int t=++charge[i];
                int end=last.getString("origin").equals("mcc:origin_04")?25:22;
                mc.player.displayClientMessage(Component.literal(t<16?"§f蓄势  "+"◆".repeat(t/2):t<=end?"§e◆  天地一线   松开  ◆":"§7满蓄 · 一线"),true);
            }
        }
    }
}
