WWK 内核性能基准（可复现）
==========================

环境：任意 JDK 8+（有 javac 时最省事）
  cd bench
  javac -encoding UTF-8 *.java
  java -Dfile.encoding=UTF-8 -cp . Bench 200 5     # 原版 vs 优化版：构造 + 逐帧渲染
  java -Dfile.encoding=UTF-8 -cp . Warm            # 连续 4 次构造，看 JIT 预热后的稳态
  java -Dfile.encoding=UTF-8 -cp . Profile 200     # 分段计时，定位构造瓶颈

没有 javac 时，用项目自带的 ecj（或任意 Java 编译器）：
  java -jar ecj.jar -source 1.8 -target 1.8 -encoding UTF-8 -d out *.java
  java -Dfile.encoding=UTF-8 -cp out Bench 200 5

文件说明：
  OrigKernel.java  用户提供的 TXT 里提取的 Java 本体（原版，用于对照）
  OptKernel.java   app/java/com/wanweiju/browser/WwkBrowserKernel.java 去掉 package 的等价副本
  Bench.java       同一份大页面同时喂两版，输出构造耗时与每帧耗时
  Warm.java        连续构造 4 次，区分「首次类加载」与「稳态」
  Profile.java     分段计时（tokenize / buildDom / 节点表 / CSS / cps）

参数：Bench <div块数> <帧数>，例如 Bench 200 5 = 40KB HTML / 4248 DOM 节点 / 5 帧。

0.11 新增：
  OwnSearchTest.java   自研引擎验证：官网卡 6 组用例 + 站内 HTML 抽取 + URL 去重
                      需要 classpath 里能找到编译好的 com.wanweiju.browser.OwnSearch
                      （先按 build.py 编译一次，再 javac -cp 编译产物 OwnSearchTest.java）
  WwkScript.java       自研 JS 子集引擎（去 package 副本，引用 OptKernel）
  WwkScriptTest.java   WWK 内核执行脚本后的 DOM 改写自检
                      javac -encoding UTF-8 *.java && java -cp . WwkScriptTest

0.12 新增：
  Test12.java  42 项综合验证：自研 DNS（DoH 抽 IP / SAN 精确·通配·越级拒绝）、
              38 内容站 + 128 网址大全、别名/联想/6 组官网卡、广告域与同站强段、
              正常配图放行、赞助结果过滤、隐藏脚本不删节点、轮转取样四类覆盖
              编译：javac -encoding UTF-8 -cp "<build 产物 classes>:<android.jar>" Test12.java
              运行：java -cp ".:<classes>:<android.jar>" Test12

0.13 新增：
  Test13.java  29 项：DNS 搜索域净化（截图 m.sogou.com.web）、误伤边界、
              自写 HTTP/1.1（内嵌 ServerSocket 测 chunked / Host 头 / Cookie）、
              开放 URL 清单解析、覆盖边界口径
              运行：java -cp ".:<classes>:<android.jar>" Test13

0.14 新增：
  Test14.java  46 项：截图 intent:// 逐字解析 / #Intent 形式 / 三重编码 / DNS 净化组合、
              WvErrors 16 条错误码逐条对齐、95 站 / 248 网址 / 140 官网 / 16 第三方源、
              分区判定、抽取式答案卡（含「不生成新词」校验）、二级发现过滤
              运行：java -cp ".:<classes>:<android.jar>" Test14

0.15 新增：
  Test15.java  36 项：维基 API URL 构造与编码、自写 JSON 对象扫描（extract 含大括号/引号）、
              Unicode 转义解码、缺 fullurl 自己拼词条 URL、DNS 搜索域净化、空/坏 JSON 兜底、
              与内容站表/网址大全/官网表/分区判定的衔接、0.14 错误码与 intent 回归
              运行：java -cp ".:<classes>:<android.jar>" Test15

0.16 新增：
  Test16.java  43 项：中文/英文长句核心词提取、甲骨文垃圾逐条过滤、维基 4 端点 URL、
              REST summary 解析与错误页识别、HTML 兜底抽词条、失败卡数据、前几版回归
              运行：java -cp ".:<classes>:<android.jar>" Test16

