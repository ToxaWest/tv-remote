package ua.west.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Just enough protobuf (proto2/proto3 wire format) for the Android TV remote protocol. */
final class Pb {

    private Pb() { }

    static final class W {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        W num(int field, long value) {
            tag(field, 0);
            raw(out, value);
            return this;
        }

        W bool(int field, boolean value) {
            return num(field, value ? 1 : 0);
        }

        W bytes(int field, byte[] value) {
            tag(field, 2);
            raw(out, value.length);
            out.write(value, 0, value.length);
            return this;
        }

        W str(int field, String value) {
            return bytes(field, value.getBytes(StandardCharsets.UTF_8));
        }

        W msg(int field, W value) {
            return bytes(field, value.toBytes());
        }

        byte[] toBytes() {
            return out.toByteArray();
        }

        private void tag(int field, int type) {
            raw(out, ((long) field << 3) | type);
        }
    }

    static void raw(ByteArrayOutputStream out, long v) {
        while ((v & ~0x7FL) != 0) {
            out.write((int) ((v & 0x7F) | 0x80));
            v >>>= 7;
        }
        out.write((int) v);
    }

    /** Parsed message: field number → values (Long for varint/fixed, byte[] for length-delimited). */
    static final class M {
        private final Map<Integer, List<Object>> fields = new HashMap<>();
        static final M EMPTY = new M();

        static M parse(byte[] b) throws IOException {
            M m = new M();
            int[] pos = {0};
            while (pos[0] < b.length) {
                long key = varint(b, pos);
                int field = (int) (key >>> 3);
                int type = (int) (key & 7);
                Object value;
                switch (type) {
                    case 0 -> value = varint(b, pos);
                    case 1 -> { value = fixed(b, pos, 8); }
                    case 5 -> { value = fixed(b, pos, 4); }
                    case 2 -> {
                        int len = (int) varint(b, pos);
                        if (len < 0 || pos[0] + len > b.length) throw new IOException("bad length");
                        byte[] v = new byte[len];
                        System.arraycopy(b, pos[0], v, 0, len);
                        pos[0] += len;
                        value = v;
                    }
                    default -> throw new IOException("bad wire type " + type);
                }
                m.fields.computeIfAbsent(field, k -> new ArrayList<>()).add(value);
            }
            return m;
        }

        String fieldNumbers() {
            return new java.util.TreeSet<>(fields.keySet()).toString();
        }

        boolean has(int field) {
            return fields.containsKey(field);
        }

        long num(int field) {
            List<Object> l = fields.get(field);
            return l != null && l.get(0) instanceof Long v ? v : 0;
        }

        byte[] bytes(int field) {
            List<Object> l = fields.get(field);
            return l != null && l.get(0) instanceof byte[] v ? v : new byte[0];
        }

        String str(int field) {
            return new String(bytes(field), StandardCharsets.UTF_8);
        }

        M msg(int field) {
            try {
                return has(field) ? parse(bytes(field)) : EMPTY;
            } catch (IOException e) {
                return EMPTY;
            }
        }

        private static long varint(byte[] b, int[] pos) throws IOException {
            long result = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (pos[0] >= b.length) throw new IOException("truncated varint");
                int x = b[pos[0]++] & 0xFF;
                result |= (long) (x & 0x7F) << shift;
                if ((x & 0x80) == 0) return result;
            }
            throw new IOException("varint too long");
        }

        private static long fixed(byte[] b, int[] pos, int n) throws IOException {
            if (pos[0] + n > b.length) throw new IOException("truncated fixed");
            long v = 0;
            for (int i = 0; i < n; i++) v |= (long) (b[pos[0]++] & 0xFF) << (8 * i);
            return v;
        }
    }

    /** Messages on the wire are prefixed by their length as a varint. */
    static void writeFrame(OutputStream out, byte[] payload) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(payload.length + 5);
        raw(buf, payload.length);
        buf.write(payload, 0, payload.length);
        out.write(buf.toByteArray());
        out.flush();
    }

    static byte[] readFrame(InputStream in) throws IOException {
        long len = 0;
        for (int shift = 0; ; shift += 7) {
            int x = in.read();
            if (x < 0) throw new EOFException();
            len |= (long) (x & 0x7F) << shift;
            if ((x & 0x80) == 0) break;
            if (shift > 28) throw new IOException("frame length too long");
        }
        if (len > 1 << 20) throw new IOException("frame too large");
        byte[] b = new byte[(int) len];
        int off = 0;
        while (off < b.length) {
            int r = in.read(b, off, b.length - off);
            if (r < 0) throw new EOFException();
            off += r;
        }
        return b;
    }
}
