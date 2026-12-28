package org.example.gs8.audiofix;
import android.app.*;
import android.hardware.usb.*;
import android.provider.Settings;
import android.content.*;
import android.os.*;
import android.media.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import org.json.JSONObject;
import com.logic.common.aidl.ILogicInterface;

public final class Monitor extends Service implements Engine.Port,Observation.Input {
    static final String PKG="com.andrerinas.headunitrevived", EVENT=PKG+".SESSION_STATE",
        QUERY="com.andrerinas.openheadunit.ACTION_QUERY_STATE";
    final class Local extends Binder {Monitor get(){return Monitor.this;}}
    final Local local=new Local();
    volatile ProjectionMedia media;
    static boolean background(SharedPreferences p){
        return p.getBoolean("auto",false)||p.getBoolean("boot",false)||ProjectionMedia.enabled(p);
    }
    final Engine engine=new Engine(this);
    HandlerThread worker;
    Handler h,timers;
    Journal journal;
    SharedPreferences prefs;
    ILogicInterface logic;
    boolean bound,ready,viewer,closed,projecting;
    volatile boolean foreground;
    volatile String diag="Выключено",size="—";
    volatile int selected;
    Gate gate;
    int boot,lossToken;
    boolean approved,losing;
    LogWindow window;
    Runnable expiry;
    final Handler ui=new Handler(Looper.getMainLooper());
    volatile boolean stopping;
    int eventNo,sessionEpoch;
    volatile int epoch;
    volatile Runnable listener;
    volatile boolean busy,diagnosing,watching;
    final Observation watch=new Observation(this);
    static final String WATCH="org.example.gs8.audiofix.WATCH";
    long returned;
    
