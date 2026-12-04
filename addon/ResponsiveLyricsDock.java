/* SPDX-License-Identifier: GPL-3.0-only */
package app.morphe.addon.lyrics;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.LinearGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.ArrayList;

/** Resize the Music activity's own lyrics sheet, including its header and scrim. */
public final class ResponsiveLyricsDock implements ViewTreeObserver.OnGlobalLayoutListener {
    private static final ResponsiveLyricsDock INSTANCE = new ResponsiveLyricsDock();
    private View root;
    private View host;
    private float oldTranslation;
    private final ArrayList<Size> sizes = new ArrayList<>();
    private final Rect window = new Rect();
    private final Rect queue = new Rect();
    private final int[] origin = new int[2];
    private int watchHost, appHost, modernTitle, legacyTitle, header, content, queueList, lyricsTitle;
    private int currentSong, artistId, actionBar, closeButton, headerBorder;
    private final TrackBinding binding = new TrackBinding();

    public static boolean keepLyrics(boolean requested, String lyricsId, String playingId) {
        return requested && (playingId == null || playingId.isEmpty() || playingId.equals(lyricsId));
    }

    public static void onPlayerResumed(Activity activity) {
        INSTANCE.observe(activity);
    }

    private void observe(Activity activity) {
        View next = activity.findViewById(android.R.id.content);
        if (root == next) return;
        if (root != null) {
            if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            restore();
            binding.cancelReopen();
        }
        root = next;
        if (root == null) return;
        currentSong = id("current_song_view");
        artistId = id("artist");
        actionBar = id("video_action_bar");
        closeButton = id("close_button");
        headerBorder = id("panel_header_bottom_border");
        watchHost = id("watch_engagement_panel_wrapper");
        appHost = id("app_engagement_panel_wrapper");
        modernTitle = id("modern_title");
        legacyTitle = id("title");
        header = id("header_container");
        content = id("panel_content");
        queueList = id("queue_list");
        lyricsTitle = resource("lyrics_tab_title", "string");
        root.getViewTreeObserver().addOnGlobalLayoutListener(this);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) {
                v.removeOnAttachStateChangeListener(this);
                if (v != root) return;
                if (v.getViewTreeObserver().isAlive()) v.getViewTreeObserver().removeOnGlobalLayoutListener(INSTANCE);
                restore();
                binding.cancelReopen();
                root = null;
            }
        });
        onGlobalLayout();
    }

    private int resource(String name, String type) {
        int value = root.getResources().getIdentifier(name, type, root.getContext().getPackageName());
        return value != 0 ? value : root.getResources().getIdentifier(name, type, "com.google.android.apps.youtube.music");
    }

    private int id(String name) { return resource(name, "id"); }

    private boolean lyricsLabel(CharSequence value) {
        if (value == null) return false;
        String title = value.toString().trim();
        return "가사".equals(title) || "Lyrics".equalsIgnoreCase(title)
                || (lyricsTitle != 0 && root.getResources().getString(lyricsTitle).equalsIgnoreCase(title));
    }

    private boolean matches(View view) {
        if (!(view instanceof TextView) || !view.isShown()) return false;
        return lyricsLabel(((TextView) view).getText());
    }

    private View lyricsHeader(View wrapper) {
        if (wrapper == null || !wrapper.isShown()) return null;
        View heading = wrapper.findViewById(header);
        if (heading == null || !heading.isShown() || wrapper.findViewById(content) == null) return null;
        if (matches(heading.findViewById(modernTitle)) || matches(heading.findViewById(legacyTitle))) return heading;
        return containsActiveLyrics(wrapper.findViewById(content)) ? heading : null;
    }

    // The existing lyrics extension can attach its renderer before the native title is populated.
    private static boolean containsActiveLyrics(View view) {
        if (view == null || !view.isShown()) return false;
        if (view.getClass().getName().equals("app.morphe.extension.music.patches.lyrics.ui.LyricsPanelView")) return true;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsActiveLyrics(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    @Override public void onGlobalLayout() {
        if (root == null) return;
        Configuration cfg = root.getResources().getConfiguration();
        if (cfg.orientation != Configuration.ORIENTATION_LANDSCAPE || cfg.smallestScreenWidthDp < 600
                || !root.getGlobalVisibleRect(window)) { restore(); return; }
        View wrapper = root.findViewById(watchHost);
        View heading = lyricsHeader(wrapper);
        if (heading == null) {
            wrapper = root.findViewById(appHost);
            heading = lyricsHeader(wrapper);
        }
        if (heading == null) { restore(); return; }
        if (host != wrapper) {
            restore();
            host = wrapper;
            oldTranslation = host.getTranslationX();
        }
        int left = window.centerX();
        View list = root.findViewById(queueList);
        if (list != null && list.getGlobalVisibleRect(queue) && queue.left >= window.left + window.width()/3
                && queue.width() >= window.width()/3) left = queue.left;
        int width = window.right - left;
        // The wrapper also owns outside-tap handling. Restrict its hit area to the queue.
        resize(host, width);
        // Native layouts can put a tablet max width and centering margins on an inner container.
        for (View v = (View)heading.getParent(); v != null && v != host; ) {
            resize(v, ViewGroup.LayoutParams.MATCH_PARENT);
            v = v.getParent() instanceof View ? (View)v.getParent() : null;
        }
        host.getLocationOnScreen(origin);
        root.getLocationOnScreen(rootOrigin);
        fitNativeSheet(wrapper, heading);
        finishBottomEdge(wrapper.findViewById(content));
        suppressBorder(wrapper.findViewById(headerBorder));
        bindTextPaint(wrapper.findViewById(content));
        binding.observe(wrapper, heading);
        hideQueueBehindSheet(list);
        int delta = rootOrigin[0] + left - window.left - origin[0];
        if (delta != 0) host.setTranslationX(host.getTranslationX() + delta);
    }

    private final Rect visibleFrame = new Rect();
    private View fittedSheet;
    private int originalHeight;
    private int viewportHeight;
    private View fadedScroll;
    private View border;
    private int originalBorderVisibility;
    private boolean originalScrollBar;
    private boolean originalFadeEnabled;
    private int originalBottomPadding;
    private View hiddenQueue;
    private float originalQueueAlpha;

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }

    // Let the native header, close control and scroll body measure together. Only
    // grant a small height increase when it fits on either side of the sheet.
    private void fitNativeSheet(View wrapper, View heading) {
        View sheet = heading;
        while (sheet != wrapper && sheet.findViewById(content) == null) {
            if (!(sheet.getParent() instanceof View parent)) return;
            sheet = parent;
        }
        root.getWindowVisibleDisplayFrame(visibleFrame);
        int top = Math.max(visibleFrame.top, rootOrigin[1]);
        int bottom = Math.min(visibleFrame.bottom, rootOrigin[1] + root.getHeight());
        if (fittedSheet != null && (sheet != fittedSheet || viewportHeight != bottom - top)) {
            restoreHeight();
            return;
        }
        if (sheet == wrapper || fittedSheet != null || sheet.getHeight() <= 0) return;
        sheet.getLocationOnScreen(originY);
        int y = originY[1];
        int height = sheet.getHeight();
        int spare = Math.min(y - top, bottom - (y + height)) - dp(16);
        int extra = Math.min(dp(16), spare);
        if (extra <= 0 || height + extra > (bottom - top) * 0.90f) return;
        ViewGroup.LayoutParams lp = sheet.getLayoutParams();
        fittedSheet = sheet;
        viewportHeight = bottom - top;
        originalHeight = lp.height;
        lp.height = height + extra;
        sheet.setLayoutParams(lp);
    }

    // Music 9.30.53 binds the full player's title and artist under current_song_view.
    // Unlike the mini-player these labels are never replaced by a synchronized lyric.
    private static String textOf(View parent, int id) {
        if (parent == null || !(parent.findViewById(id) instanceof TextView text)) return "";
        return text.getText().toString().trim();
    }

    private View lyricsAction(View view, View bar) {
        if (view == null || !view.isShown()) return null;
        if (lyricsLabel(view.getContentDescription()) || matches(view)) {
            for (View v = view; v != bar; ) {
                if (!v.isEnabled()) return null;
                if (v.hasOnClickListeners() && v.isClickable()) return v;
                if (!(v.getParent() instanceof View parent)) break;
                v = parent;
            }
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View action = lyricsAction(group.getChildAt(i), bar);
                if (action != null) return action;
            }
        }
        return null;
    }

    private View playerLyricsAction() {
        View bar = root.findViewById(actionBar);
        return lyricsAction(bar, bar);
    }

    // The optional base extension may load in the same patching run or already be
    // installed. Its public display hook feeds its existing request/cancellation logic.
    private static final class BaseLyrics {
        static final Method videoId = method("app.morphe.extension.music.shared.VideoInformation", "getVideoId");
        static final String MANAGER = "app.morphe.extension.music.patches.lyrics.LyricsManager";
        static final Method manager = method(MANAGER, "getInstance");
        static final Method display = method(MANAGER, "onDisplayedTrackChanged", String.class, String.class, Uri.class);

        static Method method(String type, String name, Class<?>... args) {
            try { return Class.forName(type, false, ResponsiveLyricsDock.class.getClassLoader()).getMethod(name, args); }
            catch (ReflectiveOperationException | LinkageError ignored) { return null; }
        }
        static String currentId() {
            if (videoId != null) try {
                Object value = videoId.invoke(null);
                if (value instanceof String) return (String)value;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return "";
        }
        static void displayed(String title, String artist) {
            if (manager == null || display == null) return;
            try { display.invoke(manager.invoke(null), title, artist, null); }
            catch (ReflectiveOperationException | LinkageError ignored) {}
        }
    }

    // Monitor only an open tablet sheet. A text pair or playback ID can arrive
    // first. Wait for a stable pair before invoking the newly bound player chip.
    private final class TrackBinding implements Runnable {
        private static final long INTERVAL = 160, SETTLE = 320, REOPEN_LIMIT = 2200;
        private View wrapper, heading, song;
        private String title = "", artist = "", video = "";
        private long changedAt;
        private boolean pending;
        private TextView unavailable;
        private View closingRoot, closingHeader;
        private long reopenUntil;
        private final Runnable reopenCheck = this::reopen;

        void observe(View sheet, View headerView) {
            if (wrapper == sheet && heading == headerView) return;
            detach();
            wrapper = sheet;
            heading = headerView;
            run();
        }

        void detach() {
            clearUnavailable();
            if (root != null) root.removeCallbacks(this);
            wrapper = heading = song = null;
            title = artist = video = "";
            pending = false;
        }

        @Override public void run() {
            if (root == null || wrapper == null || !heading.isShown()) return;
            if (closingRoot != null) return;
            if (song == null || !song.isAttachedToWindow()) song = root.findViewById(currentSong);
            String t = textOf(song, legacyTitle), a = textOf(song, artistId);
            if (!t.isEmpty() && !a.isEmpty()) {
                String v = BaseLyrics.currentId();
                boolean initial = title.isEmpty();
                boolean changed = !TextUtils.equals(title, t) || !TextUtils.equals(artist, a)
                        || (!v.isEmpty() && !video.isEmpty() && !video.equals(v));
                if (!v.isEmpty()) video = v;
                if (changed) {
                    title = t;
                    artist = a;
                    changedAt = SystemClock.uptimeMillis();
                    pending = true;
                    if (initial) {
                        BaseLyrics.displayed(t, a);
                        pending = false;
                    }
                } else if (pending && SystemClock.uptimeMillis() - changedAt >= SETTLE) {
                    pending = false;
                    BaseLyrics.displayed(t, a);
                    if (closeForNewTrack()) return;
                }
            }
            root.postDelayed(this, INTERVAL);
        }

        private boolean closeForNewTrack() {
            if (lyricsHeader(wrapper) != heading || !root.hasWindowFocus()) return false;
            // The extension renderer already listens to the display hook. Only a
            // native panel needs its track-specific endpoint to be opened again.
            if (containsActiveLyrics(wrapper.findViewById(content))) {
                clearUnavailable();
                return false;
            }
            // A transiently unbound chip (or a track without lyrics) must not
            // dismiss the user's open panel just because no action can reopen it.
            View action = playerLyricsAction();
            if (action == null) {
                showUnavailable();
                pending = true;
                changedAt = SystemClock.uptimeMillis();
                return false;
            }
            clearUnavailable();
            View close = heading.findViewById(closeButton);
            if (close == null || !close.isShown() || !close.isEnabled() || !close.hasOnClickListeners()) {
                // Some native header variants have no close action. Dispatch the updated chip directly.
                action.performClick();
                return false;
            }
            closingRoot = root;
            closingHeader = heading;
            reopenUntil = SystemClock.uptimeMillis() + REOPEN_LIMIT;
            if (!close.performClick()) { cancelReopen(); return false; }
            root.postDelayed(reopenCheck, INTERVAL);
            return true;
        }

        private void showUnavailable() {
            if (!(wrapper.findViewById(content) instanceof android.widget.FrameLayout body)) return;
            if (unavailable != null && unavailable.getParent() == body) {
                unavailable.bringToFront();
                return;
            }
            clearUnavailable();
            unavailable = new TextView(body.getContext());
            int message = resource("lyrics_not_available_at_this_time", "string");
            if (message != 0) unavailable.setText(message);
            else unavailable.setText(root.getResources().getConfiguration()
                    .getLocales().get(0).getLanguage().equals("ko") ? "가사를 불러올 수 없어요" : "Lyrics unavailable");
            unavailable.setGravity(android.view.Gravity.CENTER);
            unavailable.setBackgroundColor(0xff1b1e29);
            unavailable.setTextColor(0xffeeeeee);
            unavailable.setClickable(true);
            body.addView(unavailable, new android.widget.FrameLayout.LayoutParams(-1, -1));
        }

        private void clearUnavailable() {
            if (unavailable != null && unavailable.getParent() instanceof ViewGroup parent) parent.removeView(unavailable);
            unavailable = null;
        }

        private void reopen() {
            if (closingRoot == null || closingRoot != root) return;
            Configuration cfg = root.getResources().getConfiguration();
            if (!root.isShown() || !root.hasWindowFocus() || cfg.smallestScreenWidthDp < 600
                    || cfg.orientation != Configuration.ORIENTATION_LANDSCAPE
                    || SystemClock.uptimeMillis() >= reopenUntil) { cancelReopen(); return; }
            for (int wrapperId : new int[]{watchHost, appHost}) {
                View panel = root.findViewById(wrapperId);
                View h = panel == null ? null : panel.findViewById(header);
                if (h == null || !h.isShown() || !h.getGlobalVisibleRect(new Rect())) continue;
                if (h != closingHeader) { cancelReopen(); return; }
                // Closing can empty the title before the header disappears.
                if (lyricsHeader(panel) == null) {
                    View label = h.findViewById(modernTitle);
                    if (label instanceof TextView t && t.isShown() && t.length() > 0) { cancelReopen(); return; }
                }
                root.postDelayed(reopenCheck, INTERVAL);
                return;
            }
            // Resolve the action again after dismissal, so quick skips never replay
            // the previous song's click listener.
            View action = playerLyricsAction();
            if (action == null) { root.postDelayed(reopenCheck, INTERVAL); return; }
            cancelReopen();
            action.performClick();
        }

        void cancelReopen() {
            if (closingRoot != null) closingRoot.removeCallbacks(reopenCheck);
            closingRoot = closingHeader = null;
            if (root != null && wrapper != null && heading.isShown()) {
                root.removeCallbacks(this);
                root.postDelayed(this, INTERVAL);
            }
        }
    }

    private final int[] originY = new int[2];

    private void restoreHeight() {
        if (fittedSheet == null) return;
        ViewGroup.LayoutParams lp = fittedSheet.getLayoutParams();
        if (lp != null) {
            lp.height = originalHeight;
            fittedSheet.setLayoutParams(lp);
        }
        fittedSheet = null;
    }

    private static View verticalScroller(View view) {
        if (view == null || !view.isShown()) return null;
        if (view.canScrollVertically(1) || view.canScrollVertically(-1)
                || view instanceof android.widget.ScrollView) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View scroll = verticalScroller(group.getChildAt(i));
                if (scroll != null) return scroll;
            }
        }
        return null;
    }

    private void finishBottomEdge(View body) {
        if (fadedScroll != null && fadedScroll.isShown() && isInside(fadedScroll, body)) return;
        restoreScroll();
        View scroll = verticalScroller(body);
        if (scroll == null) return;
        fadedScroll = scroll;
        originalFadeEnabled = scroll.isVerticalFadingEdgeEnabled();
        originalScrollBar = scroll.isVerticalScrollBarEnabled();
        originalBottomPadding = scroll.getPaddingBottom();
        scroll.setVerticalFadingEdgeEnabled(false);
        scroll.setVerticalScrollBarEnabled(false);
        setBottomPadding(scroll, Math.max(dp(12), originalBottomPadding));
    }

    private static void setBottomPadding(View view, int bottom) {
        view.setPaddingRelative(view.getPaddingStart(), view.getPaddingTop(), view.getPaddingEnd(), bottom);
    }

    private void restoreScroll() {
        if (fadedScroll == null) return;
        fadedScroll.setVerticalScrollBarEnabled(originalScrollBar);
        fadedScroll.setVerticalFadingEdgeEnabled(originalFadeEnabled);
        setBottomPadding(fadedScroll, originalBottomPadding);
        fadedScroll = null;
    }

    // Some native rows animate their TextPaint with a linear mask. Use the row's
    // existing text colour and alpha, leaving its layout, size and timing intact.
    private View paintBody;
    private final ArrayList<TextView> lyricLabels = new ArrayList<>();
    private final Rect labelBounds = new Rect();
    private final ViewTreeObserver.OnPreDrawListener cleanTextPaint = () -> {
        for (TextView label : lyricLabels) {
            Shader shader = label.getPaint().getShader();
            if (shader instanceof LinearGradient && label.isShown() && label.getGlobalVisibleRect(labelBounds)) {
                label.getPaint().setShader(null);
                label.invalidate();
            }
        }
        return true;
    };

    private void bindTextPaint(View body) {
        if (paintBody != body) {
            if (paintBody != null && paintBody.getViewTreeObserver().isAlive()) {
                paintBody.getViewTreeObserver().removeOnPreDrawListener(cleanTextPaint);
            }
            paintBody = body;
            if (body != null) body.getViewTreeObserver().addOnPreDrawListener(cleanTextPaint);
        }
        lyricLabels.clear();
        if (body != null && fadedScroll != null) collectLyricsLabels(fadedScroll);
    }

    private void collectLyricsLabels(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView label) {
            if (!label.hasOnClickListeners() && !(label instanceof android.widget.Button)) lyricLabels.add(label);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collectLyricsLabels(group.getChildAt(i));
        }
    }

    private void suppressBorder(View next) {
        if (next == border) return;
        if (border != null) border.setVisibility(originalBorderVisibility);
        border = next;
        if (next == null) return;
        originalBorderVisibility = next.getVisibility();
        if (originalBorderVisibility == View.VISIBLE) next.setVisibility(View.INVISIBLE);
    }

    private static boolean isInside(View child, View parent) {
        for (View v = child; v != null; ) {
            if (v == parent) return true;
            v = v.getParent() instanceof View ? (View)v.getParent() : null;
        }
        return false;
    }

    private void hideQueueBehindSheet(View list) {
        if (list == hiddenQueue) return;
        if (hiddenQueue != null) hiddenQueue.setAlpha(originalQueueAlpha);
        hiddenQueue = null;
        if (list == null || isInside(host, list) || isInside(list, host)) return;
        originalQueueAlpha = list.getAlpha();
        hiddenQueue = list;
        list.setAlpha(0f);
    }

    private final int[] rootOrigin = new int[2];

    private void resize(View v, int width) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp == null) return;
        ViewGroup.MarginLayoutParams margins = lp instanceof ViewGroup.MarginLayoutParams ? (ViewGroup.MarginLayoutParams)lp : null;
        if (lp.width == width && (margins == null || (margins.leftMargin == 0 && margins.rightMargin == 0))) return;
        boolean recorded = false;
        for (Size size : sizes) if (size.view == v) { recorded = true; break; }
        if (!recorded) sizes.add(new Size(v, lp, margins));
        lp.width = width;
        if (margins != null) { margins.leftMargin = 0; margins.rightMargin = 0; }
        v.setLayoutParams(lp);
    }

    private void restore() {
        binding.detach();
        if (host == null) return;
        bindTextPaint(null);
        suppressBorder(null);
        restoreHeight();
        restoreScroll();
        hideQueueBehindSheet(null);
        host.setTranslationX(oldTranslation);
        for (Size size : sizes) size.restore();
        sizes.clear();
        host = null;
    }

    private static final class Size {
        final View view;
        final int width, left, right;
        Size(View v, ViewGroup.LayoutParams lp, ViewGroup.MarginLayoutParams margins) {
            view = v; width = lp.width;
            left = margins == null ? 0 : margins.leftMargin;
            right = margins == null ? 0 : margins.rightMargin;
        }
        void restore() {
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp == null) return;
            lp.width = width;
            if (lp instanceof ViewGroup.MarginLayoutParams m) { m.leftMargin = left; m.rightMargin = right; }
            view.setLayoutParams(lp);
        }
    }
}
