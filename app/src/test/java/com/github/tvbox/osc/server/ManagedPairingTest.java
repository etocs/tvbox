package com.github.tvbox.osc.server;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.junit.Test;

import static org.junit.Assert.*;

public class ManagedPairingTest {
    private static final String TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test public void explicitConsentRequiresConfirmedPairingAndSupportedPlatform() throws Exception {
        ManagedPairing fresh = new ManagedPairing(false);
        assertTrue(fresh.verify(false));
        assertFalse(fresh.canRemember(33));
        assertTrue(fresh.verify(true));
        assertFalse(fresh.keepOnExit()); // a successful poll alone must never opt the TV in
        assertFalse(fresh.canRemember(22));
        assertTrue(fresh.canRemember(23));
        fresh.saving = true;
        assertTrue(fresh.keepOnExit());
        assertFalse(fresh.canRemember(33));
        fresh.saving = false;
        fresh.remembered = true;
        assertTrue(fresh.keepOnExit());
        assertFalse(fresh.canRemember(33));
        assertFalse(fresh.verify(false));
        assertFalse(fresh.paired);
    }

    @Test public void restoredDeviceRequiresServerConfirmation() throws Exception {
        ManagedPairing restored = new ManagedPairing(true);
        assertTrue(restored.keepOnExit());
        assertFalse(restored.paired);
        try {
            restored.verify("true");
            fail("Do not accept non-boolean status");
        } catch (IOException expected) { }
        assertFalse(restored.paired);
        assertTrue(restored.verify(true));
        assertTrue(restored.paired);
        assertFalse(new ManagedPairing(true).verify(false));
    }

    @Test public void storedCredentialUsesIndependentIvsAndRejectsEdits() throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        SecretKey key = generator.generateKey();
        byte[] data = ManagedPairingCipher.seal(key, TOKEN);
        assertEquals(TOKEN, ManagedPairingCipher.open(key, data));
        assertFalse(Arrays.equals(data, ManagedPairingCipher.seal(key, TOKEN)));
        reject(generator.generateKey(), data);
        reject(key, Arrays.copyOf(data, data.length - 1));
        reject(key, Arrays.copyOf(data, data.length + 1));
        for (int i : new int[]{0, 12, data.length-1}) {
            byte[] tampered = data.clone();
            tampered[i] ^= 1;
            reject(key, tampered);
        }
    }

    private static void reject(SecretKey key, byte[] data) throws Exception {
        try {
            ManagedPairingCipher.open(key, data);
            fail("Malformed credential accepted");
        } catch (GeneralSecurityException expected) { }
    }

    @Test(expected = GeneralSecurityException.class)
    public void temporaryPairingCodesCannotBeStored() throws Exception {
        ManagedPairingCipher.seal(KeyGenerator.getInstance("AES").generateKey(), TOKEN.substring(32));
    }
}
