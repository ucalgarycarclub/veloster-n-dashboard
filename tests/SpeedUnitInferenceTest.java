import com.veloster.vehicle.Telemetry;

/** jsn_ca never sends the unit event; the unit is inferred from the hscan wheel speeds. Synthetic inputs. */
public final class SpeedUnitInferenceTest {
    private static int checks;
    private static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
    /** Four equal wheels at kmh (0.03125 km/h per bit). */
    private static void wheels(Telemetry t,float kmh,long now){
        int raw=Math.round(kmh/0.03125f);byte[] b=new byte[8];
        for(int i=0;i<4;i++){b[2*i]=(byte)raw;b[2*i+1]=(byte)((raw>>8)&63);}
        t.hscanJsn(0xc7,0x6e,b,now);
    }
    public static void main(String[] args){
        Telemetry.inferSpeedUnit=false;
        Telemetry t=new Telemetry();wheels(t,60,1000);t.speed(60,1000);
        check(!t.sample(7,1000).valid,"off: no unit event keeps speed unknown");

        Telemetry.inferSpeedUnit=true;
        t=new Telemetry();wheels(t,60,1000);t.speed(61,1000);
        check(t.sample(7,1000).valid&&Math.abs(t.sample(7,1000).value-61)<0.01,"km/h inferred");
        t=new Telemetry();wheels(t,96.5f,1000);t.speed(60,1000);
        check(t.sample(7,1000).valid&&Math.abs(t.sample(7,1000).value-60*1.609344f)<0.01,"mph inferred");
        t=new Telemetry();wheels(t,10,1000);t.speed(10,1000);
        check(!t.sample(7,1000).valid,"below 15 km/h stays unknown");
        t=new Telemetry();wheels(t,60,1000);t.speed(60,2500);
        check(!t.sample(7,2500).valid,"stale wheels do not decide");
        t=new Telemetry();wheels(t,60,1000);t.speed(80,1000);
        check(!t.sample(7,1000).valid,"neither reading within 10 % stays unknown");
        t=new Telemetry();wheels(t,60,1000);t.units(new byte[]{1,(byte)0x82,0},1000);t.speed(60,1000);
        check(Math.abs(t.sample(7,1000).value-60*1.609344f)<0.01,"a real unit event wins");
        Telemetry.inferSpeedUnit=false;
        System.out.println("PASS: "+checks+" speed unit inference checks");
    }
}
