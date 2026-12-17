package com.veloster.vehicle;

import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import java.util.ArrayList;

/**
 * jsn_ca only: track length and position for Bluetooth music from the head unit's own AVRCP controller service
 * (com.android.bluetooth AvrcpControllerService, the one the stock player uses). The Broadcom client library is not
 * on an app's class path there, so this speaks its binder directly (transaction codes from com.broadcom.bt.odex,
 * 2018 build). The service keeps callbacks in a RemoteCallbackList, so registering here never displaces the stock
 * player's. It only asks for the play status; it never sends a command.
 */
final class BtAvrcp implements ServiceConnection {
    static final String PKG="com.android.bluetooth",CLS="com.broadcom.bt.service.avrcp.AvrcpControllerService";
    static final String DESC="com.broadcom.bt.avrcp.IBluetoothAvrcpController";
    static final String CB_DESC="com.broadcom.bt.avrcp.IBluetoothAvrcpControllerCallback";
    static final int REGISTER=1,UNREGISTER=2,CONNECTED_DEVICES=4,GET_PLAY_STATUS=18,GET_STATUS=28;
    static final int ON_PLAY_STATUS=8,ON_POSITION=20,ON_META_DATA=26;

    interface Listener {
        /** lengthMs or positionMs -1 when not reported; playStatus AVRCP 0 stopped, 1 playing, 2 paused, -1 unknown. */
        void playStatus(long lengthMs,long positionMs,int playStatus);
        /** The service's own track announcement (GetMetaDataCallback: artist, then title), sent on every track change. */
        void metadata(String artist,String title);
    }

    private final Listener listener;
    private Context context;
    private volatile IBinder service;
    private final Binder callback=new Binder(){
        @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags){
            if(code==ON_META_DATA){
                try{
                    data.enforceInterface(CB_DESC);
                    String artist=data.readString(),title=data.readString();
                    listener.metadata(artist,title);
                }catch(RuntimeException e){MediaReceiver.diag("avrcp metadata unreadable "+e);}
                if(reply!=null)reply.writeNoException();
                return true;
            }
            if(code!=ON_PLAY_STATUS&&code!=ON_POSITION){
                // Every other event: acknowledge and ignore.
                if(code>=1&&code<=25){if(reply!=null)reply.writeNoException();return true;}
                try{return super.onTransact(code,data,reply,flags);}catch(Exception e){return false;}
            }
            try{
                data.enforceInterface(CB_DESC);
                if(data.readInt()!=0)BluetoothDevice.CREATOR.createFromParcel(data);
                if(code==ON_PLAY_STATUS){
                    long length=data.readInt()&0xffffffffL,position=data.readInt()&0xffffffffL;
                    int status=data.readByte();
                    listener.playStatus(valid(length)?length:-1,valid(position)?position:-1,status>=0&&status<=2?status:-1);
                }else{
                    long position=data.readInt()&0xffffffffL;
                    listener.playStatus(-1,valid(position)?position:-1,-1);
                }
            }catch(RuntimeException e){MediaReceiver.diag("avrcp callback "+code+" unreadable "+e);}
            if(reply!=null)reply.writeNoException();
            return true;
        }
    };
    BtAvrcp(Listener listener){this.listener=listener;}
    /** AVRCP reports 0xffffffff for "not supported"; anything over 6 h is treated the same. */
    static boolean valid(long ms){return ms>=0&&ms<6L*3600*1000;}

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
        }catch(Exception e){MediaReceiver.diag("avrcp register failed "+e);}
    }
    public void onServiceDisconnected(ComponentName name){service=null;MediaReceiver.diag("avrcp disconnected");}
    boolean connected(){return service!=null;}

    /** Asks the phone for length, position and state; the answer arrives on the callback. */
    void requestPlayStatus(){
        IBinder s=service;if(s==null)return;
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInterfaceToken(DESC);
            s.transact(CONNECTED_DEVICES,in,out,0);out.readException();
            ArrayList<BluetoothDevice> devices=out.createTypedArrayList(BluetoothDevice.CREATOR);
            if(devices==null||devices.isEmpty())return;
            Parcel ask=Parcel.obtain(),answer=Parcel.obtain();
            try{
                ask.writeInterfaceToken(DESC);ask.writeInt(1);devices.get(0).writeToParcel(ask,0);
                s.transact(GET_PLAY_STATUS,ask,answer,0);answer.readException();
            }finally{answer.recycle();ask.recycle();}
        }catch(Exception e){MediaReceiver.diag("avrcp play status request failed "+e);service=null;}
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
