package app.lyrics.layout.companion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Lrc {
    public static final class Line {
        public final long ms;
        public final String text;
        Line(long ms, String text) { this.ms = ms; this.text = text; }
    }
    private static final Pattern TAG = Pattern.compile("\\[(\\d+):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern OFFSET = Pattern.compile("(?im)^\\[offset:([+-]?\\d+)\\]");
    public static List<Line> parse(String input) {
        ArrayList<Line> result = new ArrayList<>();
        Matcher adjust = OFFSET.matcher(input);
        long offset = 0;
        if (adjust.find()) try { offset = Long.parseLong(adjust.group(1)); } catch (NumberFormatException ignored) { }
        for (String line : input.split("\\r?\\n")) {
            Matcher tags = TAG.matcher(line);
            ArrayList<Long> times = new ArrayList<>();
            int end = 0;
            while (tags.find()) {
                try {
                    long min = Long.parseLong(tags.group(1));
                    long sec = Long.parseLong(tags.group(2));
                    String frac = tags.group(3);
                    long millis = frac == null ? 0 : Long.parseLong((frac + "000").substring(0, 3));
                    if (min < 10000 && sec < 60) times.add(Math.max(0, min * 60000 + sec * 1000 + millis + offset));
                } catch (NumberFormatException ignored) { }
                end = tags.end();
            }
            String text = line.substring(end).trim();
            for (long time : times) if (!text.isEmpty()) result.add(new Line(time, text));
        }
        result.sort(Comparator.comparingLong(x -> x.ms));
        return result;
    }
    public static int active(List<Line> lines, long position) {
        int lo = 0, hi = lines.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).ms <= position) lo = mid + 1; else hi = mid;
        }
        return lo - 1;
    }
}
