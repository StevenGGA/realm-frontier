package dev.realm.frontier.city;

import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.interfaces.IRSComponentBlock;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.HiringMode;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.sounds.ModSoundEvents;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;
import com.minecolonies.core.colony.buildings.views.AbstractBuildingView;
import com.minecolonies.core.colony.jobs.views.DefaultJobView;
import com.minecolonies.core.event.EventHandler;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import dev.realm.frontier.Frontier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.*;

/** One real MineColonies workplace per worker. Its footprint stops at the desk inside the colony. */
public final class NativeOffice {
    private NativeOffice() {}
    private static final ResourceLocation DESK=ResourceLocation.fromNamespaceAndPath(Frontier.ID,"factory_hut");
    private static final ResourceLocation JOB=ResourceLocation.fromNamespaceAndPath(Frontier.ID,"factory_operator");
    private static final ResourceKey<Registry<JobEntry>> JOBS=ResourceKey.createRegistryKey(
        ResourceLocation.fromNamespaceAndPath("minecolonies","jobs"));
    private static final ResourceKey<Registry<BuildingEntry>> BUILDINGS=ResourceKey.createRegistryKey(
        ResourceLocation.fromNamespaceAndPath("minecolonies","buildings"));
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(Frontier.ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(Frontier.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,Frontier.ID);
    static final DeferredBlock<Desk> BLOCK=BLOCKS.register(DESK.getPath(),Desk::new);
    private static final DeferredHolder<BlockEntityType<?>,BlockEntityType<Marker>> ENTITY=ENTITIES.register(
        DESK.getPath(),()->BlockEntityType.Builder.of(Marker::new,BLOCK.get()).build(null));
    private static JobEntry job;
    private static BuildingEntry building;
    static final BuildingEntry.ModuleProducer<WorkerBuildingModule,WorkerBuildingModuleView> SLOT =
        new BuildingEntry.ModuleProducer<>("realmfrontier_factory_work",
            ()->new WorkerBuildingModule(job,Skill.Strength,Skill.Stamina,true,b->1),()->WorkerBuildingModuleView::new);

    static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(DESK.getPath(),BLOCK);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(NativeOffice::types);
        bus.addListener(NativeOffice::sounds);
    }

    private static void sounds(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            var generic=ModSoundEvents.CITIZEN_SOUND_EVENTS.get("unemployed");
            if(generic!=null)ModSoundEvents.CITIZEN_SOUND_EVENTS.putIfAbsent(JOB.getPath(),generic);
        });
    }

    private static void types(RegisterEvent event) {
        if(event.getRegistryKey().equals(JOBS)){
            job=new JobEntry.Builder().setRegistryName(JOB).setJobProducer(NativeOperator::new)
                .setJobViewProducer(()->DefaultJobView::new).createJobEntry();
            event.register(JOBS,JOB,()->job);
        }
        if(event.getRegistryKey().equals(BUILDINGS)){
            building=new BuildingEntry.Builder().setRegistryName(DESK).setBuildingBlock(BLOCK.get())
                .setBuildingProducer(Post::new).setBuildingViewProducer(()->View::new)
                .addBuildingModuleProducer(SLOT).createBuildingEntry();
            event.register(BUILDINGS,DESK,()->building);
        }
    }

    public static final class Desk extends AbstractBlockHut<Desk> implements IRSComponentBlock {
        public Desk(){super();}
        @Override public String getHutName(){return DESK.getPath();}
        @Override public ResourceLocation getRegistryName(){return DESK;}
        @Override public BuildingEntry getBuildingEntry(){return building;}
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            if(ctx.getLevel() instanceof ServerLevel level){
                if(!(ctx.getPlayer() instanceof ServerPlayer p))return null;
                var target=ctx.getClickedPos();
                var colony=NativeStaff.authorized(p,target);
                if(colony==null || !Frontier.allowed(p,target)
                        || !colony.getPermissions().hasPermission(p,Action.PLACE_HUTS)) {
                    City.say(p,"请由殖民地领主在自己的领地内安放派驻工棚，需要建筑与工棚管理权。");
                    return null;
                }
                var clicked=ctx.replacingClickedOnBlock()?target:target.relative(ctx.getClickedFace().getOpposite());
                if(!level.hasChunkAt(clicked))return null;
                var other=IColonyManager.getInstance().getColonyByPosFromWorld(level,clicked);
                if(other!=null && other!=colony)return null;
                if(!EventHandler.onBlockHutPlaced(level,p,this,target))return null;
            }
            return super.getStateForPlacement(ctx);
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Marker(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type) {
            return type==ENTITY.get()?(world,pos,block,entity)->((Marker)entity).tick():null;
        }
        @Override public ItemInteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,
                                                        Player player,InteractionHand hand,BlockHitResult hit) {
            if(player instanceof ServerPlayer p)NativeStaff.open(p,pos);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if(player instanceof ServerPlayer p)NativeStaff.open(p,pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    public static final class Marker extends TileEntityColonyBuilding {
        public Marker(BlockPos pos,BlockState state){super(ENTITY.get(),pos,state);registryName=DESK;}
    }

    public static final class Post extends AbstractBuilding {
        public Post(IColony colony,BlockPos pos){super(colony,pos);}
        @Override public String getSchematicName(){return DESK.getPath();}
        @Override public int buildingRequiresCertainAmountOfItem(ItemStack item,
                java.util.List<com.minecolonies.api.crafting.ItemStorage> kept,boolean inventory,JobEntry job){
            if(!inventory&&NativeFreight.reserved(this)){
                // The courier asks for the number it may TAKE. Never return fresh millstone inputs.
                return NativeFreightCargo.is(item,net.minecraft.world.item.Items.GRAVEL)?item.getCount():0;
            }
            return super.buildingRequiresCertainAmountOfItem(item,kept,inventory,job);
        }
        @Override public int getMaxBuildingLevel(){return 1;}
        // Only the existing colony chunk is used. Expanding into the destination would invalidate Works.free.
        @Override public int getClaimRadius(int level){return 0;}
        @Override public void calculateCorners(){setCorners(getPosition(),getPosition());}
        @Override public void safeUpdateTEDataFromSchematic(){calculateCorners();}
        @Override public void asyncPrestigeRecalc(){getColony().getServerBuildingManager().clearPendingPrestigeCalc(this);}
    }

    public static final class View extends AbstractBuildingView {
        public View(IColonyView colony,BlockPos pos){super(colony,pos);}
    }

    static Post initialize(ServerLevel level,IColony colony,Marker desk) {
        var manager=colony.getServerBuildingManager();
        var existing=manager.getBuilding(desk.getBlockPos());
        if(existing!=null && !(existing instanceof Post))return null;
        desk.setColony(colony);
        var actual=existing==null ? manager.addNewBuilding(desk,level) : existing;
        if(!(actual instanceof Post post) || post.getColony()!=colony)return null;
        desk.setBuilding(post);
        post.getModule(SLOT).setHiringMode(HiringMode.MANUAL);
        if(post.getBuildingLevel()<1 || !post.isBuilt()){
            post.setBuildingLevel(1);
            post.onUpgradeComplete(null,1);
        }
        post.markDirty();
        return post;
    }
}
