# 来源与许可（测试态资产）

**仓库**: https://github.com/ayangweb/BongoCat（桌面 Live2D 桌宠；随包演示模型）
**取源**: `https://raw.githubusercontent.com/ayangweb/BongoCat/HEAD/resources/models/standard/…`（HEAD @ 入库日）
**原始路径**: `resources/models/standard/`
**入库日期**: 2026-11-30

上游入口 `cat.model3.json` 改名为 `bc_standard.model3.json`（端侧加载约定 `<目录名>.model3.json`），
内容未改（moc / 贴图 / cdi3 / 表情 / 动作 / 动作音频引用原样）。上游 `resources/`（键位 UI 贴图）
未被入口引用，不带。

## 许可原文摘录

仓库根 `LICENSE`:

> MIT License
> Copyright (c) ayangweb

（代码与随包资源按上游 MIT 分发。**上游未对演示模型单独声明第三方 provenance**——这正是
docs/design/2026-11-28-persona-her-split-architecture.md §1d 说的「hash 只证明完整性，
不证明有权分发」，上架前必须补 `rights` 四字段。）

## 本仓库的使用边界

- **测试态，不进生产**：只出现在「她长什么样」的**试验形象**一档（debug 资产），
  不进 `ca_her_pack` 名册、不进生产 seed、不进 TOS 发布链（用户 2026-11-30 指令）。
- **Cubism Core / Framework 不进模型目录**（既有裁决）：本目录只有模型数据。

## 实测

- moc3 header revision: **3**（端侧闸上限 6）
- 目录体量: **0.79 MiB**，文件数 **12**
