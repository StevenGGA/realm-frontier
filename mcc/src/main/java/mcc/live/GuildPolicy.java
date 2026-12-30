package mcc.live;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Pure policy. The lead, manual huts and workers with jobs are excluded before this calculation. */
final class GuildPolicy {
    private GuildPolicy(){}
    static final int MAX=3, REVIEW=40, INTERVAL=20;
    static int capacity(int available, int waiting) {
        if (available<1 || waiting>=available) return 0;
        // Reserve a builder when at least two helpers are free. More queued builder
        // jobs increase that reserve, even if the workshop has not claimed yet.
        return Math.min(MAX,available-Math.max(available>1?1:0,waiting));
    }
    static long nextReview(long now){
        return now+REVIEW;
    }
    /** Keep helpers on a stock run ahead of new applicants. One candidate per hut. */
    static Set<Integer> select(List<Integer> ready,Set<Integer> current,int waiting){
        int slots=capacity(ready.size(),waiting);
        var selected=new LinkedHashSet<Integer>();
        for(int id:ready)if(current.contains(id)&&selected.size()<slots)selected.add(id);
        for(int id:ready)if(selected.size()<slots)selected.add(id);
        return selected;
    }
}
