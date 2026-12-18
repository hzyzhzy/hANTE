import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class FangsuCompatPatch {
    private static final String BARE_NAME = "cn/zbx1425/mtrsteamloco/block/BlockEyeCandy$BlockEntityEyeCandy";

    private static final String[] TARGET_SUFFIXES = {
            "forge/cn/zbx1425/mtrsteamloco/block/BlockEyeCandy$BlockEntityEyeCandy.class",
            "fabric/cn/zbx1425/mtrsteamloco/block/BlockEyeCandy$BlockEntityEyeCandy.class",
    };

    private FangsuCompatPatch() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: FangsuCompatPatch <merged-jar>");
            System.exit(2);
        }
        Path jar = Path.of(args[0]);
        if (!Files.isRegularFile(jar)) {
            System.err.println("[fangsu-patch] jar not found: " + jar);
            System.exit(2);
        }

        List<String> names = new ArrayList<>();
        List<byte[]> datas = new ArrayList<>();
        boolean alreadyPatched = false;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                byte[] data;
                try (InputStream in = zip.getInputStream(entry)) {
                    data = readAll(in);
                }
                if (name.equals(BARE_NAME + ".class")) {
                    alreadyPatched = true;
                }
                for (String suffix : TARGET_SUFFIXES) {
                    if (name.equals(suffix)) {
                        data = patchClass(data, BARE_NAME);
                    }
                }
                names.add(name);
                datas.add(data);
            }
        }

        if (alreadyPatched) {
            System.out.println("[fangsu-patch] already patched, skip: " + jar.getFileName());
            return;
        }

        names.add(BARE_NAME + ".class");
        datas.add(buildInterface(BARE_NAME));

        Path tmp = jar.resolveSibling(jar.getFileName() + ".fangsupatch.tmp");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                byte[] data = datas.get(i);
                ZipEntry entry = new ZipEntry(name);
                out.putNextEntry(entry);
                out.write(data);
                out.closeEntry();
            }
        }
        Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("[fangsu-patch] patched " + jar.getFileName()
                + " (injected " + BARE_NAME + ", targets=" + TARGET_SUFFIXES.length + ")");
    }

    private static byte[] buildInterface(String binaryName) throws IOException {
        ByteArrayOutputStream cp = new ByteArrayOutputStream();
        int count = 1;

        cp.write(1);
        writeUtf8(cp, binaryName);
        count++;

        cp.write(7);
        writeU2(cp, 1);
        count++;

        cp.write(1);
        writeUtf8(cp, "java/lang/Object");
        count++;

        cp.write(7);
        writeU2(cp, 3);
        count++;

        cp.write(1);
        writeUtf8(cp, "isPlatform");
        count++;

        cp.write(1);
        writeUtf8(cp, "()Z");
        count++;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeU4(out, 0xCAFEBABE);
        writeU2(out, 0);
        writeU2(out, 61);
        writeU2(out, count);
        out.write(cp.toByteArray());

        writeU2(out, 0x0601);
        writeU2(out, 2);
        writeU2(out, 4);
        writeU2(out, 0);
        writeU2(out, 0);

        writeU2(out, 1);
        writeU2(out, 0x0401);
        writeU2(out, 5);
        writeU2(out, 6);
        writeU2(out, 0);

        writeU2(out, 0);
        return out.toByteArray();
    }

    private static byte[] patchClass(byte[] b, String ifaceName) throws IOException {
        if (b.length < 10 || readU4(b, 0) != 0xCAFEBABE) {
            throw new IOException("not a class file");
        }
        int cpCount = readU2(b, 8);
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            int tag = b[p++] & 0xFF;
            switch (tag) {
                case 1: {
                    int len = readU2(b, p);
                    p += 2 + len;
                    break;
                }
                case 3: case 4:
                    p += 4;
                    break;
                case 5: case 6:
                    p += 8;
                    i++;
                    break;
                case 7: case 8: case 16: case 19: case 20:
                    p += 2;
                    break;
                case 15:
                    p += 3;
                    break;
                case 9: case 10: case 11: case 12: case 17: case 18:
                    p += 4;
                    break;
                default:
                    throw new IOException("unsupported constant pool tag " + tag + " at " + (p - 1));
            }
        }
        int cpEnd = p;

        int ifaceCount = readU2(b, cpEnd + 6);
        int ifaceStart = cpEnd + 8;
        int ifaceClassIndex = cpCount + 1;

        for (int i = 0; i < ifaceCount; i++) {
            if (readU2(b, ifaceStart + i * 2) == ifaceClassIndex) return b;
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length + 64 + ifaceName.length());
        out.write(b, 0, 8);
        writeU2(out, cpCount + 2);
        out.write(b, 10, cpEnd - 10);
        out.write(1);
        writeUtf8(out, ifaceName);
        out.write(7);
        writeU2(out, cpCount);

        out.write(b, cpEnd, 6);
        writeU2(out, ifaceCount + 1);
        out.write(b, ifaceStart, ifaceCount * 2);
        writeU2(out, ifaceClassIndex);

        int rest = ifaceStart + ifaceCount * 2;
        out.write(b, rest, b.length - rest);
        return out.toByteArray();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static void writeUtf8(OutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        writeU2(out, bytes.length);
        out.write(bytes);
    }

    private static void writeU2(OutputStream out, int v) throws IOException {
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeU4(OutputStream out, int v) throws IOException {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static int readU2(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static int readU4(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }
}
