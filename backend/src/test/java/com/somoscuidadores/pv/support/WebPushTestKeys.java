package com.somoscuidadores.pv.support;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Hace de navegador en las pruebas: genera sus claves P-256 y su secreto, y DESCIFRA lo que manda el servidor
 * (implementación independiente de la del servidor, para que un error simétrico no pase desapercibido).
 */
public record WebPushTestKeys(ECPrivateKey privateKey, byte[] publicKey, byte[] auth) {

    public static WebPushTestKeys generate() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair kp = g.generateKeyPair();
            byte[] auth = new byte[16];
            new SecureRandom().nextBytes(auth);
            return new WebPushTestKeys((ECPrivateKey) kp.getPrivate(), encode((ECPublicKey) kp.getPublic()), auth);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Clave privada de 32 bytes (formato de VAPID_PRIVATE_KEY). */
    public byte[] privateScalar() {
        return fixed(privateKey.getS());
    }

    public byte[] decrypt(byte[] body) {
        try {
            ByteBuffer in = ByteBuffer.wrap(body);
            byte[] salt = new byte[16];
            in.get(salt);
            int recordSize = in.getInt();
            byte[] asPublic = new byte[in.get() & 0xff];
            in.get(asPublic);
            byte[] cipherText = new byte[in.remaining()];
            in.get(cipherText);
            if (recordSize < 18) {
                throw new IllegalStateException("rs no válido");
            }
            KeyFactory kf = KeyFactory.getInstance("EC");
            var spec = privateKey.getParams();
            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(privateKey);
            ka.doPhase(kf.generatePublic(new ECPublicKeySpec(point(asPublic), spec)), true);
            byte[] secret = ka.generateSecret();

            byte[] info = cat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), publicKey, asPublic);
            byte[] ikm = Arrays.copyOf(mac(mac(auth, secret), cat(info, new byte[] {1})), 32);
            byte[] prk = mac(salt, ikm);
            byte[] cek = Arrays.copyOf(mac(prk, "Content-Encoding: aes128gcm\0\1".getBytes(StandardCharsets.US_ASCII)), 16);
            byte[] nonce = Arrays.copyOf(mac(prk, "Content-Encoding: nonce\0\1".getBytes(StandardCharsets.US_ASCII)), 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
            byte[] plain = c.doFinal(cipherText);
            int end = plain.length - 1;
            while (end >= 0 && plain[end] == 0) {
                end--; // relleno
            }
            if (end < 0 || plain[end] != 2) {
                throw new IllegalStateException("Falta el delimitador del último registro");
            }
            return Arrays.copyOf(plain, end);
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo descifrar", e);
        }
    }

    private static ECPoint point(byte[] uncompressed) {
        return new ECPoint(new BigInteger(1, Arrays.copyOfRange(uncompressed, 1, 33)),
            new BigInteger(1, Arrays.copyOfRange(uncompressed, 33, 65)));
    }

    private static byte[] mac(byte[] key, byte[] data) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        return m.doFinal(data);
    }

    private static byte[] cat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) {
            n += p.length;
        }
        ByteBuffer b = ByteBuffer.allocate(n);
        for (byte[] p : parts) {
            b.put(p);
        }
        return b.array();
    }

    private static byte[] encode(ECPublicKey k) {
        return cat(new byte[] {4}, fixed(k.getW().getAffineX()), fixed(k.getW().getAffineY()));
    }

    private static byte[] fixed(BigInteger n) {
        byte[] raw = n.toByteArray();
        byte[] out = new byte[32];
        int len = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - len, out, 32 - len, len);
        return out;
    }
}
