package com.tj.optimized.lab;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.EditText;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Fills this app's cache and data, copies, and tells the log what can be pasted. */
public final class Screen extends Activity {
    private EditText field;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        field = new EditText(this);
        setContentView(field);
        startService(new Intent(this, Awake.class));
        int mb = getIntent().getIntExtra("fill", 0);
        try {
            for (int i = 0; i < mb; i++) {
                write(new File(getCacheDir(), "web/" + i), 700_000);
                write(new File(getCodeCacheDir(), "code/" + i), 100_000);
                write(new File(getExternalCacheDir(), "big/" + i), 200_000);
            }
            if (mb > 0) {
                write(new File(getFilesDir(), "keep"), 50_000);
                write(new File(getExternalFilesDir(null), "keep"), 50_000);
                getSharedPreferences("login", MODE_PRIVATE).edit().putString("token", "still here").commit();
                openOrCreateDatabase("history.db", MODE_PRIVATE, null).execSQL("create table if not exists h (u text)");
            }
        } catch (IOException e) {
            Log.e("lab", "fill failed", e);
        }
        Log.i("lab", getPackageName() + " filled " + mb);
    }

    private static void write(File f, int bytes) throws IOException {
        f.getParentFile().mkdirs();
        byte[] b = new byte[bytes];
        new java.util.Random(bytes).nextBytes(b);
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(b);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (!has) return;
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        String copy = getIntent().getStringExtra("copy");
        if (copy != null) {
            cm.setPrimaryClip(ClipData.newPlainText("lab", copy));
            getIntent().removeExtra("copy");
        }
        field.setText("");
        field.onTextContextMenuItem(android.R.id.paste);
        ClipData c = cm.getPrimaryClip();
        Log.i("lab", "clip has=" + cm.hasPrimaryClip() + " text=" + (c == null ? null : c.getItemAt(0).getText()) + " pasted=[" + field.getText() + "]");
    }
}
