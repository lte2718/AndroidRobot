package tool.commend;

import java.util.Random;

/**
 * 随机数生成器：以“底数 + 偏移量范围内的随机值”生成轻微抖动，
 * 按调用方的参数类型返回 int、long、float，供点击、滑动、等待等行为使用。
 */
public class random {
    // 点击坐标、手势时间等使用的默认偏移量范围
    public static final int OFFSET = 40;

    private static final Random RANDOM = new Random();

    // 底数 + [0, offset) 的整数
    public static int nextInt(int base, int offset) {
        if (offset <= 0) {
            return base;
        }
        return base + RANDOM.nextInt(offset);
    }

    // 底数 + [0, offset) 的长整数
    public static long nextLong(long base, long offset) {
        if (offset <= 0) {
            return base;
        }
        return base + (long) (RANDOM.nextDouble() * offset);
    }

    // 底数 + [0, offset) 的浮点数
    public static float nextFloat(float base, float offset) {
        if (offset <= 0f) {
            return base;
        }
        return base + RANDOM.nextFloat() * offset;
    }
}
