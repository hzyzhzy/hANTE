import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

/**
 * 模拟方速 DoorSidePredictorMtr3.eyeCandyMethod() 的探测动作，验证补丁是否生效。
 * 用法：java VerifyFangsuProbe.java <jar>
 */
public final class VerifyFangsuProbe {

    private static final String SUFFIX = "cn.zbx1425.mtrsteamloco.block.BlockEyeCandy$BlockEntityEyeCandy";

    public static void main(String[] args) throws Exception {
        URL url = Path.of(args[0]).toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{url}, VerifyFangsuProbe.class.getClassLoader())) {
            String[] prefixes = {"", "fabric.", "forge."};
            for (String prefix : prefixes) {
                String name = prefix + SUFFIX;
                try {
                    Class<?> c = Class.forName(name, false, loader);
                    Method m = c.getMethod("isPlatform");
                    System.out.println("  [" + (prefix.isEmpty() ? "<bare>" : prefix) + "] FOUND  -> "
                            + m + "  declaring=" + m.getDeclaringClass().getName());
                } catch (ClassNotFoundException e) {
                    System.out.println("  [" + (prefix.isEmpty() ? "<bare>" : prefix) + "] CNFE (fangsu 会跳过，正常)");
                } catch (Throwable t) {
                    System.out.println("  [" + (prefix.isEmpty() ? "<bare>" : prefix) + "] ERROR -> " + t);
                }
            }
        }
    }
}
