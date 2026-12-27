package dev.realm.frontier.actions;

import dev.realm.frontier.Frontier;
import dev.realm.frontier.magic.Magic;
import dev.realm.industry.RealmIndustry;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/** Observes Trail without changing input. Lab only: swing the actually crafted knife in air, then restore the hotbar. */
@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class ActionProof {
    private ActionProof() {}
    private static final AtomicInteger saved=new AtomicInteger();
    private static final boolean CUT=Boolean.getBoolean("realm.lab")&&!Boolean.getBoolean("realm.homestead");
    private static boolean armed,charged,finished;
    private static String world;
    private static HumanoidArm hand;
    private static int stage;
    private static int knife=-1,previous=-1,ticks;
    private static float attack;

    @SubscribeEvent public static void arm(ClientTickEvent.Post event){
        if((armed&&(!CUT||finished&&knife<0))||!Boolean.getBoolean("realm.smoke")
                ||(!CUT&&!Boolean.getBoolean("realm.homestead")))return;
        var mc=Minecraft.getInstance();var s=mc.getSingleplayerServer();
        if(s==null||mc.player==null||!s.isSingleplayer()||s.isPublished()||s.getPlayerCount()!=1
                ||!s.isSingleplayerOwner(mc.player.getGameProfile()))return;
        String name=s.getWorldData().getLevelName();
        if(!name.matches("Proof-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                ||!s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                    .endsWith(Path.of("smoke-game-dev4","saves",name)))return;
        if(!armed){
            world=name;armed=true;
            ActionClient.probe=ActionProof::seen;
        }
        if(CUT&&world.equals(name)){
            try{lab(mc,mc.player);}
            catch(RuntimeException|LinkageError ex){fail(ex);restore(mc.player);}
        }
    }
    private static void lab(Minecraft mc,LocalPlayer p){
        var inv=p.getInventory();
        if(knife<0){
            if(mc.screen!=null||p.containerMenu!=p.inventoryMenu||!p.isAlive()||p.isSpectator()
                ||p.isUsingItem()||p.swinging||mc.getCameraEntity()!=p)return;
            for(int i=0;i<9;i++)if(inv.getItem(i).is(RealmIndustry.FORGED_KNIFE.get())){
                previous=inv.selected;knife=i;inv.selected=knife;
                System.out.println("ACTIONS CUT equipped actual crafted knife in slot "+knife);
                return;
            }
            return;
        }
        ++ticks;
        if(p.isSpectator()||inv.selected!=knife||!p.getMainHandItem().is(RealmIndustry.FORGED_KNIFE.get()))
            throw new IllegalStateException("knife selection changed");
        // Wait for both halves of the vanilla equip transition. Swing only, no attack or use packet.
        if(ticks==8)p.swing(InteractionHand.MAIN_HAND);
        if(finished&&ticks>=18){restore(p);signal();}
        else if(ticks>=26)throw new IllegalStateException("no rendered cut");
    }
    private static void restore(LocalPlayer p){
        if(knife>=0&&p.getInventory().selected==knife)p.getInventory().selected=previous;
        knife=-1;
    }
    private static void seen(LocalPlayer player,HumanoidArm arm,int held,int release,float swing){
        if(finished||player!=Minecraft.getInstance().player)return;
        if(CUT){
            if(knife>=0&&ticks>=8&&held==0&&swing>=.26f&&swing<=.76f){stage=3;attack=swing;}
        }else if(!charged&&held>=8&&release<0)stage=1;
        else if(charged&&release>=1&&release<=5)stage=2;
        if(stage!=0)hand=arm;
    }
    private static void checkRig(Minecraft mc,LocalPlayer p,boolean slim){
        var which=hand==p.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        var stack=p.getItemInHand(which);
        if(!stack.is(CUT?RealmIndustry.FORGED_KNIFE.get():Magic.WAND.get()))throw new IllegalStateException("item switched");
        var pose=IClientItemExtensions.of(stack).getArmPose(p,which,stack);
        if(pose!=ActionArm.GESTURE.getValue())throw new IllegalStateException("arm pose not registered");
        var root=mc.getEntityModels().bakeLayer(slim?ModelLayers.PLAYER_SLIM:ModelLayers.PLAYER);
        var model=new PlayerModel<AbstractClientPlayer>(root,slim);
        model.attackTime=attack;
        if(hand==HumanoidArm.RIGHT)model.rightArmPose=ArmPose.ITEM;else model.leftArmPose=ArmPose.ITEM;
        model.setupAnim(p,0,0,p.tickCount,0,0);
        var arm=hand==HumanoidArm.RIGHT?model.rightArm:model.leftArm;
        float x=arm.xRot,y=arm.yRot,z=arm.zRot;
        if(hand==HumanoidArm.RIGHT)model.rightArmPose=pose;else model.leftArmPose=pose;
        model.setupAnim(p,0,0,p.tickCount,0,0);
        var sleeve=hand==HumanoidArm.RIGHT?model.rightSleeve:model.leftSleeve;
        float difference=Math.abs(arm.xRot-x)+Math.abs(arm.yRot-y)+Math.abs(arm.zRot-z);
        if(!Float.isFinite(difference)||difference<.2f||arm.xRot!=sleeve.xRot||arm.zRot!=sleeve.zRot)
            throw new IllegalStateException("arm or sleeve was not animated "+arm.xRot);
    }
    private static void signal(){
        if(saved.incrementAndGet()==2)
            System.out.println(CUT?"ACTIONS CUT PASS crafted knife air swing, wide and slim, hotbar restored"
                :"ACTIONS PASS first-person cast and release, wide and slim pose/sleeve checks");
    }
    private static void fail(Throwable ex){
        ActionClient.probe=null;finished=true;
        System.out.println((CUT?"ACTIONS CUT FAIL ":"ACTIONS FAIL ")+ex);ex.printStackTrace();
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
        if(stage==0||finished)return;
        int seen=stage;stage=0;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(mc.player==null||server==null||server.isPublished()||!world.equals(server.getWorldData().getLevelName())
                ||!mc.options.getCameraType().isFirstPerson()||mc.screen!=null)return;
        try{
            if(seen==1||seen==3){checkRig(mc,mc.player,false);checkRig(mc,mc.player,true);}
            if(seen==1)charged=true;
            else{
                ActionClient.probe=null;finished=true;
            }
            String file=seen==1?"actions-cast.png":seen==2?"actions-release.png":"actions-cut.png";
            Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),result->{
                if(result.getContents() instanceof TranslatableContents message&&message.getKey().equals("screenshot.success")){
                    System.out.println("ACTIONS captured "+file);
                    signal();
                }else System.out.println((CUT?"ACTIONS CUT FAIL ":"ACTIONS FAIL ")+"screenshot "+result);
            });
        }catch(RuntimeException|LinkageError e){
            fail(e);
            if(CUT)restore(mc.player);
        }
    }
}
