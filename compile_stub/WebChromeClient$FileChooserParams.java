package android.webkit;

/** 编译期桩：字节码里内部类名就是 android/webkit/WebChromeClient$FileChooserParams。
 *  Java 源码允许类名含 $，直接写成顶层类即可，不必替换整个 WebChromeClient。
 *  只进编译 classpath，绝不打进 dex；真机运行时由 framework 提供同名类。 */
public abstract class WebChromeClient$FileChooserParams {
    public static final int MODE_OPEN = 0;
    public static final int MODE_OPEN_MULTIPLE = 1;
    public static final int MODE_OPEN_FOLDER = 2;
    public static final int MODE_SAVE = 3;
    public int getMode() { return MODE_OPEN; }
    public String[] getAcceptTypes() { return new String[0]; }
    public boolean isCaptureEnabled() { return false; }
    public CharSequence getTitle() { return null; }
    public String getFilenameHint() { return null; }
}
