package server.archive;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Arweave v2 data Merkle tree/proofs. Алгоритм повторяет arweave-js merkle.ts.
 */
final class ArweaveMerkle {
    static final int MAX_CHUNK_SIZE = 256 * 1024;
    static final int MIN_CHUNK_SIZE = 32 * 1024;

    record Chunk(byte[] dataHash, long minByteRange, long maxByteRange) {
        long size() { return maxByteRange - minByteRange; }
    }
    record Proof(long offset, byte[] proof) {}
    record Prepared(byte[] dataRoot, List<Chunk> chunks, List<Proof> proofs) {}

    private sealed interface Node permits Leaf, Branch {
        byte[] id();
        long maxByteRange();
    }
    private record Leaf(byte[] id, byte[] dataHash, long minByteRange, long maxByteRange) implements Node {}
    private record Branch(byte[] id, long byteRange, long maxByteRange, Node left, Node right) implements Node {}

    private ArweaveMerkle() {}


    static Prepared prepare(byte[] data) throws IOException {
        if (data == null || data.length == 0) throw new IOException("Arweave data is empty");
        List<Chunk> chunks = chunkBytes(data);
        List<Node> leaves = new ArrayList<>(chunks.size());
        for (Chunk c : chunks) {
            byte[] id = sha256(concat(sha256(c.dataHash()), sha256(note(c.maxByteRange()))));
            leaves.add(new Leaf(id, c.dataHash(), c.minByteRange(), c.maxByteRange()));
        }
        Node root = buildLayers(leaves);
        List<Proof> proofs = new ArrayList<>();
        resolveProofs(root, new byte[0], proofs);
        if (!chunks.isEmpty() && chunks.get(chunks.size() - 1).size() == 0) {
            chunks = new ArrayList<>(chunks);
            chunks.remove(chunks.size() - 1);
            proofs.remove(proofs.size() - 1);
        }
        if (chunks.size() != proofs.size()) throw new IOException("Arweave Merkle: chunks/proofs mismatch");
        return new Prepared(root.id(), List.copyOf(chunks), List.copyOf(proofs));
    }

    private static List<Chunk> chunkBytes(byte[] data) {
        List<Chunk> out = new ArrayList<>();
        long remaining = data.length;
        long cursor = 0;
        int p = 0;
        while (remaining >= MAX_CHUNK_SIZE) {
            long chunkSize = MAX_CHUNK_SIZE;
            long next = remaining - MAX_CHUNK_SIZE;
            if (next > 0 && next < MIN_CHUNK_SIZE) chunkSize = (remaining + 1) / 2;
            byte[] chunk = Arrays.copyOfRange(data, p, p + (int) chunkSize);
            out.add(new Chunk(sha256(chunk), cursor, cursor + chunkSize));
            p += (int) chunkSize;
            cursor += chunkSize;
            remaining -= chunkSize;
        }
        byte[] rest = Arrays.copyOfRange(data, p, p + (int) remaining);
        out.add(new Chunk(sha256(rest), cursor, cursor + remaining));
        return out;
    }

    static byte[] readChunk(byte[] data, Chunk c) throws IOException {
        long len = c.size();
        if (data == null || len < 0 || len > Integer.MAX_VALUE || c.minByteRange() < 0 || c.maxByteRange() > data.length) {
            throw new IOException("Invalid Arweave chunk range");
        }
        return Arrays.copyOfRange(data, (int) c.minByteRange(), (int) c.maxByteRange());
    }

    static Prepared prepare(Path file) throws IOException {
        long fileSize = Files.size(file);
        List<Chunk> chunks = chunkFile(file, fileSize);
        List<Node> leaves = new ArrayList<>(chunks.size());
        for (Chunk c : chunks) {
            byte[] id = sha256(concat(sha256(c.dataHash()), sha256(note(c.maxByteRange()))));
            leaves.add(new Leaf(id, c.dataHash(), c.minByteRange(), c.maxByteRange()));
        }
        if (leaves.isEmpty()) throw new IOException("Arweave Merkle: нет leaves");
        Node root = buildLayers(leaves);
        List<Proof> proofs = new ArrayList<>();
        resolveProofs(root, new byte[0], proofs);

        // arweave-js строит root вместе с нулевым последним chunk при точном кратном 256KiB,
        // но сам нулевой chunk/proof не загружает.
        if (!chunks.isEmpty() && chunks.get(chunks.size() - 1).size() == 0) {
            chunks = new ArrayList<>(chunks);
            chunks.remove(chunks.size() - 1);
            proofs.remove(proofs.size() - 1);
        }
        if (chunks.size() != proofs.size()) throw new IOException("Arweave Merkle: chunks/proofs mismatch");
        return new Prepared(root.id(), List.copyOf(chunks), List.copyOf(proofs));
    }

