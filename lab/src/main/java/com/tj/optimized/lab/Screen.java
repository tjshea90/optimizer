package com.tj.optimized.lab;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.EditText;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Fills this app's cache and data, copies, and tells the log what can be pasted. As a place to type in ("typing", "web") it only tells what is in its field. */
public final class Screen extends Activity {
    private EditText field;
    private boolean typing;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        field = new EditText(this);
        setContentView(field);
        if (getIntent().getBooleanExtra("typing", false)) type();
        if (getIntent().getBooleanExtra("web", false)) web();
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
                SQLiteDatabase db = openOrCreateDatabase("history.db", MODE_PRIVATE, null);
                db.execSQL("create table if not exists h (u text)");
                db.close();
            }
            Log.i("lab", getPackageName() + " filled " + mb);
        } catch (IOException e) {
            Log.e("lab", "fill failed", e);
        }
    }

    /** Orders Swoop to erase its copies, as only Optimized may: with this app's own name, or with none. */
    private void stranger() {
        for (boolean named : new boolean[] {true, false}) {
            Intent i = new Intent("app.swoop.keyboard.ERASE_COPIES").setClassName("app.swoop.keyboard", "app.swoop.keyboard.CopiesReceiver");
            if (named) i.putExtra("from", PendingIntent.getBroadcast(this, 0, new Intent().setPackage("com.tj.optimized"), 0));
            sendOrderedBroadcast(i, null, new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent x) {
                    Log.i("lab", "stranger named=" + named + " answer=" + getResultCode());
                }
            }, null, 0, null, null);
        }
    }

    private void type() {
        typing = true;
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        field.requestFocus();
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                Log.i("lab", "field=[" + e + "]");
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void web() {
        type();
        WebView w = new WebView(this);
        w.getSettings().setJavaScriptEnabled(true);
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView v, String t) {
                Log.i("lab", "field=[" + t.replaceFirst("^t:", "") + "]");
            }
        });
        setContentView(w);
        w.requestFocus();
        w.loadData("<html><body><textarea id=t rows=8 cols=30 autofocus oninput=\"document.title='t:'+this.value\"></textarea></body></html>", "text/html", "utf-8");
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
            ClipData d = ClipData.newPlainText("lab", copy);
            if (getIntent().getBooleanExtra("sensitive", false)) {
                PersistableBundle b = new PersistableBundle();
                b.putBoolean("android.content.extra.IS_SENSITIVE", true);
                d.getDescription().setExtras(b);
            }
            cm.setPrimaryClip(d);
            getIntent().removeExtra("copy");
        }
        // Each is done once, not again every time the window comes to the front.
        if (getIntent().getBooleanExtra("stranger", false)) {
            getIntent().removeExtra("stranger");
            stranger();
        }
        if (getIntent().getBooleanExtra("clear", false)) {
            getIntent().removeExtra("clear");
            cm.clearPrimaryClip();
        }
        if (getIntent().getBooleanExtra("blank", false)) {
            getIntent().removeExtra("blank");
            cm.setPrimaryClip(new ClipData("", new String[] {"application/x-nothing"}, new ClipData.Item("")));
        }
        if (typing) {
            Log.i("lab", "ready to type, has=" + cm.hasPrimaryClip());
            return;
        }
        field.setText("");
        field.onTextContextMenuItem(android.R.id.paste);
        ClipData c = cm.getPrimaryClip();
        Log.i("lab", "clip has=" + cm.hasPrimaryClip() + " text=" + (c == null ? null : c.getItemAt(0).getText()) + " pasted=[" + field.getText() + "]");
    }
}
