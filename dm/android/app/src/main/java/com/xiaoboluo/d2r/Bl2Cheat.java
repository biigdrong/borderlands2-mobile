package com.xiaoboluo.d2r;

import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

// [BL2] 作弊入口：页面上按按钮 = 往游戏数据目录写一行 cheat.req；原生层（hle_bl2_probe.c）在出图线程里取走并执行。
// 命令就是游戏自带的 WillowCheatManager / CheatManager exec 函数名（离线的 cheats.txt 里有全部）。
// 第一次用时原生层要扫一遍内存定位 UE3 的名字表，所以打开这一页会写 cheat.on 让它提前扫完（约几秒，之后都是即时执行）。
final class Bl2Cheat {
    private Bl2Cheat() {}

    static final String ON = "cheat.on", REQ = "cheat.req", LOG = "cheat.log";
    // 无参命令（反复执行就是在开/关之间切）；带参数的下面另有输入框
    static final String[] QUICK = {
        "God", "Ghost", "Fly", "Walk", "AllWeapons", "AllAmmo", "Amphibious",
        "Avatar", "PlayersOnly", "KillAll", "FreezeFrame", "SuspendAI", "Loaded",
    };

    static File dir(android.app.Activity a) { return Bl2Ini.dataDir(a); }

    // 写一个小文件（同目录临时文件 + 改名，原生层不会读到写了一半的内容）
    static boolean put(android.app.Activity a, String name, String text) {
        File d = dir(a);
        if (!d.isDirectory() && !d.mkdirs()) return false;
        File out = new File(d, name), tmp = new File(d, name + ".tmp");
        try (FileOutputStream fo = new FileOutputStream(tmp)) {
            fo.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { return false; }
        if (out.exists() && !out.delete()) return false;
        return tmp.renameTo(out);
    }
    static boolean enable(android.app.Activity a) { return put(a, ON, "1\n"); }
    static boolean send(android.app.Activity a, String cmd) { return put(a, REQ, cmd + "\n"); }

    // cheat.log 的末尾（原生层往里追加每次执行的结果）
    static String tail(android.app.Activity a, int max) {
        File f = new File(dir(a), LOG);
        if (!f.isFile()) return "(No execution logs yet)";
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long n = r.length(), from = Math.max(0, n - max);
            byte[] b = new byte[(int) (n - from)];
            r.seek(from);
            r.readFully(b);
            String s = new String(b, StandardCharsets.UTF_8);
            return s.trim().isEmpty() ? "(No execution logs yet)" : s.trim();
        } catch (IOException e) { return "Read failed: " + e; }
    }

