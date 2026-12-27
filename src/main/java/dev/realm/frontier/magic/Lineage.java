package dev.realm.frontier.magic;

import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import dev.realm.frontier.city.Apprentices;
import dev.realm.frontier.world.Banners;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

/** The folio controls access to the archive. A finished scroll is an ordinary Iron's scroll. */
public final class Lineage {
    private Lineage(){}
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(Frontier.ID);
    public static final DeferredItem<Item> INK=ITEMS.registerSimpleItem("star_ink");
    public static final DeferredItem<Item> JADE=ITEMS.register("lineage_jade",()->new Guide(false));
    public static final DeferredItem<Item> WAR_SEAL=ITEMS.register("war_seal",()->new Guide(true));
    private static final class Guide extends Item {
        private final boolean war;
        Guide(boolean war){ super(new Properties().stacksTo(1));this.war=war; }
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            if(player instanceof ServerPlayer p) { if(war)Banners.open(p);else open(p); }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
    }
    public static void register(IEventBus bus){ITEMS.register(bus);ForceArt.register(bus);Apprentices.register();}
    public record Pattern(String code,String title) {}
    public static Pattern selected(ServerPlayer p){
        Practice book=Practice.of(p);
        if(book.selected()<=0 || !book.knows(book.active()))return null;
        return new Pattern(book.active().encode(),book.title(book.selected()));
    }
    public static boolean valid(String code){return Weave.decode(code).filter(w->w.load()>0).isPresent();}
    /** Re-evaluate the taught field against a live target. The apprentice does not copy the master's stats. */
    public static Vec3 impulse(String code, Vec3 towards, Vec3 velocity, int rank, int beat) {
        Weave w=Weave.decode(code).orElse(Weave.EMPTY);
        if(w.load()==0)return Vec3.ZERO;
        Vec3 forward=towards.normalize();
        Vec3 right=forward.cross(new Vec3(0,1,0)).normalize();
        if(right.lengthSqr()<.01)right=new Vec3(1,0,0);
        Vec3 up=right.cross(forward).normalize();
        var v=new Weave.V(velocity.dot(right),velocity.dot(up),velocity.dot(forward));
        Weave.V step=Weave.V.ZERO;
        for(int i=0;i<3;i++)
            step=w.force(new Weave.V(0,.45,1.2),v,step,beat+i,rank,rank);
        return right.scale(step.x()).add(up.scale(step.y())).add(forward.scale(step.z())).scale(1.7);
    }
    record Scroll(String id,String name,int seals,int ink,String lore){}
    static final Scroll[] ARCHIVE={
        new Scroll("magic_missile","魔法飞弹",0,1,"向准星发射一串飞弹。第一卷免费。"),
        new Scroll("gust","呼啸之风",0,1,"把迎面的敌人推向石壁。"),
        new Scroll("shield","护盾术",0,1,"在前方立起能挡箭的屏障。"),
        new Scroll("shockwave","震荡波",1,1,"受围时荡开身边的敌人。"),
        new Scroll("lightning_lance","雷鸣长枪",2,2,"凝成一支雷枪掷向远处。"),
        new Scroll("echoing_strikes","回响打击",3,2,"让打击留下第二道回响。"),
        new Scroll("chain_lightning","连锁闪电",4,2,"让雷电跃向聚拢的敌群。"),
        new Scroll("gravity_fissure","引力分裂",5,3,"移动的引力场沿路聚拢目标。"),
        new Scroll("black_hole","黑洞",6,4,"定点牵引并挤压附近生物。远离村民和同伴施放。")
    };
    private static final int FIRST_ICON=1101;
    private static final ResourceLocation[] SPELL_ART=java.util.Arrays.stream(ARCHIVE)
            .map(s->ResourceLocation.fromNamespaceAndPath("irons_spellbooks","textures/gui/spell_icons/"+s.id+".png"))
            .toArray(ResourceLocation[]::new);
    public static ResourceLocation icon(ItemStack stack){
        var data=stack.get(DataComponents.CUSTOM_MODEL_DATA);
        int index=data==null?-1:data.value()-FIRST_ICON;
        return index>=0 && index<SPELL_ART.length ? SPELL_ART[index]:null;
    }
    static ItemStack scroll(Scroll entry) {
        ResourceLocation id=ResourceLocation.fromNamespaceAndPath("irons_spellbooks",entry.id);
        var spell=SpellRegistry.getSpell(id);
        if(spell==null||!spell.isEnabled()||!id.equals(spell.getSpellResource()))return ItemStack.EMPTY;
        var item=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("irons_spellbooks","scroll"));
        ItemStack stack=new ItemStack(item);
        if(stack.isEmpty())return ItemStack.EMPTY;
        ISpellContainer.createScrollContainer(spell,1,stack);
        var container=ISpellContainer.get(stack);
        return container!=null && container.getActiveSpellCount()==1 && container.getSpellAtIndex(0).getSpell()==spell?stack:ItemStack.EMPTY;
    }
    private static final String GIFT="FrontierFirstMissile";
    private static CompoundTag keep(ServerPlayer p){return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);}
    private static int price(ServerPlayer p,Scroll s){return s==ARCHIVE[0]&&!keep(p).getBoolean(GIFT)?0:s.ink;}
    static void obtain(ServerPlayer p,Scroll s,int offered){
        if(!p.isAlive()||p.isFakePlayer()||p.isSpectator())return;
        if(price(p,s)!=offered||Banners.seals(p)<s.seals){Magic.tell(p,"卷价或印记已变，请重新选择");return;}
        int count=0;
        var inv=p.getInventory();
        for(var stack:inv.items)if(stack.is(INK.get()))count+=stack.getCount();
        if(count<offered){ Magic.tell(p,"星墨不足 · 墨囊、青金石和铜锭各一合成 3 份");return;}
        int slot=inv.getFreeSlot();
        if(slot<0){Magic.tell(p,"请在背包留一空位，未扣星墨");return;}
        var result=scroll(s);
        if(result.isEmpty()){Magic.tell(p,"该卷在本世界未启用，未扣星墨");return;}
        int due=offered;
        for(var stack:inv.items)if(due>0&&stack.is(INK.get())){
            int n=Math.min(due,stack.getCount()); stack.shrink(n);due-=n;
        }
        if(offered==0){
            var keep=keep(p);keep.putBoolean(GIFT,true);p.getPersistentData().put(Player.PERSISTED_NBT_TAG,keep);
        }
        inv.setItem(slot,result);inv.setChanged();p.inventoryMenu.broadcastChanges();
        ForceArt.burst(p.serverLevel(),p.position().add(0,1,0),p.getLookAngle(),true);
        p.sendSystemMessage(Component.literal("§6得卷 · "+s.name+"§r　"+(s.id.equals("black_hole")
            ?"朝空旷处单击右键，等约 5 秒读条结束，期间别切换物品。"
            :"拿在手上朝空旷处右键施放，持续施法时按住。卷轴用完即消耗。")));
    }
    public static void open(ServerPlayer p){
        Panel.open(p,"星墨术库 · 六国遗法",(u,ui)->{
            int seals=Banners.seals(u);
            var selected=selected(u);
            ui.add(JADE.get(),"传功 · "+(selected==null?"未选术式":selected.title()),
                "先在悟道页收录并选用术式。持手册右击自己镇里的成年村民，亲传一招。\n出师后，弟子会在镇内迎敌，并能助阵远征。\n当前师门助力 "+Apprentices.schoolPower(u)+" / 12",Apprentices::roster);
            ui.add(WAR_SEAL.get(),"六国历练 · "+seals+" / 6 印","前往六国完成试炼，逐步解开藏卷。可独行。",Banners::open);
            ui.info(INK.get(),"星墨 · 墨囊＋青金石＋铜锭","各一份，无序合成 3 星墨。点下方解锁的卷名可兑换铁魔法的真实卷轴。\n传功玉简用纸、紫水晶碎片、铜锭合成，可随身开启本页。");
            int icon=FIRST_ICON;
            for(var s:ARCHIVE){
                int cost=price(u,s);
                String line=s.lore+"\n单次卷轴 · 右键使用，施法由铁魔法处理。";
                if(seals<s.seals)ui.info(Items.GRAY_DYE,s.name+" · 需 "+s.seals+" 印",line);
                else ui.add(Items.ENCHANTED_BOOK,s.name+(cost==0?" · 领首卷":" · "+cost+" 星墨"),line,x->obtain(x,s,cost));
                ui.icon(ui.size()-1).set(DataComponents.CUSTOM_MODEL_DATA,new CustomModelData(icon++));
            }
            ui.add(Magic.WAND.get(),"自己练一门功法","已悟的术式可以用于行功和炼器。",Magic::openArts);
        });
    }
}
