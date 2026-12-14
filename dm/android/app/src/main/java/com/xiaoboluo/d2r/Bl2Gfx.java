package com.xiaoboluo.d2r;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.system.ErrnoException;
import android.system.Os;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// [BL2] 设置/图形：Switch 版 Coalesced_INT.bin 里能找到的画质键都摆出来（SystemSettings / SystemSettingsMobile），
// 布尔量做开关、有档位的做横向滑条；保存时改成新的一层 romfs 覆盖层（Bl2Ini），下次启动生效。
// 放大/锐化：渲染比例（ScreenPercentage）+ 引擎的 FSR RCAS 锐化（DM_GFX_SHARPEN，主页面那行是同一个开关）。
// 帧生成：本移植的引擎没有运动矢量，也没有可插入的插帧通道，做不了，页内说明这一点。
final class Bl2Gfx {
    private Bl2Gfx() {}

    static final String P = "gfx_";
    private static final String GROUP = "图形";

    // ---- 布尔开关：ini 键、中文名、基底里没有时当作的值、1 = 后处理（页面里标红）
    static final String[][] BOOLS = {
        {"Bloom", "Bloom", "True", "1"},
        {"DepthOfField", "Depth of Field", "True", "1"},
        {"AmbientOcclusion", "Ambient Occlusion", "True", "1"},
        {"bAllowLightShafts", "Light Shafts (Volumetric Light)", "True", "1"},
        {"Distortion", "Distortion", "True", "1"},
        {"FilteredDistortion", "Filtered Distortion", "True", "1"},
        {"MotionBlur", "Motion Blur", "False", "1"},
        {"LensFlares", "Lens Flares", "True", "1"},
        {"FogVolumes", "Fog Volumes", "False", "0"},
        {"AllowRadialBlur", "Radial Blur", "True", "1"},
        {"AllowSubsurfaceScattering", "Subsurface Scattering", "True", "1"},
        {"AllowImageReflections", "Image Reflections", "False", "0"},
        {"DynamicLights", "Dynamic Lights", "True", "0"},
        {"DynamicShadows", "Dynamic Shadows", "True", "0"},
        {"LightEnvironmentShadows", "Light Environment Shadows", "True", "0"},
        {"SHSecondaryLighting", "SH Secondary Lighting", "True", "0"},
        {"DirectionalLightmaps", "Directional Lightmaps", "True", "0"},
        {"StaticDecals", "Static Decals", "True", "0"},
        {"DynamicDecals", "Dynamic Decals", "True", "0"},
        {"UnbatchedDecals", "Unbatched Decals", "True", "0"},
        {"bEnableForegroundShadowsOnWorld", "Foreground Shadows", "True", "0"},
        {"bAllowHardwareShadowFiltering", "Hardware Shadow Filtering", "True", "0"},
        {"bEnableVSMShadows", "VSM Shadows", "False", "0"},
        {"bAllowWholeSceneDominantShadows", "Whole-Scene Dominant Shadows", "True", "0"},
        {"FXAA", "FXAA Anti-Aliasing", "True", "1"},
        {"HighPrecisionGBuffers", "High-Precision G-Buffers", "False", "0"},
        {"UseVsync", "V-Sync", "False", "0"},
    };

