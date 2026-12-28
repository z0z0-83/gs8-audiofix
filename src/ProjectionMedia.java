package org.example.gs8.audiofix;

import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import com.logic.common.aidl.ILogicCallback;
import com.logic.common.aidl.ILogicInterface;
import java.util.List;

/** Только домен источника. Нет обработки кнопок, запроса фокуса, отправки PLAY или смены ID. */
final class ProjectionMedia {
    static boolean enabled(SharedPreferences p){
        return p.getBoolean("syncPause",false)||p.getBoolean("showTrack",false);
    }
    private final Monitor host;
    private final ComponentName access;
    private final PausePolicy policy=new PausePolicy();
    private final MediaSessionManager manager;
    private final Handler h;
    private final Runnable accessChange;
    private MediaSessionManager.OnActiveSessionsChangedListener listener;
    private MediaController target;
    private MediaController.Callback callback;
    private ILogicInterface registered;
    private ILogicCallback subscription;
    private int cycle;
    private boolean playing,real;
    private long trackChange,settleUntil;
    private String song="",singer="";
    private long duration;
    volatile String state="",track="",outcome="";
    volatile Bitmap image;
    ProjectionMedia(Monitor owner){
        host=owner;h=host.h;
        manager=host.getSystemService(MediaSessionManager.class);
        access=new ComponentName(host,SessionAccess.class);
        accessChange=()->h.post(()->{if(!host.stopping)configure();});
    }
    private boolean sync(){return host.prefs.getBoolean("syncPause",false);}
    private boolean show(){return host.prefs.getBoolean("showTrack",false);}
    private boolean connected(){
        return !host.stopping&&host.gate.active&&host.projecting&&SessionAccess.ready&&enabled(host.prefs);
    }
    void configure(){
        detach();
        boolean enable=enabled(host.prefs);
        SessionAccess.changed=enable?accessChange:null;
        try{
            PackageManager pm=host.getPackageManager();
            int component=pm.getComponentEnabledSetting(access);
            if(enable&&component!=PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                pm.setComponentEnabledSetting(access,PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP);
            if(!enable&&component==PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                pm.setComponentEnabledSetting(access,PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP);
            if(enable)attach();
        }catch(RuntimeException refused){state="Системный доступ недоступен";}
        host.refresh();
    }
    void attach(){
        if(!enabled(host.prefs)||host.stopping)return;
        if(!connected()){
            state=SessionAccess.ready?"Ожидание USB-проекции":"Нет доступа к медиасессиям";
            host.refresh();return;
        }
        try{
            if(listener==null){
                int id=cycle;
                listener=list->{if(id==cycle&&connected())select(list);};
                manager.addOnActiveSessionsChangedListener(listener,access,h);
                select(manager.getActiveSessions(access));
            }
            if(registered==null&&host.logic!=null)subscribe();
        }catch(Exception e){
            detach();state="Не удалось подписаться · "+e.getClass().getSimpleName();host.log(state);
        }
    }
    private void subscribe()throws Exception{
        int id=cycle;
        subscription=new ILogicCallback.Stub(){
            @Override public void onEventChanged(String event,String value,String extra){
                if(("onFoucsStateChanged".equals(event)&&!"1".equals(value))||
                        ("onThirdSourceChanged".equals(event)&&!"4096".equals(value))){
                    h.post(()->{if(id==cycle)policy.invalidate();});return;
                }
                if(!"onSourceChanged".equals(event))return;
                final long when=host.now();
                h.post(()->{
                    if(id!=cycle||!connected())return;
                    try{edge(Integer.parseInt(extra),Integer.parseInt(value),when);}
                    catch(RuntimeException malformed){policy.reset(-1);host.log("Источник · некорректное событие");}
                });
            }
        };
        registered=host.logic;
        registered.registerLogicCallback(2,subscription);
        int start=host.source();policy.reset(start);settleUntil=host.now()+4000;
        host.log("Медиа · подписка ZHLogic 2 · начальный ID "+start);
    }
    void detach(){
        cycle++;policy.reset(-1);
        if(registered!=null)try{registered.unregisterLogicCallback(2,subscription);}catch(Exception ignored){}
        registered=null;subscription=null;
        if(listener!=null)try{manager.removeOnActiveSessionsChangedListener(listener);}catch(RuntimeException ignored){}
        listener=null;unbind();outcome="";state="Ожидание USB-проекции";
    }
    void close(){if(SessionAccess.changed==accessChange)SessionAccess.changed=null;detach();}
    private void unbind(){
        if(target!=null&&callback!=null)try{target.unregisterCallback(callback);}catch(RuntimeException ignored){}
        target=null;callback=null;playing=real=false;song=singer="";duration=0;track="";image=null;trackChange++;policy.invalidate();
    }
    private MediaController sole(List<MediaController> list){
        MediaController found=null;
        if(list!=null)for(MediaController c:list)if(Monitor.PKG.equals(c.getPackageName())){
            if(found!=null)return null;
            found=c;
        }
        return found;
    }
    private void select(List<MediaController> list){
        try{
            MediaController next=sole(list);
            if(next!=null&&target!=null&&target.getSessionToken().equals(next.getSessionToken()))return;
            unbind();
            if(next==null){state="Нет единственной активной сессии OHU";host.refresh();return;}
            target=next;
            callback=new MediaController.Callback(){
                @Override public void onSessionDestroyed(){
                    if(target==next){unbind();state="Сессия OHU закрыта";host.refresh();}
                }
                @Override public void onPlaybackStateChanged(PlaybackState s){
                    if(target==next&&connected())status(s);
                }
                @Override public void onMetadataChanged(MediaMetadata meta){
                    if(target==next&&connected())metadata(meta);
                }
            };
            target.registerCallback(callback,h);
            status(target.getPlaybackState());metadata(target.getMetadata());
        }catch(RuntimeException e){unbind();state="Сессия недоступна";host.refresh();}
    }
    private static boolean playable(PlaybackState s){
        return s!=null&&s.getState()==PlaybackState.STATE_PLAYING&&(s.getActions()&PlaybackState.ACTION_PAUSE)!=0;
    }
    private void status(PlaybackState s){
        boolean was=playing;playing=playable(s);policy.playback(playing);
        state=s==null?"Состояние OHU неизвестно":s.getState()==PlaybackState.STATE_PLAYING?
            "OHU · воспроизведение":s.getState()==PlaybackState.STATE_PAUSED?"OHU · пауза":
            s.getState()==PlaybackState.STATE_STOPPED?"OHU · остановлено":"OHU · состояние "+s.getState();
        if(was!=playing)host.log("Медиа · "+state+" · PAUSE="+playing);
        else host.refresh();
    }
    private static String field(MediaMetadata m,String key){
        CharSequence value=m.getText(key);
        if(value==null)return "";
        return value.subSequence(0,Math.min(96,value.length())).toString().replace('\n',' ').replace('\r',' ').trim();
    }
    private static boolean hasTrack(MediaMetadata m){
        return m!=null&&m.getLong(MediaMetadata.METADATA_KEY_DURATION)>0&&
            !field(m,MediaMetadata.METADATA_KEY_TITLE).isEmpty()&&!field(m,MediaMetadata.METADATA_KEY_ARTIST).isEmpty();
    }
    private boolean unchanged(MediaMetadata m){
        return hasTrack(m)&&
            m.getLong(MediaMetadata.METADATA_KEY_DURATION)==duration&&
            field(m,MediaMetadata.METADATA_KEY_TITLE).equals(song)&&
            field(m,MediaMetadata.METADATA_KEY_ARTIST).equals(singer);
    }
    private void metadata(MediaMetadata m){
        song=singer="";duration=0;
        trackChange++;policy.invalidate();track="";image=null;real=false;
        try{
            real=hasTrack(m);
            if(real){song=field(m,MediaMetadata.METADATA_KEY_TITLE);singer=field(m,MediaMetadata.METADATA_KEY_ARTIST);
                duration=m.getLong(MediaMetadata.METADATA_KEY_DURATION);}
            if(show()&&m!=null){
                String title=field(m,MediaMetadata.METADATA_KEY_TITLE);
                String artist=field(m,MediaMetadata.METADATA_KEY_ARTIST);
                track=title+(artist.isEmpty()?"":"  ·  "+artist);
                Bitmap art=m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if(art!=null&&!art.isRecycled()){
                    float f=Math.min(1f,144f/Math.max(art.getWidth(),art.getHeight()));
                    image=Bitmap.createScaledBitmap(art,Math.max(1,(int)(art.getWidth()*f)),
                        Math.max(1,(int)(art.getHeight()*f)),true);
                }
            }
        }catch(RuntimeException invalid){real=false;image=null;}
        host.log("Медиа · поля трека с длительностью "+(real?"есть":"не подтверждены")+" · обложка в AudioFix="+(image!=null));
    }
    private boolean free(){
        return connected()&&sync()&&registered==host.logic&&registered!=null&&target!=null&&playing&&real&&
            !host.engine.busy&&!host.diagnosing&&!host.watching&&!host.busy;
    }
    private void note(String message){outcome=message;host.log("Синхронизация · "+message);}
    private boolean safe(int id){
        try{
            if(!free()||host.source()!=id)return false;
            if(!"4096".equals(registered.getValue("getThirdSourceId",null))||
                !"1".equals(registered.getValue("getFocusState",null)))return false;
            return host.mediaSafe(id);
        }catch(Exception failure){return false;}
    }
    private void edge(int old,int id,long when){
        host.log("ZHLogic · onSourceChanged "+old+" → "+id);
        // Дать завершиться паре OFF и возможному возврату источника со стороны BB.
        if(PausePolicy.carlinkCandidate(id))settleUntil=when+4000;
        boolean stable=when>=settleUntil;
        int key=policy.event(old,id,when,stable&&free());
        try{if(host.source()!=id){policy.invalidate();return;}}catch(Exception e){policy.invalidate();return;}
        host.refresh();
        if(key==0){
            if(sync()&&PausePolicy.carlinkCandidate(old)&&PausePolicy.stock(id)&&!stable)
                note("Пропуск · первые 4 с после подписки или смены на OFF");
            else if(sync()&&PausePolicy.carlinkCandidate(old)&&PausePolicy.stock(id)&&!free())
                note("Пропуск · нет подтверждённого трека с паузой или идёт операция");
            return;
        }
        if(!safe(id)){policy.invalidate();note("Пропуск · приоритет или состояние ГУ");return;}
        long trackId=trackChange;
        int session=cycle;
        MediaController selected=target;
        h.postDelayed(()->{
            if(session!=cycle||!free()||!policy.valid(key,id,host.now()))return;
            host.ask(ok->h.post(()->{
                if(session!=cycle||!free()||!policy.valid(key,id,host.now()))return;
                try{
                    MediaController fresh=sole(manager.getActiveSessions(access));
                    boolean allowed=ok&&safe(id);
                    boolean same=fresh!=null&&target==selected&&trackId==trackChange&&
                        fresh.getSessionToken().equals(selected.getSessionToken())&&playable(fresh.getPlaybackState())&&unchanged(fresh.getMetadata());
                    if(!policy.take(key,id,host.now(),ok,same,allowed&&free()&&host.devices()==1)){
                        note("Пропуск · изменились USB, сессия или приоритет");return;
                    }
                    fresh.getTransportControls().pause();
                    note("Пауза передана OHU · результат на коробке не подтверждён");
                }catch(RuntimeException ex){policy.invalidate();note("Ошибка паузы · "+ex.getClass().getSimpleName());}
            }));
        },PausePolicy.DELAY);
    }
}
