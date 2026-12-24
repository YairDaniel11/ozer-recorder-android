package il.ozerishi.testkit;

import android.inputmethodservice.InputMethodService;
import android.view.KeyEvent;
import android.view.inputmethod.InputConnection;

/** מקלדת לבדיקות: מקלידה טקסט שנשלח ב-broadcast, וכש-back פועל - מקש חזרה מוחק תו כבר בלחיצה. */
public class Kime extends InputMethodService {
    static Kime inst;
    static boolean back;

    @Override public void onCreate() { super.onCreate(); inst = this; }
    @Override public void onDestroy() { inst = null; super.onDestroy(); }
    @Override public boolean onEvaluateFullscreenMode() { return false; }
    @Override public boolean onEvaluateInputViewShown() { return false; }

    private boolean deletes() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return false;
        CharSequence b = ic.getTextBeforeCursor(1, 0);
        return b != null && b.length() > 0;
    }

    private boolean ate;

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && back) {
            ate = deletes();
            if (ate) {
                getCurrentInputConnection().deleteSurroundingText(1, 0);
                return true;
            }
            return false;
        }
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && back) return ate;
        return super.onKeyUp(code, e);
    }
}
