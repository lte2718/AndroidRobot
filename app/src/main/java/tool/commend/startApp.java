package tool.commend;

public class startApp extends commend {
    String packageName;
    // 以应用包名构造打开应用行为
    public startApp(String packageName){
        this.packageName = packageName;
    }
    // 获取要打开的应用包名
    public String getPackageName() {
        return packageName;
    }
}
