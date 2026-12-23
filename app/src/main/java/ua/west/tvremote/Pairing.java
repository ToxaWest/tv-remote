package ua.west.tvremote;

import java.io.IOException;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;

import javax.net.ssl.SSLSocket;

/**
 * Pairing (port 6467, "polo" protocol): request → options → configuration → TV shows a 6-digit hex code →
 * secret = SHA-256(client modulus, client exponent, server modulus, server exponent, code[2..]).
 * Blocking; call from a background thread.
 */
final class Pairing {

    static final int PORT = 6467;
    private static final int STATUS_OK = 200, STATUS_BAD_SECRET = 402;

    static final class WrongCodeException extends IOException {
        /** True if the TV rejected it (the TV then shows a new code and this session is over). */
        final boolean byTv;

        WrongCodeException(boolean byTv) {
            super("wrong code");
            this.byTv = byTv;
        }
    }

    private final SSLSocket socket;

    private Pairing(SSLSocket socket) {
        this.socket = socket;
    }

    /** Connects and asks the TV to show a code. Returns once the code is on screen. */
    static Pairing start(String host, String clientName) throws Exception {
        Pairing p = new Pairing(Tls.connect(host, PORT, 10_000, null));
        try {
            p.send(outer().msg(10, new Pb.W().str(1, "atvremote").str(2, clientName)));
            p.expect(11);
            Pb.W enc = new Pb.W().num(1, 3 /* HEXADECIMAL */).num(2, 6);
            p.send(outer().msg(20, new Pb.W().msg(1, enc).num(3, 1 /* ROLE_INPUT */)));
            p.expect(20);
            p.send(outer().msg(30, new Pb.W().msg(1, enc).num(2, 1)));
            p.expect(31);
            return p;
        } catch (Exception e) {
            p.close();
            throw e;
        }
    }

    /** Sends the code typed by the user. Throws WrongCodeException if it doesn't match. */
    void finish(String code) throws Exception {
        if (code == null || !code.matches("[0-9A-Fa-f]{6}")) throw new WrongCodeException(false);
        X509Certificate client = Tls.certificate();
        X509Certificate server = (X509Certificate) socket.getSession().getPeerCertificates()[0];
        RSAPublicKey c = (RSAPublicKey) client.getPublicKey();
        RSAPublicKey s = (RSAPublicKey) server.getPublicKey();
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(unsigned(c.getModulus()));
        sha.update(unsigned(c.getPublicExponent()));
        sha.update(unsigned(s.getModulus()));
        sha.update(unsigned(s.getPublicExponent()));
        sha.update(hex(code.substring(2)));
        byte[] secret = sha.digest();
        if ((secret[0] & 0xFF) != Integer.parseInt(code.substring(0, 2), 16)) throw new WrongCodeException(false);
        send(outer().msg(40, new Pb.W().bytes(1, secret)));
        expect(41);
    }

    void close() {
        try { socket.close(); } catch (IOException ignored) { }
    }

    private static Pb.W outer() {
        return new Pb.W().num(1, 2).num(2, STATUS_OK);
    }

    private void send(Pb.W msg) throws IOException {
        Pb.writeFrame(socket.getOutputStream(), msg.toBytes());
    }

    private void expect(int field) throws IOException {
        Pb.M m = Pb.M.parse(Pb.readFrame(socket.getInputStream()));
        long status = m.num(2);
        if (status == STATUS_BAD_SECRET) throw new WrongCodeException(true);
        if (status != STATUS_OK) throw new IOException("TV answered status " + status);
        if (!m.has(field)) throw new IOException("unexpected pairing message");
    }

    /** Big-endian magnitude without the sign byte BigInteger adds. */
    static byte[] unsigned(BigInteger v) {
        byte[] b = v.toByteArray();
        return b.length > 1 && b[0] == 0 ? Arrays.copyOfRange(b, 1, b.length) : b;
    }

    static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return out;
    }
}
