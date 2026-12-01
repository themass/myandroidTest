# 来源与许可（测试态资产）

**仓库**: https://github.com/Open-LLM-VTuber/Open-LLM-VTuber
**commit**: `992309c0aa19845960228f880013d4685fde93b5`（本机 clone `~/work/Open-LLM-VTuber`，2026-11-30 校验一致）
**原始路径**: `live2d-models/mao_pro/runtime`（本目录 = 上游 runtime 内容，目录名与 `<id>.model3.json` 约定对齐）
**入库日期**: 2026-11-30（本机 clone 拷贝；上游 tarball 同日下载成功）

## 许可原文摘录

上游 `ReadMe.txt`（Live2D 官方样例「彩虹 Mao PRO 版」随 OLLMV 分发）:
> You need to agree "Free Material License Agreement" and "Terms of Use" to use this sample model.
> General Users and Small-Scale Enterprise Users can use the model for commercial purposes ...
> https://www.live2d.com/en/download/sample-data/

## 本仓库的使用边界

- **测试态，不进生产**：只出现在「她长什么样」的**试验形象**一档（debug 资产），
  不进 `ca_her_pack` 名册、不进生产 seed、不进 TOS 发布链（用户 2026-11-30 指令）。
- 上架前必须补 `rights` 四字段（见 docs/design/2026-11-28-persona-her-split-architecture.md §1d）。
- **Cubism Core / Framework 不进模型目录**（既有裁决）：本目录只有模型数据。

## 实测

- moc3 header revision: **5**（端侧闸上限 6）
- 目录体量: **8.93 MiB**，文件数 **21**
- model3.json 的 `Moc` 引用: `mao_pro.moc3`
