package dev.mmrock9.azahar3dtoggle;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Invisible, and only alive for a moment on the Thor's lower screen. Opening something on a screen
 * moves the controller there; when this closes, the game underneath (Azahar) has the controls
 * again. Used after you let go of the depth slider on the top screen.
 */
public class ReturnFocusActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable close = new Runnable() {
        @Override public void run() { closeNow(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.postDelayed(close, 400); // in case window focus never arrives
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ui.post(close);
    }

    private void closeNow() {
        if (isFinishing()) return;
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
    }
}
