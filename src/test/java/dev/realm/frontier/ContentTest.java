package dev.realm.frontier;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;

public final class ContentTest {
    static final Path ROOT=Path.of("src/main/resources");
    static JsonObject read(String path) throws Exception{
        return JsonParser.parseString(Files.readString(ROOT.resolve(path+".json"))).getAsJsonObject();
    }
    static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args) throws Exception{
        int count=0;
        try(var files=Files.walk(ROOT)){
            for(Path f:files.filter(x->x.toString().endsWith(".json")).toList()){
                require(JsonParser.parseString(Files.readString(f)).isJsonObject(),f.toString());count++;
            }
        }
        var root="data/realmfrontier/recipe/";
        for(String name:List.of("healing","swiftness","night_vision","fire_resistance")){
            var craft=read(root+"brew/"+name);
            var mix=read(root+"mixing/"+name);
            var materials=new ArrayList<JsonElement>();
            for(var row:craft.getAsJsonArray("pattern"))
                for(char c:row.getAsString().toCharArray())if(c!=' ')materials.add(craft.getAsJsonObject("key").get(""+c));
            require(materials.size()==5&&materials.equals(mix.getAsJsonArray("ingredients").asList()),"different payment "+name);
            var potion=craft.getAsJsonObject("result");
            require(mix.getAsJsonArray("results").size()==1&&mix.getAsJsonArray("results").get(0).equals(potion),"different output "+name);
            require(potion.get("count").getAsInt()==1&&potion.getAsJsonObject("components").getAsJsonObject("minecraft:potion_contents")
                .get("potion").getAsString().equals("minecraft:"+name),"wrong components "+name);
        }
        String art="assets/realmfrontier/";
        var states=read(art+"blockstates/resonance_motor").getAsJsonObject("variants");
        require(states.size()==8,"facings");
        for(String facing:List.of("north","south","east","west"))for(boolean active:List.of(true,false)){
            var state=states.getAsJsonObject("facing="+facing+",powered="+active);
            String model=state.get("model").getAsString().split(":")[1];
            require(model.endsWith("_lit")==active,"motor emissive state");
            require(read(art+"models/"+model).getAsJsonArray("elements").size()>=12,"incomplete geometry");
        }
        var zh=read(art+"lang/zh_cn");var en=read(art+"lang/en_us");
        require(zh.keySet().equals(en.keySet())&&en.size()>=5,"item names");
        int range=read("data/realmfrontier/dimension_type/highlands").get("height").getAsInt();
        require(range+read("data/realmfrontier/dimension_type/highlands").get("min_y").getAsInt()==1024,"highland height");
        System.out.println("ContentTest OK "+count+" JSON files, 4 brew pairs, 8 motor states, locales, build height");
    }
}
