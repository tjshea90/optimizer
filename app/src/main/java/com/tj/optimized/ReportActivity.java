package com.tj.optimized;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The last cleanup, step by step. */
public final class ReportActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String text = new Choice(this).report();
        ImageView share = Page.icon(this, R.drawable.ic_share, Look.SOFT, getText(R.string.share));
        share.setLayoutParams(new LinearLayout.LayoutParams(Page.dp(this, 48), Page.dp(this, 48)));
        share.setOnClickListener(v -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)));
        LinearLayout page = Page.of(this, getText(R.string.report), text.isEmpty() ? null : share);
        TextView t = new TextView(this);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setTextColor(Look.SOFT);
        t.setTextIsSelectable(true);
        t.setText(text.isEmpty() ? getText(R.string.report_none) : text);
        int m = Page.dp(this, 20);
        t.setPadding(m, m / 2, m, m);
        HorizontalScrollView side = new HorizontalScrollView(this);
        side.addView(t);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(side);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
    }
}
