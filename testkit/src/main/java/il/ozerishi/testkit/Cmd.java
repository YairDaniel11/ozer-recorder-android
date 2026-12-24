package il.ozerishi.testkit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.inputmethod.InputConnection;

/** am broadcast -n com.sec.jewishcalendar/il.ozerishi.testkit.Cmd --es t "טקסט" | --ez back true */
public class Cmd extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (i.hasExtra("back")) Kime.back = i.getBooleanExtra("back", false);
        String t = i.getStringExtra("t");
        InputConnection ic = Kime.inst == null ? null : Kime.inst.getCurrentInputConnection();
        if (t != null && ic != null) ic.commitText(t.replace("|", "\n"), 1);
        setResultData("ime=" + (Kime.inst != null) + " ic=" + (ic != null) + " back=" + Kime.back);
    }
}
