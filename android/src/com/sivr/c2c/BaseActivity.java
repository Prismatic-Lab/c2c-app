package com.sivr.c2c;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;

public abstract class BaseActivity extends AppCompatActivity {
    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    }

    /** Pads the root for the status/navigation bars (and the keyboard). */
    protected void applyInsets(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    protected MaterialToolbar toolbar(String title, boolean back) {
        MaterialToolbar t = new MaterialToolbar(this);
        t.setTitle(title);
        if (back) {
            t.setNavigationIcon(R.drawable.ms_arrow_back); // auto-mirrored in RTL
            t.setNavigationContentDescription("بازگشت");
            t.setNavigationOnClickListener(v -> finish());
        }
        t.post(() -> fontify(t));
        return t;
    }

    private Runnable afterMic;

    /** Runs r once RECORD_AUDIO is granted (asks if needed). */
    public void withMic(Runnable r) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) { r.run(); return; }
        afterMic = r;
        androidx.core.app.ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.RECORD_AUDIO}, 41);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 41) {
            Runnable r = afterMic;
            afterMic = null;
            if (r != null && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) r.run();
            else Ui.toast(this, "برای آزمون تلفظ اجازهٔ میکروفون لازم است");
        }
    }

    /** Applies Vazirmatn to the toolbar's title TextView. */
    protected void fontify(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof android.widget.TextView && !(v instanceof android.widget.Button))
                ((android.widget.TextView) v).setTypeface(Ui.font(this, true));
        }
    }
}
