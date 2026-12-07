# WWK Browser（万维局浏览器）

基于 Android System WebView 的自制浏览器，持续开发中。

- 包名：`com.wanweiju.browser`
- 版本：0.145（versionCode 145）
- 源码：214 个 Java 文件 + AndroidManifest / strings，内置词库与教程资源
- 构建：`python3 build.py`，不依赖 Gradle / Android Studio，纯 Linux 环境即可产出可安装 APK
- 签名：构建机本地固定证书，V1 + V2 + V3 全开，覆盖安装不报签名冲突；私钥不进入任何交付物

## 主要功能

- 网页浏览：多标签、自研下载引擎、断点续传、前台下载横幅与通知
- 文件与媒体：文件管理、文本编辑、ZIP 解压、图片查看、音乐 / 视频播放
- 代码与脚本：代码搜索 / 语法检查、运行 Python、GitHub 爬虫、HTML 教程与运行时
- 翻译：网页自动翻译、ECDICT 词典词库、翻译白名单
- 工具：二维码扫描、电子书导出、图库 / 博物馆、Pro / Plus 设置
- 安全与隐私：网址黑名单、站点权限、无障碍服务
- 内置资源：电话守卫源码包（可从菜单取出 / 转发）

## 目录结构

```
app/java/com/wanweiju/browser/   全部 Java 源码
app/assets/                      词库、HTML 教程、内置资源与源码包
app/res/                         图标与字符串资源
app/AndroidManifest.xml          组件与权限声明
bench/                           JVM / Node 自检测试
build.py                         手工构建脚本
tools/make_icon.py               图标生成
```

## 说明

- 本仓库以源码为主；`万维局浏览器_源码_全量.txt` 与分卷 TXT 是同一批源码的纯文本导出，供不便解析目录的工具使用。
- 沙箱环境无真机，UI 交互需在真实设备复核；构建需在运行环境本地准备签名材料。
