package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.TownShops.House.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** One finite, fully prepaid commission per shop. No inventory or machine is ticked remotely. */
final class TownShops {
    enum House {
        MILLWRIGHT("木器坊","木匠","切石机","木板、木桶和活塞",()->Blocks.STONECUTTER),
        SMITH("铁匠铺","铁匠","锻造台","装柄铁刀、铁镐和铁砧",()->Blocks.SMITHING_TABLE),
        KITCHEN("膳堂","厨师","烟熏炉","面包、烤薯和炖菜，镇民可取用",()->Blocks.SMOKER),
        ALCHEMY("丹房","丹师","炼药锅","星墨和三种可饮用药剂",()->Blocks.CAULDRON),
        ARMORY("军需坊","军匠","制箭台","箭矢、铁剑和铁胸甲",()->Blocks.FLETCHING_TABLE);

        final String title,trade,bench,goods;
        final Supplier<Block> block;
        House(String title,String trade,String bench,String goods,Supplier<Block> block){
            this.title=title;this.trade=trade;this.bench=bench;this.goods=goods;this.block=block;
        }
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(Items.AIR);
    }
    private static Map<Item,Integer> herbs(Item first,Item second){
        return Map.of(Items.GLASS_BOTTLE,1,Items.ICE,1,Items.HONEYCOMB,1,first,1,second,1);
    }

    // Stable identifiers and ingredients: a saved order's refund is derived from the same bill.
    enum Recipe {
        PLANKS(MILLWRIGHT,1,"橡木板","橡木原木 ×1",
            ()->Map.of(Items.OAK_LOG,1),()->new ItemStack(Items.OAK_PLANKS,4)),
        BARREL(MILLWRIGHT,2,"木桶","橡木板 ×6、橡木台阶 ×2",
            ()->Map.of(Items.OAK_PLANKS,6,Items.OAK_SLAB,2),()->new ItemStack(Items.BARREL)),
        PISTON(MILLWRIGHT,3,"活塞","橡木板 ×3、圆石 ×4、铁锭、红石粉",
            ()->Map.of(Items.OAK_PLANKS,3,Items.COBBLESTONE,4,Items.IRON_INGOT,1,Items.REDSTONE,1),()->new ItemStack(Items.PISTON)),
        PICK(SMITH,1,"铁镐","铁锭 ×3、木棍 ×2",
            ()->Map.of(Items.IRON_INGOT,3,Items.STICK,2),()->new ItemStack(Items.IRON_PICKAXE)),
        KNIFE(SMITH,1,"装柄铁刀","刀坯、木棍",
            ()->Map.of(item("realmindustry:blade_blank"),1,Items.STICK,1),()->new ItemStack(item("realmindustry:forged_knife"))),
        RAIL(SMITH,2,"铁轨","铁锭 ×6、木棍",
            ()->Map.of(Items.IRON_INGOT,6,Items.STICK,1),()->new ItemStack(Items.RAIL,16)),
        ANVIL(SMITH,3,"铁砧","铁锭 ×31",
            ()->Map.of(Items.IRON_INGOT,31),()->new ItemStack(Items.ANVIL)),
        BREAD(KITCHEN,1,"面包","小麦 ×3",
            ()->Map.of(Items.WHEAT,3),()->new ItemStack(Items.BREAD)),
        POTATO(KITCHEN,1,"烤马铃薯","马铃薯 ×8、煤炭",
            ()->Map.of(Items.POTATO,8,Items.COAL,1),()->new ItemStack(Items.BAKED_POTATO,8)),
        SOUP(KITCHEN,2,"蘑菇煲","碗、红色蘑菇、棕色蘑菇",
            ()->Map.of(Items.BOWL,1,Items.RED_MUSHROOM,1,Items.BROWN_MUSHROOM,1),()->new ItemStack(Items.MUSHROOM_STEW)),
        PIE(KITCHEN,3,"南瓜派","南瓜、糖、鸡蛋",
            ()->Map.of(Items.PUMPKIN,1,Items.SUGAR,1,Items.EGG,1),()->new ItemStack(Items.PUMPKIN_PIE)),
        STEW(KITCHEN,3,"农夫乐事 · 炖牛肉","碗、生牛肉、马铃薯、胡萝卜、煤炭",
            ()->Map.of(Items.BOWL,1,Items.BEEF,1,Items.POTATO,1,Items.CARROT,1,Items.COAL,1),
            ()->new ItemStack(item("farmersdelight:beef_stew"))),
        INK(ALCHEMY,1,"星墨","墨囊、铜锭、青金石",
            ()->Map.of(Items.INK_SAC,1,Items.COPPER_INGOT,1,Items.LAPIS_LAZULI,1),
            ()->new ItemStack(item("realmfrontier:star_ink"),3)),
        SPEED(ALCHEMY,1,"迅捷药水","玻璃瓶、冰、蜜脾、糖、羽毛",
            ()->herbs(Items.SUGAR,Items.FEATHER),()->PotionContents.createItemStack(Items.POTION,Potions.SWIFTNESS)),
        HEAL(ALCHEMY,2,"治疗药水","玻璃瓶、冰、蜜脾、闪烁的西瓜片、金粒",
            ()->herbs(Items.GLISTERING_MELON_SLICE,Items.GOLD_NUGGET),()->PotionContents.createItemStack(Items.POTION,Potions.HEALING)),
        SIGHT(ALCHEMY,3,"夜视药水","玻璃瓶、冰、蜜脾、金胡萝卜、萤石粉",
            ()->herbs(Items.GOLDEN_CARROT,Items.GLOWSTONE_DUST),()->PotionContents.createItemStack(Items.POTION,Potions.NIGHT_VISION)),
        ARROWS(ARMORY,1,"箭","燧石、木棍、羽毛",
            ()->Map.of(Items.FLINT,1,Items.STICK,1,Items.FEATHER,1),()->new ItemStack(Items.ARROW,4)),
        SWORD(ARMORY,2,"铁剑","铁锭 ×2、木棍",
            ()->Map.of(Items.IRON_INGOT,2,Items.STICK,1),()->new ItemStack(Items.IRON_SWORD)),
        PLATE(ARMORY,3,"铁胸甲","铁锭 ×8",
            ()->Map.of(Items.IRON_INGOT,8),()->new ItemStack(Items.IRON_CHESTPLATE));

