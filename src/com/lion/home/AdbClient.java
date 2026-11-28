package com.lion.home;

import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

/**
 * A minimal adb client that talks to the TV's own adbd (network debugging on port 5555).
 * The first connection makes the TV show its "Allow debugging?" popup; with "Always allow"
 * ticked, later connections go straight through. Used only to switch the home screen.
 */
final class AdbClient implements Closeable {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            CLSE = 0x45534c43, WRTE = 0x45545257, STLS = 0x534c5453;
    private static final int AUTH_TOKEN = 1, AUTH_SIGNATURE = 2, AUTH_RSAPUBLICKEY = 3;
    private static final int VERSION = 0x01000001, MAX_DATA = 256 * 1024;
    /** DER prefix of a SHA-1 DigestInfo: adbd verifies the 20-byte token as if it were a SHA-1 hash. */
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    interface Listener { void waitingForUser(); }

    private Socket sock;
    private DataInputStream in;
    private OutputStream out;
    private int nextLocalId = 1;

    private static final class Msg { int cmd, arg0, arg1; byte[] data; }

    /** Connects and authenticates; may wait up to userTimeoutMs for the person to accept the popup. */
    static AdbClient connect(String host, int port, KeyPair key, String keyName, Listener l, int userTimeoutMs) throws IOException {
        AdbClient c = new AdbClient();
        c.sock = new Socket();
        c.sock.connect(new InetSocketAddress(host, port), 3000);
        c.sock.setSoTimeout(10000);
        c.in = new DataInputStream(c.sock.getInputStream());
        c.out = c.sock.getOutputStream();
        try {
            c.send(CNXN, VERSION, MAX_DATA, "host::\0".getBytes("UTF-8"));
            boolean sentSig = false, sentKey = false;
            while (true) {
                Msg m = c.read();
                if (m.cmd == CNXN) { c.sock.setSoTimeout(30000); return c; }
                if (m.cmd == STLS) throw new IOException("this port wants TLS (wireless debugging), not supported");
                if (m.cmd != AUTH || m.arg0 != AUTH_TOKEN) continue;
                if (!sentSig) {
                    c.send(AUTH, AUTH_SIGNATURE, 0, sign(key.getPrivate(), m.data));
                    sentSig = true;
                } else if (!sentKey) {
                    c.send(AUTH, AUTH_RSAPUBLICKEY, 0, publicKeyBlob((RSAPublicKey) key.getPublic(), keyName));
                    sentKey = true;
                    c.sock.setSoTimeout(userTimeoutMs);
                    if (l != null) l.waitingForUser();
                } else {
                    throw new IOException("debugging was not allowed");
                }
            }
        } catch (IOException e) {
            c.close();
            if (e instanceof java.net.SocketTimeoutException) throw new IOException("no answer to the Allow debugging popup");
            throw e;
        }
    }

    /** Runs a shell command and returns everything it printed. */
    String shell(String command) throws IOException {
        int local = nextLocalId++, remote = 0;
        send(OPEN, local, 0, ("shell:" + command + "\0").getBytes("UTF-8"));
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (true) {
            Msg m = read();
            if (m.arg1 != local) continue;
            if (m.cmd == OKAY) remote = m.arg0;
            else if (m.cmd == WRTE) { buf.write(m.data); send(OKAY, local, m.arg0, null); }
            else if (m.cmd == CLSE) { send(CLSE, local, m.arg0, null); break; }
        }
        return buf.toString("UTF-8");
    }

    @Override public void close() {
        try { if (sock != null) sock.close(); } catch (IOException ignored) {}
    }

    // ------------------------------------------------------------------ wire format

    private void send(int cmd, int arg0, int arg1, byte[] data) throws IOException {
        int len = data == null ? 0 : data.length, sum = 0;
        for (int i = 0; i < len; i++) sum += data[i] & 0xff;
        ByteBuffer b = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(cmd).putInt(arg0).putInt(arg1).putInt(len).putInt(sum).putInt(~cmd);
        if (len > 0) b.put(data);
        out.write(b.array());
        out.flush();
    }

    private Msg read() throws IOException {
        byte[] h = new byte[24];
        in.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        Msg m = new Msg();
        m.cmd = b.getInt(); m.arg0 = b.getInt(); m.arg1 = b.getInt();
        int len = b.getInt();
        if (len < 0 || len > 16 * 1024 * 1024) throw new IOException("bad adb packet");
        m.data = new byte[len];
        in.readFully(m.data);
        return m;
    }

    // ------------------------------------------------------------------ keys

    private static byte[] sign(PrivateKey key, byte[] token) throws IOException {
        try {
            byte[] digestInfo = new byte[SHA1_PREFIX.length + token.length];
            System.arraycopy(SHA1_PREFIX, 0, digestInfo, 0, SHA1_PREFIX.length);
            System.arraycopy(token, 0, digestInfo, SHA1_PREFIX.length, token.length);
            Signature s = Signature.getInstance("NONEwithRSA");
            s.initSign(key);
            s.update(digestInfo);
            return s.sign();
        } catch (Exception e) { throw new IOException("sign failed: " + e); }
    }

    /** The public key in adb's own format (mincrypt RSAPublicKey struct, base64) plus a name. */
    private static byte[] publicKeyBlob(RSAPublicKey pub, String name) throws IOException {
        final int words = 64; // 2048-bit
        BigInteger n = pub.getModulus();
        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0inv = r32.subtract(n.mod(r32).modInverse(r32));
        BigInteger rr = BigInteger.ONE.shiftLeft(2 * 2048).mod(n);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + words * 4 * 2 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(words).putInt(n0inv.intValue());
        for (int i = 0; i < words; i++) b.putInt(n.shiftRight(32 * i).mod(r32).intValue());
        for (int i = 0; i < words; i++) b.putInt(rr.shiftRight(32 * i).mod(r32).intValue());
        b.putInt(pub.getPublicExponent().intValue());
        String s = Base64.encodeToString(b.array(), Base64.NO_WRAP) + " " + name + "\0";
        return s.getBytes("UTF-8");
    }

    /** Loads this app's adb key from private storage, creating it the first time. */
    static KeyPair loadOrCreateKey(File dir) throws Exception {
        File priv = new File(dir, "adbkey"), pub = new File(dir, "adbkey.pub");
        KeyFactory kf = KeyFactory.getInstance("RSA");
        if (priv.exists() && pub.exists()) {
            return new KeyPair(kf.generatePublic(new X509EncodedKeySpec(readAll(pub))),
                    kf.generatePrivate(new PKCS8EncodedKeySpec(readAll(priv))));
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        writeAll(priv, kp.getPrivate().getEncoded());
        writeAll(pub, kp.getPublic().getEncoded());
        return kp;
    }

    private static byte[] readAll(File f) throws IOException {
        try (FileInputStream i = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = i.read(buf)) > 0; ) o.write(buf, 0, n);
            return o.toByteArray();
        }
    }

    private static void writeAll(File f, byte[] data) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); }
    }
}
