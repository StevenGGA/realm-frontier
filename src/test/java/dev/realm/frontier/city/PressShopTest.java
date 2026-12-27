package dev.realm.frontier.city;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.ItemStackHandler;

import static dev.realm.frontier.city.PressShop.*;

/** Offline inventory boundaries and the bundled recipe resources. Native machine
 * motion, speed, scheduling and recipe execution must be checked in a running world. */
public final class PressShopTest {
    private static int tests;
    private static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);tests++;}
    private static ItemStack nuggets(int n){return new ItemStack(Items.IRON_NUGGET,n);}
    private static JsonObject recipe(String key) throws IOException {
        String path="/data/"+key.replace(":","/recipe/")+".json";
        try(var stream=PressShopTest.class.getResourceAsStream(path)){
            check(stream!=null,"missing resource "+path);
            return JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
    private static void recipes() throws IOException {
        var iron=recipe(compactRecipe(Items.IRON_NUGGET));
        check(iron.get("type").getAsString().equals("minecraft:crafting_shaped"),"shaped compacting recipe");
        var rows=iron.getAsJsonArray("pattern");
        check(rows.size()==3,"three rows");
        for(var row:rows)check(row.getAsString().equals("###"),"nugget square");
        var key=iron.getAsJsonObject("key").getAsJsonObject("#");
        if(key.has("tag")){
            check(key.get("tag").getAsString().equals("c:nuggets/iron"),"NeoForge iron nugget tag");
            try(var stream=PressShopTest.class.getResourceAsStream("/data/c/tags/item/nuggets/iron.json")){
                check(stream!=null,"missing iron tag resource");
                var values=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("values");
                check(values.contains(new com.google.gson.JsonPrimitive("minecraft:iron_nugget")),"actual nugget in NeoForge iron tag");
            }
        }else check(key.has("item")&&key.get("item").getAsString().equals("minecraft:iron_nugget"),"vanilla iron nugget key");
        check(iron.getAsJsonObject("result").get("id").getAsString().equals("minecraft:iron_ingot"),"real ingot");
        for(var base:new String[]{"iron","gold","copper"}){
            var press=recipe("create:pressing/"+base+"_ingot");
            var item=switch(base){case "iron"->Items.IRON_INGOT;case "gold"->Items.GOLD_INGOT;default->Items.COPPER_INGOT;};
            check(press.get("type").getAsString().equals("create:pressing"),"native rolling");
            check(press.getAsJsonArray("ingredients").get(0).getAsJsonObject().get("tag").getAsString().equals("c:ingots/"+base),"ingot tag");
            check(press.getAsJsonArray("results").get(0).getAsJsonObject().get("id").getAsString().equals(sheetFor(item)),"rolled sheet id "+base);
        }
        for(var metal:new String[]{"iron","zinc"}){
            var mix=recipe("create:mixing/andesite_alloy"+(metal.equals("zinc")?"_from_zinc":""));
            check(mix.get("type").getAsString().equals("create:mixing"),"native mixing");
            var parts=mix.getAsJsonArray("ingredients");
            check(parts.size()==2&&parts.get(0).getAsJsonObject().get("item").getAsString().equals("minecraft:andesite")
                &&parts.get(1).getAsJsonObject().get("tag").getAsString().equals("c:nuggets/"+metal),"alloy parts "+metal);
            check(mix.getAsJsonArray("results").get(0).getAsJsonObject().get("id").getAsString().equals("create:andesite_alloy"),"alloy id");
        }
    }
    private static void handling(){
        var in=new SimpleContainer(5);var out=new SimpleContainer(1);
        var basin=new ItemStackHandler(2);var depot=new ItemStackHandler(1);
        var sample=nuggets(20);
        sample.set(DataComponents.CUSTOM_NAME,Component.literal("保留样品"));
        in.setItem(0,nuggets(3));in.setItem(1,nuggets(5));in.setItem(2,sample);
        check(feed(in,Items.IRON_NUGGET,9,basin,0)==0&&stock(in,Items.IRON_NUGGET)==8,"not enough unmarked stock");
        in.setItem(3,nuggets(4));
        check(feed(in,Items.IRON_NUGGET,9,basin,0)==9,"accept split stacks");
        check(stock(in,Items.IRON_NUGGET)==3&&in.getItem(2).getCount()==20&&basin.getStackInSlot(0).getCount()==9,"split conservation");
        check(feed(in,Items.IRON_NUGGET,1,basin,2)==0,"invalid slot");
        basin.setStackInSlot(1,new ItemStack(Items.STONE,64));
        check(feed(in,Items.IRON_NUGGET,3,basin,1)==0&&stock(in,Items.IRON_NUGGET)==3,"full handler");
        depot.setStackInSlot(0,new ItemStack(Items.COAL,64));
        check(!transferOne(basin,0,depot)&&basin.getStackInSlot(0).getCount()==9,"stalled handoff");
        depot.setStackInSlot(0,ItemStack.EMPTY);
        check(transferOne(basin,0,depot)&&basin.getStackInSlot(0).getCount()==8&&depot.getStackInSlot(0).getCount()==1,"one real item transferred");
        check(!transferOne(basin,0,basin),"reject loopback");
        out.setItem(0,nuggets(63));
        check(collect(basin,0,out)==1&&out.countItem(Items.IRON_NUGGET)==64&&basin.getStackInSlot(0).getCount()==7,"partial unloading");
        check(collect(basin,0,out)==0&&basin.getStackInSlot(0).getCount()==7,"full barrel");
        var random=new Random(12113);
        var cargo=new SimpleContainer(6);
        cargo.setItem(0,nuggets(64));cargo.setItem(1,nuggets(61));
        var station=new ItemStackHandler(3);
        for(int i=0;i<2000;i++){
            int slot=random.nextInt(3);
            if(random.nextBoolean())feed(cargo,Items.IRON_NUGGET,random.nextInt(9)+1,station,slot);
            else collect(station,slot,cargo);
            int sum=cargo.countItem(Items.IRON_NUGGET);
            for(int j=0;j<3;j++)sum+=station.getStackInSlot(j).getCount();
            check(sum==125,"transport conservation "+i);
        }
    }
    public static void main(String[] args)throws Exception {
        WharfTest.bootstrap();
        recipes();handling();
        System.out.println("PressShopTest OK "+tests+" offline inventory and recipe resource checks");
    }
}
