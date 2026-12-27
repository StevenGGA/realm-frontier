package dev.realm.frontier.city;

import com.minecolonies.core.client.model.*;
import com.mojang.logging.LogUtils;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

/** Client-only dress for stamped free-town members. No MineColonies entities are constructed. */
@EventBusSubscriber(modid=Frontier.ID,value=Dist.CLIENT)
public final class ResidentLookClient {
    private ResidentLookClient(){}
    private static final Map<UUID,ResidentLook.Look> MEMBERS=new HashMap<>();
    private static final Map<Cut,Townsfolk> MODELS=new HashMap<>();
    private static final Map<ResourceLocation,Boolean> AVAILABLE=new HashMap<>();
    private static final String[] STYLES={"medieval","nordic","eastasian","hellenic","default","medieval"};
    private static final String[] ROLES={"settler","builder","farmer","forester","baker","crafter","child"};
    private record Cut(int role,boolean female){
        LayerDefinition mesh(){
            return switch(role){
                case 1->female?FemaleBuilderModel.createMesh():MaleBuilderModel.createMesh();
                case 2->female?FemaleFarmerModel.createMesh():MaleFarmerModel.createMesh();
                case 3->female?FemaleForesterModel.createMesh():MaleForesterModel.createMesh();
                case 4->female?FemaleBakerModel.createMesh():MaleBakerModel.createMesh();
                case 5->female?FemaleCrafterModel.createMesh():MaleCrafterModel.createMesh();
                case 6->female?FemaleChildModel.createMesh():MaleChildModel.createMesh();
                default->female?FemaleSettlerModel.createMesh():MaleSettlerModel.createMesh();
            };
        }
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event){
        ResidentLook.receive=look->MEMBERS.put(look.uuid(),look);
        MODELS.clear();AVAILABLE.clear();
        for(int role=0;role<ROLES.length;role++)for(boolean female:new boolean[]{false,true}){
            Cut cut=new Cut(role,female);
            try{
                MODELS.put(cut,new Townsfolk(event.getContext(),cut));
            }catch(LinkageError|RuntimeException incompatible){
                // A changed upstream mesh must leave the original villager renderer available.
                LogUtils.getLogger().warn("Free-town costume unavailable: {}",cut,incompatible);
            }
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){MEMBERS.clear();}
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){
        if(!event.getLevel().isClientSide||!(event.getEntity() instanceof Villager v))return;
        var member=MEMBERS.get(v.getUUID());
        if(member!=null&&member.entityId()==v.getId())MEMBERS.remove(v.getUUID());
    }

    private static boolean available(ResourceLocation texture){
        return AVAILABLE.computeIfAbsent(texture,id->Minecraft.getInstance().getResourceManager().getResource(id).isPresent());
    }
    private static ResourceLocation texture(Cut cut,String style,int seed){
        int version=cut.role==0||cut.role==6?1+Math.floorMod(seed>>>4,3):1;
        char tone="abdw".charAt((seed>>>1)&3);
        String file=ROLES[cut.role]+(cut.female?"female":"male")+version+"_"+tone+".png";
        return ResourceLocation.fromNamespaceAndPath("minecolonies","textures/entity/citizen/"+style+"/"+file);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void draw(RenderLivingEvent.Pre<?,?> event){
        // The replacement is a MobRenderer, not a VillagerRenderer, so its own Pre event exits here.
        if(!(event.getEntity() instanceof Villager v)||!(event.getRenderer() instanceof VillagerRenderer))return;
        var member=MEMBERS.get(v.getUUID());
        if(member==null||member.entityId()!=v.getId())return;
        int style=member.uniform()>>>3,role=member.uniform()&7;
        if(style>=STYLES.length||role>4)return;
        int seed=v.getUUID().hashCode();
        if(v.isBaby())role=6;
        else if(role==1&&(seed&8)!=0)role=5;
        Cut cut=new Cut(role,(seed&1)!=0);
        var renderer=MODELS.get(cut);
        if(renderer==null)return;
        var skin=texture(cut,STYLES[style],seed);
        if(!available(skin))skin=texture(cut,"default",seed);
        if(!available(skin))return;
        float partial=event.getPartialTick();
        renderer.skin=skin;
        renderer.render(v,Mth.rotLerp(partial,v.yRotO,v.getYRot()),partial,event.getPoseStack(),
            event.getMultiBufferSource(),event.getPackedLight());
        event.setCanceled(true);
    }

    // CitizenModel.setupAnim casts its argument to AbstractEntityCitizen. Bake the same mesh
    // into a vanilla humanoid instead, keeping its child parts, UVs, gait, sleep and head tracking.
    private static final class Townsfolk extends MobRenderer<Villager,HumanoidModel<Villager>> {
        private ResourceLocation skin;
        Townsfolk(EntityRendererProvider.Context ctx,Cut cut){
            super(ctx,new HumanoidModel<>(cut.mesh().bakeRoot()),.5f);
            model.hat.visible=false;
            addLayer(new ItemInHandLayer<>(this,ctx.getItemInHandRenderer()));
        }
        @Override public ResourceLocation getTextureLocation(Villager entity){return skin;}
    }
}
