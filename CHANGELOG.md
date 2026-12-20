# 更新日志

版本号对应 APK 的 `versionName` 与 `versionCode`。

## v12.2（122）

- 首次公开源码发布：整理应用内文案与模块元数据。

## v12.1（121）

- 使用说明补全四类确认日志：DERFIX installed / DERFIX drop tag bf76 / MODE=gate via a4.e.b / GATE hooked。

## v12.0（120）

- 处理地区 MCC 判定：对判定表白名单实例的 `List.contains` / `indexOf` 放行（contains 恒 true、indexOf 恒 0），不改其他列表。
- 新增只读诊断：`DialogActivity.onCreate` 打印 `dialog_activity_type`。
- 实测境外卡走完整条写入流程，无报错弹窗。

## v11.0（110）

- 处理 ASN.1 尾部非标准扩展块：`StoreMetadataRequest.decode` 前剥离 tag 0xBF76 并重算外层长度（204B → 124B）。

## v10.0（100）

- 按 Android 17（EuiccMoto 17）定位 Hook：`DownloadMetadataActivity` 回调 `x3.e.a` 与判定表 `a4.e`。
- 改为按字段内容特征识别，不依赖混淆类名；加三级兜底。

## v9.2（92）

- 修复 LSPosed 不显示推荐作用域：去掉 `java_init.list`，改回纯 legacy 模块结构，补齐 `module.prop` 与 `xposedscope` 数组。

## v9.1（91）

- 改名「Y70 eSIM+」，换自适应图标，整包重建（Manifest + res + dex）。

## v9

- 重写模块逻辑：只替换 0 参 boolean 的 `a()`，命中歧义时只记日志不改。
