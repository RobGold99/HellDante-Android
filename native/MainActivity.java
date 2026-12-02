package com.helldante.app;

import android.os.Bundle;
import android.webkit.WebView;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(HellMediaPlugin.class);
        super.onCreate(savedInstanceState);
    }

    private void keepAlive() {
        if (!PlaybackService.active || getBridge() == null) return;
        try {
            WebView w = getBridge().getWebView();
            w.onResume();
            w.resumeTimers();
        } catch (Exception ignored) { }
    }

    @Override public void onPause() { super.onPause(); keepAlive(); }
    @Override public void onStop() { super.onStop(); keepAlive(); }
}
