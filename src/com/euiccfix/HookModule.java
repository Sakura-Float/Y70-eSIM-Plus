package com.euiccfix;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Y70 eSIM+ / v12
 *
 * 适配 Android 17（EuiccMoto 17）。两处独立的阻断，v12 全部处理：
 *
 * 一、ASN.1 尾部私有扩展块（v11 已修，本版保留）
 *   SM-DP+ 返回的 StoreMetadataRequest 在外层 SEQUENCE 末尾追加了 tag 0xBF76（发卡方
 *   双签/防刷块，SGP.22 里没有）。解析器读到这个不认识的 tag 就跳出，然后校验
 *   「已读 123 != 声明 200」抛 IOException，App 统一显示成「临时系统问题」。
 *   办法：decode 之前剥掉该块并改写外层长度（204B -> 124B）。
 *
 * 二、地区判定（v12 修复）
 *   metadata 解析成功后，DownloadMetadataActivity 的回调按「卡自身的 MCC」判定：
 *
 *     mccMnc = metadata.profileOwner.mccMnc  -> "454"（示例：境外卡的 MCC）
 *     若 mcc 在 a4.e.c ["001","999"]        -> 放行
 *     在中国 且 mcc 在 a4.e.b ["460","461"]  -> 放行，否则 not_allow_row_esim
 *     不在中国 且 mcc 不在 a4.e.b           -> 放行，否则 not_allow_prc_esim
 *
 *   所以境外卡在中国境内一定被拦（454 永远不在 460/461 里）。两张表都是
 *   Arrays.asList(...)，定长不可增删，static final 也改不了引用，唯一稳的办法是
 *   拦住 List.contains 的结果：拿到 b 这个实例，让它 contains(任意) 恒为 true。
 *   只对该实例生效，不动其它 List。
 */
public class HookModule implements IXposedHookLoadPackage {

    private static final String TAG = "[EuiccFix] ";
    private static final String TARGET_PKG = "com.motorola.euiccmoto";

    /** ASN.1 解析入口，见 SGP.22 StoreMetadataRequest */
    private static final String SMR_CLASS =
            "com.esim.connector.lpa.dto.asn1.rspdefinitions.StoreMetadataRequest";

    private static final String DIALOG_CLASS = "com.motorola.euiccmoto.UI.DialogActivity";
    private static final String DIALOG_TYPE_KEY = "dialog_activity_type";

    /** 承载判定表的类（含混淆变体，全部尝试；按内容再确认一次） */
    private static final String[] TABLE_CLASSES = {
            "a4.e", "b4.e", "c4.e", "a4.f", "b4.f",
            "x4.e", "y4.e", "z4.e", "a4.d", "b4.d"
    };

    /** 旧固件（Android 15 / 16）的门禁类 */
    private static final String[] LEGACY_CLASSES = {"B1.g", "B1.h", "B1.f"};

    /** 混淆类名形态：包名 = 字母+数字，类名 = 1~2 个小写字母 */
    private static final Pattern OBF_CLASS = Pattern.compile("^[A-Za-z][0-9]+\\.[a-z]{1,2}$");

    private static final Set<String> done = new HashSet<String>();

    /** 判定表里那张 MCC 白名单实例（Arrays$ArrayList），拿到后让 contains 恒真 */
    private static volatile List<?> mccList;
    private static volatile boolean derInstalled = false;
    private static volatile boolean watcherInstalled = false;
    private static volatile boolean gateReported = false;

