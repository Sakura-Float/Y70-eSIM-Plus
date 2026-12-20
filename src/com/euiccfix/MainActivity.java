package com.euiccfix;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {

    private static final int TEXT_PRIMARY = 0xFF1A1A1A;
    private static final int TEXT_SECONDARY = 0xFF6B7280;
    private static final int TEXT_MUTED = 0xFF9CA3AF;
    private static final int DIVIDER = 0xFFE5E7EB;
    private static final int CARD_BG = 0xFFFFFFFF;
    private static final int PAGE_BG = 0xFFF5F6F8;

    private int pad;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pad = dp(16);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(PAGE_BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(24), pad, dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 头部
        root.addView(text("Y70 eSIM+", 26, TEXT_PRIMARY, true));
        TextView sub = text("联想 Y70 新一代 · 境外 eSIM 写入", 13, TEXT_SECONDARY, false);
        sub.setPadding(0, dp(6), 0, 0);
        root.addView(sub);

        // 设备信息
        LinearLayout dev = card();
        dev.addView(sectionTitle("设备信息"));
        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        dev.addView(table, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addRow(table, "厂商", safe(Build.MANUFACTURER));
        addRow(table, "型号", safe(Build.MODEL));
        addRow(table, "产品", safe(Build.PRODUCT));
        addRow(table, "构建", safe(Build.DISPLAY));
        addRow(table, "Android", safe(Build.VERSION.RELEASE) + "  (SDK " + Build.VERSION.SDK_INT + ")");
        addRow(table, "Root", detectRoot());
        addRow(table, "LSPosed", hasPackage("org.lsposed.manager") ? "已安装" : "未安装 Manager");
        root.addView(dev);

        // 使用说明
        LinearLayout usage = card();
        usage.addView(sectionTitle("使用说明"));
        usage.addView(para("1. 在 LSPosed 管理器里启用本模块，作用域勾选 com.motorola.euiccmoto。", 13, TEXT_PRIMARY));
        usage.addView(para("2. 强停 Euicc Moto，或直接重启手机。", 13, TEXT_PRIMARY));
        usage.addView(para("3. 重新执行 eSIM 写入流程。", 13, TEXT_PRIMARY));
        usage.addView(para("4. 想确认是否生效：LSPosed → 日志 搜索 EuiccFix。应能看到四类行：DERFIX installed、"
                + "DERFIX drop tag bf76、MODE=gate via a4.e.b、GATE hooked。前两类在剥离非标准扩展块，"
                + "后两类在放开地区 MCC 判定，缺一不可。",
                13, TEXT_SECONDARY));
        usage.addView(para("5. 若日志只有 DERFIX skip，说明该固件的类名与预期不同，把日志发出来。",
                13, TEXT_SECONDARY));
        root.addView(usage);

        // 免责声明
        LinearLayout disc = card();
        disc.addView(sectionTitle("免责声明"));
        disc.addView(para("本工具仅用于出境旅行前的合法 eSIM 写入准备，便于抵达境外后即时获得正常通讯。"
                + "严禁用于任何违反所在地法律法规的用途，包括但不限于：利用境外 eSIM 流量卡在境内进行非法跨境网络访问、"
                + "使用境外 eSIM 电话卡从事电信诈骗或其他违法犯罪活动等。一切因不当使用本工具引发的法律责任与后果，"
                + "由使用者本人承担，与开发者无关。", 12, TEXT_SECONDARY));
        root.addView(disc);

        setContentView(scroll);
    }

    // ---------- 视图工具 ----------

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(CARD_BG);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView sectionTitle(String s) {
        TextView t = text(s, 12, TEXT_MUTED, true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    private void addRow(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(7), 0, dp(7));

        TextView l = text(label, 13, TEXT_SECONDARY, false);
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(l, lpL);

        TextView v = text(value, 13, TEXT_PRIMARY, false);
        v.setGravity(android.view.Gravity.END);
        v.setTextIsSelectable(true);
        LinearLayout.LayoutParams lpV = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 2f);
        row.addView(v, lpV);

        parent.addView(row);

        View line = new View(this);
        line.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams lpLine = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        parent.addView(line, lpLine);
    }

    private TextView para(String s, int sp, int color) {
        TextView t = text(s, sp, color, false);
        t.setLineSpacing(dp(4), 1f);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    // ---------- 环境探测 ----------

    private static String safe(String s) {
        return (s == null || s.length() == 0) ? "未知" : s;
    }

    private boolean hasPackage(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private String detectRoot() {
        String[] pkgs = {"com.topjohnwu.magisk", "io.github.vvb2060.magisk", "io.github.huskydg.magisk",
                "com.rifsxd.ksunext", "com.sukisu.ultra", "me.weishu.kernelsu"};
        String[] names = {"Magisk", "Magisk Alpha", "Magisk Delta", "KernelSU Next", "SukiSU Ultra", "KernelSU"};
        for (int i = 0; i < pkgs.length; i++) {
            if (hasPackage(pkgs[i])) {
                return names[i];
            }
        }
        String[] paths = {"/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb/ksu", "/data/adb/magisk"};
        for (int i = 0; i < paths.length; i++) {
            try {
                if (new java.io.File(paths[i]).exists()) {
                    return "已 Root";
                }
            } catch (Throwable ignored) {
            }
        }
        return "未检测到";
    }
}
