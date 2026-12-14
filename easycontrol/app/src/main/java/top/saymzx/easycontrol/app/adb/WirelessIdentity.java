package top.saymzx.easycontrol.app.adb;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Base64;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyFactory;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Date;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import io.github.muntashirakon.adb.PairingConnectionCtx;
import top.saymzx.easycontrol.app.entity.AppData;

public final class WirelessIdentity {
    private static final String KEY_ALIAS = "easycontrol-wireless-adb";
    private static final String STORAGE_KEY_ALIAS = "easycontrol-wireless-storage";
    private static final int IV_SIZE = 12;

    private static synchronized KeyStore.PrivateKeyEntry key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        AtomicFile encrypted = new AtomicFile(new File(
                AppData.applicationContext.getNoBackupFilesDir(), "wireless-identity"));
        if (encrypted.getBaseFile().exists()) {
            SecretKey wrappingKey = (SecretKey) store.getKey(STORAGE_KEY_ALIAS, null);
            if (wrappingKey == null) throw new GeneralSecurityException("Wireless identity key unavailable");
            byte[] bytes = encrypted.readFully();
            if (bytes.length < IV_SIZE + 16 || bytes.length > 8192) {
                throw new GeneralSecurityException("Invalid encrypted ADB identity");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey, new GCMParameterSpec(128, bytes, 0, IV_SIZE));
            byte[] clear = cipher.doFinal(bytes, IV_SIZE, bytes.length - IV_SIZE);
            try {
                ByteBuffer input = ByteBuffer.wrap(clear);
                int keyLength = input.getInt();
                if (keyLength < 1 || keyLength >= input.remaining()) {
                    throw new GeneralSecurityException("Invalid stored ADB key");
                }
                byte[] pkcs8 = new byte[keyLength];
                try {
                    input.get(pkcs8);
                    PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
                    X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                            .generateCertificate(new ByteArrayInputStream(clear, input.position(), input.remaining()));
                    return new KeyStore.PrivateKeyEntry(key, new X509Certificate[]{certificate});
                } finally {
                    Arrays.fill(pkcs8, (byte) 0);
                }
            } finally {
                Arrays.fill(clear, (byte) 0);
            }
        }

        SecretKey wrappingKey = (SecretKey) store.getKey(STORAGE_KEY_ALIAS, null);
        if (wrappingKey == null) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(STORAGE_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            wrappingKey = generator.generateKey();
        }
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        java.security.KeyPair key = rsa.generateKeyPair();
        X500Name name = new X500Name("CN=Easycontrol");
        long now = System.currentTimeMillis();
        X509Certificate certificate = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(name, new BigInteger(128, new SecureRandom()).setBit(127),
                        new Date(now - 86400000L), new Date(now + 315576000000L), name, key.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(key.getPrivate())));
        byte[] pkcs8 = key.getPrivate().getEncoded();
        byte[] cert = certificate.getEncoded();
        byte[] plaintext = ByteBuffer.allocate(Integer.BYTES + pkcs8.length + cert.length)
                .putInt(pkcs8.length).put(pkcs8).put(cert).array();
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKey);
            byte[] iv = cipher.getIV();
            if (iv.length != IV_SIZE) throw new GeneralSecurityException("Unexpected AES-GCM IV length");
            byte[] ciphertext = cipher.doFinal(plaintext);
            FileOutputStream out = encrypted.startWrite();
            try {
                out.write(iv);
                out.write(ciphertext);
                encrypted.finishWrite(out);
            } catch (Exception error) {
                encrypted.failWrite(out);
                throw error;
            }
        } finally {
            Arrays.fill(pkcs8, (byte) 0);
            Arrays.fill(plaintext, (byte) 0);
        }
        return new KeyStore.PrivateKeyEntry(key.getPrivate(), new X509Certificate[]{certificate});
    }

    public static String pair(String host, int port, byte[] code) throws Exception {
        try {
            KeyStore.PrivateKeyEntry entry = key();
            try (PairingConnectionCtx pairing = new PairingConnectionCtx(host, port, code,
                    entry.getPrivateKey(), entry.getCertificate(), "Easycontrol")) {
                pairing.start();
                return pairing.getDeviceGuid();
            }
        } finally {
            Arrays.fill(code, (byte) 0);
        }
    }

    static SSLSocket upgrade(Socket socket, String host, int port, String expectedPin) throws Exception {
        KeyStore.PrivateKeyEntry entry = key();
        SSLContext tls = SSLContext.getInstance("TLSv1.3");
        tls.init(new javax.net.ssl.KeyManager[]{new ClientKeyManager(entry)},
                new TrustManager[]{new X509TrustManager() {
                    @Override public void checkClientTrusted(X509Certificate[] chain, String type)
                            throws CertificateException {
                        throw new CertificateException("Unexpected client certificate");
                    }

                    @Override public void checkServerTrusted(X509Certificate[] chain, String type)
                            throws CertificateException {
                        if (chain == null || chain.length == 0) throw new CertificateException("Missing certificate");
                        if (expectedPin != null && !expectedPin.equals(fingerprint(chain[0]))) {
                            throw new CertificateException("ADB device TLS key changed");
                        }
                    }

                    @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                }}, null);
        SSLSocket encrypted = (SSLSocket) tls.getSocketFactory().createSocket(socket, host, port, true);
        try {
            encrypted.setEnabledProtocols(new String[]{"TLSv1.3"});
            encrypted.startHandshake();
            return encrypted;
        } catch (Exception error) {
            encrypted.close();
            throw error;
        }
    }

    static String fingerprint(java.security.cert.Certificate cert) throws CertificateException {
        try {
            return Base64.encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(cert.getPublicKey().getEncoded()), Base64.NO_WRAP);
        } catch (GeneralSecurityException error) {
            throw new CertificateException(error);
        }
    }

    private static final class ClientKeyManager extends javax.net.ssl.X509ExtendedKeyManager {
        private final KeyStore.PrivateKeyEntry entry;

        private ClientKeyManager(KeyStore.PrivateKeyEntry entry) {
            this.entry = entry;
        }

        @Override public String[] getClientAliases(String type, java.security.Principal[] issuers) {
            return "RSA".equals(type) ? new String[]{KEY_ALIAS} : null;
        }

        @Override public String chooseClientAlias(String[] types, java.security.Principal[] issuers, Socket socket) {
            return Arrays.asList(types).contains("RSA") ? KEY_ALIAS : null;
        }

        @Override public String[] getServerAliases(String type, java.security.Principal[] issuers) { return null; }
        @Override public String chooseServerAlias(String type, java.security.Principal[] issuers, Socket socket) { return null; }
        @Override public X509Certificate[] getCertificateChain(String alias) {
            return KEY_ALIAS.equals(alias) ? new X509Certificate[]{(X509Certificate) entry.getCertificate()} : null;
        }
        @Override public PrivateKey getPrivateKey(String alias) {
            return KEY_ALIAS.equals(alias) ? entry.getPrivateKey() : null;
        }
    }
}