    public void handleLoadPackage(LoadPackageParam lpparam) throws Throwable {
        if (!TARGET_PKG.equals(lpparam.packageName)) {
            return;
        }
        log("attached pkg=" + lpparam.packageName
                + " proc=" + lpparam.processName
                + " first=" + lpparam.isFirstApplication);

        // ---- 一：ASN.1 尾部扩展块 ----
        installDerFix(lpparam.classLoader);

        // ---- 二：地区判定 ----
        boolean gateOk = false;
        for (int i = 0; i < TABLE_CLASSES.length; i++) {
            Class<?> c = loadIfExists(lpparam.classLoader, TABLE_CLASSES[i]);
            if (c == null) continue;
            if (bindTable(c, i == 0)) {
                gateOk = true;
                break;
            }
        }
        if (!gateOk) {
            installClassWatcher(lpparam.classLoader);
        }

        // ---- 兜底：旧固件的无参 boolean 门禁 ----
        if (!gateOk) {
            for (int i = 0; i < LEGACY_CLASSES.length; i++) {
                Class<?> c = loadIfExists(lpparam.classLoader, LEGACY_CLASSES[i]);
                if (c == null) continue;
                int n = hookLegacyGate(c);
                if (n > 0) {
                    log("MODE=legacy via " + LEGACY_CLASSES[i] + " hooked=" + n);
                    break;
                }
            }
        }

        // ---- 诊断：把弹窗类型打进日志，下次出问题一眼看出卡在哪 ----
        installDialogSpy(lpparam.classLoader);
    }

    // ---------------- 一：DER 剥离 ----------------

    private static void installDerFix(ClassLoader cl) {
        if (derInstalled) return;
        Class<?> c = loadIfExists(cl, SMR_CLASS);
        if (c == null) {
            log("DERFIX skip: " + SMR_CLASS + " not found");
            return;
        }
        Method m;
        try {
            m = c.getDeclaredMethod("decode", InputStream.class);
        } catch (Throwable t) {
            log("DERFIX skip: no decode(InputStream): " + t);
            return;
        }
        try {
            XposedBridge.hookMethod(m, new DerFixHook());
            derInstalled = true;
            log("DERFIX installed on " + SMR_CLASS + "#decode(InputStream)");
        } catch (Throwable t) {
            log("DERFIX hook failed: " + t);
        }
    }

    private static final class DerFixHook extends XC_MethodHook {
        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
            Object a0 = param.args[0];
            if (!(a0 instanceof InputStream)) return;

            byte[] raw;
            try {
                raw = readAll((InputStream) a0);
            } catch (Throwable t) {
                log("DERFIX read failed: " + t);
                return;
            }
            if (raw == null || raw.length < 4) {
                if (raw != null) param.args[0] = new ByteArrayInputStream(raw);
                return;
            }

