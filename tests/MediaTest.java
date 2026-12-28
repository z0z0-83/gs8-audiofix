package org.example.gs8.audiofix;

/** Синтетика. Новые события из кабеля или кнопки на устройстве не генерируются. */
public final class MediaTest {
    static int checks;
    static void test(boolean ok){if(!ok)throw new AssertionError("case "+checks);checks++;}
    // Модель будущего арбитра. Не попадает в APK. Реального сообщения USER_PLAY в OHU не найдено.
    enum Event { BB_NEXT, BB_PREV, BB_PLAY_PAUSE, BB_VOICE, BB_VOICE_LONG, BB_VOICE_XLONG,
        BB_OWN_OFF, FOCUS_GAIN, FOCUS_LOSS, TRACK, DRIVEDECK_RESTORE, NAVIGATION_HUD,
        YANDEX_MAPS_GUIDANCE, SESSION_PLAYING, USER_PLAY, USER_PAUSE, END, CAMERA, REVERSE }
    static final class FutureOwner {
        long accepted=-1;
        int off,bb;
        void apply(Event e,long serial,boolean paired,boolean safe,boolean bbBusy){
            switch(e){
                case BB_NEXT:case BB_PREV:case BB_PLAY_PAUSE:case BB_VOICE:case BB_VOICE_LONG:case BB_VOICE_XLONG:bb++;return;
                case USER_PLAY:
                    if(serial<=accepted||!paired)return;
                    accepted=serial;
                    if(safe&&!bbBusy)off++;
                    return;
                default:return;
            }
        }
    }
    public static void main(String[] args){
        for(int old:new int[]{4096,4097})for(int id:new int[]{0,1,3}){
            PausePolicy p=new PausePolicy();p.reset(old);
            int k=p.event(old,id,100,true);
            test(k!=0);test(!p.valid(k,id,449));test(p.valid(k,id,450));test(!p.valid(k,id,1901));
            test(p.event(old,id,250,true)==0);
            test(!p.take(k,id,450,false,true,true));
            test(!p.take(k,id,450,true,false,true));
            test(!p.take(k,id,450,true,true,false));
            test(p.take(k,id,450,true,true,true));
            test(!p.take(k,id,451,true,true,true));
            p.event(id,4097,490,true);test(p.event(4097,id,1000,true)==0);
            p.playback(false);p.event(id,4097,1500,true);p.playback(true);
            test(p.event(4097,id,1800,true)!=0);
        }
        for(int i:new int[]{-1,2,4,5,6,7,8,9,10,11,12,13,14,15,4096,4097,4098,4099}){
            PausePolicy p=new PausePolicy();p.reset(4097);test(p.event(4097,i,0,true)==0);
        }
        for(int i=0;i<5;i++){
            PausePolicy p=new PausePolicy();p.reset(4097);
            int k=p.event(4097,0,0,true);
            if(i==0)p.reset(0);
            if(i==1)p.event(0,3,200,true);
            if(i==2)p.playback(false);
            if(i==3)p.invalidate();
            if(i==4)p.event(0,4097,180,true);
            test(!p.take(k,0,500,true,true,true));
        }
        PausePolicy p=new PausePolicy();p.reset(4097);
        test(p.event(4097,0,0,false)==0);
        p.reset(1);test(p.event(4097,3,0,true)==0);
        FutureOwner owner=new FutureOwner();
        for(Event e:Event.values())if(e!=Event.USER_PLAY)owner.apply(e,1,true,true,false);
        test(owner.bb==6&&owner.off==0);
        owner.apply(Event.USER_PLAY,2,false,true,false);
        owner.apply(Event.USER_PLAY,3,true,false,false);
        owner.apply(Event.USER_PLAY,4,true,true,true);
        test(owner.off==0);
        owner.apply(Event.USER_PLAY,5,true,true,false);
        owner.apply(Event.USER_PLAY,5,true,true,false);
        test(owner.off==1);
        System.out.println("PASS: "+checks+" media policy checks incl. synthetic future BB arbiter (test only)");
    }
}