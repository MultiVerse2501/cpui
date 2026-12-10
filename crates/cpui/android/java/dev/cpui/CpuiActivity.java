package dev.cpui;

import android.app.NativeActivity;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowInsetsController;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.List;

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
    private volatile boolean nativeReady;

    /**
     * Delivers a system back press to CPUI when a dialog or popup can handle it; registered by
     * CPUI.
     */
    private static native void backEvent();

    /**
     * Delivers updated system bar, cutout and IME insets in physical pixels; registered by CPUI.
     */
    private static native void insetsChanged(int left, int top, int right, int bottom);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        input = new CpuiInputView(this);
        addContentView(input, new ViewGroup.LayoutParams(1, 1));
        if (Build.VERSION.SDK_INT >= 30) {
            View decor = getWindow().getDecorView();
            decor.setOnApplyWindowInsetsListener((v, insets) -> {
                dispatchInsets(insets);
                return v.onApplyWindowInsets(insets);
            });
            decor.setWindowInsetsAnimationCallback(new InsetsAnimationCallback(this, decor));
        }
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = (OnBackInvokedCallback) CpuiActivity::backEvent;
        }
    }

    @Override
    protected void onDestroy() {
        nativeReady = false;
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

    /** Enables insets callbacks after CPUI registers native methods and delivers initial insets. */
    public void enableInsetsCallback() {
        nativeReady = true;
        if (Build.VERSION.SDK_INT >= 30) {
            runOnUiThread(() -> dispatchInsets(getWindow().getDecorView().getRootWindowInsets()));
        }
    }

    private void dispatchInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT < 30 || !nativeReady || insets == null) {
            return;
        }
        int types = WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout()
                | WindowInsets.Type.ime();
        Insets edges = insets.getInsets(types);
        insetsChanged(edges.left, edges.top, edges.right, edges.bottom);
    }

    private static final class InsetsAnimationCallback extends WindowInsetsAnimation.Callback {
        private final CpuiActivity activity;
        private final View decor;

        InsetsAnimationCallback(CpuiActivity activity, View decor) {
            super(DISPATCH_MODE_CONTINUE_ON_SUBTREE);
            this.activity = activity;
            this.decor = decor;
        }

        @Override
        public WindowInsets onProgress(
                WindowInsets insets, List<WindowInsetsAnimation> runningAnimations) {
            activity.dispatchInsets(insets);
            return insets;
        }

        @Override
        public void onEnd(WindowInsetsAnimation animation) {
            activity.dispatchInsets(decor.getRootWindowInsets());
        }
    }
}
