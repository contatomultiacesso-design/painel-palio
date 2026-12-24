package br.com.painel;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;

/** Garagem 3D: tela separada, para liberar a memoria ao fechar. Tudo vem de dentro do app. */
public class Garage3DActivity extends Activity {
    private static final String HOME = "https://app.local/";
    private WebView web;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        web = new WebView(this);
        web.setBackgroundColor(0xFF070B14);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void close() {
                finish();
            }
        }, "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !url.startsWith(HOME);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String url = r.getUrl().toString();
                return url.startsWith(HOME) ? asset(r.getUrl().getPath().substring(1)) : null;
            }
        });
        setContentView(web);
        web.loadUrl(HOME + "garagem3d.html");
    }

    private WebResourceResponse asset(String path) {
        String type = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "application/javascript"
                : path.endsWith(".json") ? "application/json" : path.endsWith(".glb") ? "model/gltf-binary"
                : "text/plain";
        try {
            if (path.equals("list.json")) {
                StringBuilder out = new StringBuilder("[");
                for (String f : getAssets().list("g")) {
                    if (out.length() > 1) out.append(',');
                    out.append(org.json.JSONObject.quote(f));
                }
                return new WebResourceResponse(type, "UTF-8",
                        new ByteArrayInputStream(out.append(']').toString().getBytes("UTF-8")));
            }
            WebResourceResponse res = new WebResourceResponse(type, "UTF-8", getAssets().open(path));
            Map<String, String> h = new HashMap<String, String>();
            h.put("Access-Control-Allow-Origin", "*");
            res.setResponseHeaders(h);
            return res;
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not found",
                    new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        }
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
