package dev.realm.industry.colony;

import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;
import com.minecolonies.core.colony.jobs.views.DefaultJobView;
import dev.realm.industry.RealmIndustry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import com.minecolonies.api.sounds.ModSoundEvents;
import java.util.Objects;
import net.neoforged.neoforge.registries.*;

/** Uses MineColonies' public job/building registries and normal worker assignment module. */
public final class ColonyRegistry {
    public static final ResourceLocation WORKSHOP_ID = id("operator_hut");
    public static final ResourceLocation OPERATOR_ID = id("press_operator");
    private static final ResourceKey<Registry<JobEntry>> JOBS = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath("minecolonies", "jobs"));
    private static final ResourceKey<Registry<BuildingEntry>> BUILDINGS = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath("minecolonies", "buildings"));
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(RealmIndustry.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RealmIndustry.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, RealmIndustry.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, RealmIndustry.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<OperatorHutMenu>> OPERATOR_MENU = MENUS.register(
            "operator_hut", () -> IMenuTypeExtension.create((id, inventory, buffer) -> new OperatorHutMenu(id, inventory, buffer.readBlockPos())));
    public static final DeferredBlock<OperatorHutBlock> WORKSHOP_HUT = BLOCKS.register("operator_hut", OperatorHutBlock::new);
    public static final DeferredItem<BlockItem> WORKSHOP_ITEM = ITEMS.registerSimpleBlockItem("operator_hut", WORKSHOP_HUT);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OperatorHutBlockEntity>> WORKSHOP_ENTITY = ENTITIES.register(
            "operator_hut", () -> BlockEntityType.Builder.of(OperatorHutBlockEntity::new, WORKSHOP_HUT.get()).build(null));
    public static JobEntry OPERATOR_JOB;
    public static BuildingEntry WORKSHOP_BUILDING;
    public static final BuildingEntry.ModuleProducer<WorkerBuildingModule, WorkerBuildingModuleView> OPERATOR_WORK =
            new BuildingEntry.ModuleProducer<>("operator_work",
                    () -> new WorkerBuildingModule(OPERATOR_JOB, Skill.Strength, Skill.Stamina, true, b -> 1),
                    () -> WorkerBuildingModuleView::new);

    private ColonyRegistry() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(ColonyRegistry::registerColonyTypes);
        bus.addListener(ColonyRegistry::commonSetup);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // SoundUtils indexes this public map by job path with no fallback. Reuse registered generic citizen voices.
            var voices = Objects.requireNonNull(ModSoundEvents.CITIZEN_SOUND_EVENTS.get("unemployed"),
                    "MineColonies generic citizen voice set is missing");
            ModSoundEvents.CITIZEN_SOUND_EVENTS.putIfAbsent(OPERATOR_ID.getPath(), voices);
        });
    }

    private static void registerColonyTypes(RegisterEvent event) {
        if (event.getRegistryKey().equals(JOBS)) {
            OPERATOR_JOB = new JobEntry.Builder().setRegistryName(OPERATOR_ID)
                    .setJobProducer(PressOperatorJob::new).setJobViewProducer(() -> DefaultJobView::new).createJobEntry();
            event.register(JOBS, OPERATOR_ID, () -> OPERATOR_JOB);
        }
        if (event.getRegistryKey().equals(BUILDINGS)) {
            WORKSHOP_BUILDING = new BuildingEntry.Builder().setRegistryName(WORKSHOP_ID)
                    .setBuildingBlock(WORKSHOP_HUT.get()).setBuildingProducer(OperatorWorkshop::new)
                    .setBuildingViewProducer(() -> OperatorWorkshopView::new)
                    .addBuildingModuleProducer(OPERATOR_WORK).createBuildingEntry();
            event.register(BUILDINGS, WORKSHOP_ID, () -> WORKSHOP_BUILDING);
        }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(RealmIndustry.MOD_ID, path); }
}