        final House house;
        final int stage;
        final String title,ingredients;
        final Supplier<Map<Item,Integer>> bill;
        final Supplier<ItemStack> output;
        Recipe(House house,int stage,String title,String ingredients,Supplier<Map<Item,Integer>> bill,Supplier<ItemStack> output){
            this.house=house;this.stage=stage;this.title=title;this.ingredients=ingredients;this.bill=bill;this.output=output;
        }
        boolean enabled(){return !output.get().isEmpty()&&!bill.get().containsKey(Items.AIR);}
        Map<Item,Integer> cost(int batches){
            Map<Item,Integer> result=new LinkedHashMap<>();
            bill.get().forEach((key,n)->result.put(key,n*batches));
            return result;
        }
        List<ItemStack> payout(int done,int refund){
            List<ItemStack> out=new ArrayList<>();
            if(done>0){
                ItemStack stack=output.get();
                out.add(stack.copyWithCount(stack.getCount()*done));
            }
            if(refund>0)cost(refund).forEach((item,count)->out.add(new ItemStack(item,count)));
            return out;
        }
    }

    static boolean meal(Container box){
        if(Works.trade(box,Map.of(Items.BREAD,1),null,0))return true;
        for(Item food:List.of(Items.BAKED_POTATO,Items.PUMPKIN_PIE,Items.MUSHROOM_STEW,item("farmersdelight:beef_stew"))){
            if(food==Items.AIR||Works.stock(box,food)<1)continue;
            boolean bowl=food==Items.MUSHROOM_STEW||food==item("farmersdelight:beef_stew");
            if(Works.trade(box,Map.of(food,1),bowl?Items.BOWL:null,1))return true;
        }
        return false;
    }