0.17 新增：
  Test17.java  51 项：快导航源码断言、SearchCache TTL/隔离/清空、无维基调用与无汇总字段、
              甲骨文加固防线、137 站 / 349 网址 / 165 官网 / 24 源数量与去重、前几版回归
  Wikipedia.java 已从 App 编译目录移到 bench/（App 不再单独查维基），历史测试编译需带上它：
              ecj -cp <classes>:<android.jar> -d out TestXX.java bench/Wikipedia.java

0.18 新增：
  Test18.java  81 项：全屏回调与系统栏、HLS 选档/按面积比较/坏 master、master 预筛与缓存、
              GPU hook 脚本逐项、纯净站点与 API/SSE 识别、结果上限与反甲骨文回归
  历史测试编译需带 bench/Wikipedia.java：ecj -cp <classes>:<android.jar> -d out TestXX.java bench/Wikipedia.java

0.19 新增：
  Test19.java  71 项：默认源表国内可达性、海外组隔离、跳过抓站整套删除、强制配置迁移、
              疑问加权、错误页替代入口、置顶作品保留、前几版回归
  历史测试编译需带 bench/Wikipedia.java：ecj -cp <classes>:<android.jar> -d out TestXX.java bench/Wikipedia.java

0.20 新增：
  Test20.java  65 项：分级早停、LATE 迟到回填、SourceProbe 智能海外源、HTML 版交付物自检
  万维局浏览器.html 为独立单文件交付物，不进 ZIP 也可用；ZIP 里也附了一份方便归档
  HTML 纯逻辑可用 Node 单跑：抽取 <script> 里纯函数段 + vm sandbox（需注入 URL/URLSearchParams）

0.21 新增：
  Test21.java          75 项：172 源、长尾轮转与后台、型号核心词、少误杀、按站点浏览、HTML 同步
  _t21/html_logic_test.js   35 项：Node 直接跑 HTML 版纯检索逻辑
  用法：node _t21/html_logic_test.js

0.22 新增：
  Test22.java          63 项：科普综合（排除音乐/原文摘录/不改写）、22 版更新日志带时间、
                       图标资源（5 档 PNG + adaptive）、HTML 同步
  tools/make_icon.py   可复现地重画图标；源码包已包含 app/res/，重编不会变回默认拼图

0.23 新增：
  Test23.java            47 项：UrlFix 截断体检、真实 .co 不误伤、三选一不静默改写、
                         0.23 日志与全套回归
  _t23/html_urlfix_test.js  16 项：Node 单跑 HTML 版 fixUrl
  历史测试里写死的版本号断言已改成跟随 Changelog.CURRENT，以后升版不用再改测试

0.24 新增：
  Test24.java          81 项：网页版移除、仅自研内核（dex 无 SystemBrowserView / new WebView）、
                       WWK 再优化真实提速基准（40/120/200KB）、四类站点画像、分段计时、
                       保存视频、半全屏 removeView、版本日志与全套回归
  Probe.java           可复现的提速基准：javac 后 java -cp ... Probe
  removed_html_features.txt  旧 HTML 的「已移除特性核对清单」（不是网页版、不交付）
  说明：网页版已按用户要求删除，源码包内不含任何 .html 交付物、不含 HTML 版 Node 单测

0.25 新增：
  Test25.java          63 项：单内核（ids 仅 1 项）、WebGL/WebGPU 整段移除、
                       Windy 永不白屏（SiteGuard 兜底帧 + 三阶段出帧）、
                       三类媒体保存抽取与分类、WWK 再优化真实基准与全套回归
  SiteGuard.java / MediaSaver.java / FastRender.firstPaint 等随 app/java 一起提供
  历史测试里写死的 GPU 断言已改为「按 0.25 要求已移除」，版本号断言改为跟随 Changelog.CURRENT

