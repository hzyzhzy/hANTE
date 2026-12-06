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

/**
 * 修正「方速（fangsu）× hANTE universal 包」的反射探测冲突。
 *
 * <p>问题：方速 {@code DoorSidePredictorMtr3.eyeCandyMethod()} 按
 * {@code "" -> "fabric." -> "forge."} 的顺序探测
 * {@code <prefix>cn.zbx1425.mtrsteamloco.block.BlockEyeCandy$BlockEntityEyeCandy}，
 * 并对命中的类调用 {@code getMethod("isPlatform")}，<b>只捕获 NoSuchMethodException</b>。
 * universal 包里同时存在 {@code fabric.} 与 {@code forge.} 两套类，Forge 上会先命中 fabric 变体，
 * 其方法描述符含 Fabric 中间名（{@code net/minecraft/class_2769}），反射解析时抛
 * {@code NoClassDefFoundError}，逃逸出去导致 {@code <clinit>} 失败 —— 此后每 tick 抛一次。
 *
 * <p>修法：在合并后的 jar 里补一个<b>裸包名</b>的接口
 * {@code cn.zbx1425.mtrsteamloco.block.BlockEyeCandy$BlockEntityEyeCandy}，
 * 并把 forge / fabric 两套真实类改成实现它。方速第一个候选（裸名）即可命中：
 * 接口不含任何 Minecraft 类型，反射安全；{@code getDeclaringClass().isInstance(方块实体)}
 * 为真，{@code invoke} 直接调到真实实现 —— 功能保持、异常消失。
 *
 * <p>用法：{@code java tools/FangsuCompatPatch.java <merged-jar>}
 */
public final class FangsuCompatPatch {

    /** 方速探测使用的裸包名（接口），不含 Minecraft 类型。 */
    private static final String BARE_NAME = "cn/zbx1425/mtrsteamloco/block/BlockEyeCandy$BlockEntityEyeCandy";

    /** 需要改成实现该接口的两个真实类。 */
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

    // ------------------------------------------------------------------ 生成接口

    /** 生成 `public interface X { boolean isPlatform(); }` 的 class 文件。 */
    private static byte[] buildInterface(String binaryName) throws IOException {
        ByteArrayOutputStream cp = new ByteArrayOutputStream();
        int count = 1; // constant_pool_count 的基准是 1

        // #1 Utf8 接口名
        cp.write(1);
        writeUtf8(cp, binaryName);
        count++;
        // #2 Class -> #1
        cp.write(7);
        writeU2(cp, 1);
        count++;
        // #3 Utf8 java/lang/Object
        cp.write(1);
        writeUtf8(cp, "java/lang/Object");
        count++;
        // #4 Class -> #3
        cp.write(7);
        writeU2(cp, 3);
        count++;
        // #5 Utf8 isPlatform
        cp.write(1);
        writeUtf8(cp, "isPlatform");
        count++;
        // #6 Utf8 ()Z
        cp.write(1);
        writeUtf8(cp, "()Z");
        count++;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeU4(out, 0xCAFEBABE);
        writeU2(out, 0);       // minor
        writeU2(out, 61);      // major = Java 17
        writeU2(out, count);   // constant_pool_count
        out.write(cp.toByteArray());

        writeU2(out, 0x0601);  // ACC_PUBLIC | ACC_INTERFACE | ACC_ABSTRACT
        writeU2(out, 2);       // this_class = #2
        writeU2(out, 4);       // super_class = #4 (java/lang/Object)
        writeU2(out, 0);       // interfaces_count
        writeU2(out, 0);       // fields_count

        writeU2(out, 1);       // methods_count
        writeU2(out, 0x0401);  // ACC_PUBLIC | ACC_ABSTRACT
        writeU2(out, 5);       // name_index = isPlatform
        writeU2(out, 6);       // descriptor_index = ()Z
        writeU2(out, 0);       // attributes_count

        writeU2(out, 0);       // class attributes_count
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ 打补丁

    /**
     * 给类文件的 interfaces 表追加一个接口引用。
     *
     * <p>需要在常量池末尾插入两条（Utf8 + Class），再把接口数 +1、追加一个 u2 索引。
     * 常量池长度可变，所以整体重建字节数组；类文件内部没有绝对偏移，中间插入是安全的。
     */
    private static byte[] patchClass(byte[] b, String ifaceName) throws IOException {
        if (b.length < 10 || readU4(b, 0) != 0xCAFEBABE) {
            throw new IOException("not a class file");
        }
        int cpCount = readU2(b, 8);
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            int tag = b[p++] & 0xFF;
            switch (tag) {
                case 1: {                       // Utf8
                    int len = readU2(b, p);
                    p += 2 + len;
                    break;
                }
                case 3: case 4:                 // Integer / Float
                    p += 4;
                    break;
                case 5: case 6:                 // Long / Double（占两个槽位）
                    p += 8;
                    i++;
                    break;
                case 7: case 8: case 16: case 19: case 20:   // Class / String / MethodType / Module / Package
                    p += 2;
                    break;
                case 15:                        // MethodHandle
                    p += 3;
                    break;
                case 9: case 10: case 11: case 12: case 17: case 18:  // ref / NameAndType / Dynamic
                    p += 4;
                    break;
                default:
                    throw new IOException("unsupported constant pool tag " + tag + " at " + (p - 1));
            }
        }
        int cpEnd = p;                          // 指向 access_flags

        int ifaceCount = readU2(b, cpEnd + 6);
        int ifaceStart = cpEnd + 8;
        int ifaceClassIndex = cpCount + 1;      // 新增的 Class 条目编号

        // 幂等：已经实现过就原样返回
        for (int i = 0; i < ifaceCount; i++) {
            if (readU2(b, ifaceStart + i * 2) == ifaceClassIndex) return b;
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length + 64 + ifaceName.length());
        out.write(b, 0, 8);                     // magic + version
        writeU2(out, cpCount + 2);              // 新 constant_pool_count
        out.write(b, 10, cpEnd - 10);           // 原常量池
        out.write(1);                           // #cpCount     Utf8
        writeUtf8(out, ifaceName);
        out.write(7);                           // #cpCount+1   Class -> Utf8
        writeU2(out, cpCount);

        out.write(b, cpEnd, 6);                 // access_flags / this_class / super_class
        writeU2(out, ifaceCount + 1);           // interfaces_count + 1
        out.write(b, ifaceStart, ifaceCount * 2);   // 原有接口
        writeU2(out, ifaceClassIndex);          // 追加的接口

        int rest = ifaceStart + ifaceCount * 2;
        out.write(b, rest, b.length - rest);    // 字段 / 方法 / 属性
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ 工具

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
