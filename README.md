<div align="center">

# Y70 eSIM+

**联想 Y70 新一代（EuiccMoto）境外 eSIM 写入辅助模块**

LSPosed 模块 · Android 7.0+ · 作用域 `com.motorola.euiccmoto`

[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](#)
[![LSPosed](https://img.shields.io/badge/LSPosed-API%2093%2B-2563EB)](#)
[![Version](https://img.shields.io/badge/Version-12.2-2563EB)](CHANGELOG.md)
[![License](https://img.shields.io/badge/License-MIT-9CA3AF)](LICENSE)

</div>

## 简介

适配 Android 17 的 EuiccMoto，处理写入境外 eSIM 时的两道拦截：SM-DP+ 响应尾部的非标准 ASN.1 扩展块，以及写入前的地区 MCC 判定。模块只作用于 `com.motorola.euiccmoto`，不修改系统分区。

```mermaid
flowchart TD
    A[写入境外 eSIM] --> B[StoreMetadataRequest]
    B --> C{尾部含 tag 0xBF76?}
    C -- 是 --> D[剥离私有扩展块<br/>重写外层长度]
    C -- 否 --> E[原样传入]
    D --> F[decode]
    E --> F
    F --> G[DownloadMetadataActivity 回调]
    G --> H{地区 MCC 判定<br/>a4.e.b}
    H -- 命中拦截 --> I[ListHook<br/>contains 恒 true / indexOf 恒 0]
    I --> J[放行并写入 Profile]
    H -- 正常放行 --> J
```

## 特性

- **两道处理**：ASN.1 扩展块剥离 + 地区 MCC 判定放行，各自独立，互不依赖。
- **按内容特征识别**：不依赖混淆类名，候选类逐个按字段内容确认；类名变化时自动降级到 watcher 兜底。
- **最小改动**：MCC 判定只对白名单表 `a4.e.b` 那个实例生效，其它列表不受影响。
- **纯 legacy 模块**：不写 `java_init.list`，LSPosed 能正常读取推荐作用域。
- **日志清晰**：每个阶段都有 `EuiccFix` 前缀的日志，便于确认生效情况。

## 使用

1. 从 [Releases](../../releases) 下载 `Y70.eSIM+_v12.2.apk` 并安装。
2. 在 LSPosed 管理器里启用模块，作用域勾选 `com.motorola.euiccmoto`。
3. 强停 EuiccMoto，或直接重启手机。
4. 重新执行 eSIM 写入流程。

### 确认生效

LSPosed → 日志，搜索 `EuiccFix`：

| 日志 | 含义 |
| --- | --- |
| `DERFIX installed on ...` | 已接管 `StoreMetadataRequest.decode` |
| `DERFIX drop tag bf76: 204B -> 124B` | 已剥离非标准扩展块并改写长度 |
| `MODE=gate via a4.e.b ...` | 已定位到地区 MCC 判定表 |
| `GATE hooked ...` | 白名单表的 `contains` / `indexOf` 已放行 |

只有 `DERFIX skip` 说明该固件的类名与预期不同，模块不会改动任何东西，把日志发到 Issue 即可。

## 工作原理

### 一、ASN.1 尾部私有扩展块

SM-DP+ 返回的 `StoreMetadataRequest` 在外层 SEQUENCE 末尾追加了 tag `0xBF76`（SGP.22 之外的私有块）。解析器读到不认识的 tag 就停止，随后因「已读长度 ≠ 声明长度」抛 `IOException`，界面统一显示成「临时系统问题」。

模块在 `decode(InputStream)` 之前读入字节，识别并剥离末尾的 `0xBF76` 块，再重算外层长度后交回原方法。

### 二、地区 MCC 判定

metadata 解析成功后，回调按卡自身的 `profileOwner.mccMnc` 判定：

```text
mcc 在 a4.e.c ["001","999"]                 -> 放行
在中国   且 mcc 在 a4.e.b ["460","461"]     -> 放行，否则 not_allow_row_esim
不在中国 且 mcc 不在 a4.e.b                 -> 放行，否则 not_allow_prc_esim
```

两张表都是 `Arrays.asList(...)` 生成的定长列表，`static final` 字段也无法直接改写。模块找到 `a4.e.b` 这个实例后，只接管它的 `contains` / `indexOf`：`contains` 恒 `true`、`indexOf` 恒 `0`，其它列表保持原样。

## 从源码构建

依赖：JDK 17+、Android SDK（`build-tools/34.0.0` 与 `platforms/android-35`）、自己的签名 keystore。

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
export KS=/path/to/release.jks KS_PASS=yourpass KEY_PASS=yourpass KEY_ALIAS=release
./build.sh
```

输出 `Y70 eSIM+_v12.2.apk`。`src/de/robv/android/xposed` 下是编译期桩类，不进入 dex；`assemble.py` 负责把 `classes.dex`、`module.prop`、`scope.list`、`xposed_init` 打进 aapt2 产物。仓库不含签名密钥。

`test/` 下有 `HookModule` 内部逻辑的独立验证程序（`T2` 测 ASN.1 剥离，`T3` 测列表放行），不在构建流程内：

```bash
javac -cp ... test/com/euiccfix/T2.java ...
java -cp ... com.euiccfix.T2 payload.bin
```

## 兼容性

- 测试环境：moto Y70 / Android 17 / EuiccMoto 17。
- `minSdk 24`、`targetSdk 33`；仅作用于 `com.motorola.euiccmoto`。
- 不同固件的混淆类名可能变化，模块按字段内容识别并有多组候选类兜底。

## License

[MIT](LICENSE) © Y70 eSIM+ contributors
