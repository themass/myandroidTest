# 来源与许可（测试态资产）

实验室与 `:feature-companion` debug 构建共用的这份 Live2D 官方样例。

**仓库**: https://github.com/Live2D/CubismWebSamples
**分支/commit**: `develop` @ `b1de66b0b1f1cb881d95fb6158622aeb6a2827bd`（committer date 2026-04-02T02:13:49Z）
**原始路径**: `Samples/Resources/Hiyori/`
**入库日期**: 早于 2026-11-30（实验室既有资产）；2026-11-30 与上游 tarball 逐字节核对一致
（`Hiyori.moc3` sha 相同），故「试验形象」档直接**复用这一份**，不在
`feature-companion/src/debug/assets/live2d/trial/` 里再存 4.7 MB。

同一份字节还有第二处副本：`scripts/dh-lab/avatar-comparison/samples/live2d/Hiyori/`
（离线对比画廊用），两处内容一致。

## 许可原文摘录（上游仓库根 `LICENSE.md`）

> ## Live2D Open Software License
> Live2D Cubism Components is available under Live2D Open Software License.
> * [Live2D Open Software License](https://www.live2d.com/eula/live2d-open-software-license-agreement_en.html)

> ## Cubism SDK Release License
> *All business* users must obtain a Cubism SDK Release License. "Business" means an
> entity with the annual gross revenue more than ten million (10,000,000) JPY for the
> most recent fiscal year.

官方样例模型本体另受 Live2D「無償提供マテリアルの使用許諾契約書 / Free Material License
Agreement」约束（同厂样例包 ReadMe.txt 口径：一般用户与小规模企业可商用，中/大规模企业
仅限非公开内部试用）。

## 使用边界

- **测试态**：出现在「她长什么样」的**试验形象**一档（`TrialModels`，source=`CWS`），
  不进 `ca_her_pack` 名册、不进生产 seed、不进 TOS 发布链（用户 2026-11-30 指令）。
- 上架前必须补 `rights` 四字段（docs/design/2026-11-28-persona-her-split-architecture.md §1d）。
- **Cubism Core / Framework 不进模型目录**（既有裁决）：本目录只有模型数据
  （`.moc3` / `.model3.json` / 贴图 / physics / pose / motion / cdi3）。

## 实测

- moc3 header revision: **3**（端侧闸上限 6，见 `dh-engines/.../Live2dModelGate.kt`）
- 目录体量: **4.70 MiB**
- `Hiyori.model3.json` 的 `Moc` 引用: `Hiyori.moc3`（与运行时约定 `<目录名>.model3.json` 一致）
