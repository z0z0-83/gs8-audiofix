package org.example.gs8.audiofix;

/** Последовательная обработка на рабочем потоке. Смена состояния плеера никогда не выбирает источник. */
final class PausePolicy {
    static String conflict(int id,Diagnostics.Reader read){
        Diagnostics d=Diagnostics.collect(read,"","",null,false);
        String risk=d.reason(false);
        if(risk!=null)return risk;
        if(d.source!=id)return "изменился источник";
        try{
            if(!"count=1 usage=1 contentType=2".equals(read.read("streams"))||
                    !"нет".equals(read.read("priority")))return "нет единственного музыкального потока";
        }catch(Exception e){return "не удалось проверить потоки";}
        return null;
    }
    static final int DELAY=350, LIMIT=1800;
    private int current=-1, generation;
    private boolean blocked,quiet;
    private long since;
    static boolean stock(int id){return id==0||id==1||id==3;}
    static boolean carlinkCandidate(int id){return id==4096||id==4097;}
    void reset(int id){current=id;generation++;blocked=false;quiet=false;}
    void invalidate(){generation++;}
    void playback(boolean playing){
        if(!playing){quiet=true;generation++;}
        else if(quiet&&carlinkCandidate(current)){blocked=false;quiet=false;}
    }
    int event(int previous,int id,long tick,boolean eligible){
        if(current==id)return 0;
        boolean edge=previous==current&&carlinkCandidate(current)&&stock(id);
        current=id;generation++;
        if(!edge||blocked||!eligible)return 0;
        since=tick;return generation;
    }
    boolean valid(int ticket,int actual,long tick){
        return ticket!=0&&generation==ticket&&!blocked&&actual==current&&stock(actual)
            &&tick>=since+DELAY&&tick<=since+LIMIT;
    }
    boolean take(int ticket,int actual,long tick,boolean verified,boolean stable,boolean safe){
        if(!valid(ticket,actual,tick)||!verified||!stable||!safe)return false;
        generation++;blocked=true;quiet=false;
        return true;
    }
}
