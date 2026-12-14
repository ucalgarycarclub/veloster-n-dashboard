package com.veloster.vehicle;

/**
 * Which Veloster N head units the receive-only hscand readers may connect to.
 * jsn_kr: Korean unit, where the framing was captured (eng.vmadmin.20250902.081552).
 * jsn_ca: Canadian unit (seen on JSN.CAN.0000.V098.180806, API 17, tcc893x). Its automotive.jar matches the
 * dashboard's OEM calls except NModeListener.onOilCoolantTemperature / onNAddInfoReceived, which it lacks.
 * Its hscan framing is not verified yet; frames that do not match exactly are dropped by the decoder.
 */
public final class HeadUnit {
    private HeadUnit() {}

    public static boolean isVelosterN() { return isVelosterN(android.os.Build.PRODUCT); }

    static boolean isVelosterN(String product) {
        return "jsn_kr".equals(product) || "jsn_ca".equals(product);
    }

    /** Head units whose hscan framing has not been checked against a capture; raw capture is offered there. */
    public static boolean unverifiedFraming() { return "jsn_ca".equals(android.os.Build.PRODUCT); }
}
