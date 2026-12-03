package app.lyrics.layout.companion;

public class LrcTest {
    public static void main(String[] args) {
        var lines = Lrc.parse("[offset:100]\n[00:03.5]B\n[00:01.05][00:04.001]A\n[ar:Example]\n[00:61]invalid");
        if (lines.size() != 3 || lines.get(0).ms != 1150 || lines.get(1).ms != 3600 || lines.get(2).ms != 4101) throw new AssertionError("timing and sort");
        if (Lrc.active(lines, 0) != -1 || Lrc.active(lines, 1150) != 0 || Lrc.active(lines, 4099) != 1 || Lrc.active(lines, 4500) != 2) throw new AssertionError("active line");
        if (!Lrc.parse("no timestamp").isEmpty()) throw new AssertionError("plain text");
        System.out.println("LRC tests passed");
    }
}