    static GearSettings.Section page() {
        return new GearSettings.Section() {
            TextView status;

            public void build(final GearSettings g, LinearLayout box) {
                boolean on = enable(g.a);
                g.note(box, "Built-in developer commands (WillowCheatManager / CheatManager). Tapping a command writes it to the game request file "
                    + "to run on the game thread; toggles like God / Ghost / Fly switch on and off each time you tap them.");
                g.note(box, on ? "Native scan requested (takes a few seconds on first use, instant afterward). Commands only take effect in-game."
                    : "Cannot write to data directory: " + dir(g.a) + " (check storage permissions).");

                g.heading(box, "Search commands (English or Chinese)");
                final EditText q = new EditText(g.a);
                q.setHint("god / cash / weapon / teleport …");
                q.setSingleLine(true);
                q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
                box.addView(q);
                final LinearLayout out = new LinearLayout(g.a);
                out.setOrientation(LinearLayout.VERTICAL);
                box.addView(out);
                Button go = g.button(box, "Search");
                go.setOnClickListener(v -> results(g, out, q.getText().toString()));
                q.setOnEditorActionListener((v, action, e) -> { results(g, out, q.getText().toString()); return true; });
                results(g, out, "");

                g.heading(box, "Weather / Time");
                g.note(box, "Base BL2 maps have no weather system (rain/sandstorm/thunderstorm do not exist), except snow in DLC maps; "
                    + "Time cycle (SetTimeOfDay) advances 3 hours every 5 seconds, changing sky/fog on supported maps.");
                g.button(box, "List weather templates on this map").setOnClickListener(v -> fire(g, "weather"));
                g.button(box, "Time cycle (every 5s, toggle)").setOnClickListener(v -> fire(g, "cycle"));

                g.heading(box, "AI Allies (M2)");
                g.note(box, "Aim at an enemy (crosshair / nearest target), then tap 'Turn target enemy into ally' to make it fight other enemies. "
                    + "'Turn all enemies into allies' converts every WillowAIPawn on the current map.");
                g.button(box, "Turn target enemy into ally").setOnClickListener(v -> fire(g, "ally"));
                g.button(box, "Turn all enemies into allies").setOnClickListener(v -> fire(g, "allyall"));

                g.heading(box, "Quick toggles");
                for (final String cmd : QUICK) {
                    Button b = g.button(box, cmd);
                    b.setOnClickListener(v -> fire(g, cmd));
                }

                g.heading(box, "Manual input");
                g.note(box, "Commands with a numeric parameter, e.g. givecash 99999, slomo 2, setspeed 1.5 (integers or decimals).");
                final EditText in = new EditText(g.a);
                in.setHint("god / givecash 99999 / slomo 2");
                in.setSingleLine(true);
                in.setImeOptions(EditorInfo.IME_ACTION_DONE);
                box.addView(in);
                Button send = g.button(box, "Send command");
                send.setOnClickListener(v -> {
                    String c = in.getText().toString().trim();
                    if (c.isEmpty()) { g.toast("Enter a command first", false); return; }
                    fire(g, c);
                });

                g.heading(box, "Execution log");
                g.button(box, "Refresh log").setOnClickListener(v -> { if (status != null) status.setText(tail(g.a, 2400)); });
                status = g.note(box, tail(g.a, 2400));
            }

            void fire(GearSettings g, String cmd) {
                boolean ok = send(g.a, cmd);
                g.toast(ok ? "Sent: " + cmd : "Write failed", false);
                if (status == null) return;
                status.setText(tail(g.a, 2400));
                for (int ms : new int[] {1500, 4000}) status.postDelayed(() -> status.setText(tail(g.a, 2400)), ms);
            }

            void results(final GearSettings g, LinearLayout out, String query) {
                out.removeAllViews();
                String q = query.trim().toLowerCase(java.util.Locale.ROOT);
                java.util.List<String[]> hits = new java.util.ArrayList<>();
                for (String[] e : Bl2CheatBook.INFO)
                    if (q.isEmpty() || (e[0] + " " + e[1] + " " + e[2] + " " + e[4]).toLowerCase(java.util.Locale.ROOT).contains(q))
                        hits.add(e);
                java.util.Set<String> known = new java.util.HashSet<>();
                for (String[] e : Bl2CheatBook.INFO) known.add(e[0].toLowerCase(java.util.Locale.ROOT));
                for (String n : Bl2CheatBook.NAMES) {
                    if (q.isEmpty() || !n.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                    if (known.contains(n.toLowerCase(java.util.Locale.ROOT))) continue;
                    hits.add(new String[] {n, "Built-in command", n, n, ""});
                }
                if (hits.isEmpty()) {
                    TextView t = g.note(out, "No commands matching \"" + query.trim() + "\"");
                    t.setTextColor(0xFFFF5252);
                    return;
                }
                int n = Math.min(hits.size(), 30);
                for (int i = 0; i < n; i++) {
                    String[] e = hits.get(i);
                    final String cmd = e[3] != null && !e[3].isEmpty() ? e[3] : e[0];
                    Button b = g.button(out, e[0] + " · " + e[1] + "\nUsage: " + e[2] + "    Example: " + cmd);
                    b.setOnClickListener(v -> fire(g, cmd));
                }
                if (hits.size() > n) g.note(out, (hits.size() - n) + " more results; enter a more specific keyword");
            }
        };
    }
}