    static final Object[][] STOPS = {
        {"ScreenPercentage", "Render Scale", range(50, 200, 5), null, "pct", 100},
        {"DetailMode", "Detail Mode", new int[] {0, 1, 2}, new String[] {"Low", "Medium", "High"}, "int", 2},
        {"TextureQuality", "Texture Quality", new int[] {0, 1, 2}, new String[] {"Low", "Medium", "High"}, "int", 0},
        {"ViewDistance", "View Distance", new int[] {0, 1, 2, 3}, new String[] {"Low", "Medium", "High", "Ultra"}, "int", 2},
        {"MaxAnisotropy", "Anisotropic Filtering", new int[] {1, 2, 4, 8, 16}, new String[] {"1x", "2x", "4x", "8x", "16x"}, "int", 8},
        {"ShadowCascades", "Shadow Cascades", new int[] {1, 2, 3, 4}, new String[] {"1", "2", "3", "4"}, "int", 3},
        {"MaxShadowResolution", "Max Shadow Resolution", new int[] {512, 768, 1024, 1536, 2048}, null, "int", 1024},
        {"ShadowDistanceMultiplier", "Shadow Distance", new int[] {5, 7, 10, 13, 15, 20}, new String[] {"0.5x", "0.7x", "1.0x", "1.3x", "1.5x", "2.0x"}, "tenth", 10},
        {"NumberOfDecals", "Decal Count", new int[] {0, 1, 2}, new String[] {"Low", "Medium", "High"}, "int", 1},
        {"DecalCullDistanceScale", "Decal Cull Distance", new int[] {2, 4, 6, 8, 10}, new String[] {"0.2x", "0.4x", "0.6x", "0.8x", "1.0x"}, "tenth", 10},
        {"MaxDrawDistanceScale", "Draw Distance", new int[] {5, 7, 10, 13, 15, 20}, new String[] {"0.5x", "0.7x", "1.0x", "1.3x", "1.5x", "2.0x"}, "tenth", 10},
        {"SkeletalMeshLODBias", "Skeletal Mesh LOD Bias", new int[] {-2, -1, 0, 1, 2}, new String[] {"-2", "-1", "0", "+1", "+2"}, "int", 0},
        {"ParticleLODBias", "Particle LOD Bias", new int[] {-2, -1, 0, 1, 2}, new String[] {"-2", "-1", "0", "+1", "+2"}, "int", 0},
    };

    static int[] range(int from, int to, int step) {
        int n = (to - from) / step + 1; int[] v = new int[n];
        for (int i = 0; i < n; i++) v[i] = from + i * step;
        return v;
    }
    static String text(String kind, int v) {
        if ("pct".equals(kind)) return Bl2Ini.percent(v);
        if ("tenth".equals(kind)) return Bl2Ini.tenth(v);
        return Integer.toString(v);
    }
    static String label(Object[] spec, int at) {
        int[] stops = (int[]) spec[2]; String[] names = (String[]) spec[3];
        String v = names != null ? names[at] : "pct".equals(spec[4]) ? stops[at] + "%" : Integer.toString(stops[at]);
        return spec[1] + ": " + v;
    }

    // 界面上显示的是 SystemSettings（原版那套完整画质）；保存时把看到的值显式写进两段，
    // 所以「看到什么就生效什么」，不受游戏实际用哪一段的影响。
    static String base(Map<String, String> cur, String key, String dflt) {
        String v = cur.get(key); return v != null ? v : dflt;
    }
    static int baseInt(Map<String, String> cur, String key, int dflt, String kind) {
        String v = cur.get(key);
        if (v == null) return dflt;
        try { double d = Double.parseDouble(v.trim()); return "tenth".equals(kind) ? (int) Math.round(d * 10) : (int) Math.round(d); }
        catch (NumberFormatException e) { return dflt; }
    }
    static int nearest(int[] stops, int v) {
        int b = 0;
        for (int i = 1; i < stops.length; i++) if (Math.abs(stops[i] - v) < Math.abs(stops[b] - v)) b = i;
        return b;
    }

    // ---- 从 prefs 组出要写进 ini 的覆盖表（只含玩家真正改过的键）
    // 和基底相同的值不算改动：旧版「全量保存」在 prefs 里留下的键会被这里过滤掉，不会再把 Mobile 段的值灌进 SystemSettings
    static Map<String, String> overrides(android.app.Activity a, SharedPreferences p) {
        Map<String, String> cur = Bl2Ini.current(a), ov = new LinkedHashMap<>();
        for (String[] b : BOOLS) {
            if (!p.contains(P + b[0])) continue;
            String v = Bl2Ini.bool(p.getBoolean(P + b[0], false));
            if (!v.equalsIgnoreCase(base(cur, b[0], b[2]).trim())) ov.put(b[0], v);
        }
        for (Object[] s : STOPS) {
            String key = (String) s[0];
            if (!p.contains(P + key)) continue;
            int[] stops = (int[]) s[2];
            String v = text((String) s[4], stops[nearest(stops, p.getInt(P + key, stops[0]))]);
            if (!sameNum(v, base(cur, key, text((String) s[4], (Integer) s[5])))) ov.put(key, v);
        }
        return ov;
    }
    static boolean sameNum(String x, String y) {
        try { return Math.abs(Double.parseDouble(x.trim()) - Double.parseDouble(y.trim())) < 1e-6; }
        catch (NumberFormatException e) { return false; }
    }

