# 漫游 2.4.2 验证：顶部跳转反馈、全屏底部片名与厘米拖动

> 状态：**已发布。** 用户于 2027-01-02 在三星 Galaxy Z Fold8 上确认候选，反馈“非常完美”。随后提交到 `main`、打 `v2.4.2` 标签并发布 [GitHub Release v2.4.2](https://github.com/yecongjia/roam-cinema-amane/releases/tag/v2.4.2)。公开附件为 `roam-cinema-2.4.2.apk`，与真机验收候选及本地 `dist/roam-cinema-2.4.2-candidate.apk` 逐字节相同。上一版为 [v2.4.1](https://github.com/yecongjia/roam-cinema-amane/releases/tag/v2.4.1)。
>
> 自动验证只用本地隔离的虚构 Amane／Emby、合成彩条和虚构片名。没有连接、读取或修改真实 Amane、Emby 或媒体库。模拟器读数不等同于 Fold8 真机验收。

验证日期：2027-01-02。

## 1. 本次调整与用户反馈

- 快进、后退等时间提示从画面正中央移到顶部安全区，并在拖动中实时显示本次移动量与目标位置。
- 内屏沉浸全屏呼出控制面板时，在底部显示当前影片名；控件收起时片名一起消失；超长片名单行省略，不挤压眉题、时间与进度条。
- 内屏沉浸全屏里手指直接在画面横拖，按屏幕物理距离换算：**每 1 厘米对应前进或后退 30 秒**。向右为前进，向左为后退。

亮度与音量的提示仍留在原正中央；播放、片库、演员队列、全屏切换和取流本身没有改动。

## 2. 实现

### 2.1 物理距离换算

- 新增 `app/src/main/java/com/roamcinema/app/domain/SeekDrag.kt`。`SeekDrag.deltaMs(distancePx, xDpi)` 按 `distancePx ÷ xDpi × 2.54 × 30 × 1000` 毫秒换算并取整。`xDpi` 取 `displayMetrics.xdpi`（系统报告的物理像素密度），不是 dp 密度档位。
- `SeekDrag.targetMs(startMs, deltaMs, durationMs)` 从本次拖动起点累加位移，并钳制在 `0..durationMs`；到片头或片尾不会越界，也不会溢出。
- `RoamViewModel.scrubByDistance(distancePx, xDpi)` 只用于沉浸全屏的横拖；非全屏保留原来的相对舞台宽度拖动，进度条仍作绝对定位。每次拖动期间目标位置按起点加当前总位移计算，不逐帧累加误差。
- 松手时才提交一次实际跳转；同片继续、不重播。双击两侧跳 10 秒沿用 `seekBy`，也给出实际进退量与目标时间。

### 2.2 顶部反馈与全屏片名

- `RoamUiState` 新增 `scrubStartMs`，开始拖动时记录起点；松手、取消、换片、起播失败与打开设置等清场路径同步清理。`formatSeekFeedback(startMs, targetMs)` 统一生成「快进 30 秒 · 到 0:30」「后退 30 秒 · 到 0:00」等文案；拖动中实时显示，松手后的短暂提示沿用同一个格式。实际被片头／片尾或一次拖动最多可移动范围截住时，显示的是实际进退量。
- `PlayerScreen.kt` 将时间提示从 `Alignment.Center` 改为 `Alignment.TopCenter + displayCutoutPadding()`，再留出顶部 84dp 与左右 20dp，深色圆角提示条单行显示。原来的中央 `AdjustmentHud` 没有改。
- 全屏底部片名在现有 `ControlsOverlay` 内显示，条件由仅紧凑屏改为 `if (!wide)`。因此展开后的沉浸全屏也显示「正在放映 / 番号」、当前片名及时间。片名使用单行 `maxLines = 1` 与 `TextOverflow.Ellipsis`。控件隐藏时整个层不渲染；暂停时控件常驻，片名也保持可见。
- `app/build.gradle.kts` 升为 `versionName 2.4.2`、`versionCode 8`。

## 3. 发布产物

| 项目 | 实测值 |
| --- | --- |
| 发布附件 | [roam-cinema-2.4.2.apk](https://github.com/yecongjia/roam-cinema-amane/releases/download/v2.4.2/roam-cinema-2.4.2.apk)；与本地 `dist/roam-cinema-2.4.2-candidate.apk` 及构建输出逐字节相同 |
| 大小与 SHA-256 | **14,411,550 字节**；`9ee20ac68689a61c4c36d138cb53ec0957eafa3380744391af567105ca00d61b` |
| 与构建产物一致 | `app/build/outputs/apk/release/app-release.apk` 与发布附件 SHA-256 相同；未为重打包更改二进制 |
| 包信息 | `aapt2 dump badging`：`com.roamcinema.app`、`versionCode 8`、`versionName 2.4.2`、`compileSdkVersion 35`、`targetSdkVersion 35`；构建配置 `minSdk 26`；native-code 含 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64` |
| 签名 | `apksigner verify --verbose --print-certs` 通过；APK Signature Scheme v2 单一签名；证书 SHA-256 `a27d05e818565d5f7c32e06592937dfeb11d69ee2c6a636fb4e2a04427321808`，与已发布 2.4.1 同证书。沿用项目调试签名的测试构建流程 |
| 发布状态 | 用户于 2027-01-02 在 Fold8 真机确认后，已提交 `main`、推送标签 `v2.4.2` 并公开 GitHub Release |

## 4. 自动验证

### 4.1 JVM 单测：14 个套件、92 项通过

`./gradlew :app:testDebugUnitTest --offline --console=plain` 与 `./gradlew :app:assembleRelease --offline --console=plain` 成功。最终解析 `app/build/test-results/testDebugUnitTest/TEST-*.xml`：**92 tests，0 failures，0 errors，0 skipped**；上一公开版为 87 项。

- 新增 `app/src/test/java/com/roamcinema/app/domain/SeekDragTest.kt` 的 4 项：多种 xDPI 下 1 厘米恰为 30 秒；半厘米、整厘米、2 厘米与反向的线性关系；无效 xDPI／距离不移动；从起点累加并在片头片尾钳制，含 `Long.MAX_VALUE`／`Long.MIN_VALUE`。
- `PlaybackDisplayTest` 新增反馈格式断言：快进与后退、分钟和小时、数量与落点、恰好无位移、亚秒取整和零时长。

### 4.2 模拟器端到端：90 项检查通过

AVD `roam_test`，展开视口 **2200×1800**，安装 release 候选。服务为本地虚构 Amane／Emby，合成彩条样片长 180 秒，片名故意加长；`dumpsys` 报告 xDPI 为 **420 px/in**，换算 **165.354 px/cm**。设备日志无本应用的 `FATAL EXCEPTION` 或 ANR。最终原始结果 `E:/DailyWork/.tools/smoke/roam242-candidate-result.json`：`rc=0`、`longTitles=true`、90 个检查全部 `ok=true`；原始操作记录和日志为同目录的 `roam242-candidate-driver.out`、`roam242-candidate-logcat.txt`。

**全屏底部片名。** 首片《星河练习生：…超长虚构后缀…》进入全屏前后为同一进程 PID 2004、同一片。控件可见时 AX 片名节点恰为一个，边界 `(47,1236)–(2153,1341)`：单行高 105 px，完整位于 2200×1800 屏内；眉题「正在放映 / QA-201」为 `(47,1188)–(338,1225)`；时间行 `y=1467..1504`。片名底边 1341 小于时间顶边 1467；眉题底边 1225 小于片名顶边 1236。最终截图可见末尾真实省略号，文字没有压住眉题、时间或进度条。暂停时控件常驻，片名保持；从呼出到采样确认自动收起耗时 6.763 秒（含 UI dump／截图耗时，不是精确动画计时），收起后截图只剩彩条，再次轻点后片名与控件重新出现。证据：[全屏控件与片名](screenshots/fullscreen-title-2.4.2.png)、[控件与片名收起](screenshots/fullscreen-clean-2.4.2.png)。

**厘米拖动与顶部实时提示。** 手势由真实按住的触控事件在暂停态完成，读到实时文字后再松手；按松手后呼出的控件时间核对。

| 操作（均同一虚构片） | 按住时顶部提示 | 松手后实际时间 |
| --- | --- | --- |
| 大距离向左回拖，到片头截住 | `后退 22 秒 · 到 0:00` | `0:00` |
| 从 `0:00` 向右拖 1 厘米 | `快进 30 秒 · 到 0:30` | `0:30` |
| 从 `0:30` 向左拖 1 厘米 | `后退 30 秒 · 到 0:00` | `0:00` |
| 从 `0:00` 向右拖 0.5 厘米 | `快进 15 秒 · 到 0:15` | `0:15` |

三种有效横拖的实时提示边界均为 `(958,349)–(1242,394)`：在 2200×1800 画面上水平居中、位于顶部，不再是旧版正中央。全程同进程、同片，没有换片或重播。松手后调用一次目标跳转；顶部的最终短暂提示与拖动中实时提示走同一格式。截图：[1 厘米前进](screenshots/seek-forward-30s-2.4.2.png)、[1 厘米后退](screenshots/seek-backward-30s-2.4.2.png)。截图取自按住期间，合成彩条自身内嵌时钟可能还是旧帧；实际落点以松手后的控件读数为准。

**双击、调参与回归。** 双击右侧后实际从 `0:15` 到 `0:25`，额外延迟后抓到的截图有顶部「快进 10 秒 · 到 0:25」；双击左侧后实际回到 `0:15`。亮度提示仍读取到 `亮度 46%`、边界 `(956,857)–(1245,954)`，音量提示为 `音量 100%`、边界 `(937,857)–(1264,954)`，两者中心均为 `(1100.5,905.5)`，没有随进度提示移到顶部。恢复播放后时间由 `0:15` 前进到 `0:17`。退出全屏回双栏仍是同片同进程，折回外屏为紧凑单列且仍同片。

**证据边界。** 提示条是瞬态 UI；设备到达稳定树采集时通常已消失。最终轮的实时按住截图与实时 AX 文字确实抓到了顶部前进、后退提示和右双击提示；松手后的最终提示以及左双击的顶部提示没有被该轮自动化在显示窗口内抓稳，左双击截图可能只有视频。没有把这些错过窗口的帧写成已拍到；左双击落点 `0:15` 已实测，双向共用 `seekBy` 与 `formatSeekFeedback` 的路径由单测和后退实时树记录覆盖。

## 5. 真机验收与剩余事项

| 范围 | 状态 |
| --- | --- |
| 换算公式、边界钳制、提示格式、从起点计算 | JVM 单测通过 |
| 虚构长片名、全屏控件显隐、顶部实时提示、1 厘米前后拖动、调参中心不变、退回与折叠回归 | 模拟器端到端 90/90 通过 |
| Fold8 内屏真实的物理尺寸换算、顶部圆角／挖孔避让、全屏底部片名与彩色画面实际可读性 | **用户已安装候选并在 Galaxy Z Fold8 上实测，反馈“非常完美”**；这是使用者验收，没有逐项仪器读数 |
| 真实片库刷新、演员队列、硬件解码等既有行为 | 不在本次改动范围；由回归检查确认虚构环境未受影响，真实服务未重新测试 |
| 提交、推送、标签、公开 Release | 用户确认后已执行：`main`、`v2.4.2` 与 GitHub Release 公开附件同候选逐字节一致 |

换算使用设备系统报告的 `displayMetrics.xdpi`，并随当前配置重新读取。模拟器的 420 px/in 只验证那条测量链；真实 Fold8 的顶部提示、全屏片名与厘米拖动由用户安装候选后实测确认，反馈“非常完美”。自动验收的证据边界保持不变：松手后的瞬态提示与左双击提示没有在最终轮被截图及时捕获；实际落点、按住时的双向实时提示与格式单测已经覆盖。
