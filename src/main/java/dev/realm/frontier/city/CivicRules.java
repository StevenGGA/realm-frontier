package dev.realm.frontier.city;

import java.util.*;
import java.util.function.IntPredicate;

/** Pure planning and family rules. All dates are completed world ticks. */
final class CivicRules {
    static final long DAY = 24_000L, YEAR = 48 * DAY;
    static final int CENTRE = 12, SIZE = 900, WINDOW = 25, LIMIT = 24;
    enum Zone {
        ROAD("道路"), HOME("住宅"), MILL("加工棚"), FIELD("麦田"), WHARF("河埠货亭");
        final String title;
        Zone(String title) { this.title = title; }
    }
    enum Job {
        BUILD("营造"), FARM("耕作"), SAW("锯木"), BAKE("制面包"), REST("休养");
        final String title;
        Job(String title) { this.title = title; }
        Job next() { return values()[(ordinal() + 1) % values().length]; }
    }
    enum Topic { WORK, FAMILY, STOCK, PROGRESS, HELP }

    // Only classify. A chat question never places orders or changes the town.
    static Topic topic(String question) {
        if (question == null || question.length()>96) return Topic.HELP;
        String text=question.strip().replace(" ","");
        if (contains(text,"缺","材料","库存","镇仓","物资","粮","备料","面包","剩多少")) return Topic.STOCK;
        if (contains(text,"工期","工单","进度","完工","开工","施工","建造","盖房","多久","建好","竣工","修路")) return Topic.PROGRESS;
        if (contains(text,"几岁","多大","家庭","家人","孩子","子女","父母","家系","伴侣","结婚","亲人","双亲")) return Topic.FAMILY;
        if (contains(text,"在干","在忙","工作","上班","职业","岗位","做什么","干活","身体","生病","生意")) return Topic.WORK;
        return Topic.HELP;
    }
    private static boolean contains(String text,String... words) {
        for (String word:words) if (text.contains(word)) return true;
        return false;
    }

    // 0..24 keep their 1.4 NBT identity. Swap those numbers with the 25 raw
    // row-major indices at the heart of the charter; the inverse is the same swap.
    static int swap(int n){
        if(n<0||n>=SIZE)return -1;
        if(n<25)return (13+n/5)*30+13+n%5;
        int u=n%30-13,v=n/30-13;
        return u>=0&&u<5&&v>=0&&v<5?v*5+u:n;
    }
    static int cell(int u,int v){return u< -15||u>14||v< -15||v>14?-1:swap((v+15)*30+u+15);}
    static int x(int tile){return (swap(tile)%30-15)*5;}
    static int z(int tile){return (swap(tile)/30-15)*5;}
    static int distance(int a, int b) { return Math.abs(x(a)-x(b)) + Math.abs(z(a)-z(b)); }
    static boolean valid(int tile) { return tile >= 0 && tile < SIZE && tile != CENTRE; }

    /** Nearest buildable plot, preferring road frontage within each ring. */
    static int select(IntPredicate free, IntPredicate road) {
        int chosen = -1, best = Integer.MAX_VALUE;
        for (int tile = 0; tile < WINDOW; tile++) {
            if (!valid(tile) || !free.test(tile)) continue;
            int score = Math.abs(x(tile)) + Math.abs(z(tile));
            for (int j = 0; j < WINDOW; j++)
                if (distance(tile,j) == 5 && road.test(j)) { score -= 2; break; }
            if (score < best) { chosen = tile; best = score; }
        }
        return chosen;
    }

    static int select(Zone wanted, Map<Integer, Zone> districts, IntPredicate free, IntPredicate road) {
        boolean restricted = districts.containsValue(wanted);
        return select(i -> (restricted ? districts.get(i)==wanted : !districts.containsKey(i)) && free.test(i),road);
    }

