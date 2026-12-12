package uwu.chitoge.systemuimods;

import android.util.Log;

final class SystemServerState {
    private static final String TAG = "TransparentLock";
    private static volatile boolean keyguardShowing;

    static boolean isKeyguardShowing() {
        return keyguardShowing;
    }

    static void setKeyguardShowing(boolean showing, String source) {
        boolean previous = keyguardShowing;
        keyguardShowing = showing;
        if (previous != showing) {
            Log.i(TAG, "system_server Keyguard showing=" + showing + " source=" + source);
        }
        if (previous != showing) {
            if (showing) PowerContinuityController.onKeyguardShown();
            else PowerContinuityController.release();
        }
    }

    private SystemServerState() {}
}