            byte[] fixed = sanitize(raw);
            // 无论如何都换成一个可重读的流，避免把原流读空后解码失败
            param.args[0] = new ByteArrayInputStream(fixed);
        }
    }

    /** 把外层 SEQUENCE 尾部不认识的扩展块剥掉，并修正长度字段 */
    static byte[] sanitize(byte[] in) {
        if (in == null || in.length < 4) return in;

        int tagLen = (in[0] & 0x1f) == 0x1f ? 2 : 1;
        if (tagLen >= in.length) return in;

        int p = tagLen;
        int clen;
        int l0 = in[p] & 0xff;
        if (l0 < 0x80) {
            clen = l0;
            p += 1;
        } else {
            int n = l0 & 0x7f;
            if (n == 0 || n > 3 || p + n >= in.length) return in;
            clen = 0;
            for (int i = 0; i < n; i++) clen = (clen << 8) | (in[p + 1 + i] & 0xff);
            p += 1 + n;
        }

        int contentStart = p;
        int end = contentStart + clen;
        if (end > in.length) return in;   // 外层声明就超出实际，本身不完整，不动它

        int q = contentStart;
        int keep = contentStart;
        String dropTag = null;

        while (q < end) {
            int t0 = in[q] & 0xff;
            // 两字节 tag（0x1F 形式）不是 SGP.22 标准字段，从这里开始丢
            if ((t0 & 0x1f) == 0x1f) {
                dropTag = q + 1 < in.length
                        ? hex(t0) + hex(in[q + 1] & 0xff)
                        : hex(t0);
                break;
            }
            int lp = q + 1;
            if (lp >= end) {
                dropTag = "trunc@" + q;
                break;
            }
            int l = in[lp] & 0xff;
            int cs;
            int cl;
            if (l < 0x80) {
                cs = lp + 1;
                cl = l;
            } else {
                int n = l & 0x7f;
                if (n == 0 || n > 3 || lp + n >= end) {
                    dropTag = "trunc@" + q;
                    break;
                }
                cl = 0;
                for (int i = 0; i < n; i++) cl = (cl << 8) | (in[lp + 1 + i] & 0xff);
                cs = lp + 1 + n;
            }
            int ce = cs + cl;
            if (ce > end) {
                dropTag = "overrun@" + q;
                break;
            }
            q = ce;
            keep = ce;
        }

        if (dropTag == null) return in;   // 全都是标准字段，原样放行

        int nl = keep - contentStart;
        int lf = nl < 0x80 ? 1 : (nl < 0x100 ? 2 : 3);
        byte[] out = new byte[tagLen + lf + nl];
        System.arraycopy(in, 0, out, 0, tagLen);
        int o = tagLen;
        if (nl < 0x80) {
            out[o++] = (byte) nl;
        } else if (nl < 0x100) {
            out[o++] = (byte) 0x81;
            out[o++] = (byte) nl;
        } else {
            out[o++] = (byte) 0x82;
            out[o++] = (byte) (nl >> 8);
            out[o++] = (byte) nl;
        }
        System.arraycopy(in, contentStart, out, o, nl);

        log("DERFIX drop tag " + dropTag + ": " + in.length + "B -> " + out.length
                + "B (seq len " + clen + " -> " + nl + ")");
        return out;
    }

    private static byte[] readAll(InputStream in) throws Throwable {
        if (in == null) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream(256);
        byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static String hex(int v) {
        String s = Integer.toHexString(v & 0xff);
        return s.length() < 2 ? "0" + s : s;
    }

    // ---------------- 二：地区判定 ----------------

    /**
     * 在候选类里找判定表：静态 List 字段，内容含 "460"/"461" 的就是 MCC 白名单。
     * 找到后只做一件事——让这个实例的 contains 恒为 true。
     */
    private static boolean bindTable(Class<?> c, boolean verbose) {
        if (mccList != null) return true;
        if (c == null || c.isInterface()) return false;
        if (done.contains(c.getName())) return false;

        Field[] fs;
        try {
            fs = c.getDeclaredFields();
        } catch (Throwable t) {
            return false;
        }

        List<?> found = null;
        String fieldName = null;
        for (int i = 0; i < fs.length; i++) {
            Field f = fs[i];
            if (!Modifier.isStatic(f.getModifiers())) continue;
            if (!List.class.isAssignableFrom(f.getType())) continue;
            Object v;
            try {
                f.setAccessible(true);
                v = f.get(null);
            } catch (Throwable t) {
                continue;   // 类未初始化 / 访问受限
            }
            if (!(v instanceof List)) continue;
            List<?> l = (List<?>) v;
            if (l.contains("460") || l.contains("461")) {
                found = l;
                fieldName = f.getName();
                break;
            }
        }

        done.add(c.getName());
        if (found == null) {
            if (verbose) log("GATE: " + c.getName() + " has no MCC table");
            return false;
        }

        mccList = found;
        log("MODE=gate via " + c.getName() + "." + fieldName
                + " (" + found.getClass().getName() + " " + found + ")");

        // contains 恒真；indexOf 恒 0 作为同类兜底（两者只对该实例生效）
        hookListMethod(found, "contains", 0);
        hookListMethod(found, "indexOf", 1);
        return true;
    }

    private static void hookListMethod(final List<?> list, String name, final int mode) {
        Method m;
        try {
            m = list.getClass().getMethod(name, Object.class);
        } catch (Throwable t) {
            log("GATE hook " + name + " skip: " + t);
            return;
        }
        try {
            XposedBridge.hookMethod(m, new ListHook(list, name, mode));
            log("GATE hooked " + list.getClass().getName() + "#" + name);
        } catch (Throwable t) {
            log("GATE hook " + name + " failed: " + t);
        }
    }

    private static final class ListHook extends XC_MethodHook {
        private final List<?> target;
        private final String name;
        private final int mode;

        ListHook(List<?> target, String name, int mode) {
            super(XC_MethodHook.PRIORITY_HIGHEST);
            this.target = target;
            this.name = name;
            this.mode = mode;
        }

        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
            if (param.thisObject != target) return;
            if (mode == 0) {
                param.setResult(Boolean.TRUE);
            } else {
                param.setResult(Integer.valueOf(0));
            }
            if (!gateReported) {
                gateReported = true;
                Object arg = param.args.length > 0 ? param.args[0] : null;
                log("GATE bypass " + name + "(" + arg + ") -> allowed");
            }
        }
    }

    /** 候选类都不在时，按混淆类名形态在类加载阶段找 */
    private static void installClassWatcher(final ClassLoader cl) {
        if (watcherInstalled) return;
        watcherInstalled = true;

        Method m;
        try {
            m = ClassLoader.class.getDeclaredMethod("loadClass", String.class);
        } catch (Throwable t) {
            log("GATE watcher skip: " + t);
            return;
        }
        try {
            XposedBridge.hookMethod(m, new XC_MethodHook() {
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    if (mccList != null) return;
                    Object r = param.getResult();
                    if (!(r instanceof Class)) return;
                    Class<?> c = (Class<?>) r;
                    if (c.isInterface()) return;
                    if (!OBF_CLASS.matcher(c.getName()).matches()) return;
                    try {
                        if (bindTable(c, false)) {
                            log("MODE=gate (watcher) via " + c.getName());
                        }
                    } catch (Throwable ignored) {
                        // 判定类初始化可能依赖 Context，失败就算了
                    }
                }
            });
            log("GATE watcher installed (candidates not found)");
        } catch (Throwable t) {
            log("GATE watcher failed: " + t);
        }
    }

    // ---------------- 诊断：弹窗类型 ----------------

    private static void installDialogSpy(ClassLoader cl) {
        Class<?> c = loadIfExists(cl, DIALOG_CLASS);
        if (c == null) {
            return;
        }
        Method m;
        try {
            m = c.getDeclaredMethod("onCreate", android.os.Bundle.class);
        } catch (Throwable t) {
            return;
        }
        try {
            XposedBridge.hookMethod(m, new XC_MethodHook() {
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    try {
                        android.content.Intent it =
                                ((android.app.Activity) param.thisObject).getIntent();
                        if (it == null) return;
                        String type = it.getStringExtra(DIALOG_TYPE_KEY);
                        log("DIALOG type=" + type);
                    } catch (Throwable ignored) {
                        // 诊断用，失败不影响主流程
                    }
                }
            });
        } catch (Throwable ignored) {
            // 同上
        }
    }

    // ---------------- 旧固件兼容 ----------------

    private static int hookLegacyGate(Class<?> cls) {
        Method[] ms;
        try {
            ms = cls.getDeclaredMethods();
        } catch (Throwable t) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < ms.length; i++) {
            Method m = ms[i];
            if (!"a".equals(m.getName())) continue;
            if (m.getParameterTypes().length != 0) continue;
            if (m.getReturnType() != boolean.class) continue;

            String key = cls.getName() + "#a()";
            if (done.contains(key)) continue;
            done.add(key);
            try {
                XposedBridge.hookMethod(m, new GateHook(key));
                n++;
                log("HOOKED " + key);
            } catch (Throwable t) {
                log("hook failed on " + key + ": " + t);
            }
        }
        return n;
    }

    private static final class GateHook extends XC_MethodHook {
        private final String key;

        GateHook(String key) {
            super(XC_MethodHook.PRIORITY_HIGHEST);
            this.key = key;
        }

        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
            param.setResult(Boolean.FALSE);
            log("GATE HIT " + key + " -> false");
        }
    }

    // ---------------- 工具 ----------------

    private static Class<?> loadIfExists(ClassLoader cl, String name) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void log(String msg) {
        XposedBridge.log(TAG + msg);
    }
}
