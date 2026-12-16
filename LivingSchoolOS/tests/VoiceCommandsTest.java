import com.livingschool.os.VoiceCommands;
public class VoiceCommandsTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] x){check(VoiceCommands.wake("hey joker"));check(VoiceCommands.wake("Hey robot!"));check(VoiceCommands.wake("hey"));check(!VoiceCommands.wake("they are here"));check(!VoiceCommands.wake(null));check("HAPPY".equals(VoiceCommands.expression("please smile")));check("SMIRK".equals(VoiceCommands.expression("smirk for me")));check("LAUGH".equals(VoiceCommands.expression("can you laugh")));check("WINK LEFT".equals(VoiceCommands.expression("wink")));check(VoiceCommands.expression("smilesome") == null);check("how are you".equals(VoiceCommands.afterWake("hey robot, how are you")));check("".equals(VoiceCommands.afterWake("hey joker")));System.out.println("PASS: 12 wake and expression checks");}
}

