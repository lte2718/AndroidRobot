package tool.service;

import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import tool.commend.back;
import tool.commend.click;
import tool.commend.commend;
import tool.commend.home;
import tool.commend.recents;
import tool.commend.slide;
import tool.commend.startApp;
import tool.commend.waitTime;

/**
 * 用户行为录制器：将每一步操作按 tool.commend 中的命令类保存到列表中
 */
public class recorder {
    // 相邻两次操作间隔达到该毫秒数时自动补一条等待，避免连续操作的细碎间隔产生大量短等待
    private static final long MIN_AUTO_WAIT_MS = 300;
    private static final recorder instance = new recorder();
    private final List<commend> steps = new ArrayList<>();
    private boolean recording = false;
    // 上一个动作发生的时间（uptimeMillis），0 表示本次录制还没有动作
    private long lastStepAt;

    // 全局共享的录制器，主界面与悬浮窗共用同一份录制数据
    public static recorder getInstance() {
        return instance;
    }

    // 开始录制，清空上一次的记录
    public void start(){
        steps.clear();
        lastStepAt = 0;
        recording = true;
    }
    // 停止录制
    public void stop(){
        recording = false;
    }
    // 是否正在录制
    public boolean isRecording(){
        return recording;
    }

    // 保存一条命令，仅在录制中写入；非等待动作前会自动补上与上一步之间的等待时间
    public void add(commend step){
        if (!recording || step == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (step instanceof waitTime) {
            // 手动指定的等待直接记录，并把它结束的时刻作为后续间隔的起点，避免重复计算
            steps.add(step);
            lastStepAt = now + ((waitTime) step).getTime();
            return;
        }
        // 首个动作前不插等待（录制准备/自动锁屏时间不计入脚本）
        if (lastStepAt > 0) {
            long gap = now - lastStepAt;
            if (gap >= MIN_AUTO_WAIT_MS) {
                steps.add(new waitTime(gap));
            }
        }
        steps.add(step);
        lastStepAt = now;
    }

    // 记录一次点击
    public void Click(float x, float y){
        add(new click(x, y));
    }
    // 记录一次滑动（屏幕尺寸在回放时自动获取）
    public void Slide(float startX, float startY, float endX, float endY){
        add(new slide(startX, startY, endX, endY));
    }
    // 记录一次等待
    public void Wait(long time){
        add(new waitTime(time));
    }
    // 记录打开应用
    public void StartApp(String packageName){
        add(new startApp(packageName));
    }
    // 记录返回键
    public void Back(){
        add(new back());
    }
    // 记录桌面键
    public void Home(){
        add(new home());
    }
    // 记录最近任务键
    public void Recents(){
        add(new recents());
    }

    // 获取已录制的步骤（只读，避免外部直接改动）
    public List<commend> getSteps(){
        return Collections.unmodifiableList(steps);
    }
    // 已录制的步骤数
    public int size(){
        return steps.size();
    }
    // 撤销最后一步
    public commend removeLast(){
        if (steps.isEmpty()) {
            return null;
        }
        commend removed = steps.remove(steps.size() - 1);
        if (steps.isEmpty()) {
            lastStepAt = 0;
        }
        return removed;
    }
    // 清空记录
    public void clear(){
        steps.clear();
        lastStepAt = 0;
    }
}
