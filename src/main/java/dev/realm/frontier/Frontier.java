package dev.realm.frontier;

import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.steven.realmcore.RealmSavedData;
import com.steven.realmcore.domain.WorldCalendar;
import dev.realm.frontier.city.City;
import dev.realm.frontier.city.Domestic;
import dev.realm.frontier.city.NativeDistrict;
import dev.realm.frontier.magic.Magic;
import dev.realm.frontier.magic.Lineage;
import dev.realm.frontier.world.Banners;
import dev.realm.frontier.world.WorldLife;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.*;
import static net.minecraft.commands.Commands.literal;

@Mod(Frontier.ID)
public final class Frontier {
    public static final String ID="realmfrontier";
    public static final String[] TABS={"启程","自由镇","列国","悟道","工坊","王国","内政"};
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,ID);
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,ID);
    public static final DeferredHolder<MenuType<?>,MenuType<Panel>> MENU=MENUS.register("folio",()->new MenuType<>(Panel::new, FeatureFlags.DEFAULT_FLAGS));
    public static final DeferredItem<Item> FOLIO=ITEMS.register("folio",()->new Item(new Item.Properties().stacksTo(1)){
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            if(player instanceof ServerPlayer p)tab(p,0);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flags) {
            lines.add(Component.literal("对空右键 · 内政主线、建城、悟道与工坊"));
            lines.add(Component.literal("遗失后输入 /frontier 也能打开"));
        }
    });
    public static final DeferredBlock<MotorBlock> MOTOR=BLOCKS.register("resonance_motor",()->new MotorBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f,6f).requiresCorrectToolForDrops().sound(SoundType.COPPER)
            .noOcclusion().lightLevel(s->s.getValue(MotorBlock.ACTIVE)?10:0)));
    public static final DeferredItem<BlockItem> MOTOR_ITEM=ITEMS.registerSimpleBlockItem("resonance_motor",MOTOR);
    public static final DeferredItem<Item> CRYSTAL=ITEMS.register("memory_crystal",()->new Item(new Item.Properties().stacksTo(1)){
        @Override public boolean isFoil(ItemStack stack){return MotorBlock.rpm(stack)!=0;}
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flags) {
            int speed=MotorBlock.rpm(stack);
            lines.add(Component.literal(speed==0?"空白 · 手册 → 工坊 → 刻录":"定向施力 · "+speed+" RPM"));
            lines.add(Component.literal("插入谐振动力座，空手右击取回"));
        }
    });
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<MotorEntity>> MOTOR_ENTITY=ENTITIES.register(
        "resonance_motor",()->BlockEntityType.Builder.of(MotorEntity::new,MOTOR.get()).build(null));

    public Frontier(IEventBus bus){
        BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);MENUS.register(bus);
        dev.realm.frontier.boiler.ArcaneHeating.register(bus);
        dev.realm.frontier.fleet.EngineTelegraph.register(bus);
        dev.realm.frontier.fleet.CargoGate.register(bus);
        dev.realm.frontier.fleet.HelmPackets.register(bus);
        dev.realm.frontier.fleet.Fleet.register();
        City.register(bus);NativeDistrict.register();WorldLife.register(bus);Magic.register(bus);
        dev.realm.frontier.city.Factories.register();
        dev.realm.frontier.city.NativeStaff.register(bus);
        Lineage.register(bus);
        NeoForge.EVENT_BUS.addListener(Frontier::joined);
        NeoForge.EVENT_BUS.addListener(Frontier::commands);
        NeoForge.EVENT_BUS.addListener(Frontier::breakCheck);
        Campaign.register();
        Chronicle.register();
    }
    /** Sable stores assembled blocks in a remote plot. Check claims at the projected location. */
    public static boolean allowedOnShip(ServerPlayer p,BlockPos pos){
        var level=p.serverLevel();
        if(!level.hasChunkAt(pos))return false;
        var real=dev.ryanhcode.sable.Sable.HELPER.projectOutOfSubLevel(level,pos.getCenter());
        return real.distanceToSqr(dev.ryanhcode.sable.Sable.HELPER.projectOutOfSubLevel(level,p.position()))<=64
            &&allowed(p,BlockPos.containing(real));
    }
    public static boolean allowed(ServerPlayer p,BlockPos pos) {
        var level=p.serverLevel();
        if(p.isFakePlayer()||!p.mayBuild()||p.isSpectator()||!p.isAlive()||!level.hasChunkAt(pos)
           ||!level.getWorldBorder().isWithinBounds(pos)||!level.mayInteract(p,pos)||!City.mayModify(p,pos)) return false;
        var colony=IColonyManager.getInstance().getColonyByPosFromWorld(level,pos);
        return colony==null||(colony.getPermissions().hasPermission(p,Action.PLACE_BLOCKS)
            &&colony.getPermissions().hasPermission(p,Action.BREAK_BLOCKS));
    }
    private static void breakCheck(BlockEvent.BreakEvent e) {
        if (e.getLevel().getBlockEntity(e.getPos()) instanceof MotorEntity motor
                && (!(e.getPlayer() instanceof ServerPlayer p) || !motor.permitted(p))) e.setCanceled(true);
    }
    private static void commands(RegisterCommandsEvent e) {
        var root=literal("frontier").executes(c->{tab(c.getSource().getPlayerOrException(),0);return 1;});
        root.then(literal("domestic").executes(c->{NativeDistrict.open(c.getSource().getPlayerOrException());return 1;}));
        String[] links={"home","city","world","magic","works","realm"};
        for(int i=0;i<links.length;i++){
            final int id=i;
            root.then(literal(links[i]).executes(c->{tab(c.getSource().getPlayerOrException(),id);return 1;}));
        }
        e.getDispatcher().register(root);
    }
    private static void joined(PlayerEvent.PlayerLoggedInEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p)||p.isFakePlayer()||p.isSpectator())return;
        var root=p.getPersistentData();
        var keep=root.getCompound(Player.PERSISTED_NBT_TAG);
        if(!keep.getBoolean("FrontierFolio")){
            var item=new ItemStack(FOLIO.get());
            if(p.getInventory().contains(item)||p.getInventory().add(item)){
                keep.putBoolean("FrontierFolio",true);
                root.put(Player.PERSISTED_NBT_TAG,keep);
            }
            p.sendSystemMessage(Component.literal("§6列国纪元 · 薪火§r　领主手册 → 原生内政，查看补给营地和市政厅，委托原生建筑工人。手册遗失可输入 /frontier。"));
        }
    }
    public static void tab(ServerPlayer p,int n){
        switch(n){
            case 1 -> Panel.open(p,"自由镇 · 道路与居民",City::page);
            case 2 -> Panel.open(p,"列国 · 商路与军务",WorldLife::page);
            case 3 -> Panel.open(p,"悟道 · 性命与术式",Magic::page);
            case 4 -> Panel.open(p,"工坊 · 把术法变成动力",Workshop::page);
            case 5 -> Panel.open(p,"王国 · 首城与同伴",Campaign::realm);
            case 6 -> NativeDistrict.open(p);
            default -> Panel.open(p,"列国纪元   /   领主手册",Frontier::home);
        }
    }
    private static void home(ServerPlayer p,Panel ui){
        var d=new WorldCalendar(p.server.overworld().getGameTime()).snapshot();
        var member=RealmSavedData.get(p.server).membership(p.getUUID());
        ui.add(Items.BELL,"原生内政 · MineColonies","正式玩法。先安置市政厅和建筑工小屋，再进殖民地设定原点。划区后由原生建筑工人领取材料、施工。",NativeDistrict::open);
        ui.add(Items.CHEST,"王国与原生市政厅","领取补给营地，查看原生建城步骤和首城绑定。",x->tab(x,5));
        ui.add(Items.CLOCK,"第 "+d.year()+" 年 · "+"春夏秋冬".charAt(d.season()-1)+" "+d.dayOfSeason()+" 日 · 历法",
            FirstDay.home(p)+(member.isPresent()?"\n你已有王国。":""),Chronicle::open);
        dev.realm.frontier.fleet.PortRegistry.dispatch(p,ui);
        ui.add(Lineage.INK.get(),"星墨术库 · 领卷","第一卷魔法飞弹免费，持卷按住右键。用墨囊、青金石、铜锭制星墨，六国试炼解开更高阶的法术。",Lineage::open);
        ui.add(Items.COPPER_BLOCK,"工业 · 工厂与物流","看当地矿样、委托建厂、调度工人和跨厂包裹。",dev.realm.frontier.city.Factories::open);
        ui.add(Lineage.JADE.get(),"个人 · 行功与炼器","收录自己的术式，绑定行气或刻入武器。手持手册与成年镇民交谈，可以传功、演武、护镇。",Magic::openArts);
        ui.add(Items.AMETHYST_SHARD,"悟道与施法","木板＋木棍合成引气杖。选择自己的术式，提炼动力。",x->tab(x,3));
        ui.add(Items.COPPER_INGOT,"工坊与锻造","从水轮或刻录晶体取得转速。不雇人也能值守冲压机，造出自己的第一把刀。",x->tab(x,4));
        ui.add(Items.WRITABLE_BOOK,"行旅记录","查看背包见闻，翻到末尾对照自由镇、原生殖民地和独行三条路。",x->Panel.open(x,"行旅记录",Campaign::journey));
        ui.add(Items.OAK_SAPLING,"快速兼容 · 自由镇主线","独立的自由镇发展路线。可经营机器与港口，和原生殖民地分区、工人分别管理。",Domestic::open);
        ui.add(Items.BARREL,"文明 · 画路建镇","快速兼容模式。木桶立自由镇，白床和三块面包迎开拓者。请在原生殖民地外另选位置。",x->tab(x,1));
        ui.add(Items.COMPASS,"可选 · 列国与远征","保留商路、外交与军务。自由镇晋升无需跨国贸易或出征。",x->Panel.open(x,"外务 · 可选玩法",Frontier::abroad));
    }
    private static void abroad(ServerPlayer p,Panel ui){
        ui.add(Items.COMPASS,"列国与委托","查找据点、粮矿和商路，选择贸易、外交或战争。",x->tab(x,2));
        ui.add(Lineage.WAR_SEAL.get(),"远征 · 烽火六国","前往六国实地试炼，收集国印。招募军团，在边关亲自出战。",Banners::open);
        ui.add(Items.ARROW,"返回启程","回到领主手册。",x->tab(x,0));
    }
}
