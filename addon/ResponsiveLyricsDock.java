/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.morphe.addon.lyrics;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Toast;
import android.widget.TextView;

import android.util.Log;


/**
 * A tablet landscape lyrics panel. It uses the existing lyric renderer and
 * the visible player/queue bounds; the playback controls keep their native behavior.
 */
public final class ResponsiveLyricsDock implements
        Application.ActivityLifecycleCallbacks, ViewTreeObserver.OnGlobalLayoutListener {
    private static final String PREFS = "responsive_lyrics";
    private static final String EXPANDED = "expanded";
    private static final int ACTION_WIDTH_DP = 92;
    private static final String KOREAN_TOP_SONGS =
            "https://music.youtube.com/playlist?list=PL4fGSI1pDJn6jXS_Tv_N9B8Z0HTRVJE0m";
    private static final String ARTIST_PREFERENCES = "https://music.youtube.com/tasteprofile";
    private static final ResponsiveLyricsDock INSTANCE = new ResponsiveLyricsDock();

    private Application registeredApplication;
    private Activity activity;
    private FrameLayout root;
    private LinearLayout surface;
    private Button toggle;
    private LinearLayout header;
    private TextView track;
    private FrameLayout body;
    private View lyricsView;
    private TextView emptyLyrics;
    private boolean expanded;
    private boolean updating;
    private float gestureX;
    private float gestureY;

    private ResponsiveLyricsDock() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Metadata can arrive from the playback thread. Touch views only on the main thread. */
    public static void refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(ResponsiveLyricsDock::refresh);
            return;
        }
        try {
            Activity active = NativeLyrics.activity();
            if (active == null || active.isFinishing() || active.isDestroyed()) return;
            INSTANCE.register(active.getApplication());
            INSTANCE.attach(active);
        } catch (RuntimeException error) {
            Log.e("ResponsiveLyrics", "Could not attach responsive lyrics", error);
        }
    }

    /** Start from the actual player Activity even before the first metadata event. */
    public static void onPlayerResumed(Activity active) {
        INSTANCE.register(active.getApplication());
        INSTANCE.attach(active);
    }

    private void register(Application application) {
        if (registeredApplication == application) return;
        if (registeredApplication != null) {
            registeredApplication.unregisterActivityLifecycleCallbacks(this);
        }
        registeredApplication = application;
        application.registerActivityLifecycleCallbacks(this);
    }

    private void attach(Activity active) {
        View content = active.findViewById(android.R.id.content);
        if (!(content instanceof FrameLayout target)) return;
        if (activity == active && root == target) {
            updateTrackHeader();
            onGlobalLayout();
            return;
        }
        detach();
        activity = active;
        root = target;
        expanded = preferences().getBoolean(EXPANDED, false);
        root.getViewTreeObserver().addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }

    private void detach() {
        if (root != null && root.getViewTreeObserver().isAlive()) {
            root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
        }
        removeSurface();
        root = null;
        activity = null;
    }

    private SharedPreferences preferences() {
        return activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private View find(String name) {
        int id = activity.getResources().getIdentifier(
                name, "id", activity.getPackageName());
        if (id == 0) {
            id = activity.getResources().getIdentifier(name, "id", "com.google.android.apps.youtube.music");
        }
        return id == 0 ? null : root.findViewById(id);
    }

    private static Rect bounds(View view) {
        Rect result = new Rect();
        return view != null && view.isShown() && view.getGlobalVisibleRect(result)
                ? result : null;
    }

    private static boolean isVisible(View view) {
        return bounds(view) != null;
    }

    private int dp(int amount) {
        return Math.round(amount * activity.getResources().getDisplayMetrics().density);
    }

    @Override
    public void onGlobalLayout() {
        if (updating || root == null || activity == null) return;
        updating = true;
        try {
            updateLayout();
        } catch (RuntimeException error) {
            detach();
            Log.e("ResponsiveLyrics", "Could not lay out responsive lyrics", error);
        } finally {
            updating = false;
        }
    }

    private void updateLayout() {
        Configuration config = activity.getResources().getConfiguration();
        if (config.smallestScreenWidthDp < 600 || config.orientation != Configuration.ORIENTATION_LANDSCAPE
                || !NativeLyrics.setting("LYRICS_ENABLED")) {
            removeSurface();
            return;
        }

        Rect screen = bounds(root);
        if (screen == null) {
            removeSurface();
            return;
        }
        Rect queue = bounds(find("queue_list"));
        // Some tablet layouts wrap both panes in player_panel. Test the queue
        // against the window, since the outer player can span its full width.
        if (!isRightPane(queue, screen)) {
            if (!hasLeftPlayer(screen)) {
                removeSurface();
                return;
            }
            queue = findQueueList(root, screen);
        }
        if (queue == null) {
            removeSurface();
            return;
        }
        Rect target = new Rect(queue);
        if (!target.intersect(screen) || target.height() < dp(180)) {
            removeSurface();
            return;
        }
        if (surface == null) buildSurface();
        target.offset(-screen.left, -screen.top);
        if (!expanded) {
            target.left = Math.max(target.left, target.right - dp(2 * ACTION_WIDTH_DP));
            target.bottom = Math.min(target.bottom, target.top + dp(48));
        }
        applyBounds(target);
    }

    private boolean hasLeftPlayer(Rect screen) {
        for (String id : PLAYER_CONTROLS) {
            Rect control = bounds(find(id));
            if (control != null && control.centerX() < screen.centerX()
                    && control.centerY() > screen.centerY()) return true;
        }
        Rect player = bounds(find("player_page"));
        if (player == null) player = bounds(find("player_panel"));
        return player != null && player.height() >= dp(320);
    }

    private static final String[] PLAYER_CONTROLS = {
        "player_control_play_pause_replay_button", "play_pause_replay_button",
        "player_control_next_button", "playback_queue_shuffle_button_view"
    };

    private boolean isRightPane(Rect rect, Rect screen) {
        return rect != null && rect.width() >= dp(240) && rect.height() >= dp(240)
                && rect.left >= screen.left + screen.width() / 3
                && rect.centerX() > screen.centerX();
    }

    private Rect findQueueList(View view, Rect screen) {
        if (view == surface || !view.isShown() || !(view instanceof ViewGroup group)) return null;
        if (group.getChildCount() > 0 && (group.canScrollVertically(-1) || group.canScrollVertically(1))) {
            Rect candidate = bounds(group);
            if (isRightPane(candidate, screen)) return candidate;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            Rect match = findQueueList(group.getChildAt(i), screen);
            if (match != null) return match;
        }
        return null;
    }

    private void buildSurface() {
        surface = new LinearLayout(activity);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setBackgroundColor(Color.rgb(24, 24, 24));
        surface.setElevation(dp(8));

        header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        surface.addView(header, new LinearLayout.LayoutParams(-1, dp(48)));

        track = new TextView(activity);
        track.setTextColor(Color.WHITE);
        track.setTextSize(14);
        track.setPadding(dp(12), 0, dp(8), 0);
        track.setMaxLines(2);
        header.addView(track, new LinearLayout.LayoutParams(0, -1, 1f));
        track.setGravity(Gravity.CENTER_VERTICAL);

        Button musicChoices = new Button(activity);
        musicChoices.setText("차트·추천");
        musicChoices.setMinWidth(0);
        musicChoices.setMinimumWidth(0);
        musicChoices.setContentDescription("한국 차트 및 추천 아티스트 선택");
        musicChoices.setOnClickListener(this::showMusicChoices);
        header.addView(musicChoices, new LinearLayout.LayoutParams(dp(ACTION_WIDTH_DP), -1));

        toggle = new Button(activity);
        toggle.setAllCaps(false);
        toggle.setMinWidth(0);
        toggle.setMinimumWidth(0);
        toggle.setOnClickListener(view -> setExpanded(!expanded));
        toggle.setOnTouchListener(this::handleHeaderGesture);
        header.setClickable(true);
        header.setOnTouchListener(this::handleHeaderGesture);
        header.addView(toggle, new LinearLayout.LayoutParams(dp(ACTION_WIDTH_DP), -1));
        root.addView(surface, new FrameLayout.LayoutParams(dp(2 * ACTION_WIDTH_DP), dp(48)));
        renderExpanded();
    }

    private void showMusicChoices(View anchor) {
        PopupMenu menu = new PopupMenu(activity, anchor);
        menu.getMenu().add("한국 인기곡 Top 100").setOnMenuItemClickListener(item -> openMusicLink(KOREAN_TOP_SONGS));
        menu.getMenu().add("추천 아티스트 선택").setOnMenuItemClickListener(item -> openMusicLink(ARTIST_PREFERENCES));
        menu.show();
    }

    private boolean openMusicLink(String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(activity.getPackageName());
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(activity, "음악 앱에서 이 페이지를 열 수 없습니다.", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private boolean handleHeaderGesture(View view, MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            gestureX = event.getRawX();
            gestureY = event.getRawY();
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP && expanded) {
            float dx = event.getRawX() - gestureX;
            float dy = event.getRawY() - gestureY;
            boolean closeGesture = dx > dp(40) && dx > Math.abs(dy);
            if (closeGesture) {
                view.setPressed(false);
                setExpanded(false);
                return true;
            }
        }
        return false;
    }

    private void setExpanded(boolean value) {
        expanded = value;
        try {
            renderExpanded();
            preferences().edit().putBoolean(EXPANDED, value).apply();
            onGlobalLayout();
        } catch (RuntimeException error) {
            expanded = false;
            preferences().edit().putBoolean(EXPANDED, false).apply();
            removeSurface();
            Log.e("ResponsiveLyrics", "Could not show lyrics", error);
        }
    }

    private void renderExpanded() {
        track.setVisibility(expanded ? View.VISIBLE : View.GONE);
        toggle.setText(expanded ? "닫기" : "가사");
        toggle.setContentDescription(expanded ? "가사 닫기" : "가사 보기");
        if (expanded && body == null) {
            body = new FrameLayout(activity);
            TextView empty = new TextView(activity);
            empty.setText("표시할 가사가 없습니다.");
            empty.setTextColor(Color.LTGRAY);
            empty.setGravity(Gravity.CENTER);
            body.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            emptyLyrics = empty;
            lyricsView = NativeLyrics.newPanel(activity);
            body.addView(lyricsView, new FrameLayout.LayoutParams(-1, -1));
            surface.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else if (!expanded && body != null) {
            surface.removeView(body);
            body = null;
            lyricsView = null;
            emptyLyrics = null;
        }
        updateTrackHeader();
    }

    private void updateTrackHeader() {
        if (!expanded || track == null) return;
        Object manager = NativeLyrics.manager();
        String title = (String) NativeLyrics.call(manager, "getCurrentRawTitle");
        String artist = (String) NativeLyrics.call(manager, "getCurrentRawArtist");
        String text = (title == null ? "" : title)
                + (artist == null || artist.isEmpty() ? "" : "\n" + artist);
        if (!text.contentEquals(track.getText())) track.setText(text);
    }

    private void applyBounds(Rect rect) {
        FrameLayout.LayoutParams params =
                (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (params.width == rect.width() && params.height == rect.height()
                && params.leftMargin == rect.left && params.topMargin == rect.top) return;
        FrameLayout.LayoutParams updated = new FrameLayout.LayoutParams(
                rect.width(), rect.height(), Gravity.TOP | Gravity.LEFT);
        updated.leftMargin = rect.left;
        updated.topMargin = rect.top;
        surface.setLayoutParams(updated);
    }

    private void removeSurface() {
        if (surface != null && root != null) root.removeView(surface);
        surface = null;
        header = null;
        toggle = null;
        track = null;
        body = null;
        lyricsView = null;
        emptyLyrics = null;
    }

    /** Identify only the extra UI panel, leaving every native panel unchanged. */
    public static boolean isDocked(View view) {
        return view != null && view == INSTANCE.lyricsView;
    }

    /** Called from the existing lyric view's visibility update. */
    public static void applyDockVisibility(View view, boolean visible) {
        if (!isDocked(view)) return;
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) view.setAlpha(1f);
        if (INSTANCE.emptyLyrics != null) {
            INSTANCE.emptyLyrics.setVisibility(visible ? View.GONE : View.VISIBLE);
        }
        view.setKeepScreenOn(visible && NativeLyrics.setting("LYRICS_KEEP_SCREEN_ON"));
    }

    /** Uses the existing public lyrics UI and playback metadata without fetching anything. */
    private static final class NativeLyrics {
        private static final String PREFIX = "app.morphe.extension.music.patches.lyrics.";

        static Activity activity() {
            return (Activity) callStatic("app.morphe.extension.shared.Utils", "getActivity");
        }

        static Object manager() {
            return callStatic(PREFIX + "LyricsManager", "getInstance");
        }

        static View newPanel(Context context) {
            try {
                return (View) Class.forName(PREFIX + "ui.LyricsPanelView")
                        .getConstructor(Context.class).newInstance(context);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Lyrics renderer unavailable", error);
            }
        }

        static boolean setting(String name) {
            try {
                Object value = Class.forName("app.morphe.extension.music.settings.Settings")
                        .getField(name).get(null);
                return Boolean.TRUE.equals(call(value, "get"));
            } catch (ReflectiveOperationException | RuntimeException error) {
                return false;
            }
        }

        static Object call(Object receiver, String method) {
            try {
                return receiver.getClass().getMethod(method).invoke(receiver);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Lyrics UI method unavailable: " + method, error);
            }
        }

        static Object callStatic(String owner, String method) {
            try {
                return Class.forName(owner).getMethod(method).invoke(null);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Lyrics UI method unavailable: " + method, error);
            }
        }
    }

    @Override public void onActivityResumed(Activity active) { attach(active); }
    @Override public void onActivityPaused(Activity active) {
        if (activity == active) detach();
    }
    @Override public void onActivityDestroyed(Activity active) {
        if (activity == active) detach();
    }
    @Override public void onActivityCreated(Activity active, Bundle state) {}
    @Override public void onActivityStarted(Activity active) {}
    @Override public void onActivityStopped(Activity active) {}
    @Override public void onActivitySaveInstanceState(Activity active, Bundle state) {}
}