0.26 新增：
  Test26.java          62 项：B站不再 TXT 方括号（默认原生 View / TXT 仅调试懒生成）、
                       撤销 WebRender 双通道与 forceWwk、全工程无 new WebView、
                       JVM 真跑 WwkViewRenderer.plan（链接 / CSS / JS DOM 改写 / SPA 卡）、
                       DNS 700ms 快路径、frame 热点移出、JS 预热、Plan 缓存
  ProbePlan.java / ProbeSpeed.java  可复现的 Plan 构建与速度基准
  历史测试里绑死 0.24/0.25 实现细节的断言已改为跟随 0.26 语义

0.27 新增：
  Test27.java          73 项：自研 DNS 默认主路径（DoH 优先 / singleflight / 过期续用 /
                       上游测速 / IP 优选真跑 / 启动预热 / 设置开关）、
                       B站卡片流（SpaCards 真跑 4 张含 __INITIAL_STATE__）、
                       flex/grid/渐变/阴影、递归 VNode 树（修 0.26 只画顶层）、
                       图片 4 线程 + LRU + inSampleSize、WarmConn 预连接与同域预取、
                       稳态 2ms / 600节点 9ms 基准
  Probe27.java         B站样本卡片抽取与渲染 Plan 的可复现探针
  新增类：SpaCards.java / WarmConn.java / Prefetch.java

0.28 新增：
  Test28.java          60 项：默认系统 WebView 承接（SafeWebView / Prefs v028 迁移）、
                       首屏大段文本与「补齐完整帧」删除、4s watchdog / 异常 / 全局崩溃
                       自动切回、只切一次、安全模式直连不拦不注入、自研全套仍保留可切
  新增类：SafeWebView.java（系统承接层）/ Fallback.java（自动切回）
  历史测试中「唯一自研内核 / 无 WebView」断言按用户本轮改需求改为 0.28 语义

0.29 新增：
  Test29.java          69 项：8623 词库 / 领域 116 / 短语 187 真跑、上下文多义
                       （GitHub issue=议题 vs 通用=问题）、整句连贯 7 组、
                       代码/URL/CamelCase 原样、注入脚本默认关与可逆、
                       自定义整句服务 {q}/{to}/{ctx}、版本与回归
  新增类：Lexicon.java（分块数据 + 用户词库导入）/ Translator.java（整句引擎）/
          WebTranslate.java（注入脚本）/ TranslateBridge.java（JS 桥）
  编译 stub：stub/android/webkit/JavascriptInterface.java

0.30 新增：
  Test30.java          68 项：晚高峰时段/跨零点/RTT 拥塞识别、参数自适应真跑、
                       后台让路、0.28 兜底回归修复、冷启动后台化、预热与慢启动抢切、
                       设置/菜单/网络状态页、1074 项回归、模拟速度基准
  ColdBench.java       独立冷进程基准：同步 vs 后台线程的主线程耗时（sync / async 两个参数）
  新增类：Peak.java（晚高峰自适应）

0.31 新增：
  Test31.java          63 项：16 款应用真跑（normalize / forQuery / forUrl / pure）、
                       品牌词 Query.core、官网表 169 条、夸克 9 域名白名单与
                       intent 解包真跑、SiteProfile 纯净、RenderHealth 四类失败与
                       Kernel/ViewerActivity 接线、版本与回归
  新增类：AppHub.java（16 款应用 + 夸克专项）/ RenderHealth.java（渲染健康）

0.32 新增：
  Test32.java          71 项：LangDetect 英文/中文/SPA/日文真跑、Translator.isProtected
                       名字/凭据/文件名/sha 真跑、三句连贯译文真跑、WebTranslate 两层过滤、
                       GitHub 头像拦截与内容放行真跑、右上角胶囊接线、21 组回归
  新增类：LangDetect.java（英文页判定 + 一次性探测）/ GitHub.java（轻加载）

0.33 新增：
  Test33.java          63 项：Locale.setDefault 模拟 zh-CN / en-US / ja-JP / de-DE 真跑
                       Accept-Language、双语表、Net 两处请求头检查、Chromium/Edge UA、
                       国内外站判定、11 款浏览器候选、面板接线、22 组回归
  新增类：LocaleKit.java（系统语言 / Accept-Language / 关键 UI 双语）
          Foreign.java（Chromium·Edge UA / 国外站判定 / 已安装外部浏览器）

