/* SPDX-License-Identifier: GPL-3.0-only */
package app.morphe.addon.lyrics;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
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

    public static void onPlayerResumed(Activity activity) {
        INSTANCE.observe(activity);
    }

    private void observe(Activity activity) {
        View next = activity.findViewById(android.R.id.content);
        if (root == next) return;
        if (root != null) {
            if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            restore();
        }
        root = next;
        if (root == null) return;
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

    private boolean matches(View view) {
        if (!(view instanceof TextView) || !view.isShown()) return false;
        String title = ((TextView) view).getText().toString().trim();
        return "가사".equals(title) || "Lyrics".equalsIgnoreCase(title)
                || (lyricsTitle != 0 && root.getResources().getString(lyricsTitle).equalsIgnoreCase(title));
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
        stretchSheet(wrapper, heading);
        fillLyricsBody(wrapper);
        hideShare(wrapper);
        int delta = rootOrigin[0] + left - window.left - origin[0];
        if (delta != 0) host.setTranslationX(host.getTranslationX() + delta);
    }

    private final int[] bodyPosition = new int[2];
    private final java.util.IdentityHashMap<View,Integer> heights = new java.util.IdentityHashMap<>();
    private final ArrayList<View> hiddenShare = new ArrayList<>();

    private final java.util.IdentityHashMap<View,Float> sheetOffsets = new java.util.IdentityHashMap<>();
    private final Rect visibleFrame = new Rect();

    // The native handle and title stay together. Expand their common container with
    // the lyrics body; moving the body alone would cover the close button.
    private void stretchSheet(View wrapper, View heading) {
        View common = heading;
        while (common != wrapper && common.findViewById(content) == null) {
            if (!(common.getParent() instanceof View parent)) return;
            common = parent;
        }
        ArrayList<View> ancestors = new ArrayList<>();
        for (View v = common; ; v = (View)v.getParent()) {
            ancestors.add(v);
            if (v == wrapper) break;
        }
        root.getWindowVisibleDisplayFrame(visibleFrame);
        int top = Math.max(rootOrigin[1], visibleFrame.top);
        int bottom = Math.min(rootOrigin[1] + window.height(), visibleFrame.bottom);
        if (bottom <= top) return;
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            View v = ancestors.get(i);
            v.getLocationOnScreen(bodyPosition);
            int gap = bodyPosition[1] - top;
            if (gap > 0) {
                sheetOffsets.putIfAbsent(v, v.getTranslationY());
                v.setTranslationY(v.getTranslationY() - gap);
            }
            int height = bottom - top;
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && height > v.getHeight() + 1 && lp.height != height) {
                heights.putIfAbsent(v, lp.height);
                lp.height = height;
                v.setLayoutParams(lp);
            }
        }
    }

    private void fillLyricsBody(View wrapper) {
        View body = wrapper.findViewById(content);
        if (body == null || !body.isShown()) return;
        ArrayList<View> path = new ArrayList<>();
        for (View v = body; v != null; ) {
            path.add(v);
            if (v == wrapper) break;
            v = v.getParent() instanceof View ? (View)v.getParent() : null;
        }
        int bottom = Math.min(rootOrigin[1] + window.height(), visibleFrame.bottom);
        for (int i = path.size() - 1; i >= 0; i--) {
            View v = path.get(i);
            v.getLocationOnScreen(bodyPosition);
            int desired = bottom - bodyPosition[1];
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp == null || v.getHeight() <= 0 || desired <= v.getHeight() + 1 || lp.height == desired) continue;
            heights.putIfAbsent(v, lp.height);
            lp.height = desired;
            v.setLayoutParams(lp);
        }
    }

    private static boolean shareLabel(CharSequence s) {
        return s != null && ("공유".contentEquals(s) || "Share".equalsIgnoreCase(s.toString()));
    }

    private void hideShare(View view) {
        if (!view.isShown()) return;
        if (shareLabel(view.getContentDescription()) || (view instanceof TextView t && shareLabel(t.getText()))) {
            View button = view;
            while (button != host && !button.isClickable() && button.getParent() instanceof View parent
                    && parent.getWidth() <= host.getWidth() / 2) button = parent;
            if (button != host && button.isClickable()) {
                if (!hiddenShare.contains(button)) hiddenShare.add(button);
                button.setVisibility(View.GONE);
            }
            return;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) hideShare(group.getChildAt(i));
        }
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
        if (host == null) return;
        for (View v : hiddenShare) v.setVisibility(View.VISIBLE);
        hiddenShare.clear();
        heights.forEach((v, height) -> {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null) { lp.height = height; v.setLayoutParams(lp); }
        });
        heights.clear();
        sheetOffsets.forEach((v, y) -> v.setTranslationY(y));
        sheetOffsets.clear();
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
