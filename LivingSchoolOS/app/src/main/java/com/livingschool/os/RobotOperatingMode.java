package com.livingschool.os;

/** Mutually-exclusive control modes. Actuator output is intentionally disabled. */
public enum RobotOperatingMode {
    STANDBY, DUALSENSE, AI, DEVELOPER, VOICE, FOLLOW;
    public static RobotOperatingMode parse(String value){try{return valueOf(value);}catch(Exception e){return STANDBY;}}
}
