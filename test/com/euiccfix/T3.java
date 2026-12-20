package com.euiccfix;

import de.robv.android.xposed.XC_MethodHook;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

public class T3 {
    public static void main(String[] args) throws Throwable {
        // 1) 扫描并绑表
        Method bind = HookModule.class.getDeclaredMethod("bindTable", Class.class, boolean.class);
        bind.setAccessible(true);
        Object ok = bind.invoke(null, a4.e.class, Boolean.TRUE);
        System.out.println("bindTable = " + ok);

        Field fl = HookModule.class.getDeclaredField("mccList");
        fl.setAccessible(true);
        List<?> mcc = (List<?>) fl.get(null);
        System.out.println("bound list = " + mcc + "  (" + mcc.getClass().getName() + ")");
        System.out.println("未改前 contains(454) = " + mcc.contains("454"));

        // 2) 取出 ListHook 实例，模拟对这张表调用 contains("454")
        Field hookField = findHookField();
        System.out.println("hook 变量找到 = " + (hookField != null));

        Object hook = invokeHook(mcc, "contains", 0);
        System.out.println("contains(454) 拦截结果 = " + call(hook, mcc, "454"));
        System.out.println("contains(460) 拦截结果 = " + call(hook, mcc, "460"));

        // 3) 别的 List 不该被误伤
        List<?> other = a4.e.c;
        Object r2 = call(hook, other, "454");
        System.out.println("其它表 contains(454) 结果 = " + r2 + "（应为 null，表示未拦截）");
    }

    static Field findHookField() {
        try {
            Field f = HookModule.class.getDeclaredField("mccList");
            f.setAccessible(true);
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    static Object invokeHook(List<?> target, String name, int mode) throws Throwable {
        Class<?> lh = null;
        for (Class<?> c : HookModule.class.getDeclaredClasses()) {
            if (c.getSimpleName().equals("ListHook")) {
                lh = c;
                break;
            }
        }
        java.lang.reflect.Constructor<?> ctor =
                lh.getDeclaredConstructor(List.class, String.class, int.class);
        ctor.setAccessible(true);
        return ctor.newInstance(target, name, mode);
    }

    static Object call(Object hook, List<?> self, String arg) throws Throwable {
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.thisObject = self;
        p.args = new Object[]{arg};
        Method m = hook.getClass().getDeclaredMethod("beforeHookedMethod", XC_MethodHook.MethodHookParam.class);
        m.setAccessible(true);
        m.invoke(hook, p);
        return p.getResult();
    }
}
