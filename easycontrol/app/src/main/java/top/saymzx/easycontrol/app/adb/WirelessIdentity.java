package top.saymzx.easycontrol.app.adb;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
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

public final class WirelessIdentity {
    private static final String KEY_ALIAS = "easycontrol-wireless-adb";

    private static synchronized KeyStore.PrivateKeyEntry key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY_ALIAS)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384,
                            KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PSS,
                            KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build());
            generator.generateKeyPair();
        }
        return (KeyStore.PrivateKeyEntry) store.getEntry(KEY_ALIAS, null);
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
        // The standard platform provider can sign with an Android Keystore key.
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
