package com.veloster.vehicle;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Shared OEM widget subscription. Cassette can request a fresh snapshot without a playback command. */
public final class MediaReceiver extends BroadcastReceiver {
    private static final String MODE_CHANGED="com.hkmc.intent.action.MODE_CHANGED";
    private static final String REFRESH="com.hkmc.request.widgetupdate";
    // jsn_ca: the Broadcom stack announces Bluetooth play/pause changes; the stock player reads the state back.
    private static final String PLAY_INFO="com.broadcom.bt.avrcp.profile.action.PLAY_INFO";
    // MediaState.ACTIONS order. Target only the active, already listening OEM player.
    private static final String[] PLAYERS={"com.daudio.av.app.usbmusic","com.daudio.av.app.btaudio.ui",
        "com.daudio.av.app.ipodmusic","com.daudio.app.dipo","com.google.android.projection.sink"};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean cassette;
    private final Runnable retry=new Runnable(){public void run(){requestTrack(false);}};
    private final MediaState state;
    private Context registered;
    private int statusLogs;
    private final BtAvrcp avrcp=new BtAvrcp(new BtAvrcp.Listener(){
        public void playStatus(final long length,final long position,final int status){
            handler.post(new Runnable(){public void run(){
                if(statusLogs<8){statusLogs++;diag("bt play status length "+length+" position "+position+" state "+status);}
                state.update(1,false,null,false,null,position>=0,position,length>0,length,false,SystemClock.elapsedRealtime());
                if(status>=0)state.playback(1,status==1?1:0);
            }});
        }
        public void metadata(final String artist,final String title){
            handler.post(new Runnable(){public void run(){
                diag("bt metadata (title "+(title==null?"null":"text"+title.length())+")");
                // The widget broadcast is not sent for every skip; the service's own callback is.
                if(title!=null&&title.trim().length()>0)
                    state.update(1,true,title,artist!=null,artist,false,-1,false,-1,false,SystemClock.elapsedRealtime());
            }});
        }
    });
    /** jsn_ca: ask the Bluetooth service for length and position when Cassette shows Bluetooth music. */
    private final Runnable poll=new Runnable(){public void run(){
        handler.removeCallbacks(this);
        if(!cassette||registered==null||state.selectedSource()!=1)return;
        // The 2018 Canadian service never answers getPlayStatus (no onGetPlayStatusRsp call in Bluetooth.odex),
        // so it is asked once per Cassette visit and source switch only, to show in the log if a phone answers.
        if(avrcp.connected())avrcp.requestPlayStatus();
    }};
    private void pollBluetooth(){if(HeadUnit.lacksUnitEvent()){handler.removeCallbacks(poll);handler.post(poll);}}
    public MediaReceiver(MediaState state){this.state=state;}
    public void start(Context context){
        if(registered!=null)return;
        IntentFilter filter=new IntentFilter();for(String action:MediaState.ACTIONS)filter.addAction(action);
        filter.addAction(MODE_CHANGED);
        if(HeadUnit.lacksUnitEvent())filter.addAction(PLAY_INFO);
        try{
            Intent sticky=context.registerReceiver(this,filter);registered=context;
            // Resolve the source before merging any sticky metadata. The filter also delivers
            // matching sticky broadcasts asynchronously, so no per-player queries are needed.
            try{
                Class<?> type=Class.forName("com.hkmc.mode.ModeManager");
                Object manager=type.getConstructor(Context.class).newInstance(context);
                int mode=((Integer)type.getMethod("getCurrentMode").invoke(manager)).intValue();
                if(HeadUnit.lacksUnitEvent())diag("media mode at start "+mode);
                state.mode(mode,HeadUnit.lacksUnitEvent()?SystemClock.elapsedRealtime():Long.MIN_VALUE);
            }catch(Exception e){
                state.mode(-1); // A mode from before suspension may no longer be current.
                android.util.Log.i("VehicleDash","Initial media mode unavailable; waiting for mode broadcast");
            }
            if(sticky!=null&&!MODE_CHANGED.equals(sticky.getAction()))onReceive(context,sticky);
            if(cassette)requestTrack(true);
            if(HeadUnit.lacksUnitEvent())avrcp.open(context);
        }catch(RuntimeException e){android.util.Log.e("VehicleDash","Media receiver unavailable",e);}
    }
    void cassetteVisible(boolean visible){
        if(cassette==visible)return;
        cassette=visible;
        handler.removeCallbacks(retry);
        if(HeadUnit.lacksUnitEvent())handler.removeCallbacks(poll);
        if(visible){requestTrack(true);pollBluetooth();}
    }
    private void requestTrack(boolean allowRetry){
        if(!cassette||registered==null)return;
        int source=state.selectedSource();
        if(source==MediaState.NO_MEDIA)return;
        Intent request=new Intent(REFRESH).addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY);
        // If the mode API isn't available, use the launcher's unscoped widget request.
        if(source>=0)request.setPackage(PLAYERS[source]);
        try{
            registered.sendBroadcast(request);
            // The player may still be connecting at startup. Never poll during playback.
            if(allowRetry)handler.postDelayed(retry,1500);
        }catch(RuntimeException e){android.util.Log.i("VehicleDash","Media refresh unavailable; listening for updates");}
    }
    public void stop(){
        cassetteVisible(false);
        avrcp.close();
        if(registered==null)return;
        try{registered.unregisterReceiver(this);}
        catch(RuntimeException e){android.util.Log.e("VehicleDash","Media receiver detach failed",e);}
        finally{registered=null;}
    }
    /**
     * jsn_ca test builds: logcat on the head unit rotates within minutes, so media events also go to
     * external-storage/vn-media-log.txt (at most 256 KB, then it stops). Action, extra names and modes only.
     */
    private static long diagBytes;
    static synchronized void diag(String line){
        android.util.Log.i("VehicleDash",line);
        if(diagBytes>256*1024)return;
        try{
            java.io.File f=new java.io.File(android.os.Environment.getExternalStorageDirectory(),"vn-media-log.txt");
            java.io.FileWriter w=new java.io.FileWriter(f,true);
            String out=new java.text.SimpleDateFormat("HH:mm:ss.SSS",java.util.Locale.US).format(new java.util.Date())+" "+line+"\n";
            try{w.write(out);}finally{w.close();}
            diagBytes+=out.length();
        }catch(java.io.IOException e){diagBytes=Long.MAX_VALUE;}
    }
    /** PLAY_INFO extras with values: numbers and booleans in full, text as its length only. */
    private static String values(Intent intent){
        android.os.Bundle extras=intent.getExtras();
        if(extras==null)return " none";
        StringBuilder b=new StringBuilder();
        for(String key:extras.keySet()){
            Object v=extras.get(key);
            b.append(' ').append(key).append('=').append(v instanceof CharSequence?"text"+((CharSequence)v).length():String.valueOf(v));
        }
        return b.toString();
    }
    public void onReceive(Context context,Intent intent){
        if(intent==null)return;
        if(HeadUnit.lacksUnitEvent()){
            // jsn_ca test builds: which media broadcasts actually arrive (action and extra names only, no track text).
            android.os.Bundle extras=intent.getExtras();
            diag("media broadcast "+intent.getAction()+" extras "+(extras==null?"none":extras.keySet())
                +(MODE_CHANGED.equals(intent.getAction())?" mode "+intent.getIntExtra("com.hkmc.mode.EXTRA_MODE_TYPE",-1):""));
        }
        if(PLAY_INFO.equals(intent.getAction())){
            diag("bt play info"+values(intent));
            // The Broadcom stack's own extra: PLAYING 1 playing, 0 paused or stopped (car log 2026-12-17).
            if(intent.hasExtra("PLAYING")){int p=intent.getIntExtra("PLAYING",-1);if(p==0||p==1)state.playback(1,p);}
            pollBluetooth();
            return;
        }
        if(MODE_CHANGED.equals(intent.getAction())){
            int before=state.selectedSource();
            if(isInitialStickyBroadcast()&&before!=MediaState.UNKNOWN_SOURCE)return;
            int mode=intent.getIntExtra("com.hkmc.mode.EXTRA_MODE_TYPE",-1);
            if(mode<0)return;
            state.mode(mode,HeadUnit.lacksUnitEvent()?SystemClock.elapsedRealtime():Long.MIN_VALUE);
            if(cassette&&before!=state.selectedSource()){
                handler.removeCallbacks(retry);
                requestTrack(true);
                pollBluetooth();
            }
            return;
        }
        int source=MediaState.source(intent.getAction());if(source<0)return;
        try{
            // Android Auto uses start_time/end_time; the other widget producers use audio_*.
            String position=source==4?"start_time":"audio_current_time";
            String duration=source==4?"end_time":"audio_total_time";
            String title=intent.getStringExtra("filename");
            boolean hidden=intent.getBooleanExtra("invisible",false);
            state.update(source,intent.hasExtra("filename"),title,
                intent.hasExtra("artist"),intent.getStringExtra("artist"),
                intent.hasExtra(position),intent.getLongExtra(position,-1),
                intent.hasExtra(duration),intent.getLongExtra(duration,-1),
                hidden,SystemClock.elapsedRealtime());
            if(cassette&&!isInitialStickyBroadcast()&&!hidden&&title!=null&&title.trim().length()>0){
                int selected=state.selectedSource();
                if(selected==source||selected==MediaState.UNKNOWN_SOURCE)handler.removeCallbacks(retry);
            }
            state.artwork(source,intent.hasExtra("artwork_uri"),intent.getStringExtra("artwork_uri"),
                intent.getByteArrayExtra("artwork_raw_image"),intent.getBooleanExtra("default",false));
            if(source==1&&HeadUnit.lacksUnitEvent()&&!isInitialStickyBroadcast())pollBluetooth();
            if(source==1&&intent.hasExtra("playing_state"))state.playback(source,intent.getBooleanExtra("playing_state",false)?1:0);
            else if(source==4&&intent.hasExtra("state")){
                int status=intent.getIntExtra("state",0);state.playback(source,status==2?1:status==1?0:-1);
            }else if(source!=1&&source!=4&&intent.hasExtra("playstate")){
                // OEM partial widget broadcasts use -1 for an omitted field.
                int status=intent.getIntExtra("playstate",-1);if(status==0||status==1)state.playback(source,status);
            }
        }catch(RuntimeException e){android.util.Log.e("VehicleDash","Malformed media update",e);}
    }
}
