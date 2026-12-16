package com.meetcode.common;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class MachineToken {
    private MachineToken() {}

    public static boolean matches(String authorization, String expectedHash) {
        if (authorization == null || !authorization.startsWith("Bearer ")
                || expectedHash == null || !expectedHash.matches("[a-f0-9]{64}")) return false;
        String raw = authorization.substring(7);
        if (!raw.matches("[A-Za-z0-9_-]{43,128}")) return false;
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.US_ASCII));
            return MessageDigest.isEqual(bytes, HexFormat.of().parseHex(expectedHash));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    public static boolean privatePeer(String address) {
        if (address == null || !address.matches("[0-9a-fA-F:.]+")) return false;
        try {
            InetAddress peer = InetAddress.getByName(address);
            byte[] bytes = peer.getAddress();
            return peer.isLoopbackAddress() || peer.isSiteLocalAddress()
                    || bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
        } catch (UnknownHostException invalid) {
            return false;
        }
    }
}
