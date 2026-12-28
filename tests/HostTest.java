package org.example.gs8.audiofix;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.session.*;
import com.logic.common.aidl.*;
import java.util.*;

class SessionAccess {static boolean ready=true;static Runnable changed;}
class Monitor {
    static final String PKG="com.andrerinas.headunitrevived";
    final android.os.Handler h=new android.os.Handler();
    final SharedPreferences prefs=new SharedPreferences();
    final PackageManager pm=new PackageManager();
    final MediaSessionManager manager=new MediaSessionManager();
    final ILogicInterface logic=new ILogicInterface();
    final Gate gate=new Gate(false);
    final Monitor engine=this;
    final Map<String,String> params=new HashMap<>();
    boolean stopping,busy,diagnosing,watching,projecting=true,ok=true;
    int id=4097,usb=1;
    long clock;
    Monitor(){
        gate.start(true);
        String[] pairs={"isInBackState","false","getAvmState","0","PowerManager.isInteractive","true",
          "AudioManager.getMode","0","AudioManager.isBluetoothScoOn","false","getStreamType","3",
          "priority","нет","streams","count=1 usage=1 contentType=2"};
        for(int i=0;i<pairs.length;i+=2)params.put(pairs[i],pairs[i+1]);
    }
    boolean mediaSafe(int n){return PausePolicy.conflict(n,key->key.equals("getSourceId")?""+id:params.get(key))==null;}
    MediaSessionManager getSystemService(Class<?> type){return manager;}
    PackageManager getPackageManager(){return pm;}
    void log(String s){if(s.contains("PRIVATE"))throw new AssertionError("Содержимое трека в журнале");}
    void refresh(){}
    int source(){return id;}
    int devices(){return usb;}
    long now(){return clock;}
    interface Answer {void done(boolean usb);}
    Answer answer;
    void ask(Answer next){answer=next;}
    void complete(){clock+=350;h.fire();if(answer!=null)answer.done(ok);}
}
public class HostTest {
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("host "+checks);checks++;}
    final Monitor m=new Monitor();
    final MediaController player=new MediaController();
    final ProjectionMedia app=new ProjectionMedia(m);
    HostTest(boolean pause,boolean show){
        m.manager.sessions.add(player);
        m.prefs.put("syncPause",pause);m.prefs.put("showTrack",show);
        app.configure();app.attach();m.clock=5000;
    }
    void edge(int id){int from=m.id;m.id=id;m.logic.sub.onEventChanged("onSourceChanged",""+id,""+from);}
    void none(){m.complete();check(player.count==0);app.close();}
    public static void main(String[] args){
        HostTest off=new HostTest(false,false);
        check(off.m.pm.state==0&&off.m.manager.listener==null&&off.m.logic.sub==null);
        HostTest watch=new HostTest(false,true);
        check(watch.app.track.contains("PRIVATE_TRACK")&&watch.app.image!=null);
        watch.edge(0);watch.none();
        check(watch.app.image==null&&watch.app.track.isEmpty()&&watch.m.logic.sub==null&&watch.player.cb==null);
        for(int old:new int[]{4096,4097})for(int id:new int[]{0,1,3}){
            HostTest t=new HostTest(true,false);Monitor m=t.m;
            m.id=old;t.app.configure();m.clock+=5100;
            check(t.app.track.isEmpty()&&t.app.image==null);
            t.edge(id);m.logic.sub.onEventChanged("onSourceChanged",""+id,""+old);
            check(t.player.count==0);m.complete();check(t.player.count==1);
            t.edge(4097);m.clock+=8000;t.edge(id);m.complete();check(t.player.count==1);
            t.app.close();
        }
        for(int i=0;i<27;i++){
            HostTest t=new HostTest(true,true);Monitor m=t.m;MediaController p=t.player;
            if(i==0)m.clock=3000;
            t.edge(1);
            switch(i){
                case 0:break;
                case 1:m.params.put("getAvmState","1");break;
                case 2:m.params.put("isInBackState","true");break;
                case 3:m.params.put("AudioManager.getMode","2");break;
                case 4:m.params.put("AudioManager.isBluetoothScoOn","true");break;
                case 5:m.params.put("getStreamType","10");break;
                case 6:m.params.put("priority","навигация");break;
                case 7:m.params.put("streams","count=2 usage=1 contentType=2 usage=1 contentType=2");break;
                case 8:m.logic.focus="-3";break;
                case 9:m.logic.third="14";break;
                case 10:m.logic.sub.onEventChanged("onFoucsStateChanged","-2","1");break;
                case 11:t.edge(4097);break;
                case 12:p.cb.onMetadataChanged(p.m);break;
                case 13:p.m.song="PRIVATE_CHANGED";break;
                case 14:p.cb.onSessionDestroyed();break;
                case 15:p.p.state=2;break;
                case 16:p.p.actions=0;break;
                case 17:m.manager.sessions.add(new MediaController());break;
                case 18:p.name="com.example.other";break;
                case 19:m.usb=0;break;
                case 20:m.ok=false;break;
                case 21:m.watching=true;break;
                case 22:m.clock+=1900;break;
                case 23:m.clock+=350;m.h.fire();t.app.detach();break;
                case 24:m.busy=true;break;
                case 25:m.prefs.put("syncPause",false);break;
                case 26:p.m.duration=0;break;
            }
            t.none();
        }
        HostTest h=new HostTest(true,true);
        h.edge(0);h.m.clock+=360;h.m.h.fire();
        SessionAccess.ready=false;SessionAccess.changed.run();h.none();
        System.out.println("PASS: "+checks+" host checks, real ProjectionMedia and Diagnostics, synthetic Android and ZHLogic");
    }
}
