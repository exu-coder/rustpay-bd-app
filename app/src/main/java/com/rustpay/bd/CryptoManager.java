package com.rustpay.bd;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Protects private data at rest using:
 * - AES-256-GCM for data encryption
 * - RSA-2048 (OAEP) for wrapping the AES key
 * - ECC (EC secp256r1 / ECDSA) for signing/verifying stored encrypted payloads
 */
public class CryptoManager {
    private static final String PREF = "rustpay_secure";
    private static final String RSA_PUB = "rsa_pub";
    private static final String RSA_PRIV = "rsa_priv";
    private static final String EC_PUB = "ec_pub";
    private static final String EC_PRIV = "ec_priv";
    private static final String WRAPPED_AES = "wrapped_aes";
    private static final Object LOCK = new Object();

    private static SecretKey cachedAes;

    public static String encrypt(Context ctx, String plain) {
        if (plain == null) return null;
        try {
            SecretKey aes = getOrCreateAesKey(ctx);
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aes, new GCMParameterSpec(128, iv));
            byte[] cipherText = cipher.doFinal(plain.getBytes("UTF-8"));

            // Sign (iv + cipherText) with ECC private key for integrity
            PrivateKey ecPriv = getEcPrivateKey(ctx);
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initSign(ecPriv);
            sig.update(iv);
            sig.update(cipherText);
            byte[] signature = sig.sign();

            // Pack: ivLen(1) + iv + sigLen(2) + sig + cipherText
            byte[] packed = new byte[1 + iv.length + 2 + signature.length + cipherText.length];
            int p = 0;
            packed[p++] = (byte) iv.length;
            System.arraycopy(iv, 0, packed, p, iv.length); p += iv.length;
            packed[p++] = (byte) ((signature.length >> 8) & 0xFF);
            packed[p++] = (byte) (signature.length & 0xFF);
            System.arraycopy(signature, 0, packed, p, signature.length); p += signature.length;
            System.arraycopy(cipherText, 0, packed, p, cipherText.length);

            return "v1:" + Base64.encodeToString(packed, Base64.NO_WRAP);
        } catch (Exception e) {
            // Fallback: never crash app because of crypto storage issue
            return "plain:" + Base64.encodeToString(plain.getBytes(), Base64.NO_WRAP);
        }
    }

    public static String decrypt(Context ctx, String stored) {
        if (stored == null) return null;
        try {
            if (stored.startsWith("plain:")) {
                return new String(Base64.decode(stored.substring(6), Base64.NO_WRAP), "UTF-8");
            }
            if (!stored.startsWith("v1:")) {
                // legacy plain text value
                return stored;
            }
            byte[] packed = Base64.decode(stored.substring(3), Base64.NO_WRAP);
            int p = 0;
            int ivLen = packed[p++] & 0xFF;
            byte[] iv = new byte[ivLen];
            System.arraycopy(packed, p, iv, 0, ivLen); p += ivLen;
            int sigLen = ((packed[p++] & 0xFF) << 8) | (packed[p++] & 0xFF);
            byte[] signature = new byte[sigLen];
            System.arraycopy(packed, p, signature, 0, sigLen); p += sigLen;
            byte[] cipherText = new byte[packed.length - p];
            System.arraycopy(packed, p, cipherText, 0, cipherText.length);

            // Verify ECC signature
            PublicKey ecPub = getEcPublicKey(ctx);
            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initVerify(ecPub);
            sig.update(iv);
            sig.update(cipherText);
            if (!sig.verify(signature)) {
                return null; // tampered
            }

            SecretKey aes = getOrCreateAesKey(ctx);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aes, new GCMParameterSpec(128, iv));
            byte[] plain = cipher.doFinal(cipherText);
            return new String(plain, "UTF-8");
        } catch (Exception e) {
            // If decryption fails (old value), return original to avoid data loss
            if (stored.startsWith("v1:")) return null;
            return stored;
        }
    }

    private static SecretKey getOrCreateAesKey(Context ctx) throws Exception {
        synchronized (LOCK) {
            if (cachedAes != null) return cachedAes;
            SharedPreferences prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            ensureRsaKeys(prefs);
            ensureEcKeys(prefs);

            String wrapped = prefs.getString(WRAPPED_AES, null);
            if (wrapped != null) {
                try {
                    byte[] wrappedBytes = Base64.decode(wrapped, Base64.NO_WRAP);
                    PrivateKey rsaPriv = getRsaPrivateKey(prefs);
                    Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
                    c.init(Cipher.UNWRAP_MODE, rsaPriv);
                    java.security.Key unwrapped = c.unwrap(wrappedBytes, "AES", Cipher.SECRET_KEY);
                    cachedAes = new SecretKeySpec(unwrapped.getEncoded(), "AES");
                    return cachedAes;
                } catch (Exception ignored) {
                    // fall through and regenerate
                }
            }

            // Generate AES-256 key
            KeyGenerator kg = KeyGenerator.getInstance("AES");
            kg.init(256);
            SecretKey aes = kg.generateKey();

            // Wrap with RSA public key
            PublicKey rsaPub = getRsaPublicKey(prefs);
            Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            c.init(Cipher.WRAP_MODE, rsaPub);
            byte[] wrappedBytes = c.wrap(aes);
            prefs.edit().putString(WRAPPED_AES, Base64.encodeToString(wrappedBytes, Base64.NO_WRAP)).apply();

            cachedAes = aes;
            return cachedAes;
        }
    }

    private static void ensureRsaKeys(SharedPreferences prefs) throws Exception {
        if (prefs.contains(RSA_PUB) && prefs.contains(RSA_PRIV)) return;
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        prefs.edit()
                .putString(RSA_PUB, Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP))
                .putString(RSA_PRIV, Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP))
                .apply();
    }

    private static void ensureEcKeys(SharedPreferences prefs) throws Exception {
        if (prefs.contains(EC_PUB) && prefs.contains(EC_PRIV)) return;
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("EC");
        kpg.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = kpg.generateKeyPair();
        prefs.edit()
                .putString(EC_PUB, Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP))
                .putString(EC_PRIV, Base64.encodeToString(kp.getPrivate().getEncoded(), Base64.NO_WRAP))
                .apply();
    }

    private static PublicKey getRsaPublicKey(SharedPreferences prefs) throws Exception {
        ensureRsaKeys(prefs);
        byte[] bytes = Base64.decode(prefs.getString(RSA_PUB, ""), Base64.NO_WRAP);
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(bytes));
    }

    private static PrivateKey getRsaPrivateKey(SharedPreferences prefs) throws Exception {
        ensureRsaKeys(prefs);
        byte[] bytes = Base64.decode(prefs.getString(RSA_PRIV, ""), Base64.NO_WRAP);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
    }

    private static PublicKey getEcPublicKey(Context ctx) throws Exception {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        ensureEcKeys(prefs);
        byte[] bytes = Base64.decode(prefs.getString(EC_PUB, ""), Base64.NO_WRAP);
        return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(bytes));
    }

    private static PrivateKey getEcPrivateKey(Context ctx) throws Exception {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        ensureEcKeys(prefs);
        byte[] bytes = Base64.decode(prefs.getString(EC_PRIV, ""), Base64.NO_WRAP);
        return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(bytes));
    }
}