    String passive;
    volatile String details="";
    String reply="нет ответа", replyText="Нет свежего запроса", event="не наблюдалось";
    String ohuBlock="нет подтверждения USB-проекции";
    long replyAt=-1;
    volatile String zh="Ожидание",ohu="Запрос…",src="—",last="—",result="Команд не было",tail="",notice="";
    volatile int sourceId=-1;
    public IBinder onBind(Intent intent){return local;}
    public void onCreate(){
        super.onCreate();
        worker=new HandlerThread("AudioFix");worker.start();h=new Handler(worker.getLooper());timers=new Handler(worker.getLooper());
        h.post(()->{
            prefs=getSharedPreferences("cfg4",0);journal=new Journal(getFilesDir());window=journal.window;
            try{boot=Settings.Global.getInt(getContentResolver(),Settings.Global.BOOT_COUNT,-1);}
            catch(RuntimeException denied){boot=-1;}
            boolean reboot=boot>=0&&prefs.getInt("bootNumber",boot)!=boot;
            window.mode=prefs.getInt("diag",0);window.phase=prefs.getInt("phase",0);window.until=prefs.getLong("until",0);
            gate=new Gate(!reboot&&prefs.getBoolean("used",false));
            if(reboot){window.end();persist();}
            updateWindow();
            log("Запуск GS8 AudioFix 0.5");
            if(stopping)return;
            IntentFilter f=new IntentFilter(EVENT);
            f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
            registerReceiver(events,f,null,h);ready=true;
            media=new ProjectionMedia(this);media.configure();
            bindLogic();discover();
            for(int delay:new int[]{4500,13500})h.postDelayed(()->{
                if(!stopping&&!gate.active&&!watching&&!losing&&(prefs.getBoolean("auto",false)||ProjectionMedia.enabled(prefs)))discover();
            },delay);
        });
    }
    public int onStartCommand(Intent i,int flags,int id){
        SharedPreferences cfg=getSharedPreferences("cfg4",0);
        boolean persistent=background(cfg);
        if(!persistent&&!watching){stopSelf(id);return START_NOT_STICKY;}
        if(!foreground){
            NotificationManager m=getSystemService(NotificationManager.class);
            m.createNotificationChannel(new NotificationChannel("monitor","Наблюдение OHU",NotificationManager.IMPORTANCE_LOW));
            PendingIntent p=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
            startForeground(1,new Notification.Builder(this,"monitor").setSmallIcon(R.drawable.ic_audio)
                .setContentTitle("GS8 AudioFix").setContentText("Диагностика источника и OHU")
                .setContentIntent(p).setOngoing(true).build());
            foreground=true;
        }
        if(i!=null&&WATCH.equals(i.getAction()))h.post(()->{
            if(!watching||stopping||watch.active)return;
            if(engine.busy||diagnosing){ended();return;}
            passive=reply;
            probe(null);
            notice="Идёт наблюдение · 30 с · только чтение";
            watch.start();refresh();
        });
        h.post(this::refresh);
        return persistent?START_STICKY:START_NOT_STICKY;
    }
    void applyBackground(boolean enabled){
        if(enabled){try{startForegroundService(new Intent(this,Monitor.class));}catch(RuntimeException e){h.post(()->error(e));}}
        else if(!watching){stopForeground(true);foreground=false;stopSelf();}
    }
    public void onDestroy(){
        stopping=true;epoch++;
        h.post(()->{
            closed=true;watch.stop();engine.cancel("служба остановлена");
            if(media!=null)media.close();
            if(ready)unregisterReceiver(events);
            if(bound)unbindService(connection);
            log("Отключение ZHLogic · завершение службы");worker.quit();
        });
        super.onDestroy();
    }
    void bindLogic(){
        if(bound||stopping)return;
        try{
            Intent i=new Intent().setComponent(new ComponentName("com.zhonghong.logic","com.zhonghong.logic.service.LogicService"));
            bound=bindService(i,connection,BIND_AUTO_CREATE);
            zh=bound?"Подключение…":"Сервис недоступен";log("ZHLogic · "+zh);
        }catch(Exception e){zh="Ошибка подключения";error(e);}
    }
    final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){h.post(()->{
            if(stopping)return;
            try{
                if(!"com.logic.common.aidl.ILogicInterface".equals(b.getInterfaceDescriptor()))
                    throw new IllegalStateException();
                logic=ILogicInterface.Stub.asInterface(b);zh="Подключён";log("ZHLogic подключён");read();media.attach();
                refresh();
            }catch(Exception e){zh="Ошибка интерфейса";error(e);}
        });}
        public void onServiceDisconnected(ComponentName n){lost(false);}
        public void onBindingDied(ComponentName n){lost(true);}
        public void onNullBinding(ComponentName n){lost(true);}
        void lost(boolean release){
            epoch++;h.post(()->{
                if(ProjectionMedia.enabled(prefs))media.detach();
                logic=null;src="—";sourceId=-1;zh="Отключён";engine.cancel("ZHLogic отключён");
                if(release&&bound&&!closed){unbindService(this);bound=false;}
                log("ZHLogic отключён");
            });
        }
    };
    void read(){
        if(logic==null){bindLogic();log("Чтение · ожидание ZHLogic");return;}
        try{log("Чтение · источник "+source());}
        catch(Exception e){src="Недоступен";sourceId=-1;error(e);}
    }
    void check(){h.post(()->{if(!engine.busy&&!diagnosing&&!watching){read();ask(null);}});}
    void error(Exception e){report("Ошибка · "+e.getClass().getSimpleName());}
    void refresh(){
        busy=engine.busy||diagnosing||watching;
        Runnable r=listener;if(r!=null)r.run();
    }
    private void persist(){
        // Минимальная защита от дублей, без истории или идентификатора USB.
        boolean ok=false;
        try{
            ok=prefs.edit().putInt("bootNumber",boot).putBoolean("used",gate.spent)
                .putInt("diag",window.mode).putInt("phase",window.phase).putLong("until",window.until).commit();
        }catch(RuntimeException ignored){}
        if(!ok)notice="Настройки не сохранены · защита от дублей только до остановки службы";
    }
    void updateWindow(){
        if(expiry!=null)h.removeCallbacks(expiry);
        long now=System.currentTimeMillis();
        if(window.mode!=0&&!window.valid(now)){window.arm(0,0,false);persist();}
        selected=window.mode;diag=LogWindow.NAMES[selected];
        if(selected==LogWindow.NEXT)diag+=window.phase==LogWindow.SKIP_CURRENT?" · ожидание":window.phase==LogWindow.RECORDING?" · запись":" · подготовка";
        if(window.until>0){
            diag+=" · до "+journal.stamp(window.until).substring(5,16);
            expiry=()->{updateWindow();refresh();};
            h.postDelayed(expiry,Math.max(1,window.until-now));
        }
    }
    private void entry(String s,boolean important){
        try{
            if(journal.entry(s,System.currentTimeMillis(),now(),important)&&viewer){
                size=journal.bytes()+" Б";
                if(tail.length()>14000)tail=tail.substring(tail.length()-10000);
                tail+=journal.stamp()+"  "+s+"\n";
            }
            if(journal.failed)notice="Ошибка журнала · проверьте свободное место";
        }catch(RuntimeException e){notice="Ошибка журнала";}
    }
    public void log(String s){entry(s,false);refresh();}
    public void report(String s){if(s.startsWith("Ожидание · ")&&s.equals(result))return;result=s;entry(s,true);refresh();}
    void showLog(boolean visible){h.post(()->{
        viewer=visible;
        if(window.mode!=0&&!window.valid(System.currentTimeMillis())){updateWindow();refresh();}
        if(visible)try{tail=journal.tail();size=journal.bytes()+" Б";refresh();}
        catch(IOException e){notice="Ошибка чтения журнала";refresh();}
    });}
    void clear(){h.post(()->{if(watching||engine.busy||diagnosing){notice="Сначала завершите операцию";refresh();return;}try{journal.clear();tail="";size="0 Б";notice="Журнал очищен";refresh();}
        catch(IOException e){error(e);}});}
    void export(Uri uri){h.post(()->{
        try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
            if(out==null)throw new IOException();journal.copy(out);notice="Журнал сохранён";
        }catch(Exception e){notice="Ошибка экспорта · "+e.getClass().getSimpleName();}
        refresh();
    });}
    void mark(boolean heard){
        long pressed=System.currentTimeMillis();
        h.post(()->{
            notice=heard?"Звук появился":"Звука нет";
            String title="Отметка "+journal.stamp(pressed)+" · "+(heard?"пользователь подтвердил появление звука":"Звука нет");
            result=heard?"Результат подтверждён пользователем · звук появился":"Отметка пользователя · звука нет";
            if(!window.enabled(pressed))notice+=" · только на экране, запись выключена";
            record(title);
            snapshot(title);
            if(!watching)probe(title);
        });
    }
    void observe(){
        if(busy||watching||stopping)return;
        watching=true;busy=true;
        try{startForegroundService(new Intent(this,Monitor.class).setAction(WATCH));}
        catch(RuntimeException e){watching=false;h.post(()->error(e));}
    }
    public void ended(){
        watching=false;
        notice=window.enabled(System.currentTimeMillis())?"Наблюдение завершено · см. журнал":"Наблюдение завершено · запись выключена";
        refresh();
        new Handler(Looper.getMainLooper()).post(()->{
            if(!stopping&&!watching&&!background(prefs))applyBackground(false);
        });
    }
    public void record(String s){
        if(watch.active||s.startsWith("Итог · ")){
            if(s.startsWith("Начало · "))details="";
            if(details.length()>12000)details=details.substring(details.length()-8500);
            details+=s+"\n";
        }
        entry(s,true);refresh();
    }
    private String value(String key){
        try{
            String v=readParameter(key);
            if(v==null)return "<null>";
            return v.substring(0,Math.min(v.length(),320)).replace('\n',' ').replace('\r',' ');
        }catch(Exception e){return "Ошибка "+e.getClass().getSimpleName();}
    }
    public String channel(){
        return "getStreamType="+value("getStreamType")+" · mode="+value("AudioManager.getMode")+
            " · SCO="+value("AudioManager.isBluetoothScoOn")+" · "+value("streams");
    }
    public long returnedAt(){return returned;}
    public Map<String,String> sample(){
        Map<String,String> r=new LinkedHashMap<>();
        String v=value("getSourceId");
        try{sourceId=Integer.parseInt(v.trim());}catch(NumberFormatException e){sourceId=-1;}
        src=sourceId<0?"Недоступен":Diagnostics.label(sourceId)+" · ID "+sourceId;
        r.put("getSourceId",v);
        r.put("getStreamType",value("getStreamType"));
        r.put("CAR_RUN/isRunning",value("isRunning"));
        r.put("POWER_STATE/isPowerOn",value("isPowerOn"));
        r.put("ACC_STATE/isAccOn",value("isAccOn"));
        r.put("AVM",value("getAvmState"));
        r.put("задний ход",value("isInBackState"));
        r.put("потоки",value("streams"));
        r.put("приоритет",priority);
        r.put("AudioManager.getMode",value("AudioManager.getMode"));
        r.put("SCO",value("AudioManager.isBluetoothScoOn"));
        r.put("OHU",passive+" / событие "+event);
        return r;
    }
    private void probe(String mark){
        ask(ok->{passive=reply;if(mark!=null)record(mark+" · уточнение OHU · "+reply);});
    }
    Engine.Config config(){return new Engine.Config(prefs.getInt("count",1),prefs.getInt("gap",600),
        prefs.getInt("wait",3),prefs.getBoolean("retry",false)?prefs.getInt("delay",10):0);}
    void settingsChanged(int mode,boolean reset){
        epoch++;
        h.post(()->{
            timers.removeCallbacksAndMessages(null);engine.cancel("настройки изменены");
            if(reset||mode!=window.mode){
                window.arm(mode,System.currentTimeMillis(),gate.active);
                persist();updateWindow();
            }
            if(gate.active&&!gate.spent&&prefs.getBoolean("auto",false)){
                gate.spent=true;persist();result="Авто готово к следующему подключению";
            }
            media.configure();
            log("Настройки сохранены");refresh();
        });
    }
    void manual(int n,int expected,boolean confirmed){
        h.post(()->{
            if(engine.busy||diagnosing||watching||stopping){refresh();return;}
            if(expected<0||sourceId!=expected){record("Команда заблокирована · проверьте источник заново");result="Проверьте источник заново";refresh();return;}
            manualExpected=expected;sessionEpoch=epoch;
            engine.manual(n==0?config():new Engine.Config(n,600,0,0),confirmed);refresh();
        });
    }
    int manualExpected=-1;
    void leave(){h.post(()->{if(engine.busy&&!engine.automatic){engine.cancel("экран закрыт");refresh();}});}
    void stopSeries(){epoch++;h.post(()->{timers.removeCallbacksAndMessages(null);if(watching){if(watch.active)watch.stop();else ended();}engine.cancel("остановлено пользователем");refresh();});}
    int devices(){
        try{
            int n=0;
            for(UsbDevice d:getSystemService(UsbManager.class).getDeviceList().values())
                if(Gate.accessory(d.getVendorId(),d.getProductId()))n++;
            return n;
        }catch(RuntimeException denied){return -1;}
    }
    interface Answer {void done(boolean usb);}
    // Только адресный запрос может разрешить отправку. Событие служит сигналом начала и отмены.
    void ask(Answer next){
        int seen=eventNo;long start=now();
        Intent q=new Intent(QUERY).setClassName(PKG,"com.andrerinas.openheadunit.automation.AutomationReceiver");
        final class Reply extends BroadcastReceiver implements Runnable{
            boolean done;
            public void run(){finish(null);}
            public void onReceive(Context c,Intent i){
                JSONObject j=null;
                try{if(getResultCode()==0)j=new JSONObject(getResultData());}catch(Exception ignored){}
                finish(j);
            }
            void finish(JSONObject j){
                if(done||stopping)return;
                done=true;h.removeCallbacks(this);
                if(seen!=eventNo){if(next!=null)next.done(false);return;}
                boolean usb=false;
                replyAt=now();
                try{
                    if(j==null||replyAt-start>4000||!Boolean.TRUE.equals(j.get("ok"))||
                        !QUERY.equals(j.getString("action"))||!(j.get("connected") instanceof Boolean)||
                        !(j.get("wireless") instanceof Boolean))throw new IllegalArgumentException();
                    boolean on=j.getBoolean("connected"),wireless=j.getBoolean("wireless");
                    String state=j.getString("state");
                    if(!state.matches("[a-zA-Z0-9_$]{1,40}"))throw new IllegalArgumentException();
                    boolean release="4.0.0".equals(j.optString("versionName"))&&j.optInt("versionCode")==123;
                    int count=devices();
                    usb=Gate.accepts(state,on,wireless,release,gate.live,count);
                    reply="state="+state+", connected="+on+", wireless="+wireless+", versionCode="+j.optInt("versionCode")+
                        ", AOA="+count+", событие USB="+gate.live;
                    replyText=Diagnostics.state(state,release);
                    ohuBlock=usb?null:!release?"неизвестная версия OHU":!on?"нет соединения":wireless?"Wi-Fi или self":
                        !"g".equals(state)&&!"TransportStarted".equals(state)?"проекция не началась":"нет подтверждения USB · устройств "+count;
                    ohu=usb?"Проекция USB · "+(gate.live?"событие":"по устройству"):replyText+" · "+ohuBlock;
                    if(!on&&release)replyText="Отключён";
                }catch(Exception e){
                    reply="ошибка или тайм-аут";ohu=replyText=ohuBlock="Нет ответа OHU";
                }
                log("OHU · ACTION_QUERY_STATE · "+reply+" · "+ohu);
                if(next!=null)next.done(usb);
            }
        }
        Reply r=new Reply();h.postDelayed(r,4000);
        try{sendOrderedBroadcast(q,null,r,h,-1,null,null);}catch(RuntimeException ex){r.run();}
    }
    private void discover(){
        int seen=eventNo;
        ask(usb->{
            if(seen!=eventNo||stopping)return;
            if(usb)project(false);
            else if("Отключён".equals(replyText)&&(gate.active||gate.spent||window.phase!=0))lost(false);
            else if(!gate.active&&prefs.getBoolean("auto",false))report("Ожидание OHU · "+ohuBlock);
        });
    }
    void project(boolean live){
        losing=false;lossToken++;projecting=true;
        boolean fresh=gate.start(live);
        media.attach();
        if(window.mode==LogWindow.NEXT&&window.phase==LogWindow.WAIT){
            window.projection();persist();updateWindow();
        }
        if(!fresh){
            if(!engine.busy&&gate.spent&&"Команд не было".equals(result))report("Операция пропущена · сессия уже учтена");
            return;
        }
        if(!prefs.getBoolean("auto",false))return;
        gate.spent=true;persist();
        if(watching||diagnosing||engine.busy){report("Операция пропущена · занято диагностикой");return;}
        approved=true;sessionEpoch=epoch;engine.project(true,config());refresh();
    }
    private void lost(boolean detached){
        projecting=false;approved=false;
        if(ProjectionMedia.enabled(prefs))media.detach();
        if(engine.automatic)epoch++;
        if(engine.automatic)timers.removeCallbacksAndMessages(null);
        engine.disconnect();
        gate.lost(now());
        if(losing)return;
        losing=true;
        int n=++lossToken;
        h.postDelayed(()->{
            if(stopping||n!=lossToken)return;
            ask(ok->{
                if(n!=lossToken||stopping)return;
                losing=false;
                if(ok){project(false);return;}
                if(!"Отключён".equals(replyText)&&!(detached&&devices()==0)){
                    log("Окончание сессии не подтверждено · защита сохранена");return;
                }
                if(gate.stable(now())){
                    log("Сессия OHU завершена");
                    window.end();persist();updateWindow();refresh();
                }
            });
        },Gate.DEBOUNCE);
        refresh();
    }
    final BroadcastReceiver events=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){
            if(stopping)return;
            try{
                if(!EVENT.equals(i.getAction())){
                    UsbDevice d=i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                    if(d==null||!Gate.accessory(d.getVendorId(),d.getProductId()))return;
                    if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(i.getAction())){
                        eventNo++;ohu="USB отключён";ohuBlock=ohu;log(ohu);lost(true);
                    }else if(!gate.active){
                        int seen=eventNo;
                        h.postDelayed(()->{if(!stopping&&seen==eventNo&&!gate.active)discover();},1800);
                    }
                    return;
                }
                String s=i.getStringExtra("state"),t=i.getStringExtra("transport");
                if(!Arrays.asList("connecting","connected","projecting","disconnected","failed").contains(s))return;
                if(!Arrays.asList("usb","wifi","self","unknown").contains(t))t="?";
                String data="state="+s+", transport="+t;
                if(data.equals(event)&&("projecting".equals(s)&&gate.active||losing))return;
                if("projecting".equals(s)&&"usb".equals(t)&&gate.active){
                    gate.live=true;event=data;log("SESSION_STATE · "+event);return;
                }
                eventNo++;event=data;ohu=Diagnostics.state(s,false)+" · "+t;
                ohuBlock="требуется подтверждение OHU";log("SESSION_STATE · "+event);
                if("projecting".equals(s)&&"usb".equals(t)){project(true);return;}
                if("disconnected".equals(s)||"failed".equals(s)||gate.active)lost(false);
                if("connected".equals(s)&&"usb".equals(t)&&(prefs.getBoolean("auto",false)||ProjectionMedia.enabled(prefs))){
                    int seen=eventNo;
                    h.postDelayed(()->{if(!stopping&&seen==eventNo&&!gate.active&&!watching)discover();},3500);
                }
            }catch(RuntimeException e){eventNo++;lost(false);error(e);}
        }
    };
    public boolean replaceSource(){return !prefs.getBoolean("syncPause",false)&&prefs.getBoolean("replace",false);}
    boolean mediaSafe(int id){
        priority="потоки не прочитаны";
        String risk=PausePolicy.conflict(id,this::readParameter);
        if(risk!=null)log("Медиа · блокировка · "+risk);
        return risk==null;
    }
    public String preflight(){
        if(!projecting||!prefs.getBoolean("auto",false))return "проекция неактивна";
        priority="потоки не прочитаны";
        Diagnostics d=Diagnostics.collect(this::readParameter,reply,replyText,null,replaceSource());
        return d.reason(true);
    }
    public boolean reserve(){boolean granted=approved;approved=false;return granted;}
    public void verify(Runnable pass,Runnable fail){
        int seen=eventNo;
        if(!current()||!projecting){fail.run();return;}
        ask(usb->h.post(()->{
            if(seen==eventNo&&usb&&current()&&projecting&&!watching&&prefs.getBoolean("auto",false))pass.run();
            else{
                log("Авто · "+(ohuBlock==null?"сеанс изменился":ohuBlock));fail.run();
                if(seen==eventNo&&"Отключён".equals(replyText))lost(false);
            }
            refresh();
        }));
    }
    public void later(long d,Runnable action){
        (watch.active?h:timers).postDelayed(()->{
            if(stopping)return;
            action.run();if(!watching)refresh();
        },d);
    }
    public boolean current(){return !stopping&&sessionEpoch==epoch;}
    public long now(){return SystemClock.elapsedRealtime();}
    public int source()throws Exception{
        if(logic==null){bindLogic();throw new IllegalStateException();}
        int id=Integer.parseInt(logic.getValue("getSourceId","").trim());
        sourceId=id;
        src=Diagnostics.label(id)+" · ID "+id;return id;
    }
    private String priority;
    private String readParameter(String key)throws Exception{
        AudioManager a=getSystemService(AudioManager.class);
        switch(key){
            case "PowerManager.isInteractive":return String.valueOf(getSystemService(PowerManager.class).isInteractive());
            case "AudioManager.getMode":return String.valueOf(a.getMode());
            case "AudioManager.isBluetoothScoOn":return String.valueOf(a.isBluetoothScoOn());
            case "priority":return priority;
            case "streams":
                priority="потоки не прочитаны";
                List<AudioPlaybackConfiguration> list=a.getActivePlaybackConfigurations();
                StringBuilder s=new StringBuilder("count="+list.size());
                String alert="нет";
                for(int i=0;i<list.size();i++){
                    AudioAttributes attr=list.get(i).getAudioAttributes();
                    String risk=Diagnostics.priority(attr.getUsage());
                    if(risk!=null&&"нет".equals(alert))alert="usage="+attr.getUsage()+" · "+risk;
                    if(i<8)s.append(" usage=").append(attr.getUsage()).append(" contentType=").append(attr.getContentType());
                }
                priority=alert;
                if(list.size()>8)s.append(" …");
                return s.toString();
            default:
                if(logic==null)throw new IllegalStateException();
                return logic.getValue(key,"getSourceId".equals(key)?"":null);
        }
    }
    void diagnose(){
        h.post(()->{
            if(engine.busy||diagnosing||watching||stopping)return;
            diagnosing=true;details="Запрашиваю OHU и параметры ГУ…";refresh();
            ask(ok->finishDiagnosis());
        });
    }
    private void finishDiagnosis(){
        try{snapshot("Полная диагностика · только чтение");}
        finally{diagnosing=false;refresh();}
    }
    private Diagnostics snapshot(String title){
        String time=journal.stamp();
        String age=replyAt<0?"запроса нет":"возраст ответа "+(now()-replyAt)+" мс";
        priority="потоки не прочитаны";
        Diagnostics d=Diagnostics.collect(this::readParameter,reply+" / "+event,replyText+" · "+age+(watching?" · наблюдение OHU "+passive:""),ohuBlock,replaceSource());
        sourceId=d.source;src=d.source<0?"Недоступен":Diagnostics.label(d.source)+" · ID "+d.source;
        String manual=d.reason(false),auto=d.reason(true);
        String header=title+" · "+time+"\nРучные проверки · "+(manual==null?"блокировок не обнаружено":manual)
            +"\nАвтопроверки · "+(auto==null?"блокировок не обнаружено":auto);
        StringBuilder text=new StringBuilder(header);
        for(String row:d.rows)text.append("\n\n").append(row);
        details=text.toString();
        entry(header.replace('\n',' '),true);
        for(String row:d.rows)entry(row.replace('\n',' '),true);
        refresh();return d;
    }
    public String conflict(boolean auto,int id)throws Exception{
        Diagnostics d=snapshot(auto?"Перед автоматической командой":"Перед ручной командой");
        String reason=d.reason(auto);
        if(reason!=null)return reason;
        if(!auto&&id!=manualExpected&&id!=4097)return "источник изменился после подтверждения";
        if(auto&&(!projecting||(!gate.live&&devices()!=1)||!prefs.getBoolean("auto",false)))return "нет активной проекции";
        if(d.source!=id||source()!=id)return "источник изменился во время проверки";
        return null;
    }
    public long send()throws Exception{
        returned=now();
        if(!current()||watching||logic==null||(engine.automatic&&(!projecting||!prefs.getBoolean("auto",false))))throw new IllegalStateException();
        result="Отправка setSourceId(4097)";refresh();
        String args="setCmd(\"setSourceId\",\"4097\",null)";
        last=journal.stamp();
        long sent=now();
        try{
            logic.setCmd("setSourceId","4097",null);
            returned=now();
            record(last+" · команда отправлена · "+args+" · возврат void без исключения · "+(returned-sent)+" мс · статус сервиса недоступен");
            return sent;
        }catch(Exception e){returned=now();record(last+" · "+args+" · "+("ServiceSpecificException".equals(e.getClass().getSimpleName())?
                "штатный сервис вернул ошибку ServiceSpecificException":
                "ошибка интерфейса ZHLogic · "+e.getClass().getSimpleName())+" · доставка не подтверждена");throw e;}

    }
}