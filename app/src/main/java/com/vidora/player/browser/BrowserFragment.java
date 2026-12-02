package com.vidora.player.browser;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.Bookmark;
import com.vidora.player.data.BrowserHistory;
import com.vidora.player.data.Prefs;
import com.vidora.player.download.DownloadDialog;
import com.vidora.player.download.DownloadGuard;
import com.vidora.player.util.NetworkUtils;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class BrowserFragment extends Fragment {

    private FrameLayout webContainer;
    private View homeView;
    private EditText urlBar;
    private ProgressBar progress;
    private TextView badge;
    private ImageButton btnBack;
    private ImageButton btnForward;

    private final List<BrowserTab> tabs = new ArrayList<>();
    private int activeTab = 0;
    private final Map<String, DetectedVideo> detected = new LinkedHashMap<>();
    private boolean incognito;
    private boolean desktop;
    private String lastRecorded = "";
    private String pendingUrl;
    private String currentPage = "";
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    private class BrowserTab {
        WebView webView;
        String url = "";
        String title = "New tab";
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_browser, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        webContainer = view.findViewById(R.id.web_container);
        homeView = view.findViewById(R.id.home_view);
        urlBar = view.findViewById(R.id.url_bar);
        progress = view.findViewById(R.id.progress);
        badge = view.findViewById(R.id.badge_count);
        btnBack = view.findViewById(R.id.btn_back);
        btnForward = view.findViewById(R.id.btn_forward);

        desktop = Prefs.isBrowserDesktopMode();

        btnBack.setOnClickListener(v -> {
            BrowserTab tab = current();
            if (tab != null && tab.webView.canGoBack()) tab.webView.goBack();
        });
        btnForward.setOnClickListener(v -> {
            BrowserTab tab = current();
            if (tab != null && tab.webView.canGoForward()) tab.webView.goForward();
        });

        urlBar.setOnEditorActionListener((v, actionId, event) -> {
            loadUrl(urlBar.getText().toString());
            return true;
        });
        urlBar.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                android.graphics.drawable.Drawable end = urlBar.getCompoundDrawablesRelative()[2];
                int size = end != null ? end.getBounds().width() : 0;
                int threshold = size > 0 ? size + dp(12) : dp(40);
                if (event.getX() >= urlBar.getWidth() - threshold) {
                    BrowserTab tab = current();
                    if (tab != null) tab.webView.reload();
                    return true;
                }
            }
            return false;
        });

        view.findViewById(R.id.btn_videos).setOnClickListener(v -> showDetectedSheet());
        view.findViewById(R.id.btn_menu).setOnClickListener(this::showMenu);

        ChipGroup chips = view.findViewById(R.id.quick_links);
        addQuickLink(chips, "Google", "https://www.google.com");
        addQuickLink(chips, "DuckDuckGo", "https://duckduckgo.com");
        addQuickLink(chips, "Wikipedia", "https://www.wikipedia.org");

        String initial = pendingUrl != null ? pendingUrl : Prefs.getBrowserHome();
        pendingUrl = null;
        newTab(initial);
        if (initial != null) urlBar.setText(initial);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void addQuickLink(ChipGroup group, String label, String url) {
        Chip chip = new Chip(requireContext());
        chip.setText(label);
        chip.setOnClickListener(v -> loadUrl(url));
        group.addView(chip);
    }

    private BrowserTab current() {
        if (tabs.isEmpty()) return null;
        return tabs.get(Math.min(activeTab, tabs.size() - 1));
    }

    private BrowserTab newTab(String url) {
        BrowserTab tab = new BrowserTab();
        WebView webView = new WebView(requireContext());
        configureWebView(webView);
        tab.webView = webView;
        tab.url = url;
        tabs.add(tab);
        webContainer.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        webView.setVisibility(View.GONE);
        if (url != null && !url.isEmpty()) {
            webView.loadUrl(url);
        }
        switchToTab(tabs.size() - 1);
        return tab;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void configureWebView(WebView webView) {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setCacheMode(incognito ? WebSettings.LOAD_NO_CACHE : WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(desktop ? desktopUserAgent(settings.getUserAgentString())
                : settings.getUserAgentString());
        settings.setSupportMultipleWindows(false);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebClient());
        webView.setWebChromeClient(new ChromeClient());
        webView.addJavascriptInterface(new VideoBridge(), "VidoraBridge");
        webView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            if (url == null || looksLikeAd(url)) return;
            if (DownloadGuard.isBlockedUrl(url) || DownloadGuard.isBlockedMime(mimetype)) {
                Toast.makeText(requireContext(), DownloadGuard.message(), Toast.LENGTH_LONG).show();
                return;
            }
            String type = VideoDetector.typeFor(url);
            DetectedVideo video = new DetectedVideo(url, guessTitle(url), currentUrl(), type);
            video.userAgent = userAgent;
            video.mimeType = mimetype;
            addDetected(video, true, 1500);
            DownloadDialog.show(requireActivity(), url, guessTitle(url), type);
        });
        webView.setBackgroundColor(0x00000000);
    }

    private String desktopUserAgent(String current) {
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                + "Chrome/124.0.0.0 Safari/537.36";
    }

    private String guessTitle(String url) {
        try {
            String last = url.substring(url.lastIndexOf('/') + 1);
            int q = last.indexOf('?');
            if (q > 0) last = last.substring(0, q);
            return Uri.decode(last);
        } catch (Exception e) {
            return "Video";
        }
    }

    private String currentUrl() {
        BrowserTab tab = current();
        return tab == null ? "" : tab.url;
    }

    public void loadUrl(String input) {
        String url = normalize(input);
        if (url == null) return;
        if (webContainer == null) {
            pendingUrl = url;
            return;
        }
        BrowserTab tab = current();
        if (tab == null) tab = newTab(url);
        else tab.webView.loadUrl(url);
        urlBar.setText(url);
        homeView.setVisibility(View.GONE);
        urlBar.clearFocus();
        if (getActivity() != null) {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    getActivity().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(urlBar.getWindowToken(), 0);
        }
    }

    public boolean handleBack() {
        BrowserTab tab = current();
        if (tab != null) {
            if (fullscreenView != null) {
                hideFullscreen();
                return true;
            }
            if (tab.webView.canGoBack()) {
                tab.webView.goBack();
                return true;
            }
        }
        return false;
    }

    private String normalize(String input) {
        if (input == null) return null;
        String value = input.trim();
        if (value.isEmpty()) return null;
        String lower = value.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("file://") || lower.startsWith("about:")) {
            return value;
        }
        if (lower.startsWith("www.") || (value.contains(".") && !value.contains(" "))) {
            return "https://" + value;
        }
        return Prefs.getSearchEngine() + Uri.encode(value);
    }

    private class WebClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl().toString();
            String scheme = request.getUrl().getScheme();
            if (scheme == null) return false;
            if (scheme.startsWith("http")) return false;
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                startActivity(intent);
            } catch (Exception ignored) {
                Toast.makeText(requireContext(), "Cannot open this link", Toast.LENGTH_SHORT).show();
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            BrowserTab tab = tabFor(view);
            boolean active = view == currentWebView();
            if (active && !url.equals(currentPage)) {
                currentPage = url;
                detected.clear();
                updateBadge();
            }
            if (active) {
                homeView.setVisibility(View.GONE);
                progress.setVisibility(View.VISIBLE);
                progress.setProgress(0);
                urlBar.setText(url);
            }
            if (tab != null) tab.url = url;
            btnBack.setAlpha(view.canGoBack() ? 1f : 0.4f);
            btnForward.setAlpha(view.canGoForward() ? 1f : 0.4f);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            progress.setVisibility(View.GONE);
            BrowserTab tab = tabFor(view);
            if (tab != null) {
                tab.url = url;
                tab.title = view.getTitle() != null ? view.getTitle() : url;
            }
            if (!incognito && !url.startsWith("about:") && !url.equals(lastRecorded)) {
                lastRecorded = url;
                String title = view.getTitle() != null ? view.getTitle() : url;
                AppDatabase.run(() -> AppDatabase.get().browserHistory()
                        .insert(new BrowserHistory(title, url)));
            }
            view.evaluateJavascript(VideoDetector.js(requireContext()), null);
            btnBack.setAlpha(view.canGoBack() ? 1f : 0.4f);
            btnForward.setAlpha(view.canGoForward() ? 1f : 0.4f);
        }

        @Nullable
        @Override
        public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view,
                                                                        WebResourceRequest request) {
            try {
                String url = request.getUrl().toString();
                if (looksLikeAd(url)) return null;
                String lower = url.toLowerCase(Locale.US);
                boolean manifest = lower.contains(".m3u8") || lower.contains(".mpd");
                boolean videoFile = lower.contains(".mp4") || lower.contains(".webm")
                        || lower.contains(".mov") || lower.contains(".m4v")
                        || lower.contains("videoplayback") || lower.contains("googlevideo.com/videoplayback");
                // HLS/DASH segments (.ts/.m4s) are pieces of one stream, never separate videos.
                if (lower.contains(".ts") || lower.contains(".m4s") || lower.contains(".aac")) {
                    return null;
                }
                if (manifest || videoFile) {
                    if (lower.endsWith("/init.mp4") || lower.contains("init.mp4?")) return null;
                    String referer = request.getRequestHeaders() != null
                            ? request.getRequestHeaders().get("Referer") : null;
                    final DetectedVideo video = new DetectedVideo(url, guessTitle(url),
                            currentUrl(), VideoDetector.typeFor(url));
                    video.referer = referer == null ? "" : referer;
                    // Sniffed files are a fallback for MSE/blob players. Give the DOM
                    // detector (which can see size, position and ad containers) priority.
                    final int score = manifest ? 650 : 300;
                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> addDetected(video, false, score));
                    }
                }
            } catch (Exception ignored) {
            }
            return null;
        }
    }

    private static final String[] AD_MARKERS = {
            "doubleclick", "googlesyndication", "googleadservices", "adsystem",
            "adservice", "adserver", "/vast", "/vmap", "imasdk", "prebid",
            "rubiconproject", "pubmatic", "taboola", "outbrain", "/ads/",
            "/advert", "popunder", "/banner", "ad-banner", "/preview/",
            "/sprite", "/thumbs/", "trafficjunky", "exoclick", "juicyads"
    };

    private boolean looksLikeAd(String url) {
        if (url == null) return true;
        String lower = url.toLowerCase(Locale.US);
        for (String marker : AD_MARKERS) {
            if (lower.contains(marker)) return true;
        }
        return false;
    }

    private BrowserTab tabFor(WebView webView) {
        for (BrowserTab tab : tabs) {
            if (tab.webView == webView) return tab;
        }
        return null;
    }

    private class ChromeClient extends WebChromeClient {

        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            progress.setProgress(newProgress);
        }

        @Override
        public void onReceivedTitle(WebView view, String title) {
            BrowserTab tab = tabFor(view);
            if (tab != null && title != null) tab.title = title;
            if (title != null && view == currentWebView() && !title.isEmpty()) {
                urlBar.setText(tab != null && tab.url != null ? tab.url : urlBar.getText());
            }
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            if (fullscreenView != null) {
                callback.onCustomViewHidden();
                return;
            }
            fullscreenView = view;
            fullscreenCallback = callback;
            ViewGroup root = requireActivity().findViewById(android.R.id.content);
            root.addView(view, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            requireActivity().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }

        @Override
        public void onHideCustomView() {
            hideFullscreen();
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            request.deny();
        }
    }

    private void hideFullscreen() {
        if (fullscreenView != null) {
            ViewParent parent = fullscreenView.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(fullscreenView);
            fullscreenView = null;
        }
        if (fullscreenCallback != null) {
            fullscreenCallback.onCustomViewHidden();
            fullscreenCallback = null;
        }
        requireActivity().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private WebView currentWebView() {
        BrowserTab tab = current();
        return tab == null ? null : tab.webView;
    }

    private class VideoBridge {
        @JavascriptInterface
        public void onVideo(String json) {
            try {
                JSONObject object = new JSONObject(json);
                String url = object.optString("url", "");
                if (url.isEmpty() || url.startsWith("blob:") || looksLikeAd(url)) return;
                String page = object.optString("page", "");
                DetectedVideo video = new DetectedVideo(url,
                        object.optString("title", ""), page,
                        VideoDetector.typeFor(url));
                video.poster = object.optString("poster", "");
                int height = object.optInt("h", 0);
                if (height > 0) video.quality = height + "p";
                int score = object.optInt("score", 0);
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        if (!page.isEmpty() && !page.equals(currentPage)) {
                            currentPage = page;
                            detected.clear();
                        }
                        addDetected(video, false, score);
                    });
                }
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void onError(String message) {
        }
    }

    /**
     * Keeps one primary video for the page. A stronger candidate (the video the
     * user actually started, or the page's og:video) replaces weaker ad/preview hits.
     */
    private void addDetected(DetectedVideo video, boolean showToast, int score) {
        if (video.url.isEmpty() || looksLikeAd(video.url)) return;
        video.score = score;
        DetectedVideo existing = detected.get(video.url);
        if (existing != null) {
            if (score > existing.score) existing.score = score;
            return;
        }
        int bestScore = 0;
        for (DetectedVideo item : detected.values()) {
            bestScore = Math.max(bestScore, item.score);
        }
        if (detected.isEmpty() || score > bestScore) {
            detected.clear();
            detected.put(video.url, video);
            updateBadge();
            if (showToast) {
                Toast.makeText(requireContext(), "Video detected", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void updateBadge() {
        if (badge == null) return;
        int count = detected.size();
        if (count > 0) {
            badge.setVisibility(View.VISIBLE);
            badge.setText(count > 9 ? "9+" : String.valueOf(count));
        } else {
            badge.setVisibility(View.GONE);
        }
    }

    private void showDetectedSheet() {
        if (detected.isEmpty()) {
            Toast.makeText(requireContext(), R.string.browser_no_videos, Toast.LENGTH_LONG).show();
            return;
        }
        DetectedVideosSheet sheet = DetectedVideosSheet.newInstance(new ArrayList<>(detected.values()));
        sheet.show(getChildFragmentManager(), "detected");
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, "New tab");
        menu.getMenu().add(0, 2, 1, "Tabs (" + tabs.size() + ")");
        menu.getMenu().add(0, 3, 2, "Detected videos (" + detected.size() + ")");
        menu.getMenu().add(0, 4, 3, "Bookmarks");
        menu.getMenu().add(0, 5, 4, "History");
        menu.getMenu().add(0, 6, 5, "Reload");
        menu.getMenu().add(0, 7, 6, "Share page");
        menu.getMenu().add(0, 8, 7, "Add bookmark");
        menu.getMenu().add(0, 9, 8, "Incognito").setCheckable(true).setChecked(incognito);
        menu.getMenu().add(0, 10, 9, "Desktop site").setCheckable(true).setChecked(desktop);

        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    newTab(Prefs.getBrowserHome());
                    return true;
                case 2:
                    showTabsSheet();
                    return true;
                case 3:
                    showDetectedSheet();
                    return true;
                case 4:
                    openPanel(BrowserPanelActivity.MODE_BOOKMARKS);
                    return true;
                case 5:
                    openPanel(BrowserPanelActivity.MODE_HISTORY);
                    return true;
                case 6:
                    BrowserTab tab = current();
                    if (tab != null) tab.webView.reload();
                    return true;
                case 7:
                    sharePage();
                    return true;
                case 8:
                    addBookmark();
                    return true;
                case 9:
                    toggleIncognito();
                    return true;
                case 10:
                    toggleDesktop();
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void openPanel(int mode) {
        Intent intent = new Intent(requireContext(), BrowserPanelActivity.class);
        intent.putExtra(BrowserPanelActivity.EXTRA_MODE, mode);
        startActivity(intent);
    }

    private void sharePage() {
        BrowserTab tab = current();
        if (tab == null) return;
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, tab.url);
        startActivity(Intent.createChooser(share, "Share link"));
    }

    private void addBookmark() {
        BrowserTab tab = current();
        if (tab == null || tab.url == null || tab.url.isEmpty()) return;
        String title = tab.title != null ? tab.title : tab.url;
        String url = tab.url;
        AppDatabase.run(() -> {
            Bookmark existing = AppDatabase.get().bookmarks().findByUrl(url);
            String message = existing == null ? "Bookmark added" : "Already bookmarked";
            if (existing == null) {
                AppDatabase.get().bookmarks().insert(new Bookmark(title, url));
            }
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> Toast.makeText(requireContext(),
                        message, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void toggleIncognito() {
        incognito = !incognito;
        Toast.makeText(requireContext(), incognito
                ? "Incognito on — history won't be saved"
                : "Incognito off", Toast.LENGTH_SHORT).show();
        for (BrowserTab tab : tabs) {
            WebSettings settings = tab.webView.getSettings();
            settings.setCacheMode(incognito ? WebSettings.LOAD_NO_CACHE : WebSettings.LOAD_DEFAULT);
        }
        if (incognito) lastRecorded = "";
    }

    private void toggleDesktop() {
        desktop = !desktop;
        Prefs.setBrowserDesktopMode(desktop);
        String defaultUa = WebSettings.getDefaultUserAgent(requireContext());
        for (BrowserTab tab : tabs) {
            tab.webView.getSettings().setUserAgentString(
                    desktop ? desktopUserAgent(defaultUa) : defaultUa);
            tab.webView.reload();
        }
        Toast.makeText(requireContext(), desktop ? "Desktop site on" : "Mobile site",
                Toast.LENGTH_SHORT).show();
    }

    private int themeColor(int attr) {
        android.util.TypedValue value = new android.util.TypedValue();
        if (requireContext().getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return 0xFF1B1A21;
    }

    private void showTabsSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        container.setPadding(pad, dp(8), pad, pad);

        int onSurface = themeColor(com.google.android.material.R.attr.colorOnSurface);
        int onSurfaceVariant = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant);
        int primary = themeColor(com.google.android.material.R.attr.colorPrimary);

        TextView heading = new TextView(requireContext());
        heading.setText("Tabs");
        heading.setTextSize(20);
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        heading.setTextColor(onSurface);
        heading.setPadding(0, pad, 0, dp(4));
        container.addView(heading);

        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            BrowserTab tab = tabs.get(i);

            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));

            TextView label = new TextView(requireContext());
            label.setText((i == activeTab ? "● " : "○ ") + (tab.title != null ? tab.title : tab.url));
            label.setTextSize(15);
            label.setTextColor(i == activeTab ? primary : onSurface);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setPadding(dp(10), dp(12), dp(10), dp(12));
            label.setBackgroundResource(selectableItemBackground());
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(label, labelParams);

            TextView close = new TextView(requireContext());
            close.setText("✕");
            close.setTextSize(16);
            close.setTextColor(onSurfaceVariant);
            close.setGravity(android.view.Gravity.CENTER);
            close.setContentDescription("Close tab");
            close.setBackgroundResource(selectableItemBackground());
            close.setOnClickListener(v -> {
                closeTab(index);
                dialog.dismiss();
            });
            row.addView(close, new LinearLayout.LayoutParams(dp(44), dp(44)));

            label.setOnClickListener(v -> {
                switchToTab(index);
                dialog.dismiss();
            });
            container.addView(row);
        }

        View divider = new View(requireContext());
        divider.setBackgroundColor(themeColor(com.google.android.material.R.attr.colorOutlineVariant));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        dividerParams.topMargin = dp(8);
        dividerParams.bottomMargin = dp(8);
        container.addView(divider, dividerParams);

        TextView newTabRow = new TextView(requireContext());
        newTabRow.setText("+  New tab");
        newTabRow.setTextSize(15);
        newTabRow.setTextColor(primary);
        newTabRow.setPadding(dp(10), dp(12), dp(10), dp(12));
        newTabRow.setBackgroundResource(selectableItemBackground());
        newTabRow.setOnClickListener(v -> {
            newTab(Prefs.getBrowserHome());
            dialog.dismiss();
        });
        container.addView(newTabRow);

        android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext());
        scroll.addView(container);
        dialog.setContentView(scroll);
        dialog.show();
    }

    private int selectableItemBackground() {
        android.util.TypedValue value = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        BrowserTab tab = tabs.remove(index);
        if (tab.webView != null) {
            webContainer.removeView(tab.webView);
            tab.webView.destroy();
        }
        if (tabs.isEmpty()) {
            newTab(Prefs.getBrowserHome());
            return;
        }
        activeTab = Math.min(activeTab, tabs.size() - 1);
        switchToTab(activeTab);
    }

    private void switchToTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        for (int i = 0; i < tabs.size(); i++) {
            tabs.get(i).webView.setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        activeTab = index;
        BrowserTab tab = tabs.get(index);
        urlBar.setText(tab.url);
        btnBack.setAlpha(tab.webView.canGoBack() ? 1f : 0.4f);
        btnForward.setAlpha(tab.webView.canGoForward() ? 1f : 0.4f);
        homeView.setVisibility(View.GONE);
        // Detections belong to the page in front, so start this tab fresh and
        // rescan it (it may have been loaded in the background).
        detected.clear();
        updateBadge();
        currentPage = tab.url == null ? "" : tab.url;
        tab.webView.evaluateJavascript(VideoDetector.js(requireContext()), null);
    }

    @Override
    public void onDestroyView() {
        if (fullscreenView != null) hideFullscreen();
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        for (BrowserTab tab : tabs) {
            tab.webView.destroy();
        }
        tabs.clear();
        super.onDestroy();
    }
}
