import com.veloster.vehicle.Telemetry;

/** jsn_ca fallbacks from hscan CAN mirrors (layouts as DriveSignals). Synthetic frames shaped like the 12/14 captures. */
public final class HscanFallbackTest {
    private static int checks;
    private static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
    private static boolean near(Telemetry t,int id,float v,long now){Telemetry.Sample s=t.sample(id,now);return s.valid&&Math.abs(s.value-v)<0.01;}
    public static void main(String[] args){
        byte[] ems={(byte)0xf2,(byte)0xba,0x78,0x0c,0x11,0x20,0x24,0x14};
        byte[] sas={(byte)0xfc,(byte)0xfe,0,7,(byte)0xb8};            // -26.0 deg raw (right)
        byte[] esp=new byte[8];esp[3]=(byte)(0x2e<<2);esp[4]=0x02;     // raw (2<<6)|0x2e = 174 -> 17.4 bar
        byte[] clu={0,0,(byte)0xa0,(byte)0xc0};                         // bit1 of b2 = 0 -> km/h

        Telemetry.hscanFallbacks=false;
        Telemetry t=new Telemetry();
        t.hscanJsn(0xc7,0x73,ems,1000);t.hscanJsn(0xc7,0x30,esp,1000);t.hscanJsn(0xc7,0x53,sas,1000);t.hscanJsn(0xc7,0x10,clu,1000);t.speed(50,1000);
        check(!t.sample(2,1000).seen&&!t.sample(9,1000).seen&&!t.sample(10,1000).seen&&!t.sample(Telemetry.STEERING,1000).seen,"off: Korean unit unchanged");
        check(!t.sample(7,1000).valid,"off: no unit from CLU11");

        Telemetry.hscanFallbacks=true;
        t=new Telemetry();
        t.speed(50,1000);check(!t.sample(7,1000).valid,"speed waits for a unit");
        clu[1]=100;t.hscanJsn(0xc7,0x10,clu,1001);check(near(t,7,50,1001),"CLU11 km/h speed x0.5");
        t.speed(80,1002);check(near(t,7,50,1002),"OEM event does not override a fresh CLU11 speed");
        clu[2]=(byte)0xa2;t.hscanJsn(0xc7,0x10,clu,1003);check(near(t,7,50*1.609344f,1003),"CLU11 mph converts");
        clu[1]=0;clu[2]=(byte)0xa0;t.hscanJsn(0xc7,0x10,clu,70000);check(near(t,7,0,70000),"parked 0 km/h stays valid");
        clu[1]=(byte)0xff;clu[2]=(byte)0xa1;t.hscanJsn(0xc7,0x10,clu,70001);check(!t.sample(7,70001).valid,"511 invalid");
        t.hscanJsn(0xc7,0x73,ems,1000);
        check(near(t,2,91.5f,1000),"EMS12 coolant");check(near(t,9,0x24*0.3906f,1000),"EMS12 pedal");
        ems[1]=(byte)255;t.hscanJsn(0xc7,0x73,ems,1001);check(!t.sample(2,1001).valid,"coolant 255 invalid");
        t.hscanJsn(0xc7,0x30,esp,1000);check(near(t,10,17.4f,1000),"ESP12 cylinder pressure");
        esp[3]=(byte)0xfc;esp[4]=0x3f;t.hscanJsn(0xc7,0x30,esp,1001);check(!t.sample(10,1001).valid,"0xfff invalid");
        t.hscanJsn(0xc7,0x53,sas,1000);check(near(t,Telemetry.STEERING,-26f,1000),"SAS11 angle, raw sign kept");
        check(Telemetry.displayValue(Telemetry.STEERING,t.sample(Telemetry.STEERING,1000).value)==26f,"shown positive = right");
        sas[0]=(byte)0xff;sas[1]=0x7f;t.hscanJsn(0xc7,0x53,sas,1001);check(!t.sample(Telemetry.STEERING,1001).valid,"0x7fff invalid");
        Telemetry.hscanFallbacks=false;
        System.out.println("PASS: "+checks+" jsn_ca hscan fallback checks");
    }
}
