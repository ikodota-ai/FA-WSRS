package org.dromara.fawrs.license;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.TreeSet;

/**
 * 机器指纹候选生成：对本机每个非零物理 MAC 计算 sha256(macHex|hostname)。
 * 与 deploy/machine-fingerprint.sh 算法严格一致（MAC 小写无分隔、hostname 小写、SHA-256 hex）。
 */
public final class MachineFingerprint {

    private MachineFingerprint() {
    }

    public static List<String> candidates() {
        String host = hostname();
        TreeSet<String> macs = new TreeSet<>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                byte[] mac = nis.nextElement().getHardwareAddress();
                if (mac == null || mac.length == 0 || allZero(mac)) {
                    continue;
                }
                macs.add(hexLower(mac));
            }
        } catch (Exception ignored) {
        }
        List<String> out = new ArrayList<>();
        for (String mac : macs) {
            out.add(sha256Hex(mac + "|" + host));
        }
        return out;
    }

    public static String hostname() {
        String host = null;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        if (host == null || host.isBlank()) {
            host = System.getenv("HOSTNAME");
        }
        if (host == null || host.isBlank()) {
            host = System.getenv("COMPUTERNAME");
        }
        return host == null ? "" : host.trim().toLowerCase();
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hexLower(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String hexLower(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static boolean allZero(byte[] mac) {
        for (byte b : mac) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }
}
