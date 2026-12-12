package com.github.tvbox.osc.server;

import android.annotation.TargetApi;
import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.KeyStore;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Only called on the serial pairing I/O executor on Android 6+. No shared preferences or backups. */
@TargetApi(23)
final class ManagedPairingStore {
    private static final String PROVIDER = "AndroidKeyStore";
    private static final String ALIAS = "tvbox.managed.pairing.v1";

    private ManagedPairingStore() {}

    private static AtomicFile file(Context app) throws IOException {
        File dir = app.getNoBackupFilesDir();
        if (dir == null) throw new IOException();
        return new AtomicFile(new File(dir, "managed-pairing.v1"));
    }

    private static KeyStore keys() throws Exception {
        KeyStore store = KeyStore.getInstance(PROVIDER);
        store.load(null);
        return store;
    }

    static String load(Context app) throws Exception {
        AtomicFile file = file(app);
        if (!file.getBaseFile().isFile()) return null;
        byte[] record = new byte[ManagedPairingCipher.LENGTH];
        try (DataInputStream input = new DataInputStream(file.openRead())) {
            input.readFully(record);
            if (input.read() != -1) throw new IOException();
        }
        SecretKey key = (SecretKey) keys().getKey(ALIAS, null);
        if (key == null) throw new IOException();
        return ManagedPairingCipher.open(key, record);
    }

    static void save(Context app, String token) throws Exception {
        AtomicFile file = file(app);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        byte[] record = ManagedPairingCipher.seal(generator.generateKey(), token);
        FileOutputStream output = file.startWrite();
        try {
            output.write(record);
            file.finishWrite(output);
        } catch (Exception failure) {
            file.failWrite(output);
            throw failure;
        }
        // Some TV firmware accepts a key but fails on first use, or silently fails the rename.
        if (!token.equals(load(app))) throw new IOException();
    }

    static boolean clear(Context app) {
        boolean removed = false;
        try {
            AtomicFile file = file(app);
            file.delete();
            removed = !file.getBaseFile().exists();
        } catch (Exception ignored) { }
        // Also invalidate the key, independently of file deletion.
        try {
            keys().deleteEntry(ALIAS);
            return removed;
        } catch (Exception ignored) {
            return false;
        }
    }
}
