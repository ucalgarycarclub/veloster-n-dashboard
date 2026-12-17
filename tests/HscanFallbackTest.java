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
        t.hscanJsn(0xc7,0x73,ems,1000);t.hscanJsn(0xc7,0x30,esp,1000);t.hscanJsn(0xc7,0x26,new byte[8],1000);t.hscanJsn(0xc7,0x53,sas,1000);t.hscanJsn(0xc7,0x10,clu,1000);t.speed(50,1000);
        check(!t.sample(1,1000).seen&&!t.sample(2,1000).seen&&!t.sample(9,1000).seen&&!t.sample(10,1000).seen&&!t.sample(Telemetry.STEERING,1000).seen,"off: Korean unit unchanged");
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
        byte[] oil={0,0,(byte)0xc0,0x2c,(byte)0x88,(byte)0xb8,0x49,0x24};  // fn 0x26 from the 12-16 drive
        t.hscanJsn(0xc7,0x26,oil,1000);check(near(t,1,62f,1000),"fn 0x26 b4 oil x0.75-40");
        oil[4]=(byte)255;t.hscanJsn(0xc7,0x26,oil,1001);check(!t.sample(1,1001).valid,"oil 255 invalid");
        t.hscanJsn(0xc7,0x30,esp,1000);check(near(t,10,17.4f,1000),"ESP12 cylinder pressure");
        esp[3]=(byte)0xfc;esp[4]=0x3f;t.hscanJsn(0xc7,0x30,esp,1001);check(!t.sample(10,1001).valid,"0xfff invalid");
        t.hscanJsn(0xc7,0x53,sas,1000);check(near(t,Telemetry.STEERING,-26f,1000),"SAS11 angle, raw sign kept");
        check(Telemetry.displayValue(Telemetry.STEERING,t.sample(Telemetry.STEERING,1000).value)==26f,"shown positive = right");
        sas[0]=(byte)0xff;sas[1]=0x7f;t.hscanJsn(0xc7,0x53,sas,1001);check(!t.sample(Telemetry.STEERING,1001).valid,"0x7fff invalid");
        // Gear estimate: rpm (OEM power/torque packet, BE16 x0.25 at b1..b2) against CLU11 km/h.
        t=new Telemetry();
        float[] perKmh={109.5f,68.6f,45.2f,34.0f,27.4f,22.8f};
        for(int g=1;g<=6;g++){
            long at=200000L*g;int kmh=g==1?20:30+12*g;float rpm=perKmh[g-1]*kmh;
            for(int k=0;k<4;k++){
                int r=Math.round(rpm*4);t.rpm(new byte[]{0,(byte)(r>>8),(byte)r,0,0,0,0,0},at+k*90);
                byte[] c={0,(byte)((kmh*2)&255),(byte)(0xa0|((kmh*2)>>8)),(byte)0xc0};t.hscanJsn(0xc7,0x10,c,at+k*90);
                if(k==1)check(g==1?!t.sample(8,at+k*90).valid:t.sample(8,at+k*90).value==g-1,"gear "+g+" waits for three batches");
            }
            check(near(t,8,g,at+270),"gear "+g+" estimated");
        }
        int r=Math.round(3000*4);   // 3000 rpm at 50 km/h = 60 rpm per km/h, between 2nd and 3rd: clutch slipping
        for(int k=0;k<3;k++){t.rpm(new byte[]{0,(byte)(r>>8),(byte)r,0,0,0,0,0},2000000+k*90);t.hscanJsn(0xc7,0x10,new byte[]{0,100,(byte)0xa0,(byte)0xc0},2000000+k*90);}
        check(!t.sample(8,2000180).valid,"no gear fits: unknown");
        // Climate outside temperature and fixed tyre pressures are refreshed by every CLU11 batch.
        t=new Telemetry();Telemetry.fixedTyrePsi=new float[]{41,41,38,38};
        t.outside(-15.5f,0,1000);check(near(t,Telemetry.AMBIENT,-15.5f,1000),"outside C");
        t.hscanJsn(0xc7,0x10,new byte[]{0,0,(byte)0xa0,(byte)0xc0},120000);
        check(near(t,Telemetry.AMBIENT,-15.5f,120000),"outside stays live with the car");
        check(near(t,Telemetry.TPMS_FL,41,120000)&&near(t,Telemetry.TPMS_FR,41,120000)&&near(t,Telemetry.TPMS_RL,38,120000)&&near(t,Telemetry.TPMS_RR,38,120000),"fixed tyres");
        t.outside(5f,1,120001);check(near(t,Telemetry.AMBIENT,-15f,120001),"unit 1 read as F");
        t.outside(-40f,0,120001);check(near(t,Telemetry.AMBIENT,-15f,120001),"climate manager's empty -40 ignored");
        t.outside(-40f,1,120001);check(near(t,Telemetry.AMBIENT,-15f,120001),"empty -40 F ignored too");
        t.outside(200f,0,120002);check(!t.sample(Telemetry.AMBIENT,120002).valid,"implausible outside rejected");
        Telemetry.fixedTyrePsi=null;
        Telemetry.hscanFallbacks=false;
        System.out.println("PASS: "+checks+" jsn_ca hscan fallback checks");
    }
}
