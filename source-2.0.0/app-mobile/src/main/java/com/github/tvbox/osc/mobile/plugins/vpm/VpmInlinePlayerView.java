package com.github.tvbox.osc.mobile.plugins.vpm;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.fongmi.vodplus.module.player.InlinePlayer;
import com.github.tvbox.osc.mobile.bootstrap.CapabilityBootstrap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * VPM 模块详情页内播放器（宿主实现，media3 Exo 内核）。
 *
 * <p>模块（如演员库）按类名反射实例化本类、强转 {@link InlinePlayer} 调用，
 * 本类在宿主代码里没有任何静态引用，必须靠 {@link Keep} 与 proguard-rules
 * 双保险保住全类与公开方法，否则 R8 会裁掉、模块只会报「不支持页内播放」。
 * 封包分工上 plugins.* 归 host，本类与接口都在本体里；ExoPlayer/PlayerView
 * 在 media3/ui 插件里，插件 dex 注入宿主类加载器后可达（seed 默认预装）。
 * media3 缺席时构造不触碰 Exo 类，setLines 直接回 error 事件明示。
 *
 * <p>行为：setLines 起播指定线路，带线路 headers（Referer/UA 等，作用于
 * 清单与分片全部请求）；播放失败或长时间未就绪自动换下一条并回 line 事件；
 * 全部失败回 error 事件。全屏把本视图挪到 Activity decorView 并横屏，
 * exitFullscreenIfNeeded 供模块拦截返回键先退全屏。
 */
@Keep
public class VpmInlinePlayerView extends FrameLayout implements InlinePlayer {

    /** 单条线路未就绪超时：超过仍未 STATE_READY 视为失败换线。 */
    private static final long READY_TIMEOUT_MS = 25_000L;
    /** detach 后多久仍未 re-attach 就暂停（页面重渲染的短暂 detach 不误停）。 */
    private static final long DETACH_PAUSE_MS = 600L;

    private static final class Line {
        final String label;
        final String url;
        final Map<String, String> headers;

        Line(String label, String url, Map<String, String> headers) {
            this.label = label;
            this.url = url;
            this.headers = headers;
        }
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Line> lines = new ArrayList<>();
    private final TextView statusView;
    private final ProgressBar bufferingView;

    private Consumer<String> eventListener;
    private PlayerView playerView;
    private ExoPlayer player;
    /** 当前播放器数据源的 headers 指纹，相同则复用播放器不重建。 */
    private String playerHeadersKey;
    private String title = "";
    private int currentIndex = -1;
    /** 本轮 setLines 已尝试过的线路数（含起播条），决定是否还有下一条可换。 */
    private int triedCount = 0;
    private boolean stopped = true;
    private boolean released = false;

    // 全屏状态：原父容器与位置，退出时原样放回。
    private boolean fullscreen = false;
    /** 本类自己挪移视图（进/退全屏）期间为 true，attach/detach 不误判。 */
    private boolean movingForFullscreen = false;
    private ViewGroup fullscreenDecor;
    private ViewGroup fullscreenParent;
    private ViewGroup.LayoutParams fullscreenLayoutParams;
    private int fullscreenIndex = -1;
    private int savedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private int savedSystemUiVisibility = 0;

    private final Runnable readyTimeout = () -> {
        if (player != null && !stopped && player.getPlayWhenReady()
                && player.getPlaybackState() != Player.STATE_READY
                && player.getPlaybackState() != Player.STATE_ENDED) {
            failCurrentLine("线路加载超时");
        }
    };

