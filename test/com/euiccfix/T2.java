package com.euiccfix;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;

public class T2 {
    public static void main(String[] a) throws Throwable {
        byte[] raw = read(a.length > 0 ? a[0] : "payload.bin");
        System.out.println("输入 " + raw.length + " 字节, 外层声明 " + (raw[3] & 0xff));
        byte[] out = HookModule.sanitize(raw);
        System.out.println("输出 " + out.length + " 字节, hex=" + hex(out));
        System.out.println("外层 tag=" + Integer.toHexString(out[0] & 0xff) + " " + Integer.toHexString(out[1] & 0xff) + " len=" + (out[2] & 0xff)
                + " 内容实际=" + (out.length - 3) + " 一致=" + ((out[2] & 0xff) == out.length - 3));

        // 幂等：再跑一次应当不再变化
        byte[] again = HookModule.sanitize(out);
        System.out.println("二次处理 " + again.length + " 字节, 未变=" + (again.length == out.length));

        // 无扩展块的标准串：原样返回
        byte[] plain = new byte[]{(byte)0xbf,(byte)0x25,(byte)0x09,(byte)0x5a,(byte)0x01,(byte)0x11,(byte)0x91,(byte)0x01,(byte)0x22,(byte)0x92,(byte)0x01,(byte)0x33};
        byte[] p2 = HookModule.sanitize(plain);
        System.out.println("标准串原样=" + (p2.length == plain.length));
    }

    static byte[] read(String p) throws Throwable {
        FileInputStream in = new FileInputStream(p);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) bos.write(b, 0, n);
        in.close();
        return bos.toByteArray();
    }

    static String hex(byte[] bb) {
        StringBuilder sb = new StringBuilder();
        for (byte x : bb) {
            String s = Integer.toHexString(x & 0xff);
            if (s.length() < 2) sb.append('0');
            sb.append(s);
        }
        return sb.toString();
    }
}