    static int tileAt(int dx, int dz) {
        return parcel(dx,dz,5);
    }
    static int parcel(int dx,int dz,int step) {
        if(step==17)return cell(Math.floorDiv(dx+8,17),Math.floorDiv(dz+8,17));
        int half=5*step/2;
        if (dx < -half || dx > half || dz < -half || dz > half) return -1;
        return (dz+half)/step*5+(dx+half)/step;
    }

    static int rank(int roads,int homes,int fields,int workshops,boolean improved) {
        if (roads<1 || homes<1 || fields<1 || workshops<1) return 1;
        return roads>=2 && homes>=2 && improved ? 3 : 2;
    }

    /** Local front runs clockwise from south. The store lot never counts as a road. */
    static int front(int tile,int turn) {
        if(!valid(tile)||turn<0||turn>=4)return -1;
        int a=x(tile)/5,b=z(tile)/5;
        int next=switch(turn){case 0->cell(a,b+1);case 1->cell(a-1,b);case 2->cell(a,b-1);default->cell(a+1,b);};
        return valid(next)?next:-1;
    }
    static boolean levelAccess(int floorRise,int roadRise) {
        // A half-height road slab must meet the full-height loading deck.
        return roadRise==floorRise || roadRise==floorRise+1;
    }
    static boolean wharfRequested(int stride,int rank,Map<Integer,Zone> zones,IntPredicate taken,
                                  boolean quiet,boolean alreadyOrdered) {
        return quiet && !alreadyOrdered && stride==17 && rank>=2 &&
            zones.entrySet().stream().anyMatch(e -> e.getValue()==Zone.WHARF && valid(e.getKey()) && !taken.test(e.getKey()));
    }

    static int facing(int tile,IntPredicate road) {
        for (int turn=0;turn<4;turn++) {
            int neighbor=front(tile,turn);
            if (neighbor>=0 && road.test(neighbor)) return turn;
        }
        return Math.abs(x(tile))>Math.abs(z(tile)) ? (x(tile)>0?1:3) : (z(tile)>0?2:0);
    }

    static Zone demand(int population, int beds, int housesPending, int fields, int mills, int bread) {
        if (beds + 2 * housesPending < Math.min(LIMIT,population + 2)) return Zone.HOME;
        if (fields == 0) return Zone.FIELD;
        if (mills == 0) return Zone.MILL;
        if (bread < 3 * population && fields < (population + 3) / 4) return Zone.FIELD;
        return null;
    }

    static List<Job> priorities(boolean constructionReady, boolean wheatReady, boolean mill,
                                boolean needsBoards, int wheat, int bread, int people) {
        List<Job> wanted=new ArrayList<>();
        if (mill && wheat>=3 && bread<people) wanted.add(Job.BAKE);
        if (constructionReady) wanted.add(Job.BUILD);
        if (mill && needsBoards) wanted.add(Job.SAW);
        if (wheatReady) wanted.add(Job.FARM);
        if (mill && wheat>=3 && bread<3*people && !wanted.contains(Job.BAKE)) wanted.add(Job.BAKE);
        return wanted;
    }

    static int age(long now, long born) { return (int)Math.max(0, (now-born)/YEAR); }
    static boolean adult(long now, long born) { return age(now, born) >= 18; }
    static boolean working(long dayTime, boolean night) {
        long t = Math.floorMod(dayTime, DAY);
        return night ? (t >= 13000 && t < 23000) : (t < 12000);
    }
    static long shiftDelay(long dayTime, boolean night) {
        if (working(dayTime,night)) return 0;
        return Math.floorMod((night ? 13000 : 0)-Math.floorMod(dayTime,DAY),DAY);
    }
    static int childTrait(int a, int b, int drift) {
        return Math.clamp((a + b + 1) / 2 + drift, 1, 10);
    }
    static boolean related(Set<UUID> ancestorsA, Set<UUID> ancestorsB) {
        return !Collections.disjoint(ancestorsA, ancestorsB);
    }

    private CivicRules() {}
}
