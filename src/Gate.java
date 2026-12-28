package org.example.gs8.audiofix;

// Маркер действует только в пределах одной загрузки. Короткий обрыв не открывает его заново.
final class Gate {
    static final int DEBOUNCE=4000;
    boolean spent,active,live;
    private long loss=-1;
    Gate(boolean persisted){spent=persisted;}
    static boolean accessory(int vendor,int product){
        return vendor==0x18d1&&(product==0x2d00||product==0x2d01||product==0x2d04||product==0x2d05);
    }
    static boolean accepts(String state,boolean connected,boolean wireless,boolean release,boolean live,int devices){
        return Diagnostics.confirmed(connected,wireless,release,live||devices==1,state);
    }
    boolean start(boolean event){
        loss=-1;live|=event;
        if(active)return false;
        active=true;return !spent;
    }
    void lost(long now){active=false;live=false;if(loss<0)loss=now;}
    boolean stable(long now){
        if(loss<0||now-loss<DEBOUNCE||active)return false;
        loss=-1;spent=false;return true;
    }
}
