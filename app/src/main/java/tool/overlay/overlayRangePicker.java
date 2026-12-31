package tool.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.lte.androidrobot.R;

import tool.service.myAccessibilityService;

/**
 * 随机范围选取层：在屏幕上引导用户框选点击范围，或滑动一次确定滑动的起终点范围。
 * 选取完成后短暂显示范围（即 random 产生的取值范围），再把屏幕坐标回调给悬浮窗生成指令。
 */
public class overlayRangePicker {
    // 点击范围回调：x、y 为范围左上角，width、height 为范围宽高
    public interface clickCallback {
        void onPicked(float x, float y, float width, float height);
    }

    // 滑动范围回调：起终点与各自允许的随机半径
    public interface slideCallback {
        void onPicked(float startX, float startY, float endX, float endY, float radius);
    }

    // 用户取消选取或选取层显示失败时回调
    public interface cancelCallback {
        void onCancelled();
    }

    private static overlayRangePicker current;

    private final WindowManager windowManager;
    private final pickerView view;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // 引导用户框选点击范围
    public static void pickClick(myAccessibilityService service, clickCallback callback, cancelCallback cancel) {
        show(service, true, callback, null, cancel);
    }

    // 引导用户滑动一次确定滑动的起终点范围
    public static void pickSlide(myAccessibilityService service, slideCallback callback, cancelCallback cancel) {
        show(service, false, null, callback, cancel);
    }

    // 关闭正在显示的选取层
    public static void hide() {
        if (current != null) {
            current.dismiss();
            current = null;
        }
    }

    // 选取层是否正在显示
    public static boolean isShowing() {
        return current != null;
    }

    // 创建并显示选取层，权限不足或创建失败时回调取消
    private static void show(myAccessibilityService service, boolean clickMode,
                             clickCallback click, slideCallback slide, cancelCallback cancel) {
        hide();
        if (service == null) {
            if (cancel != null) {
                cancel.onCancelled();
            }
            return;
        }
        try {
            current = new overlayRangePicker(service, clickMode, click, slide, cancel);
        } catch (Exception e) {
            Log.d("AE", "范围选取层显示失败: " + e);
            current = null;
            if (cancel != null) {
                cancel.onCancelled();
            }
        }
    }

    // 创建全屏选取层窗口并挂到窗口管理器
    private overlayRangePicker(myAccessibilityService service, boolean clickMode,
                               clickCallback click, slideCallback slide, cancelCallback cancel) {
        windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        view = new pickerView(service, clickMode, click, slide, cancel);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        params.gravity = Gravity.TOP | Gravity.START;
        windowManager.addView(view, params);
    }

    // 移除选取层并清掉延迟任务
    private void dismiss() {
        handler.removeCallbacksAndMessages(null);
        try {
            windowManager.removeView(view);
        } catch (Exception e) {
            Log.d("AE", "范围选取层移除失败: " + e);
        }
    }

    // 自定义选取视图：绘制提示、取消按钮与随机范围
    private class pickerView extends View {
        private final boolean clickMode;
        private final clickCallback clickCallback;
        private final slideCallback slideCallback;
        private final cancelCallback cancelCallback;

        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cancelRect = new RectF();
        private final float density;
        // 滑动起终点各自允许的随机半径（像素）
        private final float radius;

        private float downX, downY;
        private float lastX, lastY;
        private float offsetX, offsetY;
        private boolean dragging;
        private boolean finished;
        private boolean cancelled;

        // 初始化画笔与取值，radius 为滑动起终点的随机半径
        pickerView(Context context, boolean clickMode,
                   clickCallback click, slideCallback slide, cancelCallback cancel) {
            super(context);
            this.clickMode = clickMode;
            this.clickCallback = click;
            this.slideCallback = slide;
            this.cancelCallback = cancel;
            density = context.getResources().getDisplayMetrics().density;
            radius = 30 * density;
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(2 * density);
            borderPaint.setColor(0xFF4FC3F7);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(0x334FC3F7);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextSize(12 * density);
            hintPaint.setColor(0xFFFFFFFF);
            hintPaint.setTextSize(13 * density);
            barPaint.setColor(0xCC000000);
        }

        // 绘制提示条、取消按钮与当前选中的范围
        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = density;
            // 顶部提示条：说明当前该做什么
            String hint = getContext().getString(clickMode
                    ? R.string.overlay_pick_click_hint : R.string.overlay_pick_slide_hint);
            float hintWidth = hintPaint.measureText(hint);
            canvas.drawRoundRect(16 * d, 16 * d, 40 * d + hintWidth, 52 * d,
                    8 * d, 8 * d, barPaint);
            canvas.drawText(hint, 28 * d, 40 * d, hintPaint);
            // 右上角取消按钮
            String cancelText = getContext().getString(R.string.overlay_pick_cancel);
            float cancelWidth = textPaint.measureText(cancelText);
            cancelRect.set(getWidth() - cancelWidth - 40 * d, 16 * d,
                    getWidth() - 16 * d, 52 * d);
            canvas.drawRoundRect(cancelRect, 8 * d, 8 * d, barPaint);
            canvas.drawText(cancelText, cancelRect.left + 12 * d, 40 * d, textPaint);
            if (dragging || finished) {
                if (clickMode) {
                    drawClickRange(canvas, d);
                } else {
                    drawSlideRange(canvas, d);
                }
            }
        }

