# 来源与许可（测试态资产）

**仓库**: https://github.com/Live2D/CubismWebSamples
**分支/commit**: `develop` @ `b1de66b0b1f1cb881d95fb6158622aeb6a2827bd`（committer date 2026-04-02T02:13:49Z）
**原始路径**: `Samples/Resources/Natori/`
**下载日期**: 2026-11-30（`https://codeload.github.com/Live2D/CubismWebSamples/tar.gz/refs/heads/develop`）

## 许可原文摘录（仓库根 `LICENSE.md`）

> ## Live2D Open Software License
> Live2D Cubism Components is available under Live2D Open Software License.
> * [Live2D Open Software License](https://www.live2d.com/eula/live2d-open-software-license-agreement_en.html)

> ## Cubism SDK Release License
> *All business* users must obtain a Cubism SDK Release License. "Business" means an
> entity with the annual gross revenue more than ten million (10,000,000) JPY for the
> most recent fiscal year.

官方样例模型本体另受 Live2D「无償提供マテリアルの使用許諾契約書 / Free Material License
Agreement」约束（同厂样例包内 ReadMe.txt 的原文口径：一般用户与小规模企业可商用，
中/大规模企业仅限非公开内部试用）。

## 本仓库的使用边界

- **测试态，不进生产**：这些模型只出现在「她长什么样」的**试验形象**一档（debug 资产），
  不进 `ca_her_pack` 名册、不进生产 seed、不进 TOS 发布链（用户 2026-11-30 指令）。
- 上架前必须补 `rights` 四字段（`license_id` / `provenance_url` / `commercial_use` /
  `scope_note`，见 docs/design/2026-11-28-persona-her-split-architecture.md §1d）——
  **hash 只证明完整性，不证明有权分发**。
- **Cubism Core / Framework 不进模型目录**（既有裁决）：本目录内没有任何 `.js`
  （含 `live2dcubismcore.min.js`）或 Cubism 运行时二进制，只有模型数据
  （`.moc3` / `.model3.json` / 贴图 / physics / pose / motion / expression）。

## 实测

- moc3 header revision: **1**（端侧闸上限 6，见 `dh-engines/.../Live2dModelGate.kt`）
- 目录体量: **3.32 MiB**，文件数 **25**
- model3.json 的 `Moc` 引用: `Natori.moc3`（与运行时约定 `<目录名>.model3.json` 一致）
