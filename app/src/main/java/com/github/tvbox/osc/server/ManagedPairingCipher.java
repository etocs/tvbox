package com.github.tvbox.osc.server;

import java.security.GeneralSecurityException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Format v1: provider-generated 96-bit IV, 64 ASCII token bytes, 128-bit GCM tag. */
final class ManagedPairingCipher {
    static final String ORIGIN = "https://tvbox.2020109.xyz";
    private static final byte[] AAD = ("TVBox:managed:v1:" + ORIGIN).getBytes(StandardCharsets.US_ASCII);
    private static final int IV = 12;
    static final int LENGTH = IV + 64 + 16;

    private ManagedPairingCipher() {}

    private static String check(String token) throws GeneralSecurityException {
        if (token == null || !token.matches("[a-f0-9]{64}"))
            throw new GeneralSecurityException("Invalid pairing token");
        return token;
    }

    static byte[] seal(SecretKey key, String token) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        cipher.updateAAD(AAD);
        byte[] iv = cipher.getIV();
        byte[] data = cipher.doFinal(check(token).getBytes(StandardCharsets.US_ASCII));
        if (iv.length != IV || data.length != LENGTH - IV) throw new GeneralSecurityException();
        byte[] record = Arrays.copyOf(iv, LENGTH);
        System.arraycopy(data, 0, record, IV, data.length);
        return record;
    }

    static String open(SecretKey key, byte[] record) throws GeneralSecurityException {
        if (record.length != LENGTH) throw new GeneralSecurityException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, record, 0, IV));
        cipher.updateAAD(AAD);
        return check(new String(cipher.doFinal(record, IV, LENGTH - IV), StandardCharsets.US_ASCII));
    }
}
