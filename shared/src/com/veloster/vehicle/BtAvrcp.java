package com.veloster.vehicle;

import android.bluetooth.BluetoothProfile;
import android.content.Context;

/**
 * jsn_ca only: synchronous reads from the Broadcom AVRCP controller that the stock Bluetooth music app also reads
 * (BluetoothPlayerManager.getBTAudioStatus / getBTAudioMetaData). It sends no command and registers no event handler,
 * so the stock app's own handler is never replaced. Every call is by reflection; on any failure it stays silent.
 */
final class BtAvrcp implements BluetoothProfile.ServiceListener {
    private static final String TYPE="com.broadcom.bt.avrcp.BluetoothAvrcpController";
    private volatile Object proxy;
    private boolean asked;
    private final Runnable ready;
    BtAvrcp(Runnable ready){this.ready=ready;}
    void open(Context context){
        if(asked)return;
        asked=true;
        try{
            Object ok=Class.forName(TYPE).getMethod("getProxy",Context.class,BluetoothProfile.ServiceListener.class).invoke(null,context,this);
            MediaReceiver.diag("avrcp proxy requested "+ok);
        }catch(Throwable e){MediaReceiver.diag("avrcp controller unavailable "+e);}
    }
    public void onServiceConnected(int profile,BluetoothProfile p){
        try{if(p==null||!Class.forName(TYPE).isInstance(p))return;}catch(ClassNotFoundException e){return;}
        proxy=p;
        if(ready!=null)ready.run();
    }
    public void onServiceDisconnected(int profile){proxy=null;MediaReceiver.diag("avrcp disconnected");}
    boolean connected(){return proxy!=null;}
    /** getBTAudioStatus(5): the stock app treats 1 as playing. -1 when unknown. */
    int status(int which){
        Object p=proxy;if(p==null)return -1;
        try{return ((Integer)p.getClass().getMethod("getBTAudioStatus",int.class).invoke(p,which)).intValue();}
        catch(Throwable e){return -1;}
    }
    String meta(int which){
        Object p=proxy;if(p==null)return null;
        try{return (String)p.getClass().getMethod("getBTAudioMetaData",int.class).invoke(p,which);}
        catch(Throwable e){return null;}
    }
    void close(){
        Object p=proxy;proxy=null;asked=false;
        if(p==null)return;
        try{p.getClass().getMethod("closeProxy").invoke(p);}catch(Throwable e){android.util.Log.i("VehicleDash","avrcp close failed "+e);}
    }
    /** Duration from a metadata string in milliseconds (AVRCP attribute 7 format), or -1 outside 1 s to 3 h. */
    static long durationMs(String value){
        if(value==null)return -1;
        String v=value.trim();
        if(v.length()==0||v.length()>9)return -1;
        for(int i=0;i<v.length();i++)if(v.charAt(i)<'0'||v.charAt(i)>'9')return -1;
        long ms=Long.parseLong(v);
        return ms>=1000&&ms<=3L*3600*1000?ms:-1;
    }
}