    static BlockPos bench(Town town,int tile,Plot plot){
        return town.spot(tile).offset(new BlockPos(-2,1,3).rotate(Rotation.values()[plot.quarterTurns]));
    }
    private static Works.Design fixture(Town town,int tile,Plot plot,House house){
        Block block=house.block.get();
        BlockState state=block.defaultBlockState();
        if(state.hasProperty(HorizontalDirectionalBlock.FACING))
            state=state.setValue(HorizontalDirectionalBlock.FACING,Direction.from2DDataValue(plot.quarterTurns));
        return new Works.Design(Map.of(bench(town,tile,plot),state),Map.of(block.asItem(),1),null);
    }
    static Works.Design decorate(Town town,int tile,Plot plot,Works.Design base){
        Works.Design extra=fixture(town,tile,plot,plot.house);
        var blocks=new LinkedHashMap<>(base.blocks());
        extra.blocks().forEach((pos,state)->{
            if(blocks.putIfAbsent(pos,state)!=null)throw new IllegalStateException("Occupied shop counter");
        });
        // Conversion is debited once, separately. Expansion bills cover only the new wing.
        return new Works.Design(Collections.unmodifiableMap(blocks),base.cost(),base.refund());
    }

    static String install(ServerPlayer player,Town town,int tile,Plot plot,House house){
        ServerLevel level=player.serverLevel();
        if(town.stride!=17||town.plots.get(tile)!=plot||plot.zone!=Zone.MILL||plot.plant!=null||plot.pending()||plot.house!=null)
            return "加工坊已变更，请重新打开。";
        BlockPos pos=bench(town,tile,plot);
        if(player.distanceToSqr(pos.getCenter())>144)return "请走到柜台12格内 · "+pos.toShortString();
        var box=Works.depot(level,town);
        if(box==null||!Works.free(level,pos)||!level.mayInteract(player,pos)||!Works.intact(level,town,tile,Zone.MILL))
            return "请检查镇仓、地界和加工坊是否完整。";
        String error=Works.placeExact(level,player,box,fixture(town,tile,plot,house));
        if(error!=null)return error;
        plot.house=house;
        plot.cached=null;
        town.log(level.getGameTime(),"开张 · "+house.title+" · "+pos.toShortString());
        return town.notice;
    }

    static final class Order {
        final Recipe recipe;
        final UUID worker;
        final int batches,cycle;
        long start=-1;
        int done;
        boolean cancelled;

        Order(Recipe recipe,UUID worker,int batches,int cycle){
            this.recipe=recipe;this.worker=worker;this.batches=batches;this.cycle=cycle;
        }
        boolean settled(){return cancelled||done==batches;}
        boolean update(Person worker,long now){
            if(settled())return false;
            if(!worker.alive()||worker.sick||worker.missed>0){
                cancelled=true;
                return true;
            }
            if(start<0 || now<start)return false;
            int target=(int)Math.min(batches,(now-start)/cycle);
            if(target<=done)return false;
            int xp=worker.trades.getOrDefault(recipe.house,0);
            worker.trades.put(recipe.house,Math.min(50,xp+target-done));
            done=target;
            return true;
        }
        String status(Town town,long now){
            String phase=settled()?(cancelled?"已停工，待结清":"完工，待入仓"):start<0?"等候到店":
                "还需约 "+Math.max(0,(batches*cycle-(now-start)+19)/20)+" 秒";
            return town.personName(worker)+" · "+recipe.title+" "+done+"/"+batches+" 批 · "+phase;
        }
    }

    static int skill(Person p,House house){return p.trades.getOrDefault(house,0)/5;}
    static int cycle(Person p,House house,int stage){
        int trait=house==ALCHEMY?p.insight:p.craft;
        return 440-80*(stage-1)-8*(Math.clamp(trait,1,10)+skill(p,house));
    }
    static boolean busy(Town town,Person p){
        for(Plot plot:town.plots.values())
            if(plot.order!=null&&!plot.order.settled()&&p.id.equals(plot.order.worker))return true;
        return false;
    }
    static Person candidate(ServerLevel level,Town town,Plot plot){
        long now=level.getGameTime();
        return town.people.values().stream()
            .filter(p->p.alive()&&p.age(now)>=18&&!p.pinned&&!p.sick&&p.missed==0&&!busy(town,p)
                &&Residents.present(level,town,p)!=null)
            .min(Comparator.comparingInt(p->cycle(p,plot.house,plot.stage)+(working(level.getDayTime(),p.night)?0:1000)))
            .orElse(null);
    }

