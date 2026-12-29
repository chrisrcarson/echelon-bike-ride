package ca.gomagen.ride;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * YouTube in a web view. Full-screen video fills this view only, so the stats strip below stays visible.
 * The tablet's web engine is from 2018, so it is kept to YouTube and Google pages.
 */
final class ClassScreen extends FrameLayout {
    private static final String HOME = "https://m.youtube.com/results?search_query=indoor+cycling+class";

    private final Activity activity;
    private WebView web;
    private View video;
    private WebChromeClient.CustomViewCallback videoDone;

    ClassScreen(Activity a) {
        super(a);
        activity = a;
        setBackgroundColor(Color.BLACK);
    }

    void open() {
        if (web == null) create();
        web.onResume();
    }

    void pause() {
        if (web == null) return;
        web.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause()})", null);
        web.onPause();
    }

    /** Leaves full screen or goes back a page. Returns false when there is nothing left to go back to. */
    boolean back() {
        if (video != null) {
            leaveFullScreen();
            return true;
        }
        if (web != null && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return false;
    }

    void destroy() {
        leaveFullScreen();
        if (web == null) return;
        removeView(web);
        web.destroy();
        web = null;
    }

    static boolean allowed(String scheme, String host) {
        if (!"https".equals(scheme) || host == null) return false;
        String h = host.toLowerCase();
        for (String d : new String[] {"youtube.com", "google.com", "google.ca", "youtu.be"})
            if (h.equals(d) || h.endsWith("." + d)) return true;
        return false;
    }

    private void leaveFullScreen() {
        if (video == null) return;
        removeView(video);
        video = null;
        if (web != null) web.setVisibility(VISIBLE);
        WebChromeClient.CustomViewCallback c = videoDone;
        videoDone = null;
        if (c != null) c.onCustomViewHidden();
    }

    private void create() {
        web = new WebView(activity);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setBackgroundColor(Color.BLACK);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                boolean block = r.isForMainFrame() && !allowed(u.getScheme(), u.getHost());
                if (block) Log.i("BikeRide", "blocked page outside YouTube: " + u.getScheme() + "://" + u.getHost());
                return block;
            }

            /** Without this, a web page crash would close the app in the middle of a ride. */
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Log.w("BikeRide", "web page crashed, reloading");
                String url = v.getUrl();
                destroy();
                create();
                if (url != null) web.loadUrl(url);
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View v, CustomViewCallback c) {
                if (video != null) {
                    c.onCustomViewHidden();
                    return;
                }
                Log.i("BikeRide", "video full screen");
                video = v;
                videoDone = c;
                web.setVisibility(INVISIBLE);
                addView(v, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override public void onHideCustomView() { leaveFullScreen(); }
        });
        addView(web, 0, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        web.loadUrl(HOME);
    }
}
