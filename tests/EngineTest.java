package org.example.gs8.audiofix;
import java.util.*;
import java.io.*;
import java.nio.file.*;

public final class EngineTest implements Engine.Port,Observation.Input {
    long t; int src=4096,shots,reads,ends,checks;
    Journal fileLog;
    boolean usb=true,back,avm,phone,voice,sco,alert,noZh,replace,fail,unchanged;
    String music="count=1 usage=1 contentType=2",run="true",power="true",acc="true";
    final Engine e=new Engine(this);
    final TreeMap<Long,Runnable> queue=new TreeMap<>();
    final List<Long> calls=new ArrayList<>(),times=new ArrayList<>();
    final List<String> lines=new ArrayList<>();
    static final Engine.Config one=new Engine.Config(1,600,3,0);
    static int total;
    static void check(boolean ok){total++;if(!ok)throw new AssertionError("check "+total);}
    public long now(){return t;}
    public boolean reserve(){return usb;}
    public boolean replaceSource(){return replace;}
    public void later(long d,Runnable r){long at=t+d;while(queue.containsKey(at))at++;queue.put(at,r);}
    void next(){t=queue.firstKey();queue.pollFirstEntry().getValue().run();}
    void drain(){int limit=200;while(!queue.isEmpty()){check(--limit>0);next();}check(!e.busy);}
    public void verify(Runnable pass,Runnable error){checks++;if(usb)pass.run();else error.run();}
    public int source(){reads++;if(noZh)throw new IllegalStateException();return src;}
    public String preflight(){return data().reason(true);}
    public String conflict(boolean auto,int s){return data().reason(auto);}
    public long send()throws Exception{if(fail)throw new IOException();calls.add(t);if(!unchanged)src=4097;return t;}
    public long returnedAt(){return t;}
    public String channel(){times.add(t);return "3";}
    public boolean current(){return true;}
    public void log(String s){lines.add(s);}
    public void record(String s){lines.add(s);}
    public void report(String s){lines.add(s);if(fileLog!=null)fileLog.entry(s,100,t,true);}
    public Map<String,String> sample(){shots++;return Collections.singletonMap("id",""+src);}
    public void ended(){ends++;}
    Diagnostics data(){
        return Diagnostics.collect(key->{
            switch(key){
            case "getSourceId":return ""+src;
            case "isRunning":return run;
            case "isPowerOn":return power;
            case "isAccOn":return acc;
            case "isInBackState":return ""+back;
            case "getAvmState":return avm?"1":"0";
            case "getStreamType":return "3";
            case "priority":return voice?Diagnostics.priority(16):alert?Diagnostics.priority(4):"нет";
            case "streams":return music;
            case "PowerManager.isInteractive":return "true";
            case "AudioManager.getMode":return phone?"2":"0";
            case "AudioManager.isBluetoothScoOn":return ""+sco;
            default:throw new AssertionError(key);
            }
        },"g","проверено",usb?null:"не USB",replace);
    }
    void start(){e.project(true,one);}
    static void auto(){
        for(int i=0;i<5;i++){
            EngineTest f=new EngineTest();
            if(i==1)f.src=4097;
            if(i==2)f.music="count=0";
            if(i==3){f.music="count=3";f.acc="false";f.power=null;f.run="unknown";}
            if(i==4){f.src=1;f.replace=true;}
            f.start();for(int k=0;k<200;k++)f.start();f.drain();f.start();
            check(f.calls.equals(Arrays.asList(3000L))&&f.t==3750&&f.checks==1&&f.queue.isEmpty());
            check(f.lines.toString().contains("звук не проверен"));
        }
        for(int src:new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,15,4098,4099,-1,88}){
            EngineTest f=new EngineTest();f.src=src;f.start();f.drain();check(f.calls.isEmpty());
            f=new EngineTest();f.src=src;f.replace=true;f.start();f.drain();
            check((f.calls.size()==1)==(src==0||src==1||src==3||src==9));
        }
        EngineTest f=new EngineTest();f.start();f.src=1;f.replace=true;f.drain();check(f.calls.isEmpty());
        f=new EngineTest();f.start();f.e.disconnect();f.drain();check(f.calls.isEmpty());
        f.start();f.drain();check(f.calls.size()==1);
        f=new EngineTest();f.start();f.usb=false;f.drain();check(f.calls.isEmpty());
        f=new EngineTest();f.start();f.t=20000;f.queue.pollFirstEntry().getValue().run();check(f.calls.isEmpty());
        f=new EngineTest();f.e.project(false,one);f.drain();check(f.calls.isEmpty());
        f=new EngineTest();f.e.project(true,new Engine.Config(3,600,0,5));f.drain();check(f.calls.size()==6);
        f=new EngineTest();f.e.project(true,new Engine.Config(2,600,60,0));f.next();f.e.disconnect();f.drain();
        check(f.calls.equals(Arrays.asList(60000L)));
        for(int i=0;i<9;i++){
            f=new EngineTest();f.back=i==0;f.avm=i==1;f.phone=i==2;f.sco=i==3;f.voice=i==4;f.alert=i==5;
            if(i==6)f.src=13;if(i==7)f.src=14;if(i==8)f.noZh=true;
            f.start();f.drain();check(f.calls.isEmpty()&&f.t==33000&&f.checks==0);
        }
        f=new EngineTest();f.avm=true;f.start();f.next();f.avm=false;f.drain();check(f.calls.equals(Arrays.asList(5000L)));
        f=new EngineTest();f.noZh=true;f.start();f.next();f.noZh=false;f.drain();check(f.calls.size()==1);
        for(int usage:new int[]{0,2,3,4,5,6,7,8,9,10,11,12,13,16,85})check(Diagnostics.priority(usage)!=null);
        check(Diagnostics.priority(1)==null);
        System.out.println("PASS: cold 4096/4097, media optional, stock policy, delay, priority, timeout, lost service, no loop");
    }
    static void sessions(){
        check(Gate.accessory(0x18d1,0x2d04)&&!Gate.accessory(0x18d1,0x2d02)&&!Gate.accessory(0x1314,0x1520));
        check(Gate.accepts("g",true,false,true,true,0));
        check(Gate.accepts("g",true,false,true,false,1));
        for(int n:new int[]{-1,0,2})check(!Gate.accepts("g",true,false,true,false,n));
        check(!Gate.accepts("g",true,true,true,true,1)&&!Gate.accepts("connected",true,false,true,true,1));
        check(!Gate.accepts("g",true,false,false,true,1)&&!Gate.accepts("g",false,false,true,true,1));
        Gate g=new Gate(false);check(g.start(false));g.spent=true;check(!g.start(true));
        g=new Gate(g.spent);check(!g.start(false));g.lost(100);
        check(!g.stable(2000)&&!g.start(true)&&!g.stable(9999));
        g.lost(10000);check(g.stable(14000)&&g.start(true)&&!g.start(true));
        System.out.println("PASS: early/late USB, self, ambiguity, persisted session, disconnect debounce and reconnect");
    }
    static void manual(){
        EngineTest f=new EngineTest();
        f.e.manual(one,false);f.drain();check(f.calls.isEmpty());
        f.e.manual(one,true);f.drain();check(f.calls.size()==1&&f.times.equals(Arrays.asList(100L,500L,1000L,2000L)));
        f=new EngineTest();f.e.manual(new Engine.Config(2,600,0,0),true);f.drain();check(f.calls.equals(Arrays.asList(0L,600L)));
        f=new EngineTest();f.fail=true;f.e.manual(one,true);f.drain();check(f.times.size()==4&&f.calls.isEmpty());
        f=new EngineTest();Observation w=new Observation(f);
        w.start();w.start();f.next();f.src=4097;f.drain();
        check(f.shots==151&&f.t==30000&&f.ends==1&&f.lines.size()==3&&f.calls.isEmpty());
        w.start();w.stop();f.drain();check(f.shots==152&&!w.active);
        System.out.println("PASS: manual consent, x2/600, 4 reads, exception, read-only observation");
    }
    static void files(File dir)throws Exception{
        Journal j=new Journal(dir);
        File n=new File(dir,"events.txt"),old=new File(dir,"events.old");
        EngineTest f=new EngineTest();
        for(String row:f.data().rows)check(!j.entry(row,100,100,true));
        for(String s:new String[]{"Запуск","Отметка","Снимок","OHU","Команда","Ошибка"})check(!j.entry(s,100,100,true));
        check(!n.exists()&&!old.exists());
        Files.write(n.toPath(),new byte[]{1,2});Files.write(old.toPath(),new byte[]{3});
        long time=n.lastModified();
        check(!j.entry("Отметка",200,200,true)&&j.bytes()==3&&n.lastModified()==time&&Files.readAllBytes(n.toPath())[1]==2);
        for(int mode=1;mode<=2;mode++){
            j.window.arm(mode,0,false);check(j.window.enabled(mode*900000-1));
            check(!j.entry("Авто",mode*900000,300,true));
        }
        j.window.arm(3,0,true);check(!j.window.enabled(200));j.window.end();
        LogWindow restored=new LogWindow();restored.mode=j.window.mode;restored.phase=j.window.phase;restored.until=j.window.until;
        check(restored.enabled(1000));restored.projection();restored.end();check(!restored.enabled(1200));
        check(!j.window.enabled(48*3600000L));
        j.window.arm(4,0,false);j.clear();
        check(j.entry("OHU",0,10,false)&&!j.entry("OHU",0,11,false));
        for(int i=0;i<200;i++)j.entry("rate"+i,0,15,true);
        check(!j.entry("limit",0,16,true));
        for(int i=0;i<5100;i++)j.entry("Проверка "+i+" 4097",0,2000+i*30,true);
        check(old.exists()&&n.length()<=131072&&old.length()<=131072&&j.tail().contains("5099"));
        ByteArrayOutputStream out=new ByteArrayOutputStream();j.copy(out);check(out.size()==j.bytes());
        j.clear();check(j.bytes()==0);
        Journal broken=new Journal(new File(dir,"missing/path"));broken.window.arm(4,0,false);
        check(!broken.entry("x",100,100,true)&&broken.failed);
        Journal full=new Journal(dir,file->new OutputStream(){public void write(int v)throws IOException{throw new IOException("ENOSPC");}});
        full.window.arm(4,0,false);f.fileLog=full;
        f.start();f.drain();check(f.calls.size()==1&&full.failed);
        System.out.println("PASS: disabled/legacy files, expiry, next boot, quota, rotation, export, storage error");
    }
    public static void main(String[] args)throws Exception{
        sessions();auto();manual();files(new File(args[0]));System.out.println("PASS: "+total+" assertions");
    }
}