package ua.west.tvremote;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Calendar;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.util.Locale;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;
import javax.security.auth.x500.X500Principal;

/**
 * The phone's identity for the TV: a self-signed RSA certificate whose key lives in AndroidKeyStore.
 * The TV remembers this certificate after pairing.
 */
final class Tls {

    static final String ALIAS = "atvremote";
    private static final int CONNECT_TIMEOUT_MS = 4000;

    private Tls() { }

    static synchronized X509Certificate certificate() throws GeneralSecurityException {
        KeyStore ks = keyStore();
        if (!ks.containsAlias(ALIAS)) generate();
        return (X509Certificate) ks.getCertificate(ALIAS);
    }

    private static PrivateKey privateKey() throws GeneralSecurityException {
        try {
            return (PrivateKey) keyStore().getKey(ALIAS, null);
        } catch (java.security.UnrecoverableKeyException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private static KeyStore keyStore() throws GeneralSecurityException {
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            return ks;
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private static void generate() throws GeneralSecurityException {
        Calendar start = Calendar.getInstance();
        start.add(Calendar.DAY_OF_YEAR, -1);
        Calendar end = Calendar.getInstance();
        end.add(Calendar.YEAR, 20);
        KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
        g.initialize(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
                        | KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048)
                .setCertificateSubject(new X500Principal("CN=atvremote"))
                .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
                .setCertificateNotBefore(start.getTime())
                .setCertificateNotAfter(end.getTime())
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256,
                        KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE, KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setRandomizedEncryptionRequired(false)
                .setUserAuthenticationRequired(false)
                .build());
        g.generateKeyPair();
    }

    /**
     * Opens a TLS connection presenting our certificate. The TV's certificate is self-signed, so there is no CA to
     * check it against: during pairing any certificate is accepted and its fingerprint is remembered; afterwards only
     * that certificate is ({@code pin}, SHA-256 hex).
     */
    static SSLSocket connect(String host, int port, int readTimeoutMs, String pin) throws Exception {
        X509Certificate cert = certificate();
        PrivateKey key = privateKey();
        X509ExtendedKeyManager km = new X509ExtendedKeyManager() {
            @Override public String chooseClientAlias(String[] t, Principal[] i, Socket s) { return ALIAS; }
            @Override public String chooseEngineClientAlias(String[] t, Principal[] i, SSLEngine e) { return ALIAS; }
            @Override public X509Certificate[] getCertificateChain(String a) { return new X509Certificate[]{cert}; }
            @Override public PrivateKey getPrivateKey(String a) { return key; }
            @Override public String[] getClientAliases(String t, Principal[] i) { return new String[]{ALIAS}; }
            @Override public String[] getServerAliases(String t, Principal[] i) { return null; }
            @Override public String chooseServerAlias(String t, Principal[] i, Socket s) { return null; }
        };
        TrustManager pinned = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException {
                throw new CertificateException("client mode only");
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String a) throws CertificateException {
                if (chain == null || chain.length == 0) throw new CertificateException("no TV certificate");
                if (pin != null && !pin.equals(fingerprint(chain[0]))) {
                    throw new CertificateException("TV certificate changed");
                }
            }

            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(new javax.net.ssl.KeyManager[]{km}, new TrustManager[]{pinned}, null);

        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            raw.setTcpNoDelay(true);
            raw.setSoTimeout(readTimeoutMs);
            SSLSocket s = (SSLSocket) ctx.getSocketFactory().createSocket(raw, host, port, true);
            s.startHandshake();
            return s;
        } catch (Exception e) {
            try { raw.close(); } catch (Exception ignored) { }
            throw e;
        }
    }

    static String fingerprint(X509Certificate cert) throws CertificateException {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new CertificateException(e);
        }
    }
}