    private static List<Chunk> chunkFile(Path file, long fileSize) throws IOException {
        List<Chunk> out = new ArrayList<>();
        long remaining = fileSize;
        long cursor = 0;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            while (remaining >= MAX_CHUNK_SIZE) {
                long chunkSize = MAX_CHUNK_SIZE;
                long next = remaining - MAX_CHUNK_SIZE;
                if (next > 0 && next < MIN_CHUNK_SIZE) {
                    chunkSize = (remaining + 1) / 2;
                }
                byte[] data = readExact(in, (int)chunkSize);
                out.add(new Chunk(sha256(data), cursor, cursor + chunkSize));
                cursor += chunkSize;
                remaining -= chunkSize;
            }
            byte[] rest = readExact(in, (int)remaining);
            out.add(new Chunk(sha256(rest), cursor, cursor + remaining));
        }
        return out;
    }

    private static Node buildLayers(List<Node> nodes) {
        if (nodes.size() < 2) return nodes.get(0);
        List<Node> next = new ArrayList<>((nodes.size() + 1) / 2);
        for (int i = 0; i < nodes.size(); i += 2) {
            Node left = nodes.get(i);
            Node right = i + 1 < nodes.size() ? nodes.get(i + 1) : null;
            if (right == null) {
                next.add(left);
                continue;
            }
            long byteRange = left.maxByteRange();
            byte[] id = sha256(concat(
                    sha256(left.id()),
                    sha256(right.id()),
                    sha256(note(byteRange))
            ));
            next.add(new Branch(id, byteRange, right.maxByteRange(), left, right));
        }
        return buildLayers(next);
    }

    private static void resolveProofs(Node node, byte[] prefix, List<Proof> out) {
        if (node instanceof Leaf leaf) {
            out.add(new Proof(leaf.maxByteRange() - 1,
                    concat(prefix, leaf.dataHash(), note(leaf.maxByteRange()))));
            return;
        }
        Branch b = (Branch) node;
        byte[] partial = concat(prefix, b.left().id(), b.right().id(), note(b.byteRange()));
        resolveProofs(b.left(), partial, out);
        resolveProofs(b.right(), partial, out);
    }

    static byte[] readChunk(Path file, Chunk c) throws IOException {
        long len = c.size();
        if (len < 0 || len > Integer.MAX_VALUE) throw new IOException("Некорректный Arweave chunk size: " + len);
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            raf.seek(c.minByteRange());
            byte[] data = new byte[(int)len];
            raf.readFully(data);
            return data;
        }
    }

    private static byte[] readExact(InputStream in, int len) throws IOException {
        byte[] out = new byte[len];
        int pos = 0;
        while (pos < len) {
            int n = in.read(out, pos, len - pos);
            if (n < 0) throw new EOFException("Неожиданный EOF");
            pos += n;
        }
        return out;
    }

    private static byte[] note(long value) {
        if (value < 0) throw new IllegalArgumentException("negative note");
        byte[] out = new byte[32];
        long v = value;
        for (int i = 31; i >= 0 && v != 0; i--) {
            out[i] = (byte)(v & 0xff);
            v >>>= 8;
        }
        return out;
    }

    private static byte[] sha256(byte[] data) {
        try { return MessageDigest.getInstance("SHA-256").digest(data); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static byte[] concat(byte[]... arrays) {
        int len = 0;
        for (byte[] a : arrays) len = Math.addExact(len, a.length);
        byte[] out = new byte[len];
        int p=0;
        for (byte[] a : arrays) { System.arraycopy(a,0,out,p,a.length); p+=a.length; }
        return out;
    }
}
