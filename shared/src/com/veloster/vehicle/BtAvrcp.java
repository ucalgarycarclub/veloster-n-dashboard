package com.veloster.vehicle;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;

/**
 * jsn_ca only: the head unit's own Bluetooth music service (com.android.bluetooth AvrcpControllerService, which the
 * stock player also uses). The Broadcom client library is not on an app's class path there, so this speaks its
 * binder directly; transaction codes and parcel layouts are those of com.broadcom.bt.odex on the 2018 build.
 *
 * What that build offers other apps (Bluetooth.odex, 2018-08-06): the callback list delivers only onGetMetaData
 * (artist, title) and connection changes; getPlayStatusResponseCallback and playPositionChangedNotificationCallback
 * are empty, so track length and position never leave the service. getBTAudioStatus(1) reads the playing flag.
 * The service keeps callbacks in a RemoteCallbackList, so registering here never displaces the stock player's.
 * Nothing here sends a command to the phone.
 */
final class BtAvrcp implements ServiceConnection {
    static final String PKG="com.android.bluetooth",CLS="com.broadcom.bt.service.avrcp.AvrcpControllerService";
    static final String DESC="com.broadcom.bt.avrcp.IBluetoothAvrcpController";
    static final String CB_DESC="com.broadcom.bt.avrcp.IBluetoothAvrcpControllerCallback";
    static final int REGISTER=1,UNREGISTER=2,GET_STATUS=28,STATUS_PLAYING=1;
    static final int ON_META_DATA=26,LAST_CALLBACK=26;

    interface Listener {
        /** The service's own track announcement (sent on each track change while Bluetooth audio is the source). */
        void metadata(String artist,String title);
        /** The service is attached; called on the binder or main thread. */
        void connected();
    }

    private final Listener listener;
    private Context context;
    private volatile IBinder service;
    private final Binder callback=new Binder(){
        @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
            if(code<1||code>LAST_CALLBACK){
                try{return super.onTransact(code,data,reply,flags);}catch(Exception e){return false;}
            }
            if(code==ON_META_DATA){
                try{
                    data.enforceInterface(CB_DESC);
                    String artist=data.readString(),title=data.readString();
                    listener.metadata(artist,title);
                }catch(RuntimeException e){MediaReceiver.diag("avrcp metadata unreadable "+e);}
            }
            // Every callback is a two-way call from the service: always answer, never throw back into it.
            if(reply!=null)reply.writeNoException();
            return true;
        }
    };
    BtAvrcp(Listener listener){this.listener=listener;callback.attachInterface(null,CB_DESC);}

    void open(Context c){
        if(context!=null)return;
        context=c;
        try{
            // No AUTO_CREATE: attach only to the Bluetooth service that is already running.
            boolean ok=c.bindService(new Intent(DESC).setClassName(PKG,CLS),this,0);
            MediaReceiver.diag("avrcp bind "+ok);
            if(!ok)context=null;
        }catch(RuntimeException e){MediaReceiver.diag("avrcp bind failed "+e);context=null;}
    }
    public void onServiceConnected(ComponentName name,IBinder binder){
        try{
            if(binder==null||!DESC.equals(binder.getInterfaceDescriptor())){MediaReceiver.diag("avrcp unexpected binder");return;}
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            try{
                in.writeInterfaceToken(DESC);in.writeStrongBinder(callback);
                binder.transact(REGISTER,in,out,0);out.readException();
                service=binder;
                MediaReceiver.diag("avrcp connected, callback "+(out.readInt()!=0));
            }finally{out.recycle();in.recycle();}
            listener.connected();
        }catch(Exception e){MediaReceiver.diag("avrcp register failed "+e);}
    }
    public void onServiceDisconnected(ComponentName name){service=null;MediaReceiver.diag("avrcp disconnected");}

    /** The service's playing flag (the stock player's own check): 1 playing, 0 not, -1 unknown. */
    int playing(){
        IBinder s=service;if(s==null)return -1;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInterfaceToken(DESC);in.writeInt(STATUS_PLAYING);
            s.transact(GET_STATUS,in,out,0);out.readException();
            int v=out.readInt();
            return v==1?1:v==0?0:-1;
        }catch(Exception e){MediaReceiver.diag("avrcp status failed "+e);return -1;}
        finally{out.recycle();in.recycle();}
    }
    void close(){
        IBinder s=service;service=null;
        if(s!=null){
            Parcel in=Parcel.obtain(),out=Parcel.obtain();
            try{in.writeInterfaceToken(DESC);in.writeStrongBinder(callback);s.transact(UNREGISTER,in,out,0);out.readException();}
            catch(Exception e){MediaReceiver.diag("avrcp unregister failed "+e);}
            finally{out.recycle();in.recycle();}
        }
        Context c=context;context=null;
        if(c!=null)try{c.unbindService(this);}catch(RuntimeException e){MediaReceiver.diag("avrcp unbind failed "+e);}
    }
}
