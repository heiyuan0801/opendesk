package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONException;
import org.json.JSONObject;

/** Account state is encrypted with a key that stays in Android Keystore. */
final class SessionVault {
    private static final String KEY = "heykefu-session-v1";
    private static final int NONCE_BYTES = 12;
    private final SharedPreferences preferences;

    SessionVault(Context context) {
        preferences = context.getSharedPreferences("heykefu_accounts", Context.MODE_PRIVATE);
    }

    boolean clear() throws IOException {
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            store.deleteEntry(KEY);
            return preferences.edit().remove("sealed").commit();
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    JSONObject read() throws IOException {
        String saved = preferences.getString("sealed", null);
        if (saved == null) return new JSONObject();
        try {
            byte[] bytes = Base64.decode(saved, Base64.NO_WRAP);
            if (bytes.length < NONCE_BYTES + 16) throw new GeneralSecurityException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secret(false), new GCMParameterSpec(128, bytes, 0, NONCE_BYTES));
            return new JSONObject(new String(cipher.doFinal(bytes, NONCE_BYTES, bytes.length - NONCE_BYTES), StandardCharsets.UTF_8));
        } catch (JSONException | IllegalArgumentException | GeneralSecurityException e) {
            throw new IOException(string(R.string.ui_could_not_read_saved_sign_ins_on_this), e);
        }
    }

    void save(JSONObject accounts) throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secret(true));
            byte[] ciphertext = cipher.doFinal(accounts.toString().getBytes(StandardCharsets.UTF_8));
            byte[] nonce = cipher.getIV();
            if (nonce.length != NONCE_BYTES) throw new GeneralSecurityException();
            byte[] sealed = new byte[NONCE_BYTES + ciphertext.length];
            System.arraycopy(nonce, 0, sealed, 0, NONCE_BYTES);
            System.arraycopy(ciphertext, 0, sealed, NONCE_BYTES, ciphertext.length);
            if (!preferences.edit().putString("sealed", Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()) {
                throw new IOException(string(R.string.ui_could_not_save_sign_in_information));
            }
        } catch (GeneralSecurityException e) {
            throw new IOException(string(R.string.ui_could_not_save_sign_in_information), e);
        }
    }

    private SecretKey secret(boolean create) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.getKey(KEY, null) instanceof SecretKey value) return value;
        if (!create) throw new GeneralSecurityException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
        return generator.generateKey();
    }
}
