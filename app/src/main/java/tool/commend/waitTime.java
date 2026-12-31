package tool.commend;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class waitTime extends commend{
    long time;
    // 随机范围：大于 0 时，每次执行在 [时长, 时长+范围) 内取值
    private final long timeOffset;
    private CountDownLatch currentWaitLatch;
// 固定时长的等待
public waitTime(long time){
    this(time, 0);
}
// 带随机范围的等待：时长每次执行在 [时长, 时长+范围) 内取值
public waitTime(long time, long timeOffset){
    this.time=time;
    this.timeOffset=timeOffset;
}
    // 获取等待时长
    public long getTime() {
        return time;
    }
    // 获取时长的随机范围
    public long getTimeOffset() {
        return timeOffset;
    }
    // 求本次执行使用的等待时长；带随机范围时重新取值
    public waitTime resolve() {
        if (timeOffset <= 0) {
            return this;
        }
        return new waitTime(random.nextLong(time, timeOffset));
    }
    // 阻塞等待本次时长；等待被提前打断时返回 false
    public boolean toWait() {
        if (time <= 0) return true;
        currentWaitLatch = new CountDownLatch(1);
        try {
            return currentWaitLatch.await(random.nextLong(time, random.OFFSET), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            return false;
        } finally {
            currentWaitLatch = null;
        }
    }

    // 外部停止按钮调用这个方法，就能瞬间打断当前的等待
    public void breakWait() {
        if (currentWaitLatch != null) {
            currentWaitLatch.countDown(); // 立即放行
        }
    }
}
