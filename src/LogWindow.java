package org.example.gs8.audiofix;

// В настройках только режим, срок и стадия окна. Время истечения проверяется и при каждом событии.
final class LogWindow {
    static final int OFF=0,SHORT=1,LONG=2,NEXT=3,ALWAYS=4;
    static final int WAIT=0,SKIP_CURRENT=1,RECORDING=2;
    static final String[] NAMES={"Выключено","На 15 минут","На 30 минут","Следующая сессия OHU","До ручного отключения"};
    int mode,phase;
    long until;
    void arm(int value,long now,boolean active){
        mode=value;phase=active&&mode==NEXT?SKIP_CURRENT:WAIT;
        until=mode==NEXT?now+48*3600000L:mode==SHORT||mode==LONG?now+mode*900000L:0;
    }
    boolean valid(long now){
        return mode==ALWAYS||(mode>=SHORT&&mode<=NEXT&&now<until&&until-now<=(mode==NEXT?48*3600000L:mode*900000L));
    }
    boolean enabled(long now){return valid(now)&&!(mode==NEXT&&phase==SKIP_CURRENT);}
    void projection(){if(mode==NEXT&&phase==WAIT)phase=RECORDING;}
    void end(){
        if(mode!=NEXT)return;
        if(phase==RECORDING)arm(OFF,0,false);
        else if(phase==SKIP_CURRENT)phase=WAIT;
    }
}