0.34 新增：
  Test34.java          63 项：Chrome·Google / Edge·Bing 两组模板与 groupOf、AUTO 五个条件
                       （含 Locale.setDefault 英文系统 / 型号 / 国外站点词 / 当前页 / 探测）、
                       三态、SourceProbe 两组可达性与旧 11 源语义、结果页/面板接线、23 组回归
  新增类：ForeignSearch.java（两组源 + 国外场景判定 + displayName）
  改动：SourceProbe.java 增加两组 HEAD 可达性探测（total() 仍为 11）

0.35 新增：
  Test35.java          58 项：GitHub 登录页 6 句逐句真跑、中→英 7 句真跑、标点互认、
                       两方向保护、严格模式、autoProbe 默认关、手动入口接线、
                       OpenTranslate 模板/JSON/词库导入真跑、24 组回归
  新增类：Bilingual.java（双向 UI 短句表 + 中文词表）、OpenTranslate.java（GitHub 开源源）
  Probe35.java / Dbg.java：开发期真跑探针

0.36 新增：
  Test36.java          60 项：8 个公共端点表、三家 JSON 解析真跑、探测缓存/排序/开关、
                       53662 条 ECDICT 逐行校验、build.py -A、Bridge 补漏与未覆盖统计真跑、25 组回归
  新增类：EngineHub.java（全网搜到的公共翻译引擎池）、Ecdict.java（assets 词库加载）
  Net.java 补 fetchText / postJson；build.py 加 -A assets；assets/ecdict_zh.txt（ECDICT MIT 裁剪）

0.37 新增：
  Test37.java          51 项：持续翻译 / LazyMedia / LazyResults 分页 / 即时导航 7 处守卫 /
                       WarmConnect 边界 / 网页数量只增不减 / 26 组回归
  新增类：LazyMedia.java（网页内屏外 img/iframe 滑到才加载）、LazyResults.java（结果页分批）、
          WarmConnect.java（Windy/GitHub 关键子域预解析）
  patch37.py / fix37.py：本次 MainActivity 接线与作用域修正脚本，便于复现

0.38 新增：
  Test38.java          40 项：CONNECTION_ABORTED 与 DNS 失败判定真跑、切断 forceProxyHosts 误标、
                       重试预算、导航时序 simulate 对比、删 stop 后 0.37 不回归、27 组回归
  新增类：NavAbort.java（中止识别 / DNS 误标拦截 / 带预算的一次直接重试）
  WvErrors.java 加 aborted 专项文案；MainActivity 删掉 loadUrl 前的 bv.stop()
  patch38.py：本次 MainActivity 修复脚本，便于复现

0.39 新增：
  Test39.java          43 项：交互站判定 / stalled 边界 / LazyMedia 重写 / Guard once / Media 瘦身 /
                       wasBare 快照 / 主文档不代发 / 28 组回归
  新增类：Interactive.java（25 个 SPA 站点 + 进度看门狗策略）
  重写：LazyMedia.java（删 getBoundingClientRect、只处理 addedNodes、交互站空脚本）
  Guard.java 加 strongHideOnce()；Media.java 去掉 for(var k in window)
  patch39.py / version39.py：本次接线与版本脚本

0.40 新增：
  Test40.java          55 项：同步桥不联网真跑、WebTranslate queueMiss/__wwjApply、AsyncTranslate
                       encode/decode/call、Accordion 判定、DevMode 8 连点与警告、29 组回归
  新增类：Accordion.java（设置手风琴）、DevMode.java（连点计数 / 警告 / 20 项工具）、
          AsyncTranslate.java（后台补翻，0.40 接线完成）
  重写：WebTranslate.java（离线立即插入 + 未覆盖入队 + 回灌）、TranslateBridge.java（同步只跑离线）
  patch40.py / version40.py：本次接线与版本脚本

