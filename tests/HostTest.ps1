param([string]$Work,[string]$Jdk)
$ErrorActionPreference='Stop'
# Компиляция настоящего обработчика с локальными имитациями только в build, вне APK.
$source=@'
// FILE android/content/ComponentName.java
package android.content;
public class ComponentName {public ComponentName(Object x,Class<?> c){}}
// FILE android/content/SharedPreferences.java
package android.content;
public class SharedPreferences extends java.util.HashMap<String,Boolean>{public boolean getBoolean(String k,boolean fallback){return getOrDefault(k,fallback);}}
// FILE android/content/pm/PackageManager.java
package android.content.pm;
import android.content.ComponentName;
public class PackageManager {
    public static final int COMPONENT_ENABLED_STATE_ENABLED=1,COMPONENT_ENABLED_STATE_DISABLED=2,DONT_KILL_APP=1;
    public int state;
    public int getComponentEnabledSetting(ComponentName c){return state;}
    public void setComponentEnabledSetting(ComponentName c,int value,int flags){state=value;}
}
// FILE android/graphics/Bitmap.java
package android.graphics;
public class Bitmap {
    public boolean isRecycled(){return false;}
    public int getWidth(){return 300;} public int getHeight(){return 200;}
    public static Bitmap createScaledBitmap(Bitmap b,int w,int h,boolean f){if(w>144||h>144)throw new AssertionError();return b;}
}
// FILE android/media/MediaMetadata.java
package android.media;
import android.graphics.Bitmap;
public class MediaMetadata {
    public static final String METADATA_KEY_TITLE="a",METADATA_KEY_ARTIST="b",METADATA_KEY_DURATION="c",METADATA_KEY_ALBUM_ART="d";
    public String song="PRIVATE_TRACK";
    public long duration=30;
    public CharSequence getText(String k){return k.equals("a")?song:"PRIVATE_ARTIST";}
    public long getLong(String k){return duration;}
    public Bitmap getBitmap(String k){return new Bitmap();}
}
// FILE android/media/session/PlaybackState.java
package android.media.session;
public class PlaybackState {
    public static final int STATE_PLAYING=3,STATE_PAUSED=2,STATE_STOPPED=1,ACTION_PAUSE=2;
    public int state=3,actions=2;
    public int getState(){return state;} public long getActions(){return actions;}
}
// FILE android/media/session/MediaController.java
package android.media.session;
import android.media.MediaMetadata;
public class MediaController {
    public String name="com.andrerinas.headunitrevived";
    public int count;
    public String getPackageName(){return name;}
    public Object getSessionToken(){return this;}
    public PlaybackState p=new PlaybackState();
    public MediaMetadata m=new MediaMetadata();
    public PlaybackState getPlaybackState(){return p;}
    public MediaMetadata getMetadata(){return m;}
    public static class Callback {
        public void onSessionDestroyed(){} public void onPlaybackStateChanged(PlaybackState s){} public void onMetadataChanged(MediaMetadata m){}
    }
    public Callback cb;
    public void registerCallback(Callback c,android.os.Handler h){cb=c;}
    public void unregisterCallback(Callback c){cb=null;}
    public class TransportControls {public void pause(){count++;}}
    public TransportControls getTransportControls(){return new TransportControls();}
}
// FILE android/media/session/MediaSessionManager.java
package android.media.session;
import java.util.*;
import android.content.ComponentName;
public class MediaSessionManager {
    public List<MediaController> sessions=new ArrayList<>();
    public interface OnActiveSessionsChangedListener{void onActiveSessionsChanged(List<MediaController> list);}
    public OnActiveSessionsChangedListener listener;
    public void addOnActiveSessionsChangedListener(OnActiveSessionsChangedListener l,ComponentName c,android.os.Handler h){listener=l;}
    public void removeOnActiveSessionsChangedListener(OnActiveSessionsChangedListener l){listener=null;}
    public List<MediaController> getActiveSessions(ComponentName c){return sessions;}
}
// FILE android/os/Handler.java
package android.os;
public class Handler {
    public Runnable pending;
    public void post(Runnable r){r.run();}
    public void postDelayed(Runnable r,long delay){if(delay!=350)throw new AssertionError();pending=r;}
    public void fire(){Runnable r=pending;pending=null;if(r!=null)r.run();}
}
// FILE com/logic/common/aidl/ILogicCallback.java
package com.logic.common.aidl;
public interface ILogicCallback{
    void onEventChanged(String event,String value,String extra);
    abstract class Stub implements ILogicCallback{}
}
// FILE com/logic/common/aidl/ILogicInterface.java
package com.logic.common.aidl;
public class ILogicInterface{
    public ILogicCallback sub;
    public String focus="1",third="4096";
    public void registerLogicCallback(int n,ILogicCallback s){if(n!=2||sub!=null)throw new AssertionError();sub=s;}
    public void unregisterLogicCallback(int n,ILogicCallback s){if(n!=2||sub!=s)throw new AssertionError();sub=null;}
    public String getValue(String name,String arg){
        if(arg!=null)throw new AssertionError();
        if(name.equals("getFocusState"))return focus;
        if(name.equals("getThirdSourceId"))return third;
        throw new AssertionError();
    }
}
'@
$dir=Join-Path $Work 'host'
$inputs=foreach($part in ($source -split '// FILE ')){
 if(!$part){continue}
 $pair=$part -split "\r?\n",2
 $file=Join-Path $dir $pair[0]
 [void][IO.Directory]::CreateDirectory((Split-Path $file))
 [IO.File]::WriteAllText($file,$pair[1],[Text.UTF8Encoding]::new($false))
 $file
}
& "$Jdk/bin/javac.exe" -J-XX:-UsePerfData -encoding UTF-8 -d $dir @inputs src/ProjectionMedia.java src/PausePolicy.java src/Gate.java src/Diagnostics.java tests/HostTest.java
if($LASTEXITCODE){throw 'host compile'}
& "$Jdk/bin/java.exe" -XX:-UsePerfData -cp $dir org.example.gs8.audiofix.HostTest
if($LASTEXITCODE){throw 'host test'}
