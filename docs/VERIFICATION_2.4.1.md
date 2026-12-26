# 漫游 2.4.1：本机片库快照、手动刷新与演员头像修复

> 状态：**已于 2026-12-27 公开发布 v2.4.1。** 2.4.1 是 2.4.0 的累积修复版，包含本机片库快照与手动刷新，以及演员头像修复。用户已确认 2.4 的缓存与刷新功能正常，并在安装 2.4.1 候选后反馈“非常完美”。当前公开的 GitHub Latest 是 [v2.4.1](https://github.com/yecongjia/roam-cinema-amane/releases/tag/v2.4.1)。
>
> 下文自动验证只用本地隔离的虚构 Amane／Emby 和合成图；真实头像来源与真机显示由用户反馈确认，不把虚构夹具读数当成真实片库测量。

验证日期：2026-12-27。没有连接、读取或修改真实 Amane、Emby、媒体库或任何真实头像；下文截图的彩条与圆形测试图都由本地模拟服务返回。

## 1. 用户报告与根因

用户反馈：从最初版本起所有演员头像一直显示为灰色占位；同时确认 2.4.0 候选的缓存、手动刷新及其它优化在真机上全部正常可用。2.4.1 候选交付后，用户反馈“非常完美”，完成本次修复的真机确认。

- 旧实现从 Amane 的演员详情取得 `imageUrls` 后，直接交给 Coil 请求原始外站图。演员头图常来自外站，会受到防盗链、跨域或来源站鉴权影响；请求未取回图片时，`ActorTile` 又没有错误占位或姓名回退，底下的 `PanelHigh` 灰底就露出来，形成灰圈。
- 公开的 Amane 主仓 `sqzw-x/amane` 是一个媒体库元数据管理与刮削服务，本身不是 Emby 的替代播放端；其 Web 端对演员头像调用自家的同源图片代理 `/api/resources/proxy?url=…`，由服务端取回外站图。此次通过只读查看公开源码确认了这一点，没有探测或改动真实服务。
- 旧版并非某一位演员的数据缺失：演员姓名与演员模式点击在我们此前的模拟回归中可用，失败发生在「拿到图片地址」之后的实际加载与呈现环节。

## 2. 本次修复

- `AssetUrls.resolveActorAvatar` 只作用于演员头图：绝对 `http(s)` 且与 Amane 不同源时，转成已配置 Amane 根地址下的 `/api/resources/proxy?url=<原文 URL 编码>`；相对资源、以及地址经既有回环重写后属于 Amane 同源的资源，保持直连。缺失、空白或非法地址仍返回空，不伪造图片。
- 代理仍是 Amane 同源地址，原有 OkHttp 图片鉴权拦截器只对此同源请求附加 Amane Bearer；不会把 Amane Token 发给外站。代理目标只是查询参数；外站图片由 Amane 服务端去取。图片直连或代理加载失败的普通视觉回退没有扩大改动。
- 海报、剧照、背景图解析逻辑与播放、缓存、片单、演员队列都不变。此次只改了头像地址解析一处生产调用链，并补充对应单测。

## 3. 发布产物

| 项目 | 实测值 |
| --- | --- |
| 版本 | `versionName 2.4.1`，`versionCode 7`；`minSdk 26`、`targetSdk 35`、`compileSdk 35` |
| 公开附件 | [`roam-cinema-2.4.1.apk`](https://github.com/yecongjia/roam-cinema-amane/releases/download/v2.4.1/roam-cinema-2.4.1.apk)；本地 `dist/roam-cinema-2.4.1.apk` 是同一成品的发布副本（`dist/*.apk` 不入 Git）。此前真机确认用候选和公开附件逐字节哈希相同 |
| 大小与 SHA-256 | **14,411,550 字节**；`cdc20c9933ee6fc3ce77b0b91e868239b96ff028a11088b90679ee3666f40cc1` |
| 与构建产物一致 | `app/build/outputs/apk/release/app-release.apk`、候选副本与公开附件 SHA-256 相同，未为重打 Release 更改二进制 |
| 签名 | `apksigner verify --verbose --print-certs` 通过；APK Signature Scheme v2，单一签名者；证书 SHA-256 `a27d05e818565d5f7c32e06592937dfeb11d69ee2c6a636fb4e2a04427321808`，与公开 2.3.0 及 2.4.0 候选同证书，可覆盖升级 |
| 包信息 | `aapt2 dump badging`：`package: name='com.roamcinema.app' versionCode='7' versionName='2.4.1'`；native-code 含 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64` |
| 构建 | `./gradlew :app:testDebugUnitTest :app:assembleRelease --offline --console=plain` 成功；此发布沿用项目的 debug 签名测试构建流程，不作为应用商店签名包 |

2.4.0 已验证的本机片库快照、刷新成功与失败保留旧片、当前播放不中断等行为见 [2.4.0 验证记录](VERIFICATION_2.4.0.md)。2.4.1 是包含头像修复的新构建，构建版本为 `2.4.1`／`versionCode 7`；2.4.0 文档只保留该候选当时的实测记录，没有把旧包改名当作修复包。

## 4. 自动验证及读数

### 4.1 JVM 单测：13 个套件、87 项全部通过

最终 Gradle 运行后解析 `app/build/test-results/testDebugUnitTest/TEST-*.xml`：87 tests、0 failures、0 errors、0 skipped。相较 2.4.0 的 85 项，`AssetUrlsTest` 新增两项：

- `actorAvatarsUseAmaneProxyForExternalImages`：外站演员头像生成 Amane 同源代理地址，原外站 URL 被完整编码为参数，不携带凭据；
- `actorAvatarsKeepLocalAndRelativeImagesDirect`：相对路径、回环同源、已同源与非法／空地址不被错误再代理。

既有通用 `AssetUrls.resolve` 的测试原保留：外部海报等仍直接返回原地址，只有演员头像走新的专用解析入口。

### 4.2 同一套虚构夹具的模拟器复现与回归

模拟器 AVD `roam_test`，展开视口 2200×1800，应用为 release 候选。虚构 Amane 的演员头像地址全部设为永不实际解析的外站 `https://cast-portraits.invalid/rosters/avatar-<id>.jpg?fixture=roam25`；虚构 Amane 的 `/api/resources/proxy` 才会返回本地合成测试图。Emby 影片、Amane 影片、演员与账号也全是假数据。

**旧版 2.4.0 候选基线（从交付副本全新安装）：** 实现在首片《午夜站台》的三位演员头像位置呈现的是纯灰底。每圈中心半径 52 像素采样 8,497 点，三位演员均为 `colorful=0.0`、`lit=0.0`、`uniqueColors=1`，唯一颜色 `RGB(33,30,24)`；Amane 日志只有演员详情请求，没有 `/api/resources/proxy` 请求。基线驱动的 14 项检查通过（包含三圈均为灰占位的断言），说明不是偶发加载慢。

**修复版 2.4.1 候选：**

- 端到端驱动 **67/67 项通过**，进程退出码 0；展开内屏后整轮随机实际片序为 **潮汐备忘 → 星河练习生 → 蓝调候场 → 夜航随笔 → 午夜站台 → 借光练习 → 独幕电台**，七部可直通虚构影片各一次。故意无 Emby 源的《坏带未洗》未成为候选。
- 逐片核实当前可见的演员圆形区域：五位不同演员共 15 个头像实例（存在同一演员在循环中多次出现），每个区域 8,497 像素采样全部为 `colorful=1.0`、`lit=1.0`、`uniqueColors=969`，呈合成的黄、蓝、绿、洋红等图块，不再是灰色 `RGB(33,30,24)`。截图等待轮询均为 0 次即满足。
- 五位演员的详情由 Amane 的演员接口读取后显示；收到 5 次 `/api/resources/proxy` 请求，对应 5 条 `AVATAR_PROXY hit`，全部 `auth=true`，分别指向 `avatar-111`、`112`、`113`、`115`、`116`；无拒绝记录，无无效鉴权。原链接的 `?` 等字符正确编码为同源代理参数。
- 原有行为回归：首片为《潮汐备忘》，上滑随机换片；末片《独幕电台》右栏点演员星头像后仍立即随机换到同片演员的另一部《潮汐备忘》，显示「演员随机 · 演员星」，PID 一直是 1924（未重启）。既有演员队列入口与新头像 URL 解析兼容。
- 全轮设备日志未检出本应用的 `FATAL EXCEPTION`、崩溃进程行或 ANR。此次缓存部分沿用 2.4.0 已通过的 85 项端到端验证，不为同一实现重算为新读数。

证据文件：头像模式截图已收入 [actor-avatars.png](screenshots/actor-avatars.png)（2200×1800，模拟器虚构彩条与合成测试头像，末片点击演员后）；原始成功读数在 `E:/DailyWork/.tools/smoke/roam25-fixed-result.json`，旧版基线读数在 `roam25-baseline-result.json`，最终运行日志 `roam25-fixed-final.log`。这些工具文件在仓库外，仅用于复核，不是用户真实片库截图。

## 5. 真机确认与证据边界

| 范围 | 状态 |
| --- | --- |
| 头像代理地址规则、同源范围与不泄漏凭据 | 单测通过 |
| 外站演员头像经虚构 Amane 代理真正显示，原演员随机队列可点 | 模拟器端到端 67/67 通过 |
| 2.4.0 的缓存、手动刷新和功能优化 | 用户已在 Fold8 真机反馈正常可用 |
| 2.4.1 在真实 Fold8、真实 Amane 和真实外站头像源上的显示 | 用户安装候选后反馈“非常完美”；这是使用者验收，不是仓库内真实片库截图或像素测量 |
| GitHub 源码、标签、Release 与公开说明 | 随 v2.4.1 发布；公开附件与候选 SHA-256 一致 |

自动验证只证明本地虚构来源、请求路由、图片加载和现有播放行为的回归；不能替代用户对真实头像源与 Fold8 呈现的确认，也没有测量真实片库的加载耗时。2.4.0 与 2.4.1 的缓存与头像代码在同一个新版交付，不另发一个过时的 2.4.0。