0.41 新增：
  Test41.java          39 项：ECDICT 清洗真跑、六张截图 30 句逐句标准译文、词典 dump 闸门、
                       站点类型 / pick / 术语表、默认 replace、开发者面板不再重复确认、30 组回归
  新增类：TranslateQuality.java（cleanMeaning / cleanDictText / isDictDump / accept / jsGuard）、
          DomainTerms.java（站点类型判定 / 49 条标准整句 / 80+ 技术术语 / 多义项挑选）
  改动：Bilingual.java（中文页不翻 / 术语优先 / 人工表放行 / 闸门）、Ecdict.java（加载时清洗）、
        Translator.java、WebTranslate.java、AsyncTranslate.java、Prefs.java（默认替换 + 迁移）、
        DevMode.java（panelNote / shortWarning）、MainActivity.java（开发者面板）
  patch41.py / version41.py：本次接线与版本脚本

0.42 新增：
  Test42.java          42 项：撤手风琴、开发者面板自定义 View 20 按钮、主文档全局禁代发、
                       启动清 DNS 缓存、Peak 全天加速真跑（白天 13 点）、看门狗 4 秒与三条复发路径、31 组回归
  改动：Prefs.java（mainProxyEnabled 默认关 / alwaysFast 默认开）、Peak.java（alwaysFast）、
        DevMode.java（panelNote 压一行 / panelTitle）、Interactive.java（STALL_MS 4000）、
        MainActivity.java（撤 Accordion.wrap、devToolsDialog 自定义 View、proxyViaOwnDns 全局短路、
        删两处 forceProxyHosts.add、onCreate 清缓存、看门狗重写、全天预热）
  patch42_libs.py / patch42_main.py / version42.py：本次接线与版本脚本

0.43 新增：
  Test43.java          39 项：405 条干净词条、76 条之前没翻标签覆盖率 100% 真跑、
                       18 句抽样逐句标准译文、议题义项 Open=待处理、词典 dump 闸门、
                       GitHub 17 子域 / 13 启动域 / 8 线程池 / 800ms 无损预热、
                       Windy 快车道第一行短路真跑、0.42~0.39 回归、32 组 1761 项
  新增类：UiCoverage.java（405 条人工校对词条 + fullReplace 全词命中才翻 + 覆盖率统计）
  改动：Bilingual.java（技术站优先术语 / statusWord / UiCoverage 接入）、
        TranslateBridge.java（会话覆盖率）、WarmConnect.java（17 子域 / 13 启动域 / 8 线程 / kickFast）、
        SiteProfile.java（isFastLane / fastLaneNote）、GitHub.java（isFormPage / 12 条表单路径）、
        Peak.java（800ms 无损预热）、DomainTerms.java（statusWord）、MainActivity.java
  patch43_libs.py / patch43_main.py / patch43b_libs.py / patch43b_main.py / version43.py

0.44 新增：
  Test44.java          36 项：按站点规则序列化/load/清除、只作用勾选域、isApk 三处判定真跑、
                       跨站口径、一次性脚本无 Observer、native 兜底、菜单与接线、0.43~0.41 回归
  新增类：PerSiteRules.java（APK/POPUP 两 flag、host 规范化、isApk、crossSite、计数）
          SiteRuleJs.java（window.open / target=_blank / 表单开新窗，一次性无常驻）
  改动：Prefs.java（perSiteRules 持久化）、MainActivity.java（下载/导航/onCreateWindow 拦截、
        菜单第 36 项与规则面板、onPageFinished 注入、网络面板状态）
  patch44_libs.py / patch44_main.py / version44.py

0.45 新增：
  Test45.java          28 项：日志去对话原文（20 类 banned 词清零）、UiCoverage 520 条、
                       44 条此前翻不出的抽样真跑全给译文、4 组分段逐字一致、
                       有一段不认识整句保留、词典 dump / 半翻 / 中文页闸门不松、
                       0.44~0.42 回归
  新增脚本：clean_quotes.py（44 版日志与 README 全部去口语引用）、
            patch45_cov.py（115 条新词条 + splitKeep 分段）、
            patch45_bi.py（translateBySegments）、version45.py
  改动：UiCoverage.java（405→520 条）、Bilingual.java（分段翻译 + 两个真 bug 修复）、
        Changelog.java / README.md（中性功能描述 + 0.45 条目）

