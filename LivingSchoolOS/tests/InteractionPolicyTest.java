import com.livingschool.os.InteractionPolicy;
public class InteractionPolicyTest {
 static void check(boolean value,String name){if(!value)throw new AssertionError(name);}
 static void gaze(int sensor,int display,float x,float y){float[] v=InteractionPolicy.displayGaze(.3f,.7f,sensor,display);check(Math.abs(v[0]-x)<.001f&&Math.abs(v[1]-y)<.001f,"rotation "+sensor+"/"+display);}
 public static void main(String[] args){
 check(!InteractionPolicy.shouldSleep(5099,100,5099),"before five seconds");
 check(InteractionPolicy.shouldSleep(5100,100,5100),"five seconds exactly");
 check(!InteractionPolicy.shouldSleep(5100,0,5100),"face returned");
 check(!InteractionPolicy.shouldSleep(5100,100,3000),"stale detector");
 check(!InteractionPolicy.shouldSleep(5100,100,0),"camera unavailable");
 check(!InteractionPolicy.shouldSleep(5100,100,6000),"invalid future detection");
 check(!InteractionPolicy.shouldSearch(1099,100,1099,0),"search delay before boundary");
 check(InteractionPolicy.shouldSearch(1100,100,1100,0),"search at one second");
 check(!InteractionPolicy.shouldSleep(5100,100,5100,4000,false),"recent speech prevents sleep");
 check(!InteractionPolicy.shouldSleep(5100,100,5100,0,true),"transcription prevents sleep");
 check(InteractionPolicy.shouldSleep(9000,100,9000,4000,false),"sleep five seconds after speech");
 check(!InteractionPolicy.shouldSearch(4100,100,4100,4000),"speech delays searching");
 gaze(0,0,-.3f,.7f);gaze(90,0,.7f,.3f);gaze(90,90,.3f,-.7f);gaze(270,0,-.7f,-.3f);gaze(270,90,-.3f,.7f);
 System.out.println("PASS: 17 interaction deadline and display-coordinate checks");
 }
}