    static String submit(ServerPlayer player,Town town,int tile,Plot plot,Recipe recipe,int batches,Person worker){
        ServerLevel level=player.serverLevel();
        long now=level.getGameTime();
        if(town.plots.get(tile)!=plot||plot.house!=recipe.house||plot.stage<recipe.stage||plot.pending()
            ||plot.order!=null||batches<1||batches>4*plot.stage||!recipe.enabled())return "工单已变更，请重新选择。";
        if(now<plot.nextUse)return "上一批仍在制作。";
        BlockPos counter=bench(town,tile,plot);
        var box=Works.depot(level,town);
        if(box==null||!Works.free(level,counter)||!level.mayInteract(player,counter)||!Works.intact(level,town,tile,Zone.MILL))
            return "请检查镇仓、地界和工坊是否完整。";
        if(worker==null){
            if(batches!=1||player.distanceToSqr(counter.getCenter())>144)return "请走到柜台12格内 · "+counter.toShortString();
            if(!Works.tradeBundle(box,recipe.cost(1),recipe.payout(1,0)))return "镇仓原料不足或没有空间放成品。";
            plot.nextUse=now+60;
            town.log(now,"亲制 · "+recipe.title+" ×"+recipe.output.get().getCount()+" 已入镇仓");
        }else{
            if(candidate(level,town,plot)!=worker)return "轮班已变，请刷新后重新派工。";
            if(!prepay(box,plot,worker,recipe,batches))return "镇仓普通原料不足，请按批数备齐。";
            town.log(now,worker.name+"承接"+plot.house.title+" · "+recipe.title+" ×"+batches+"批");
        }
        return town.notice;
    }

    static boolean prepay(Container box,Plot plot,Person worker,Recipe recipe,int batches){
        if(plot.order!=null||plot.pending()||plot.house!=recipe.house||plot.stage<recipe.stage||
            batches<1||batches>plot.stage*4||!recipe.enabled())return false;
        Order order=new Order(recipe,worker.id,batches,cycle(worker,plot.house,plot.stage));
        if(!Works.tradeBundle(box,recipe.cost(batches),List.of()))return false;
        plot.order=order;
        return true;
    }

    static boolean work(ServerLevel level,Town town,Person worker,Villager v,long now){
        for(var entry:town.plots.entrySet()){
            Plot plot=entry.getValue();
            Order order=plot.order;
            if(order==null||order.settled()||!order.worker.equals(worker.id))continue;
            int tile=entry.getKey();
            BlockPos at=bench(town,tile,plot);
            String job=plot.house.trade+" · "+order.recipe.title;
            if(order.start<0){
                if(!Works.intact(level,town,tile,Zone.MILL)||!Works.free(level,at)){
                    worker.task=job+" · 请加载或修复工坊";
                    return true;
                }
                var gates=Residents.approaches(level,town,tile,plot,null);
                if(gates.stream().noneMatch(pos->v.distanceToSqr(pos.getCenter())<=4)){
                    worker.task=job+(Residents.travel(v,gates)?" · 前往柜台 ":" · 通道受阻 ")+at.toShortString();
                    return true;
                }
                order.start=now;
                town.log(now,worker.name+"到店开工 · "+order.recipe.title+"，离开镇区仍可完成本单。");
            }
            v.getNavigation().stop();
            v.getLookControl().setLookAt(at.getX()+0.5,at.getY()+0.5,at.getZ()+0.5);
            if(now%40==0)v.swing(InteractionHand.MAIN_HAND);
            worker.task=job+" · "+order.done+"/"+order.batches+"批";
            return true;
        }
        return false;
    }

