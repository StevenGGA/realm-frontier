package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import dev.realm.frontier.Panel;
import dev.realm.frontier.city.Apprentices;
import dev.realm.frontier.magic.Lineage;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * Assisted single-player smoke fixture. The persistent overworld ledger, army menu actions,
 * combat resolution and archive gate are real. We supply one virtual seat, its stock,
 * synthetic aim/crouch samples and immediate battle deadlines. No elapsed world ticks,
 * walking, client aim, scroll redemption, ink collection or natural production are asserted.
 */
public final class CampaignProof {
    private CampaignProof() {}
    private static final int[] DISPATCH={100,500,500,1000,1000,1000};
    private record Witness(String world, UUID lord, long seed, int seat, long fallen, int reserve,
                           String report, WeakReference<WorldLedger> previous) {}
    private static Witness witness;

    private static void require(boolean ok,String reason) {
        if(!ok) throw new AssertionError("CampaignProof "+reason);
    }

    private static String isolated(ServerPlayer p) {
        var server=p.server;
        String name=server.getWorldData().getLevelName();
        require(Boolean.getBoolean("realm.smoke") && server.isSameThread() && server.isSingleplayer()
            && !server.isPublished() && server.getPlayerCount()==1 && server.isSingleplayerOwner(p.getGameProfile())
            && p.serverLevel()==server.overworld() && p.isAlive() && !p.isFakePlayer() && !p.isSpectator() && !p.isCreative()
            && name.startsWith("Proof-") && name.equals("Proof-"+UUID.fromString(name.substring(6)))
            && server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                  .endsWith(Path.of("smoke-game-dev4","saves",name)), "outside isolated proof world");
        require(p.containerMenu==p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty(),"close other menus first");
        return name;
    }

    private record PlayerState(Vec3 pos,int slot,List<ItemStack> inventory) {
        static PlayerState capture(ServerPlayer p) {
            var inv=p.getInventory();
            return new PlayerState(p.position(),inv.selected,IntStream.range(0,inv.getContainerSize())
                .mapToObj(i->inv.getItem(i).copy()).toList());
        }
        void verify(ServerPlayer p) {
            var inv=p.getInventory();
            require(pos.equals(p.position()) && slot==inv.selected && inv.getContainerSize()==inventory.size(),"player changed");
            for(int i=0;i<inventory.size();i++)
                require(ItemStack.matches(inventory.get(i),inv.getItem(i)),"inventory changed at "+i);
        }
    }

    private static int entry(ServerPlayer p,String prefix) {
        if(!(p.containerMenu instanceof Panel menu)) throw new AssertionError("CampaignProof missing menu for "+prefix);
        for(int i=0;i<menu.size();i++)
            if(menu.icon(i).getHoverName().getString().startsWith(prefix)) return i;
        throw new AssertionError("CampaignProof missing menu entry "+prefix);
    }
    private static void press(ServerPlayer p,String prefix) {
        int index=entry(p,prefix);
        require(p.containerMenu.clickMenuButton(p,index),"rejected "+prefix);
    }
    private static void archive(ServerPlayer p,int seals) {
        require(Banners.seals(p)==seals,"seal count "+seals);
        Lineage.open(p);
        int slot=entry(p,"黑洞 · ");
        ItemStack icon=((Panel)p.containerMenu).icon(slot);
        boolean unlocked=seals==6;
        require(icon.is(unlocked?Items.ENCHANTED_BOOK:Items.GRAY_DYE)
            && icon.getHoverName().getString().equals(unlocked?"黑洞 · 4 星墨":"黑洞 · 需 6 印"),
            "black hole gate at "+seals);
    }

    // Synthetic target tracking uses the actual five windows and hold threshold. No player input packets.
    private static StarPath aim(int town,WarFront.Battle battle) {
        StarPath path=new StarPath(town,0,battle);
        do { path.sample(0,0,path.crouch()); } while(!path.advance());
        require(path.cleared() && path.wins==5,"star scoring "+town);
        return path;
    }

