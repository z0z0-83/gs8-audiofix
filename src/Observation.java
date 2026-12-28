package org.example.gs8.audiofix;

import java.util.*;

// У наблюдателя нет интерфейса отправки команд. Пропущенные сроки не догоняются серией запросов.
final class Observation {
    static final int PERIOD=200,DURATION=30000;
    interface Input {
        long now();
        Map<String,String> sample();
        void record(String line);
        void later(long delay,Runnable job);
        void ended();
    }
    private final Input in;
    private Map<String,String> last;
    private long start;
    private int count,changes,token;
    boolean active;
    Observation(Input port){in=port;}
    void start(){
        if(active)return;
        active=true;last=null;count=changes=0;start=in.now();tick(++token);
    }
    void stop(){
        if(active)finish("остановлено");
    }
    private void tick(int id){
        if(!active||id!=token)return;
        long elapsed=in.now()-start;
        if(elapsed>DURATION+PERIOD){finish("срок истёк, последний доступный снимок");return;}
        Map<String,String> values=in.sample();
        count++;
        if(last==null)in.record("Начало · "+values);
        else if(!values.equals(last)){
            StringJoiner diff=new StringJoiner(" · ");
            for(String key:values.keySet())if(!Objects.equals(last.get(key),values.get(key)))
                diff.add(key+" "+last.get(key)+" → "+values.get(key));
            in.record("+"+elapsed+" мс · "+diff);changes++;
        }
        last=values;
        if(elapsed>=DURATION){finish("завершено");return;}
        long spent=in.now()-start;
        long next=Math.min(DURATION,(spent/PERIOD+1)*PERIOD);
        in.later(Math.max(0,next-spent),()->tick(id));
    }
    private void finish(String reason){
        active=false;token++;
        in.record("Итог · "+reason+" · "+(in.now()-start)+" мс · чтений "+count+
            " · изменений "+changes+" · "+(changes==0?"как в начале":String.valueOf(last)));
        in.ended();
    }
}