    /** Commit either all finished goods and unspent materials, or nothing. Caller never retries a stale order. */
    static boolean deliver(Container box,Plot plot,Order order){
        if(plot.order!=order||!order.settled())return false;
        // A missing optional food mod can be refunded. Never turn an absent modded ingredient into air.
        if(order.recipe.bill.get().containsKey(Items.AIR))return false;
        int done=order.recipe.output.get().isEmpty()?0:order.done;
        if(!Works.tradeBundle(box,Map.of(),order.recipe.payout(done,order.batches-done)))return false;
        plot.order=null;
        return true;
    }

    static boolean advance(ServerLevel level,Town town,long now){
        boolean changed=false;
        for(var entry:town.plots.entrySet()){
            Plot plot=entry.getValue();
            Order order=plot.order;
            if(order==null)continue;
            int tile=entry.getKey();
            BlockPos at=town.spot(tile);
            // Only verify a structure if the entire lot is already loaded. Never request tickets.
            if(!order.settled()&&order.start>=0&&level.hasChunksAt(at.offset(-8,0,-8),at.offset(8,0,8))
                &&(!Works.free(level,bench(town,tile,plot))||!Works.intact(level,town,tile,Zone.MILL))){
                order.cancelled=true;
                changed=true;
            }
            if(order.update(town.people.get(order.worker),now))changed=true;
            if(!order.settled()||!level.hasChunkAt(town.centre))continue;
            var box=Works.depot(level,town);
            if(box!=null&&deliver(box,plot,order)){
                changed=true;
                boolean missing=order.recipe.output.get().isEmpty();
                int completed=missing?0:order.done;
                town.log(now,plot.house.title+"结单 · "+order.recipe.title+" "+completed+"批入仓"+
                    (completed==order.batches?"":"，退还 "+(order.batches-completed)+"批原料")+(missing?"（成品模组缺失）":""));
            }
        }
        return changed;
    }

    static void save(Plot plot,CompoundTag e){
        e.putString("House",plot.house.name());
        Order o=plot.order;
        if(o==null)return;
        CompoundTag data=new CompoundTag();
        data.putString("Recipe",o.recipe.name());data.putUUID("Worker",o.worker);
        data.putInt("Batches",o.batches);data.putInt("Cycle",o.cycle);
        data.putLong("Start",o.start);data.putInt("Done",o.done);data.putBoolean("Cancelled",o.cancelled);
        e.put("Commission",data);
    }
    static void load(Town town,Plot plot,CompoundTag e){
        if(!e.contains("House")&&!e.contains("Commission"))return;
        if(plot.zone!=Zone.MILL||town.stride!=17||!plot.built||!e.contains("House",Tag.TAG_STRING))
            throw new IllegalStateException("Invalid shop site");
        plot.house=House.valueOf(e.getString("House"));
        if(!e.contains("Commission"))return;
        var data=e.getCompound("Commission");
        if(!data.hasUUID("Worker")||!data.contains("Start",Tag.TAG_LONG)||!data.contains("Done",Tag.TAG_INT)
            ||!data.contains("Cancelled",Tag.TAG_BYTE))throw new IllegalStateException("Incomplete commission");
        Order o=new Order(Recipe.valueOf(data.getString("Recipe")),data.getUUID("Worker"),
            data.getInt("Batches"),data.getInt("Cycle"));
        o.start=data.getLong("Start");o.done=data.getInt("Done");o.cancelled=data.getBoolean("Cancelled");
        if(plot.upgrading||o.recipe.house!=plot.house||o.recipe.stage>plot.stage||o.batches<1||
            o.batches>plot.stage*4||o.cycle<120||o.cycle>440||o.done<0||o.done>o.batches||
            o.start< -1||o.start<0&&o.done>0)throw new IllegalStateException("Invalid commission");
        plot.order=o;
    }
    static void validate(Town town){
        Set<UUID> workers=new HashSet<>();
        for(Plot p:town.plots.values()){
            Order o=p.order;
            if(o!=null&&(!town.people.containsKey(o.worker)||!o.settled()&&!workers.add(o.worker)))
                throw new IllegalStateException("Invalid shop worker");
        }
    }
    private TownShops(){}
}
