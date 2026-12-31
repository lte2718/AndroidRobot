package tool.commend;

import android.graphics.Path;

public class slide extends commend{
    float startX,startY,endX,endY;
    // 路径在执行时按当时获取的屏幕尺寸生成，构造阶段还没有屏幕宽高
    Path path;
    // 随机范围：大于 0 时，每次执行在 [坐标, 坐标+范围) 内取值
    private final float startXOffset,startYOffset,endXOffset,endYOffset;
    // 精确滑动：不带随机范围
    public slide(float startX, float startY, float endX, float endY){
        this(startX, startY, endX, endY, 0f, 0f, 0f, 0f);
    }
    // 带随机范围的滑动：起终点每次执行在 [坐标, 坐标+范围) 内取值
    public slide(float startX, float startY, float endX, float endY,
                 float startXOffset, float startYOffset, float endXOffset, float endYOffset){
        this.endX=endX;
        this.endY=endY;
        this.startY=startY;
        this.startX=startX;
        this.startXOffset=startXOffset;
        this.startYOffset=startYOffset;
        this.endXOffset=endXOffset;
        this.endYOffset=endYOffset;
    }
    // 获取起点 x 坐标
    public float getStartX(){
        return startX;
    }
    // 获取起点 y 坐标
    public float getStartY(){
        return startY;
    }
    // 获取终点 x 坐标
    public float getEndX(){
        return endX;
    }
    // 获取终点 y 坐标
    public float getEndY(){
        return endY;
    }
    // 获取起点 x 的随机范围
    public float getStartXOffset(){
        return startXOffset;
    }
    // 获取起点 y 的随机范围
    public float getStartYOffset(){
        return startYOffset;
    }
    // 获取终点 x 的随机范围
    public float getEndXOffset(){
        return endXOffset;
    }
    // 获取终点 y 的随机范围
    public float getEndYOffset(){
        return endYOffset;
    }
    // 获取滑动路径，尚未求值（未执行）时为 null
    public Path getPath(){
        return path;
    }
    // 求本次执行使用的起终点并生成路径；坐标超出屏幕时收拢到屏幕内
    public slide resolve(int screenWidth, int screenHeight){
        float x1 = clamp(random.nextFloat(startX, startXOffset), screenWidth);
        float y1 = clamp(random.nextFloat(startY, startYOffset), screenHeight);
        float x2 = clamp(random.nextFloat(endX, endXOffset), screenWidth);
        float y2 = clamp(random.nextFloat(endY, endYOffset), screenHeight);
        slide s = new slide(x1, y1, x2, y2);
        s.path = tool.service.myAccessibilityService.createRandomSwipePath(
                x1, y1, x2, y2, new int[]{screenWidth, screenHeight});
        return s;
    }
    // 坐标限制在 [0, 屏幕边长-1] 内，避免滑出屏幕
    private static float clamp(float value, int max){
        return Math.max(0f, Math.min(value, max - 1));
    }
}