0.46 新增：
  Test46.java          32 项：自研 DNS 默认/主池 10+独立预热池 2/失败不写负缓存、
                       GitHub 贴底轻量卡 WRAP_CONTENT+Gravity.BOTTOM 不全屏、
                       www 备选带预算、四阶段诊断、16 条抽屉导航逐字真跑、
                       术语表不挡词条、点击补翻无轮询、日志无原话回归
  新增类：GithubGuard.java（真诊断/阶段分类/www 备选/底部卡说明）
  新增脚本：patch46_dns.py（解析池与负缓存）、patch46_cov.py（548 条词条）、
            patch46_js.py（点击补翻 + SKIP 收窄）、patch46_bi.py（术语表不挡词条）、
            patch46_main.py（贴底卡/www 备选/网络面板）、version46.py
  改动：Dns.java / UiCoverage.java / Bilingual.java / WebTranslate.java /
        MainActivity.java / Changelog.java / README.md

0.47 新增：
  Test47.java          37 项：ClickSafe 安全白名单（移走 18 组误伤按钮的选择器）、
                       CSS 无 pointer-events / height:0、不删节点、Observer 只 childList/1200ms、
                       WebView 创建时不再无条件注入、dispatchTouchEvent 只在 UP/CANCEL 后 post、
                       贴底卡 setClickable(false)、真人 window.open 放行、
                       翻译点击静默期/1400ms/requestIdleCallback、网络面板点击诊断、历史回归
  新增类：ClickSafe.java（安全白名单 / hideJs / hideOnceJs / assertSafe / diagnose）
  改动：Guard.java（三个隐藏入口统一委托）、SiteRuleJs.java（真人 open 放行）、
        WebTranslate.java（点击补翻降级）、MainActivity.java（触摸/卡片/诊断）、
        Changelog.java / README.md

0.50 新增：
  Test50.java          35 项：UP 数字比较 bug / 两条直链 / 自动点 Commit changes 与
                       Create repository / 官方 REST API URL 与 JSON / 站点地址规则 /
                       令牌格式与 JSON 转义 / 明文地址与地址卡 / 官网 HTML 与内置资源 /
                       一键发布官网免选文件 / Pages 五段脚本与二次确认 /
                       pages.github.com 整页翻译与 607 条词条 / 历史回归
  新增类：GitHubApi.java（官方 REST API 直连）、GitHubPages.java（Pages 操作与脚本）
  新增交付：万维局浏览器官网.html（介绍 + 直接下载 APK + Pages 说明）
  内置资源：assets/wwj_site_index.html / assets/wwj_site_404.html
  新增脚本：patch50_helper.py / patch50_lib.py / patch50_cov.py /
            patch50_main.py / patch50_flow.py / patch50_api.py / version50.py
  改动：GitHubHelper.java（UP===1 / autoClickJs / autoCreateRepoJs / webSteps / 双路径说明）、
        MainActivity.java（状态机 / 明文 / API / Pages / 令牌 / 文档站自动翻译）、
        Util.java（plainEdit / tokenEdit / addressCard）、GitHub.java（mustTranslate）、
        UiCoverage.java（59 条 Pages/Docs 词条）、BotGuide.java、Changelog.java / README.md
0.49 新增：
  Test49.java          30 项：双必填直达 / 404 判定与不翻译 / parseRepoUrl /
                       自动弹选择文件界面 / 创建后接流程 / 顶栏与加载条 UI /
                       机器客服固定回答与快捷 / 历史回归
  新增类：BotGuide.java（离线机器客服）
  改动：GitHubHelper.java、MainActivity.java、Changelog.java / README.md

0.51 新增：
  Test51.java          40 项：FilePreview 四类判定 / 文本截断 / 视频 VideoView / HEX /
                       完整日志 6 段 + OpLog 环形 200 / 超时专项 / 只填一次用户名 /
                       官网如实 + 内嵌 APK 与交付 APK 逐字节一致 / 历史回归
  新增类：FilePreview.java、OpLog.java、LogCenter.java、TimeoutWatch.java
  新增脚本：patch51_lib.py / patch51_main.py / patch51_flow.py / version51.py /
            make_site51.py / finalize51.py / gen_site.py / site_template.html /
            changelog_full.txt / DumpLog51.java
  交付：万维局浏览器官网.html（含内嵌 APK 与 SHA-256、完整更新日志全文）
  内置：app/assets/wwj_site_index.html（轻量版，全文日志，不含内嵌 APK）