    // ---- 页
    static GearSettings.Section page() {
        return new GearSettings.Section() {
            final List<Tog> togs = new ArrayList<>();
            final List<Num> nums = new ArrayList<>();
            Map<String, String> cur = new LinkedHashMap<>();
            CheckBox fsr;

            public void build(GearSettings g, LinearLayout box) {
                togs.clear(); nums.clear();
                cur = Bl2Ini.current(g.a);
                SharedPreferences p = g.gamePrefs();

                g.note(box, "Game graphics settings (SystemSettings in Coalesced_INT.bin); applies on next launch. "
                    + "Localization files are preserved via a separate overlay layer.");
                Button reset = g.button(box, "Reset to default graphics");
                reset.setOnClickListener(v -> new AlertDialog.Builder(g.a)
                    .setTitle("Reset graphics")
                    .setMessage("This removes the graphics overlay and restores the game's original settings. Continue?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Reset", (d, w) -> {
                        SharedPreferences.Editor e = p.edit();
                        for (String k : p.getAll().keySet()) if (k.startsWith(P) || "sharpen".equals(k)) e.remove(k);
                        e.apply();
                        Bl2Ini.remove(g.a);
                        cur = Bl2Ini.current(g.a);
                        for (Tog t : togs) {
                            t.base = "True".equalsIgnoreCase(base(cur, t.key, t.dflt));
                            t.c.setChecked(t.base);
                        }
                        for (Num n : nums) {
                            n.base = nearest(n.stops, baseInt(cur, (String) n.spec[0], (Integer) n.spec[5], n.kind));
                            n.at = n.base;
                            n.bar.setProgress(n.at);
                            n.label.setText(label(n.spec, n.at));
                        }
                        if (fsr != null) fsr.setChecked(false);
                        if (sharpenBar != null) { sharpenAt = 0; sharpenBar.setProgress(0); sharpenLabel.setText("Sharpening (FSR RCAS): Off"); }
                        g.toast("Graphics overlay removed; defaults restored (applies on next launch)", true);
                    })
                    .show());

                g.heading(box, "Rendering & Upscaling (applies on next launch)");
                Num scale = null;
                for (Object[] s : STOPS) if ("ScreenPercentage".equals(s[0])) scale = number(g, box, p, s);
                g.note(box, "Below 100% = lower 3D resolution (pair with FSR RCAS sharpening below); above 100% = supersampling (cleaner image, higher GPU load).");
                fsr = g.check(box, "FSR 1 Upscaling (EASU)", p.getBoolean("gfx_fsr", false));
                g.note(box, "On: upscales rendered frames to native screen resolution with FSR 1 EASU before RCAS sharpening. Off: uses display scaler.");
                sharpen(g, box, p);
                if (scale != null) nums.add(scale);

                g.heading(box, "Effect Toggles (Red = post-processing, disabling saves most GPU; restart required)");
                for (String[] b : BOOLS) {
                    boolean dflt = "True".equalsIgnoreCase(base(cur, b[0], b[2]));
                    boolean on = p.contains(P + b[0]) ? p.getBoolean(P + b[0], dflt) : dflt;
                    CheckBox c = g.check(box, b[1], on);
                    if ("1".equals(b[3])) c.setTextColor(0xFFFF5252);
                    togs.add(new Tog(b[0], c, dflt, b[2]));
                }

                g.heading(box, "Quality Levels (applies on next launch)");
                for (Object[] s : STOPS) if (!"ScreenPercentage".equals(s[0])) nums.add(number(g, box, p, s));

                g.heading(box, "Other");
                g.note(box, "Frame Generation: Not supported by this engine port (no motion vectors or frame-interpolation pass).");
            }

            TextView sharpenLabel; SeekBar sharpenBar; int sharpenAt;
            void sharpen(GearSettings g, LinearLayout box, SharedPreferences p) {
                String[] names = {"Off", "Low", "Medium", "High"};
                sharpenAt = Math.max(0, Math.min(3, p.getInt("sharpen", 0)));
                sharpenLabel = g.text(box, "Sharpening (FSR RCAS): " + names[sharpenAt]);
                sharpenBar = new SeekBar(g.a); sharpenBar.setMax(3); sharpenBar.setProgress(sharpenAt); box.addView(sharpenBar);
                sharpenBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar sb, int v, boolean user) {
                        sharpenAt = v; sharpenLabel.setText("Sharpening (FSR RCAS): " + names[v]);
                    }
                    public void onStartTrackingTouch(SeekBar sb) {}
                    public void onStopTrackingTouch(SeekBar sb) {}
                });
            }

            Num number(GearSettings g, LinearLayout box, SharedPreferences p, Object[] spec) {
                String key = (String) spec[0]; int[] stops = (int[]) spec[2]; String kind = (String) spec[4];
                int b = nearest(stops, baseInt(cur, key, (Integer) spec[5], kind));
                int at = p.contains(P + key) ? nearest(stops, p.getInt(P + key, stops[b])) : b;
                Num n = new Num(spec, stops, kind, b, at);
                n.label = g.text(box, label(spec, at));
                n.bar = new SeekBar(g.a); n.bar.setMax(stops.length - 1); n.bar.setProgress(at); box.addView(n.bar);
                n.bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar sb, int v, boolean user) {
                        n.at = v; n.label.setText(label(spec, v));
                    }
                    public void onStartTrackingTouch(SeekBar sb) {}
                    public void onStopTrackingTouch(SeekBar sb) {}
                });
                return n;
            }

            public void save(GearSettings g, SharedPreferences.Editor game, SharedPreferences.Editor pad) {
                if (fsr != null) game.putBoolean("gfx_fsr", fsr.isChecked());
                game.remove(P + "wide");
                if (sharpenBar != null) game.putInt("sharpen", sharpenAt);
                for (Tog t : togs) {
                    if (t.c.isChecked() != t.base) game.putBoolean(P + t.key, t.c.isChecked()); else game.remove(P + t.key);
                }
                for (Num n : nums) {
                    String key = (String) n.spec[0];
                    if (n.at != n.base) game.putInt(P + key, n.stops[n.at]); else game.remove(P + key);
                }
            }

            public void after(GearSettings g) {
                Bl2Ini.sync(g.a, overrides(g.a, g.gamePrefs()));
                g.toast("Graphics settings saved; applies on next launch", true);
            }

            public void env(GearSettings g) throws ErrnoException {
                boolean on = g.gamePrefs().getBoolean("gfx_fsr", false);
                Os.setenv("DM_GFX_FSR", on ? "1" : "0", true);
                int sh = g.gamePrefs().getInt("sharpen", 0);
                if (sh > 0 && sh < GearPages.SHARPEN_STOPS.length) Os.setenv("DM_GFX_SHARPEN", GearPages.SHARPEN_STOPS[sh], true);
                else Os.unsetenv("DM_GFX_SHARPEN");
                Os.setenv("DM_BL2_WIDE", g.gamePrefs().getInt("aspect", 0) == 2 ? "1" : "0", true);
                Bl2Ini.sync(g.a, overrides(g.a, g.gamePrefs()));
            }
        };
    }

    static final class Tog {
        final String key; final CheckBox c; final String dflt; boolean base;   // dflt = 键不存在时的原始值
        Tog(String k, CheckBox c, boolean b, String d) { key = k; this.c = c; base = b; dflt = d; }
    }
    static final class Num {
        final Object[] spec; final int[] stops; final String kind; int base;
        TextView label; SeekBar bar; int at;
        Num(Object[] s, int[] st, String k, int b, int a) { spec = s; stops = st; kind = k; base = b; at = a; }
    }
}
