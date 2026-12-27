package dev.realm.frontier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ItemLike;

/** Sync read-only page entries through the standard menu, never client-supplied items or instructions. */
public final class Panel extends AbstractContainerMenu {
    public static final int MAX = 45;
    private final SimpleContainer icons = new SimpleContainer(MAX);
    private final List<Consumer<ServerPlayer>> actions = new ArrayList<>();
    private final DataSlot layout = DataSlot.standalone();
    private BiConsumer<ServerPlayer,Panel> builder;
    private int lastClick = -1;

    public Panel(int id, Inventory inventory) {
        super(Frontier.MENU.get(), id);
        for (int i=0; i<MAX; i++) addSlot(new Slot(icons, i, -1000,-1000){
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean mayPlace(ItemStack item) { return false; }
        });
        addDataSlot(layout);
    }
    public static void open(ServerPlayer p, String title, BiConsumer<ServerPlayer,Panel> build) {
        if (p.isSpectator() || !p.isAlive() || p.isFakePlayer()) return;
        p.openMenu(new SimpleMenuProvider((id, inventory, player) -> {
            Panel result = new Panel(id,inventory);
            result.builder = build;
            result.populate(p);
            return result;
        }, Component.literal(title)));
    }
    private void populate(ServerPlayer p) {
        actions.clear();
        icons.clearContent();
        layout.set(0);
        builder.accept(p,this);
    }
    public void grid(int columns,int count) {
        if (columns < 1 || columns > 9 || count > MAX || count < 1) throw new IllegalArgumentException();
        layout.set(columns*100+count);
    }
    public int columns() { return layout.get()/100; }
    public int gridSize() { return layout.get()%100; }
    public void info(ItemLike icon,String title,String description) { add(icon,title,description,null); }
    public void add(ItemLike icon,String title,String description,Consumer<ServerPlayer> action) {
        if (actions.size()>=MAX) throw new IllegalStateException("Panel overflow: "+title);
        ItemStack item = new ItemStack(icon);
        if (item.isEmpty()) item = new ItemStack(net.minecraft.world.item.Items.PAPER);
        item.set(DataComponents.CUSTOM_NAME,Component.literal(title));
        item.set(DataComponents.LORE,new ItemLore(description.lines().limit(32).<Component>map(Component::literal).toList()));
        // Some default stacks (e.g. enchanted books) already have a glint override.
        // Normalize both branches before the screen uses this component as the read-only marker.
        if (action==null) item.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,false);
        else item.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        icons.setItem(actions.size(),item);
        actions.add(action);
    }
    public ItemStack icon(int i) { return icons.getItem(i); }
    public int size() {
        for (int i=MAX-1;i>=0;i--) if(!icon(i).isEmpty()) return i+1;
        return 0;
    }
    @Override public boolean clickMenuButton(Player actor,int index) {
        if (!(actor instanceof ServerPlayer p) || p.containerMenu!=this || !stillValid(p) || p.isFakePlayer()
            || builder==null || lastClick==p.tickCount) return false;
        lastClick=p.tickCount;
        if (index>=MAX && index<MAX+Frontier.TABS.length) {
            Frontier.tab(p,index-MAX);
            return true;
        }
        if (index==MAX+Frontier.TABS.length) { populate(p);return true; }
        if(index<0||index>=actions.size()) return false;
        var action=actions.get(index);
        if(action==null) return false;
        action.accept(p);
        if(p.containerMenu==this) {
            populate(p);
            broadcastChanges();
        }
        return true;
    }
    @Override public boolean stillValid(Player p){return p.isAlive()&&!p.isSpectator();}
    @Override public ItemStack quickMoveStack(Player p,int i){return ItemStack.EMPTY;}
    @Override public void clicked(int slot,int button,ClickType type,Player player){ }
}