0.50 新增：
  Test50.java          35 项：UP 数字比较 bug / 两条直链 / 自动点 Commit changes 与
                       Create repository / 官方 REST API URL 与 JSON / 站点地址规则 /
                       令牌格式与 JSON 转义 / 明文地址与地址卡 / 官网 HTML 与内置资源 /
                       一键发布官网免选文件 / Pages 五段脚本与二次确认 /
                       pages.github.com 整页翻译与 607 条词条 / 历史回归
  新增类：GitHubApi.java（官方 REST API 直连）、GitHubPages.java（Pages 操作与脚本）
  新增交付：万维局浏览器官网.html（介绍 + 直接下载 APK + Pages 说明）
  内置资源：assets/wwj_site_index.html / assets/wwj_site_404.html
  新增脚本：patch50_helper.py / patch50_lib.py / patch50_cov.py /
            patch50_main.py / patch50_flow.py / patch50_api.py / version50.py
  改动：GitHubHelper.java（UP===1 / autoClickJs / autoCreateRepoJs / webSteps / 双路径说明）、
        MainActivity.java（状态机 / 明文 / API / Pages / 令牌 / 文档站自动翻译）、
        Util.java（plainEdit / tokenEdit / addressCard）、GitHub.java（mustTranslate）、
        UiCoverage.java（59 条 Pages/Docs 词条）、BotGuide.java、Changelog.java / README.md
0.49 新增：
  Test49.java          30 项：双必填直达 / 404 判定与不翻译 / parseRepoUrl /
                       自动弹选择文件界面 / 创建后接流程 / 顶栏与加载条 UI /
                       机器客服固定回答与快捷 / 历史回归
  新增类：BotGuide.java（离线机器客服）
  改动：GitHubHelper.java、MainActivity.java、Changelog.java / README.md

0.52 / 0.53 新增（官网下载链路 + 媒体嗅探）：
  Test52.java          53 项：平台拦截如实说明 / UA 引导 / 内嵌降级 / 不假装成功 /
                       轻量修复版元数据 / MediaSniff 三路采集 / 分类与边界 / 官网与 APK 一致
  MediaSniff.java      资源请求 + DOM/performance + outerHTML 三路嗅探、去重、分类、如实边界
  Dl.java              新增带当前页 Referer + Cookie 的系统下载器重载
  官网：0.52 下载链路按平台拦截重做（真实直链主推 / 内嵌降级 / UA 引导）
  电话守卫-下载修复版.html   轻量引导页（约 15 KB，不内嵌安装包，按用户给的产品元数据预填）
  patch52_site.py / patch52_docs.py / patch53_main.py / patch53_docs.py
  sim52.js（受限 / 系统浏览器双分支真跑）、sim53.js（scanJs 三路采集真跑）
  _t53/scan53.js / DumpScan53.java（由 JVM 导出的嗅探脚本，node --check 通过）

0.51 ⑱ / ⑲ 新增：
  DownloadGate.java   所有下载入口统一先弹确认，四出口（预览 / 确认 / 复制 / 取消）
  PreviewAny.java     URL 取 ≤8 MiB 临时副本，任意格式预览（文本 / 视频 / 音频 / 图片真渲染 / HEX）
  Reader.java         字符 / 汉字 / 英文词 / 行 / 段 / 字节统计，字号 10~36sp 钳制
  ReaderActivity.java 沉浸式全屏阅读 + A−/A+ 缩放 + 记住字号
  Test56.java         本轮 42 组验证：下载确认 / 任意预览 / 全屏阅读 / 官网真实字节 / 历史回归
  finalize56.py       官网全文日志同步 + APK / 源码包逐字节注入（text / data 两步）
  patch56_docs.py     Changelog ⑱ / README ⑬
  交付版官网内嵌最终 APK 与源码包；源码包内附轻量版官网副本（无内嵌数据，避免循环依赖）
