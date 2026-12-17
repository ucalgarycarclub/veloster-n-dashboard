import com.veloster.vehicle.MediaState;

/** jsn_ca Bluetooth: the only metadata broadcast can land just before MODE_CHANGED; a fresh track survives the switch. */
public final class MediaKeepTest {
    private static int checks;
    private static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
    private static void bt(MediaState s,String title,long now){s.update(1,true,title,true,"Artist",false,0,false,0,false,now);}
    public static void main(String[] args){
        MediaState s=new MediaState();
        s.mode(0x31,1000);                       // USB selected
        bt(s,"Song",5000);                       // Bluetooth player announces its track
        s.mode(0x36,5200);                       // then the mode change arrives
        MediaState.Snapshot a=s.snapshot(5300);
        check("Bluetooth".equals(a.source)&&"Song".equals(a.title)&&"Artist".equals(a.artist),"fresh Bluetooth track kept");
        check(s.snapshot(5900).notice,"kept track still announces once");

        s=new MediaState();
        s.mode(0x31,1000);bt(s,"Old",2000);s.mode(0x36,20000);
        check(s.snapshot(20100).title.length()==0,"stale track from before still cleared");

        s=new MediaState();
        bt(s,"Old",2000);s.mode(0x31,2100);s.mode(0x36);
        check(s.snapshot(2200).title.length()==0,"no clock given: old behaviour, cleared");

        s=new MediaState();
        s.mode(0x36,1000);bt(s,"Song",1500);s.mode(0x31,1600);s.mode(0x36,1700);
        check("Song".equals(s.snapshot(1800).title),"quick USB and back keeps a just-sent track");
        System.out.println("MediaKeepTest "+checks+" checks");
    }
}