    private static int relief(ServerPlayer p,WorldLedger a,Town home,int i) {
        UUID lord=p.getUUID();
        Town target=a.towns.get(i);
        String oldRuler=target.ruler;
        int stock=home.units(Goods.WHEAT);
        Banners.army(p);
        press(p,"驰援 "+target.name+" · ");
        press(p,"发兵 "+DISPATCH[i]+" 人 · ");
        WarFront f=a.fronts.get(lord);
        require(f.battle!=null && f.battle.target==i && !f.battle.invasion && f.deployed()==DISPATCH[i]
            && f.battle.school==Apprentices.schoolPower(p)
            && home.units(Goods.WHEAT)==stock-DISPATCH[i]/100,"departure "+i);
        int rounds=0;
        while(f.battle!=null) {
            var b=f.battle;
            require(++rounds<=WarFront.ROUNDS && b.wave==rounds-1 && b.next>a.step,"battle schedule "+i);
            if(rounds>1) Banners.army(p);
            press(p,"传令 "+WarFront.ORDERS[b.danger()]);
            require(b.order==b.danger(),"counterorder "+i);
            StarPath field=aim(i,b);
            require(WarFront.guide(a,lord,i,field.battle,field.round)
                && !WarFront.guide(a,lord,i,field.battle,field.round),"single assist "+i);
            b.next=a.step; // Only accelerate this battle. Leave the world clock and residents untouched.
            WarFront.advance(a);
            require(f.hired==f.fallen+f.reserve+f.deployed(),"soldier conservation "+i);
        }
        require(oldRuler.equals(target.ruler) && target.owner==null && f.won(i) && f.banners()==i+1
            && f.wins==i+1 && f.ink==7+i && f.report.contains(target.name),"relief reward "+i);
        require(WarFront.production(a,home)==(i+1)/3 && WarFront.production(a,target)==0,"production bonus "+i);
        return rounds;
    }

    private static WarFront completed(ServerPlayer p,WorldLedger a,Town home) {
        WarFront.validate(a);
        WarFront f=a.fronts.get(p.getUUID());
        require(f!=null && home.owns(p.getUUID()) && home.units(Goods.IRON)==0 && home.units(Goods.WHEAT)==0
            && f.battle==null && f.hired==3000 && f.fallen>0 && f.reserve+f.fallen==3000
            && f.stamps()==6 && f.banners()==6 && f.wins==6 && f.ink==12 && f.rank().equals("六国共主")
            && WarFront.production(a,home)==2,"final balance");
        archive(p,6);
        Banners.open(p);
        entry(p,"六国共主 · 6/6 印");
        entry(p,"边关战绩 · 6/6 旗");
        entry(p,"领取星墨 · 12");
        return f;
    }

    public static void prepare(ServerPlayer p) {
        String world=isolated(p);
        UUID id=p.getUUID();
        WorldLedger a=WorldLife.sim(p);
        require(witness==null && a.towns.size()==6 && a.fronts.isEmpty() && a.seed==p.server.overworld().getSeed(),
            "fresh world ledger required");
        PlayerState before=PlayerState.capture(p);
        try {
            for(int i=0;i<6;i++) {
                aim(i,null);
                require(WarFront.seal(a,id,i) && !WarFront.seal(a,id,i) && a.fronts.get(id).ink==i+1,
                    "one personal award "+i);
                if(i==4 || i==5) archive(p,i+1);
            }
            Town home=a.make("试验行营",p.getBlockX(),p.getBlockZ(),0,id);
            home.add(Goods.IRON,120);
            home.add(Goods.WHEAT,281); // 240 hiring + 41 march rations.
            Banners.open(p);
            press(p,"整备边军 · ");
            for(int i=0;i<6;i++) {
                if(i>0) Banners.army(p);
                press(p,"铁锭募兵 · 500");
            }
            require(a.fronts.get(id).reserve==3000 && home.units(Goods.WHEAT)==41
                && home.units(Goods.IRON)==0,"recruitment debits");
            int rounds=0;
            for(int i=0;i<6;i++) rounds+=relief(p,a,home,i);
            WarFront f=completed(p,a,home);
            WorldLife.dirty(p);
            witness=new Witness(world,id,a.seed,home.id,f.fallen,f.reserve,f.report,new WeakReference<>(a));
            System.out.println("REALM_CAMPAIGN prepared assisted=virtual-seat,stock,synthetic-aim,immediate-rounds"
                +" archiveMenu=5-locked/6-open-at-4-ink no-redemption battles=6 rounds="+rounds
                +" pendingInk=12 bonus=0/1/2 reserve="+f.reserve+" fallen="+f.fallen);
        } finally {
            if(p.containerMenu instanceof Panel) p.closeContainer();
            before.verify(p);
        }
    }

    public static void reload(ServerPlayer p) {
        String world=isolated(p);
        WorldLedger a=WorldLife.sim(p);
        var prior=witness;
        require(prior!=null && world.equals(prior.world) && p.getUUID().equals(prior.lord)
            && a!=prior.previous.get() && a.seed==prior.seed && a.towns.size()>prior.seat,"expected same save, new ledger");
        PlayerState before=PlayerState.capture(p);
        try {
            WarFront f=completed(p,a,a.towns.get(prior.seat));
            require(f.fallen==prior.fallen && f.reserve==prior.reserve && f.report.equals(prior.report),
                "reloaded casualties or report changed");
            System.out.println("REALM_CAMPAIGN reload seals=6 archiveMenu=black-hole-4-ink flags=6 bonus=2"
                +" pendingInk=12 rank="+f.rank()+" reserve="+f.reserve+" fallen="+f.fallen);
        } finally {
            if(p.containerMenu instanceof Panel) p.closeContainer();
            before.verify(p);
        }
    }
}
