package mcc.live;

import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class FolioText {
    private static final List<List<String>> PAGES=load();
    private static List<List<String>> load(){
        try(var r=new InputStreamReader(Objects.requireNonNull(FolioText.class.getResourceAsStream("/mccdata/manuals.json")),StandardCharsets.UTF_8)){
            var result=new ArrayList<List<String>>();
            for(var row:JsonParser.parseReader(r).getAsJsonArray()){
                var lines=new ArrayList<String>();
                for(var line:row.getAsJsonArray())lines.add(line.getAsString());
                result.add(List.copyOf(lines));
            }
            if(result.size()!=100)throw new IllegalStateException("Incomplete manual library");
            return List.copyOf(result);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    static String name(int n){return Practice.name(Practice.gf(n));}
    static List<String> lines(int n){return PAGES.get(n);}
}
