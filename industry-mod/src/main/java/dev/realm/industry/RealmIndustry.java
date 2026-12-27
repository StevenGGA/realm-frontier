package dev.realm.industry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Standalone bridge: there is deliberately no realmcore compile dependency. */
@Mod(RealmIndustry.MOD_ID)
public final class RealmIndustry {
    public static final String MOD_ID = "realmindustry";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<PressMenu>> PRESS_MENU = MENUS.register(
        "stamping_press", () -> IMenuTypeExtension.create(PressMenu::new));

    public static final DeferredBlock<StampingPressBlock> STAMPING_PRESS = BLOCKS.register(
            "stamping_press", () -> new StampingPressBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(4.0f, 6.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()));

    public static final DeferredItem<Item> STAMPED_BLANK = ITEMS.registerSimpleItem("stamped_blank");
    public static final DeferredItem<Item> BLADE_BLANK = ITEMS.registerSimpleItem("blade_blank");
    public static final DeferredItem<net.minecraft.world.item.SwordItem> FORGED_KNIFE = ITEMS.register("forged_knife",
            () -> new net.minecraft.world.item.SwordItem(net.minecraft.world.item.Tiers.IRON,
                    new Item.Properties().attributes(net.minecraft.world.item.SwordItem.createAttributes(
                            net.minecraft.world.item.Tiers.IRON, 1, -2.0F))));
    public static final DeferredItem<StarterFactoryBlueprint> STARTER_FACTORY_BLUEPRINT = ITEMS.register(
            "starter_factory_blueprint", () -> new StarterFactoryBlueprint(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> STAMPING_PRESS_ITEM =
            ITEMS.registerSimpleBlockItem("stamping_press", STAMPING_PRESS);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StampingPressBlockEntity>> PRESS_ENTITY =
            BLOCK_ENTITIES.register("stamping_press", () -> BlockEntityType.Builder.of(
                    StampingPressBlockEntity::new, STAMPING_PRESS.get()).build(null));

    public RealmIndustry(IEventBus modBus) {
        dev.realm.industry.colony.ColonyRegistry.register(modBus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(IndustryCommands::register);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(RealmIndustry::populateCreativeTabs);
    }

    private static void populateCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(STAMPING_PRESS_ITEM.get());
            event.accept(dev.realm.industry.colony.ColonyRegistry.WORKSHOP_ITEM.get());
            event.accept(STARTER_FACTORY_BLUEPRINT.get());
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(STAMPED_BLANK.get());
            event.accept(BLADE_BLANK.get());
        }
        if (event.getTabKey() == CreativeModeTabs.COMBAT) event.accept(FORGED_KNIFE.get());
    }
}