    private final Runnable detachPause = () -> {
        if (!fullscreen && player != null && player.isPlaying()) {
            player.pause();
        }
    };

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_READY) {
                mainHandler.removeCallbacks(readyTimeout);
                bufferingView.setVisibility(GONE);
                statusView.setVisibility(GONE);
            } else if (state == Player.STATE_BUFFERING) {
                bufferingView.setVisibility(VISIBLE);
            } else if (state == Player.STATE_ENDED) {
                bufferingView.setVisibility(GONE);
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            bufferingView.setVisibility(GONE);
            failCurrentLine("播放失败");
        }
    };

    @Keep
    public VpmInlinePlayerView(Context context) {
        super(context);
        setBackgroundColor(Color.BLACK);
        setKeepScreenOn(true);

        statusView = new TextView(context);
        statusView.setTextColor(Color.WHITE);
        statusView.setTextSize(14f);
        statusView.setGravity(Gravity.CENTER);
        int pad = dp(16);
        statusView.setPadding(pad, pad, pad, pad);
        statusView.setVisibility(GONE);
        addView(statusView, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        bufferingView = new ProgressBar(context);
        bufferingView.setVisibility(GONE);
        addView(bufferingView, new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    // ---- InlinePlayer ----

    @Override
    public void setLines(String linesJson, int index, String title) {
        runOnMain(() -> {
            released = false;
            this.title = title == null ? "" : title;
            lines.clear();
            try {
                JSONArray array = new JSONArray(linesJson == null ? "[]" : linesJson);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item == null) continue;
                    String url = item.optString("url").trim();
                    if (url.isEmpty()) continue;
                    Map<String, String> headers = new LinkedHashMap<>();
                    JSONObject rawHeaders = item.optJSONObject("headers");
                    if (rawHeaders != null) {
                        JSONArray names = rawHeaders.names();
                        if (names != null) {
                            for (int j = 0; j < names.length(); j++) {
                                String name = names.optString(j);
                                String value = rawHeaders.optString(name);
                                if (!name.isEmpty() && !value.isEmpty()) {
                                    headers.put(name, value);
                                }
                            }
                        }
                    }
                    lines.add(new Line(item.optString("label"), url, headers));
                }
            } catch (Exception ignored) {
                // 解析失败按无线路线处理，下面统一回 error。
            }
            if (lines.isEmpty()) {
                stopped = true;
                showStatus("暂无可播线路");
                emitError(-1, "暂无可播线路，请换一条线路或补链");
                return;
            }
            triedCount = 0;
            startLine(clampIndex(index), false);
        });
    }

    @Override
    public void playLine(int index) {
        runOnMain(() -> {
            if (lines.isEmpty()) return;
            released = false;
            triedCount = 0;
            startLine(clampIndex(index), true);
        });
    }

    @Override
    public void togglePlay() {
        runOnMain(() -> {
            if (player == null) {
                if (!lines.isEmpty()) {
                    released = false;
                    triedCount = 0;
                    startLine(clampIndex(currentIndex), false);
                }
                return;
            }
            if (stopped || player.getPlaybackState() == Player.STATE_IDLE
                    || player.getPlaybackState() == Player.STATE_ENDED) {
                if (!lines.isEmpty()) {
                    triedCount = 0;
                    startLine(clampIndex(currentIndex), false);
                }
            } else if (player.isPlaying()) {
                player.pause();
            } else {
                player.play();
            }
        });
    }

    @Override
    public void stopPlayback() {
        runOnMain(() -> {
            stopped = true;
            mainHandler.removeCallbacks(readyTimeout);
            bufferingView.setVisibility(GONE);
            if (player != null) {
                player.pause();
                player.stop();
            }
        });
    }

    @Override
    public void releasePlayer() {
        runOnMain(() -> {
            released = true;
            stopped = true;
            mainHandler.removeCallbacks(readyTimeout);
            mainHandler.removeCallbacks(detachPause);
            if (fullscreen) exitFullscreen();
            if (player != null) {
                player.removeListener(playerListener);
                player.release();
                player = null;
                playerHeadersKey = null;
            }
            if (playerView != null) {
                playerView.setPlayer(null);
            }
            bufferingView.setVisibility(GONE);
        });
    }

    @Override
    public boolean isFullscreen() {
        return fullscreen;
    }

    @Override
    public boolean exitFullscreenIfNeeded() {
        if (!fullscreen) return false;
        runOnMain(this::exitFullscreen);
        return true;
    }

    @Override
    public void setEventListener(Consumer<String> listener) {
        this.eventListener = listener;
    }

    // ---- 起播与换线 ----

    private int clampIndex(int index) {
        if (lines.isEmpty()) return -1;
        return Math.max(0, Math.min(index, lines.size() - 1));
    }

    private void startLine(int index, boolean notify) {
        if (index < 0 || index >= lines.size()) return;
        if (!CapabilityBootstrap.hasCapability("media3")) {
            stopped = true;
            showStatus("未安装 Exo 播放引擎插件");
            emitError(index, "未安装 Exo 播放引擎插件，请先在插件市场安装");
            return;
        }
        currentIndex = index;
        triedCount++;
        stopped = false;
        statusView.setVisibility(GONE);
        bufferingView.setVisibility(VISIBLE);

        Line line = lines.get(index);
        ExoPlayer exo = ensurePlayer(line);
        if (exo == null) {
            failCurrentLine("播放器初始化失败");
            return;
        }
        MediaItem.Builder item = new MediaItem.Builder()
                .setUri(Uri.parse(line.url))
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(title).build());
        String mime = mimeTypeOf(line.url);
        if (mime != null) item.setMimeType(mime);
        exo.setMediaItem(item.build());
        exo.prepare();
        exo.setPlayWhenReady(true);
        exo.play();

        mainHandler.removeCallbacks(readyTimeout);
        mainHandler.postDelayed(readyTimeout, READY_TIMEOUT_MS);
        if (notify) emitLine(index);
    }

    /** 当前线路失败：还有未试线路就换下一条（回 line 事件），否则回 error。 */
    private void failCurrentLine(String reason) {
        if (stopped || released || lines.isEmpty()) return;
        mainHandler.removeCallbacks(readyTimeout);
        if (triedCount < lines.size()) {
            int next = (currentIndex + 1) % lines.size();
            startLine(next, true);
        } else {
            stopped = true;
            bufferingView.setVisibility(GONE);
            showStatus("播放失败，请换一条线路或补链");
            emitError(currentIndex, reason + "，请换一条线路或补链");
        }
    }

    /**
     * 按线路 headers 建/复用 ExoPlayer。headers 在数据源工厂层注入，
     * 清单与分片请求都带上（防盗链认 Referer 时只带首请求不够）。
     * 每条线路 headers 可能不同，换线时重建数据源工厂即重建播放器，
     * 保留 PlayerView 表面不断画面。
     */
    private ExoPlayer ensurePlayer(Line line) {
        try {
            if (playerView == null) {
                playerView = new PlayerView(getContext());
                playerView.setUseController(true);
                playerView.setControllerShowTimeoutMs(3000);
                playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
                playerView.setKeepContentOnPlayerReset(true);
                // media3 回调参数是「点击后应进入的状态」：true=应全屏，
                // 不是点击前的状态。此前写反，第一次点全屏只会走
                // exitFullscreen 空转、图标却切成退出态，再点才真进全屏，
                // 状态与画面全程错位（黑屏/任务卡快照异常即源于此）。
                playerView.setFullscreenButtonClickListener(shouldBeFullscreen -> {
                    if (shouldBeFullscreen) enterFullscreen();
                    else exitFullscreen();
                });
                addView(playerView, 0, new LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            }
            Map<String, String> headers = new LinkedHashMap<>(line.headers);
            String headersKey = headers.toString();
            if (player != null && headersKey.equals(playerHeadersKey)) {
                return player;
            }
            if (player != null) {
                player.removeListener(playerListener);
                player.release();
                player = null;
                playerHeadersKey = null;
            }
            String userAgent = removeHeaderIgnoreCase(headers, "User-Agent");
            if (!hasHeaderIgnoreCase(headers, "Referer")) {
                // 域名兜底：模块没给 Referer 时用播放地址自身域名，
                // 部分 CDN 只认同域 Referer，空 Referer 直接 403。
                String origin = originOf(line.url);
                if (origin != null) headers.put("Referer", origin);
            }
            DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(30_000)
                    .setDefaultRequestProperties(headers);
            if (userAgent != null && !userAgent.isEmpty()) {
                httpFactory.setUserAgent(userAgent);
            }
            player = new ExoPlayer.Builder(getContext().getApplicationContext())
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(httpFactory))
                    .build();
            player.setAudioAttributes(
                    new AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build(),
                    true);
            player.addListener(playerListener);
            playerHeadersKey = headersKey;
            playerView.setPlayer(player);
            return player;
        } catch (Throwable error) {
            // media3/ui 插件缺席或版本不齐时 NoClassDefFoundError 等在此兜住，
            // 不让模块页崩；上层 failCurrentLine 会换线/回 error 明示。
            player = null;
            playerHeadersKey = null;
            return null;
        }
    }

    private static String mimeTypeOf(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        int query = lower.indexOf('?');
        String path = query >= 0 ? lower.substring(0, query) : lower;
        if (path.endsWith(".m3u8") || lower.contains(".m3u8")) {
            return MimeTypes.APPLICATION_M3U8;
        }
        if (path.endsWith(".mpd")) return MimeTypes.APPLICATION_MPD;
        return null;
    }

    private static String originOf(String url) {
        try {
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) return null;
            return scheme + "://" + host + "/";
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean hasHeaderIgnoreCase(Map<String, String> headers, String name) {
        for (String key : headers.keySet()) {
            if (key.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private static String removeHeaderIgnoreCase(Map<String, String> headers, String name) {
        String found = null;
        for (String key : new ArrayList<>(headers.keySet())) {
            if (key.equalsIgnoreCase(name)) found = headers.remove(key);
        }
        return found;
    }

    // ---- 全屏 ----

    private void enterFullscreen() {
        if (fullscreen) return;
        Activity activity = findActivity(getContext());
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent == null) return;
        fullscreenParent = parent;
        fullscreenIndex = parent.indexOfChild(this);
        fullscreenLayoutParams = getLayoutParams();
        // 先置位再挪移：removeView 的 detach 不能按「离开页面」排暂停，
        // addView 的 attach 也不能按「模块抢回视图」误退全屏。
        fullscreen = true;
        movingForFullscreen = true;
        try {
            parent.removeView(this);
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            fullscreenDecor = decor;
            decor.addView(this, new FrameLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            bringToFront();
        } finally {
            movingForFullscreen = false;
        }
        if (playerView != null) playerView.setFullscreenButtonState(true);

        savedOrientation = activity.getRequestedOrientation();
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        Window window = activity.getWindow();
        savedSystemUiVisibility = window.getDecorView().getSystemUiVisibility();
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void exitFullscreen() {
        if (!fullscreen) return;
        Activity activity = findActivity(getContext());
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        // 挪移完成前保持 fullscreen=true 并打 moving 标记：放回详情页的
        // attach 若按「模块抢回」处理会重复恢复方向/系统栏并清状态。
        movingForFullscreen = true;
        try {
            if (parent != null) parent.removeView(this);
            if (fullscreenParent != null) {
                int index = Math.min(Math.max(fullscreenIndex, 0), fullscreenParent.getChildCount());
                fullscreenParent.addView(this, index, fullscreenLayoutParams);
            }
        } finally {
            movingForFullscreen = false;
        }
        fullscreen = false;
        fullscreenParent = null;
        fullscreenDecor = null;
        fullscreenLayoutParams = null;
        fullscreenIndex = -1;
        if (playerView != null) playerView.setFullscreenButtonState(false);
        if (activity != null) {
            activity.setRequestedOrientation(savedOrientation);
            Window window = activity.getWindow();
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            window.getDecorView().setSystemUiVisibility(savedSystemUiVisibility);
        }
    }

    private static Activity findActivity(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) return (Activity) current;
            current = ((ContextWrapper) current).getBaseContext();
        }
        return null;
    }

    // ---- 生命周期与事件 ----

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mainHandler.removeCallbacks(detachPause);
        if (!movingForFullscreen && fullscreen && fullscreenDecor != null
                && getParent() != fullscreenDecor) {
            // 全屏中模块重渲染把视图挪回了详情页：按退出全屏收尾，
            // 恢复横竖屏与系统栏，视图留在模块放的位置不再抢回。
            fullscreen = false;
            fullscreenParent = null;
            fullscreenDecor = null;
            fullscreenLayoutParams = null;
            fullscreenIndex = -1;
            if (playerView != null) playerView.setFullscreenButtonState(false);
            Activity activity = findActivity(getContext());
            if (activity != null) {
                activity.setRequestedOrientation(savedOrientation);
                Window window = activity.getWindow();
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                window.getDecorView().setSystemUiVisibility(savedSystemUiVisibility);
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // 页面重渲染/全屏挪移都会短暂 detach；延时确认真离开页面才暂停，
        // 避免音频在后台继续响，也避免重渲染误停。
        if (!movingForFullscreen && !fullscreen && !released) {
            mainHandler.removeCallbacks(detachPause);
            mainHandler.postDelayed(detachPause, DETACH_PAUSE_MS);
        }
    }

    private void showStatus(String text) {
        statusView.setText(text);
        statusView.setVisibility(VISIBLE);
        statusView.bringToFront();
    }

    private void emitLine(int index) {
        emit("{\"type\":\"line\",\"index\":" + index + "}");
    }

    private void emitError(int index, String message) {
        try {
            emit(new JSONObject()
                    .put("type", "error")
                    .put("index", index)
                    .put("message", message)
                    .toString());
        } catch (Exception ignored) {
            // 事件构造失败不影响播放本身。
        }
    }

    private void emit(String eventJson) {
        Consumer<String> listener = eventListener;
        if (listener == null) return;
        runOnMain(() -> {
            try {
                listener.accept(eventJson);
            } catch (Throwable ignored) {
                // 模块回调异常不拖垮宿主播放器。
            }
        });
    }

    private void runOnMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainHandler.post(action);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