        // 点击范围：矩形框 + 两个方向的 random 取值
        private void drawClickRange(Canvas canvas, float d) {
            float l = Math.min(downX, lastX);
            float r = Math.max(downX, lastX);
            float t = Math.min(downY, lastY);
            float b = Math.max(downY, lastY);
            canvas.drawRect(l, t, r, b, fillPaint);
            canvas.drawRect(l, t, r, b, borderPaint);
            if (finished) {
                String info = "random(" + Math.round(l) + ", " + Math.round(r - l) + "), "
                        + "random(" + Math.round(t) + ", " + Math.round(b - t) + ")";
                canvas.drawText(info, 16 * d, getHeight() - 40 * d, textPaint);
            }
        }

        // 滑动范围：起点、终点各一个范围框并连线
        private void drawSlideRange(Canvas canvas, float d) {
            canvas.drawRect(downX - radius, downY - radius, downX + radius, downY + radius, fillPaint);
            canvas.drawRect(downX - radius, downY - radius, downX + radius, downY + radius, borderPaint);
            canvas.drawRect(lastX - radius, lastY - radius, lastX + radius, lastY + radius, fillPaint);
            canvas.drawRect(lastX - radius, lastY - radius, lastX + radius, lastY + radius, borderPaint);
            canvas.drawLine(downX, downY, lastX, lastY, borderPaint);
            canvas.drawCircle(downX, downY, 4 * d, borderPaint);
            if (finished) {
                String info = getContext().getString(R.string.overlay_pick_slide_info,
                        Math.round(radius));
                canvas.drawText(info, 16 * d, getHeight() - 40 * d, textPaint);
            }
        }

        // 处理框选与滑动手势，取消按钮优先响应
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (finished || cancelled) {
                return true;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // 记录视图在屏幕中的偏移，回调时换算回屏幕坐标
                    offsetX = event.getRawX() - event.getX();
                    offsetY = event.getRawY() - event.getY();
                    downX = event.getX();
                    downY = event.getY();
                    lastX = downX;
                    lastY = downY;
                    if (cancelRect.contains(downX, downY)) {
                        cancelled = true;
                        dismissAnd(() -> {
                            if (cancelCallback != null) {
                                cancelCallback.onCancelled();
                            }
                        });
                        return true;
                    }
                    dragging = true;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging) {
                        lastX = event.getX();
                        lastY = event.getY();
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragging) {
                        return true;
                    }
                    dragging = false;
                    lastX = event.getX();
                    lastY = event.getY();
                    if (clickMode) {
                        finishClickPick();
                    } else {
                        finishSlidePick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        // 框选完成：范围过小视为精确点选，否则生成随机范围
        private void finishClickPick() {
            float d = density;
            float l = Math.min(downX, lastX);
            float r = Math.max(downX, lastX);
            float t = Math.min(downY, lastY);
            float b = Math.max(downY, lastY);
            if (r - l < 4 * d && b - t < 4 * d) {
                l = r = downX;
                t = b = downY;
            }
            finished = true;
            invalidate();
            final float screenX = l + offsetX;
            final float screenY = t + offsetY;
            final float width = r - l;
            final float height = b - t;
            dismissAnd(() -> {
                if (clickCallback != null) {
                    clickCallback.onPicked(screenX, screenY, width, height);
                }
            });
        }

        // 滑动完成：滑动距离过短按取消处理
        private void finishSlidePick() {
            float d = density;
            float dx = lastX - downX;
            float dy = lastY - downY;
            if (Math.hypot(dx, dy) < 8 * d) {
                cancelled = true;
                dismissAnd(() -> {
                    if (cancelCallback != null) {
                        cancelCallback.onCancelled();
                    }
                });
                return;
            }
            finished = true;
            invalidate();
            final float startX = downX + offsetX;
            final float startY = downY + offsetY;
            final float endX = lastX + offsetX;
            final float endY = lastY + offsetY;
            dismissAnd(() -> {
                if (slideCallback != null) {
                    slideCallback.onPicked(startX, startY, endX, endY, radius);
                }
            });
        }

        // 停留片刻展示最终范围，再移除选取层并回调
        private void dismissAnd(Runnable action) {
            handler.postDelayed(() -> {
                overlayRangePicker.this.dismiss();
                current = null;
                action.run();
            }, 700);
        }
    }
}
