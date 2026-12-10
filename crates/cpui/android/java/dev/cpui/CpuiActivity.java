package dev.cpui;

import android.app.NativeActivity;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowInsetsController;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/**
 * A {@link NativeActivity} that lets input methods compose text, such as pinyin, into CPUI text
 * inputs.
 *
 * <p>Declare it in the manifest in place of {@code android.app.NativeActivity}.
 */
public class CpuiActivity extends NativeActivity {
    private static final int LIGHT_BARS = 0x8 | 0x10;

    private CpuiInputView input;
    private boolean backHandled;
    private Object backCallback;

    /**
     * Delivers a system back press to CPUI when a dialog or popup can handle it; registered by
     * CPUI.
     */
    private static native void backEvent();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        input = new CpuiInputView(this);
        addContentView(input, new ViewGroup.LayoutParams(1, 1));
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = (OnBackInvokedCallback) CpuiActivity::backEvent;
        }
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backHandled && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                    (OnBackInvokedCallback) backCallback);
            backHandled = false;
        }
        super.onDestroy();
    }

    /** Starts text input and shows the keyboard, or stops it; called from native code. */
    public void setTextInput(boolean on) {
        runOnUiThread(() -> input.setActive(on));
    }

    /** Restarts text input when focus moves to another text input; called from native code. */
    public void restartTextInput() {
        runOnUiThread(() -> input.restart());
    }

    /** Light themes get dark system bar icons. Requires Android 11 (API 30). */
    public void setBarAppearance(boolean dark) {
        if (Build.VERSION.SDK_INT < 30) {
            return;
        }
        runOnUiThread(() -> {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller == null) {
                return;
            }
            controller.setSystemBarsAppearance(dark ? 0 : LIGHT_BARS, LIGHT_BARS);
        });
    }

    /** Intercepts system back only while CPUI has a popup or dialog that Escape would close. */
    public void setBackHandled(boolean on) {
        runOnUiThread(() -> {
            if (backHandled == on) {
                return;
            }
            backHandled = on;
            if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
                if (on) {
                    getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                            (OnBackInvokedCallback) backCallback);
                } else {
                    getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                            (OnBackInvokedCallback) backCallback);
                }
            }
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (backHandled) {
            backEvent();
        } else {
            super.onBackPressed();
        }
    }
}
