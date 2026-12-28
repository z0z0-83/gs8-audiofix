package org.example.gs8.audiofix;

// Единый исполнитель для устройства и детерминированных тестов. Все методы на одном потоке.
final class Engine {
    static final int OFF=4097;
    interface Port {
        void later(long delay,Runnable action);
        void verify(Runnable pass,Runnable fail);
        int source() throws Exception;
        boolean replaceSource();
        String preflight();
        boolean reserve();
        String conflict(boolean auto,int source) throws Exception;
        long send() throws Exception;
        long returnedAt();
        String channel();
        void report(String text);
        void log(String text);
        long now();
        boolean current();
    }
    static final class Config {
        final int count,gap,wait,retry;
        Config(int n,int g,int w,int r) {
            if(n<1||n>3||g<100||g>3000||w<0||w>60||(r!=0&&(r<5||r>60)))
                throw new IllegalArgumentException();
            count=n;gap=g;wait=w*1000;retry=r*1000;
        }
    }
    final Port port;
    Engine(Port p){port=p;}
    boolean session, busy, automatic;
    private int generation, before, previous,initial;
    private long deadline;
    private long last;
    private Config cfg;
    void cancel(String reason) {
        generation++;
        if(busy) port.report((automatic?"Операция пропущена · ":"Отмена · ")+reason);
        busy=false;
    }
    void disconnect(){session=false;if(automatic)cancel("сеанс OHU завершён");}
    void project(boolean enabled,Config c) {
        if(session){port.log("Повтор проекции пропущен");return;}
        session=true;
        if(!enabled || busy){port.log("Авто пропущено · "+(busy?"операция занята":"выключено"));return;}
        begin(true,c);
    }
    void manual(Config c,boolean confirmed) {
        if(!confirmed){port.report("Команда заблокирована · нет подтверждения неподвижности");return;}
        if(busy){port.log("Повтор нажатия пропущен");return;}
        begin(false,c);
    }
    private void begin(boolean auto,Config c) {
        cfg=c;automatic=auto;busy=true;
        int id=++generation;
        initial=-1;
        if(auto){
            try{initial=port.source();port.log("При обнаружении проекции · ID "+initial);}
            catch(Exception e){port.log("Ожидание ZHLogic · "+e.getClass().getSimpleName());}
            deadline=port.now()+c.wait+30000;
        }
        port.report(auto?"Авто · ожидание "+c.wait/1000+" с":"Проверка условий");
        schedule(id,auto?c.wait:0,()->attempt(id,false));
    }
    private void schedule(int id,long delay,Runnable action){
        long due=port.now()+delay;
        port.later(delay,()->{
            if(!valid(id))return;
            if(port.now()>due+3000){cancel("таймер устарел после сна");return;}
            action.run();
        });
    }
    private boolean valid(int id){
        if(!busy||generation!=id)return false;
        if(!port.current()){cancel("изменились условия");return false;}
        return true;
    }
    private void attempt(int id,boolean repeat){
        if(!valid(id))return;
        if(automatic) {
            if(!repeat){
                if(port.now()>deadline){cancel("истекли 30 с ожидания");return;}
                String risk;
                try{
                    int s=port.source();
                    if(initial<0||Diagnostics.priorityId(initial))initial=s;
                    if(!Diagnostics.priorityId(s)){
                        if(s!=initial){cancel("источник изменился при ожидании");return;}
                        String policy=Diagnostics.sourceRule(s,port.replaceSource());
                        if(policy!=null){cancel(policy);return;}
                    }
                    risk=port.preflight();
                }catch(Exception e){risk="нет ZHLogic · "+e.getClass().getSimpleName();}
                if(risk!=null){
                    long remaining=deadline-port.now();
                    if(remaining<=0){cancel("истекло ожидание · "+risk);return;}
                    port.report("Ожидание · "+risk);
                    schedule(id,Math.min(2000,remaining),()->attempt(id,false));return;
                }
            }
            port.verify(()->step(id,0,repeat),()->{
                if(valid(id))cancel("авто пропущено · нет подтверждения USB-проекции");
            });
        } else step(id,0,repeat);
    }
    private void step(int id,int index,boolean repeat){
        if(!valid(id))return;
        try {
            int source=port.source();
            port.log("До вызова "+(index+1)+" · ID "+source);
            if(automatic&&index==0&&!repeat){
                if(port.now()>deadline){cancel("истекли 30 с ожидания");return;}
                if(source!=initial){cancel("смена источника во время запроса OHU");return;}
            }
            if(index==0){
                if(repeat&&source!=OFF){cancel("повтор пропущен · источник изменился");return;}
                before=source;
            }
            else if(source!=previous && source!=OFF){cancel("сторонняя смена источника");return;}
            String why=port.conflict(automatic,source);
            if(why!=null){cancel("команда заблокирована · "+why);return;}
            if(!valid(id))return;
            if(automatic&&index==0&&!repeat&&!port.reserve()){cancel("сессия уже обработана");return;}
            if(!valid(id))return;
            previous=source;
            long time;
            try{time=port.send();}
            catch(Exception failure){
                String error="ошибка вызова setCmd · "+failure.getClass().getSimpleName()+" · доставка не подтверждена";
                if(automatic)cancel(error);
                else {port.report(error);checks(id,repeat,port.returnedAt(),error);}
                return;
            }
            String interval=index==0?"":" · интервал "+(time-last)+" мс";
            last=time;
            long returned=port.returnedAt();
            port.report("Команда "+(index+1)+"/"+cfg.count+" отправлена"+interval+" · вызов завершён без исключения");
            if(index+1<cfg.count) {
                schedule(id,Math.max(0,cfg.gap-(port.now()-returned)),()->{
                    if(automatic)port.verify(()->step(id,index+1,repeat),()->{if(valid(id))cancel("нет USB-проекции");});
                    else step(id,index+1,repeat);
                });
            } else if(automatic) schedule(id,750,()->finish(id,repeat));
            else checks(id,repeat,returned,null);
        } catch(Exception e){cancel("ошибка · "+e.getClass().getSimpleName());}
    }
    private void checks(int id,boolean repeat,long returned,String error){
        for(int target:new int[]{100,500,1000,2000}){
            schedule(id,Math.max(0,returned+target-port.now()),()->checkAfter(id,repeat,returned,target,error));
        }
    }
    private void checkAfter(int id,boolean repeat,long returned,int target,String error){
        long elapsed=port.now()-returned;
        int value;
        try{value=port.source();}
        catch(Exception ex){
            port.log("После серии +"+target+" мс · факт "+elapsed+" мс · ошибка чтения "+ex.getClass().getSimpleName());
            if(target==2000)cancel("ошибка итогового чтения, звук не проверен");
            return;
        }
        port.log("После серии +"+target+" мс · факт "+elapsed+" мс · ID "+before+" → "+value+
            (value==before?" · источник остался прежним":" · источник изменился")+" · "+port.channel());
        if(target==2000){
            if(error==null)complete(id,repeat,value);
            else cancel(error+" · повтор отменён · звук не проверен");
        }
    }
    private void finish(int id,boolean repeat){
        if(!valid(id))return;
        try{
            int after=port.source();
            port.log("После серии · ID "+after);
            complete(id,repeat,after);
        } catch(Exception e){cancel("команда завершена, ошибка чтения · "+e.getClass().getSimpleName());}
    }
    private void complete(int id,boolean repeat,int after){
            String outcome=after==OFF?(before==OFF?"4097 уже был установлен":"переход на 4097 подтверждён чтением")
                :"переход на 4097 не подтверждён";
            port.report("Команда отправлена · "+before+" → "+after+" · "+outcome+" · звук не проверен");
            if(!repeat && cfg.retry>0 && after==OFF) {
                port.log("Одна дополнительная серия через "+cfg.retry/1000+" с");
                schedule(id,cfg.retry,()->attempt(id,true));
            } else {
                if(!repeat && cfg.retry>0)port.log("Повтор пропущен · источник не OFF");
                busy=false;
            }
    }
}
