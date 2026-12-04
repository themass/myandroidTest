# SillyTavern 产品调研：它凭什么赢、我们缺什么、怎么超越

日期 2026-12-04 · 证据窗口 2026-11-04 ~ 2026-12-04（社区数据）· 一手盘点 SillyTavern 1.19.1（本地 checkout `82b64a45`）· 我方盘点基线 `origin/weifu-refactor`

## 0. 结论先行

1. **SillyTavern 和我们不是同类产品，是同终点的两条相反路径。** 它的定位写死在 README 里：「LLM Frontend for Power Users」，还有一句「陡峭的学习曲线本身就是乐趣的一部分」。它是零托管、零遥测、免费的自装机壳；我们是账号制移动端 + 服务端黑盒。我们真正的竞争窗口不是「面板比它多」，而是它的两个结构性痛点：**装起来要 3 小时**、**效果好全靠用户自己当提示词工程师**。
2. **它真正的护城河不是功能多，而是三样东西**：角色卡格式互通（V2/V3/CharX + chub 导入 → 社区内容供给无限）、提示词构造层（世界书 6,408 行 + 288 条 STscript 命令 + 76 宏 + 34 上下文模板）、**社区分发渠道**（Chub/Botbooru/Reddit/Discord + CN 的 QQ/B 站）。这三样我们都追不动，**也不该追**（AGPL-3.0，代码不能搬）。**注意「扩展生态」不在护城河名单里**：官方 org 71 个仓里 92% 的星在主仓、配件层中位数只有 15★、31 个已休眠（含 Live2D / Timelines / Idle / Push / Audio），详见 §5.1。
3. **我们的领先是真的，但有一条致命折扣**：实时语音打断（barge-in）、类型化 cue 协议 + 降级阶梯、persona↔视觉绑定（her 包 / 衣柜 / 触摸区）、主动陪伴层（收件箱 / quiet hours / 提醒 / 动作确认）,这些 SillyTavern 完全没有、也基本不会有。但盘点显示：**我们最亮的几项在生产默认路径上不可达**（默认 simple 舞台没有 fx 层、相机贴纸被 P0 缺陷挡住、引擎菜单 lab 门后）。已经有但送不到用户手上，等于没有。
4. **最该抄的是数据格式，不是交互复杂度。** 支持 SillyTavern V2/V3 角色卡导入导出（格式是公开规范，不受 AGPL 约束）是我们跳出「4 个角色」天花板的最低成本路径，也是把它的社区内容供给接进我们产品的唯一入口。
5. **市场结构在替我们清场，但也在警告我们**：Character.AI 已于 2026-10-12/13 申请 Chapter 11（~12M MAU、每天 ~120 分钟，月营收 ~$5.3M，**月运营亏损 $8-9M，算力占 opex 45%**）。 centralized companion 的经济模型是烧钱的；它的死亡原因之一是安全诉讼。做任何「超越」动作之前，内容合规和人设安全是生死线，不是加分项。

---

## 1. 它是什么：形态、规模、许可

| 维度 | 事实 |
|---|---|
| 许可 | **AGPL-3.0**（网络 copyleft）。可以研究它的 UX 与功能设计，**不能把它的代码或扩展代码搬进闭源产品** |
| 出身 | 2023-02 从 TavernAI 1.2.8 fork；11,810 commits、452 作者、近 12 个月 556 commits |
| 规模 | GitHub **36,378 stars / 575 open issues+PRs**（https://github.com/SillyTavern/SillyTavern），npm 上发布但仍是自装机；无托管版、无付费层、无遥测 |
| 技术栈 | Node ≥20 + Express，前端 **jQuery 3.5.1 + 原生模块、无框架**；`public/index.html` 8,231 行，`public/script.js` 12,599 行，`public/scripts/**` **133,678 行**；`src/endpoints/` **267 条 HTTP 路由**；测试 20 Jest + 17 Playwright |
| 首次启动 | 铺 169 项默认内容（1 个角色卡、1 本世界书、28 个情绪贴图、23 张背景、5 个主题、多套 preset），**但没有 API key 或本地后端就等于不可用** |
| 发布节奏 | GitHub Releases API（2026-12-04 拉取）：1.19.1（2026-11-19）、1.19.0（2026-09-14）、1.18.0（2026-05-03）、1.17.0（2026-03-28）、1.16.0（2026-02-14）→ **2026 全年只有 5 个 release，间隔从 6 周拉到 19 周**；2025 年同期是 1.12.x 的 10 个小版本。社区评论：「这些天 SillyTavern 的 release 少得离谱」(https://www.reddit.com/r/SillyTavernAI/comments/1y0xv7i/sillytavern_v1191_released/) |

**我方需要接受的一条纪律**：AGPL 意味着任何「参考 SillyTavern」的落地都必须是自己写的实现；角色卡格式（V2/V3/CharX）和 cmp 类协议是规范，不是代码，可以互通。

---

## 2. 产品特色拆解（能力面盘点，逐项带深浅）

### 2.1 模型接入：它最深的单一能力区

- 5 种顶层 API 形态（text completion / chat completion / NovelAI / Kobold Horde / Kobold classic）
- **26 个 chat completion 源**（`src/constants.js` `CHAT_COMPLETION_SOURCES`）+ **15 个 text completion 后端**（ooba / vLLM / llama.cpp / Ollama / KoboldCpp / TabbyAPI …）= 约 45 条模型通路
- **62 个命名 secret**（生成 / embedding / TTS / 图像 / 搜索 / 翻译），按用户存服务端并带轮换事件
- 每 provider 的提示词转换极深：`src/prompt-converters.js` 1,451 行，含消息合并、assistant prefill、stop-string、**prompt caching**（Claude `cache_control` at depth + TTL、Gemini system prompt cache）、**reasoning budget token 计算**
- `custom-request.js`（607 行）= 用户手写请求/响应模板接任意私有端点
- 采样控制：约 47 个采样输入 + logit bias + logprobs（614 行，可检视生成 token 概率）

> 判断：这块我们追不动也不该追。它是我们「服务端选模 + 用户无感」路线的反面。唯一值得借鉴的是 **prompt caching 和 reasoning budget 的 token 数学**，直接影响成本和首包延迟。

### 2.2 角色卡与创作：它的社区引擎

- **Spec V1/V2/V3 双向读写**（PNG `chara` / `ccv3` tEXt chunk），带 validator + 单测；`character_book`（卡内嵌世界书）自动转成挂卡的世界书
- **CharX**（`src/charx.js`，ZIP 多资产卡，RisuAI 互通）：卡 + 表情贴图 + 背景 + 9 类图像扩展
- **Personas（用户自己是谁）是一等公民**：`personas.js` 3,006 行，多 persona + 头像库 + 描述注入位置 + **每 persona 挂一本世界书** + 按连接（角色/群）绑定不同 persona
- 应用内编辑所有卡字段、批量编辑、标签 + 「伪文件夹」、URL / chub.ai 导入
- 我方事实：我们的 `/v1/characters` 返回的就是 **V2 形状**的实体（连 `extensions.vvv.voice_ref` 嵌套都在读），**但没有任何导入、没有用户创作、没有卡编辑**。我们是格式的读者，不是格式的宿主。

### 2.3 会话塑形：用户能「导演」这场戏

- **Swipes（备选回复）是一等公民**：每条消息 `swipes[]` + `swipe_id`，方向键/拖拽切换，444 行 swipe 历史弹窗，`/swipe /addswipe /delswipe /reroll-pick`，按 swipe 分支
- 「cheats」：regenerate / continue / impersonate / send-as / quiet insert / sysgen / 系统消息 / 隐藏消息 / delete-from
- **分支 + checkpoint + 会话备份**：`/branch-create`（跳新聊天）、`/checkpoint-create`（原地旗标）、swipe-aware 分支快照、命名还原点
- **群聊**（2,491 行）：4 种发言激活策略（NATURAL 话量加权骰 / LIST 顺序 / MANUAL / POOLED）、每成员话量、自动模式延迟、群导入导出
- 我方事实：companion 只有 `regenerateLastReply()`；**没有备选回复浏览、没有分支、没有 checkpoint、没有群聊**。AgentChat tab 已经有服务端 `alt_group` + `‹ 1/2 ›` 翻页机制，**这套机器我们造好了，没接到 companion**。

### 2.4 提示词构造层：真正的护城河

- `PromptManager.js`（2,144 行）：有序 prompt 块，**injection_depth / position / order / trigger**（按生成类型条件注入）
- 出厂模板：**34 个 context/order 模板**（ChatML、Llama 2/3/4、Mistral V1-V7、Gemma、DeepSeek、GLM-4、OpenAI Harmony …）+ **38 个 instruct 模板** + **13 个 system prompt preset** + 37 个采样 preset
- **Author's Note / depth prompt**：每聊天 + 全局默认，深度 / 位置 / 角色 / 频率，5 条 slash 命令
- **世界书 / lorebook（6,408 行，最大单域模块）**：关键词 + 正则关键词、次关键词 4 种 selective logic、按条扫描深度、递归、group scoring、概率、**8 种注入位置**、**sticky / cooldown / delay 时间效果**、向量相似度激活、聊天级叠加
- **宏是一门真语言**：Chevrotain 词法+语法+诊断，**76 个注册宏**（含 `{{roll:1d20}}`、条件、循环），带自动补全
- **STscript / 288 条 slash 命令**：27 个文件构成的小型语言（命名参数、闭包、breakpoint、作用域、控制流 `/if /else /while /scope /guard`、变量、模糊串操作、`/gen` 生成、`/inject` 注入、UI `/popup /buttons`）
- `itemized-prompts.js`：**逐块显示 prompt 的 token 成本**，可开关可速改 = 「看得懂自己 prompt」的 UX

> 判断：这是它整个产品的重心。我方服务端已经有同构 slots（世界书 before/after、角色备注、@深度注入、作者注、历史后指令，见 `docs/design/companion-agent-architecture.md`），**但没有任何一项可被用户编辑，且世界书内容目前为零**。我们造了管道，没通水，也没给用户水龙头。

### 2.5 记忆：有，但本质是「用户自己做笔记」

- vectors 扩展（index.js 2,358 行）= RAG：**9 个 embedding provider**（OpenAI / Cohere / Google / Ollama / llama.cpp / vLLM / Nomic / Extras / **浏览器内 WebLLM**），本地 `vectra` 磁盘索引，两个作用域（聊天历史 + 世界书向量激活），多集合 top-K + 阈值，哈希增量重建
- Summarize 扩展：滚动摘要注入成类世界书条目
- Attachments / Data Bank：每聊天 + 每角色附件、网页 / Fandom / YouTube 抓取、PDF/EPUB 抽取
- 服务端搜索：SerpAPI / SearXNG / Tavily / Serper + `/visit`（readability）+ `/transcript`
- **生态证据**：第三方 SillyTavern-MemoryBooks 已到 v9.3.0（2026-09），9.x 加了自动 token 摘要、Topical Clips、side-prompt 版本化（https://github.com/aikohanasaki/SillyTavern-MemoryBooks/blob/main/changelog.md）= **记忆是它社区里最被投入的缺口**
- 我方事实：记忆是**三层产品形态**（记忆事实 / 画像 ProfileEntry（含推断标记、替代不删除）/ ProfileDoc（LLM 维护、用户可重写的 Markdown 文档）+ 时间线事件 + 主动消息），产品形态比它先进；**但召回是纯词法**（CJK uni/bigram，窗口 500 条，800 字符预算），**pgvector 装了没接、mem0 vendor 了没接**。

### 2.6 多模态

- 图像生成扩展（5,998 行）：**24 个来源**（Auto1111、ComfyUI 带**应用内 workflow 编辑器**、SD Horde、NovelAI diffusion、OpenAI、Flux/BFL、Fal …），按角色/聊天配提示词、图像 swipe、内联插图；注意它**主动放松 provider 安全**（`enable_safety_checker: false`）
- Vision caption：图 → 文本（8+ 多模态 API）+ 本地 `vit-gpt2` 兜底，模板化插入消息
- Expressions（2,721 行）：**28 种情绪 + 28 张出厂贴图**，LLM 按 JSON schema 选情绪，本地 ONNX 情绪分类器兜底
- **TTS：28 个 provider**（ElevenLabs 全套 / Azure / OpenAI / Edge / GPT-SoVITS / Kokoro 浏览器内 ONNX …）
- **STT：服务端有 `/recognize`（whisper-small / ElevenLabs），出厂前端没有任何麦克风采集**，`#stt_container` 只是给第三方扩展留的位
- Live2D / VRM / BGM / ambient / blip 只有**资产管道和挂载容器**，渲染器全靠第三方扩展
- movingUI（可拖拽面板）+ waifuMode

> 判断：**语音输入和实时通话是它的空白，是我们的主场**。它的「虚拟形象」是社区扩展拼出来的，我们是一套注册引擎 + 出厂资产。但我们的默认渲染只有分层静态立绘 + 口型。

### 2.7 自定义 / 移动 / 国际化 / 多用户 / 运维

- 5 主题、`ThemeGenerator.js` 从背景图自动生成整套主题、`user.css` 裸 CSS 覆盖
- 移动端是响应式 Web + **PWA manifest 但没有 service worker**（无离线）；官方 FAQ 明确 **iPhone/iPad 跑不了**，Android 走 Termux 且「不保证能用」（https://docs.sillytavern.app/usage/faq/）；导入超过 ~1000 个角色后性能明显退化，需手改 `config.yaml`
- **18 个语言包**（含 zh-cn/zh-tw）
- 多用户：opt-in 账号（scrypt）、管理员升降级、按用户数据树 24 类、whitelist 模式、basic auth 限速、**Authelia / Authentik SSO**、CSRF、Helmet、带完整性校验的聊天备份、Data Maid 垃圾回收器
- 部署面：裸 Node / Docker / Electron / Colab / Replit / Deno / Bun
- 「Remote Link」是一个下载 cloudflared 的 Windows 批处理文件，**服务端没有内建隧道/配对流程**

---

## 3. 用户为什么喜欢它（社区证据）

🌐 last30days · SillyTavern · Nov 4 to Dec 4, 2026 · v4.9.0

What I learned:

**「毕业论」是本月最响的帖子** - r/SillyTavernAI 本月最热的一帖标题直接开怼托管产品：「如果你在 SillyTavern + API 的 roleplay 里觉得不满意，去任何『主流』聊天机器人网站看看什么叫真正的 dogshit」（590 赞 / 116 评论，https://www.reddit.com/r/SillyTavernAI/comments/1y72j5j/if_you_ever_feel_dissatisfied_with_a_roleplay_in/）。核心情绪不是「它功能多」，而是**模型质量上限由我说了算**：

> "我的意思是 jai 更像角色卡网站而不是聊天产品，它自家 llm 是垃圾，但你可以挂自己的 provider。" 🟠 u/Aight_Man on r/SillyTavernAI · 180 upvotes · 译自英文

> "我这辈子不会后悔离开 Janitor 换了更好的草场。" 🟠 u/SixtySevenPenguins on r/SillyTavernAI · 71 upvotes · 译自英文

**它用户的痛点正好是托管产品的结构性缺陷** - 同帖里 u/Rare_Subject2343（114 赞）吐槽社区卡质量「99% 是 generic『肌肉黑手党大佬』或『巨乳吸血鬼妈妈』，用史上最烂的 prompt engineering 写出来的」，u/Supremetacoman1138（98 赞）直言这类产品「本质是愿望投射」。这两句对我们极其重要：**托管 companion 的内容供给质量是公认的低**，社区自己也承认。

**移动端是它最疼的洞** - 「ST 在手机上很难用，所以我自己写了个扩展」（Pocket Tavern，alpha）144 赞 / 54 评论（https://www.reddit.com/r/SillyTavernAI/comments/1xze5er/st_on_phones_sucks_so_i_made_an_extension_for_it/），而评论区立刻指出新扩展底部菜单「一不小心就误触」。官方层面 iOS 无解、Android 靠 Termux（见 FAQ）。**手机体验上我们是原生对手，它连战场都没有。**

**本地模型是被忽略的第二支柱** - 「Outrider 1.0：专为本地模型做的 preset 套件」274 赞（https://www.reddit.com/r/SillyTavernAI/comments/1xtxa7q/outrider_10_preset_suite_built_for_local_models/），顶评「很高兴看到这个社区开始照顾本地模型用户……FrankenWIRE 的简洁 + 密度特别适合它们」（49 赞）。私有 + 不订阅是它留存的关键原因。

**质量是用户自己挣来的，社区也在反噬** - 「Hot take: 小 preset 大于大 preset」引发 62 评论的辩论（https://www.reddit.com/r/SillyTavernAI/comments/1ybrskj/hot_take_small_presets_large_presets_image/）：u/fenofekas（59 赞）反驳「创造力可以，但内在世界逻辑、角色和故事一致性需要更聪明的模型，有时就是需要大 preset」；u/constanzabestest（37 赞）说「大家太执着于对抗 slop，而不是沉浸进 roleplay」。这条辩论就是我们最大的产品机会：**它的用户把一半精力花在让模型不烂上**。

**声音是被点名要的下一层** - r/KoboldAI 有人提议把 SillyTavern 做成「互动广播剧」：一个 AI 音效导演按需铺环境与拟音（https://www.reddit.com/r/KoboldAI/comments/1y8j9u8/concept_feature_idea_turning_sillytavern_into_an/）。这个需求没人满足，而**它的 cmp 式 cue 架构正好是我们已经有的地基**。

**记忆是它自己都不吹的能力** - 第三方对比文一句大实话：「SillyTavern 不记得。是我记得。SillyTavern 只是读我写好的笔记。」（https://aicompanionguides.com/character-ai-vs-sillytavern/）

KEY PATTERNS from the research:
1. 用户「毕业」到 SillyTavern 的第一动因是**模型上限 + 无审核 + 数据在自己盘上**，不是 UI 功能多 - per [r/SillyTavernAI](https://www.reddit.com/r/SillyTavernAI/comments/1y72j5j/if_you_ever_feel_dissatisfied_with_a_roleplay_in/)
2. **它把内容质量和 prompt 质量外包给了用户**，代价是社区自己都在抱怨卡「99% 是 generic + 史上最烂 prompt engineering」- per [r/SillyTavernAI](https://www.reddit.com/r/SillyTavernAI/comments/1y72j5j/if_you_ever_feel_dissatisfied_with_a_roleplay_in/)
3. **手机是它的结构性盲区**（iOS 跑不了、Android Termux 不保证、社区自己写 Pocket Tavern）- per [r/SillyTavernAI](https://www.reddit.com/r/SillyTavernAI/comments/1xze5er/st_on_phones_sucks_so_i_made_an_extension_for_it/)
4. **记忆是社区投入最大的缺口**（第三方 MemoryBooks 都到 v9 了），因为它的世界书模型要求用户先写 - per [SillyTavern-MemoryBooks changelog](https://github.com/aikohanasaki/SillyTavern-MemoryBooks/blob/main/changelog.md)
5. 装入门槛被所有第三方对比文点名：**约 3 小时安装配置 vs 托管产品 1 分钟首条消息**；ease-of-use 评分 6.0 vs SpicyChat 9.2 / Character.ai 9.5（营销站点，有偏，见 §6）- per [Arcanum RPGs](https://arcanumrpgs.com/character-ai-vs-sillytavern/)
6. 发布节奏放缓（近 3 个月两版）+ 575 open issues/PRs - per [GitHub](https://github.com/SillyTavern/SillyTavern)

```text
---
✅ All agents reported back!
├─ 🟠 Reddit: 19 threads │ 1,012 upvotes │ 277 comments
├─ 🔴 YouTube: 1 video │ 333,889 views │ 1/1 with transcripts
├─ 🐙 GitHub: 1 item │ 36,378 stars │ 575 open issues/PRs
├─ 🗣️ Top voices: r/SillyTavernAI, r/KoboldAI, r/Chatbots
└─ 📎 Raw results saved to ~/Documents/Last30Days/sillytavern-raw-v3.md
---
```

（覆盖度：Reddit 站内搜索被网络侧 403 拦掉，走归档镜像补回；X/Twitter 未启用、TikTok/Instagram 0 条、YouTube 仅 1 条、HN 0 条。这三块缺失意味着**非技术用户的声音在这份样本里偏薄**，结论对硬核用户更可靠。）

---

## 4. 市场坐标：这类产品的经济结构在重组

- **Character.AI 已申请 Chapter 11**（2026-10-12/13，特拉华中区法院，案件代理 Stretto，https://cases.stretto.com/chartech ；https://www.businesswire.com/news/home/20261012656385/en/）：约 12M MAU、人均每天 ~120 分钟，营收 FY2024 $7.4M → FY2025 $23.6M → 2026-08 约 $5.3M/月，**月运营亏损 $8-9M**，2026 年 1-8 月算力 $56.1M（占 opex 45%）；Disney 以 $20M 做 stalking-horse 竞价，前 CEO Karandeep Anand 已被 Disney 挖走当 CTO。**注意它同时背着多州关于未成年人的诉讼**（Kentucky 等，指其「 preyed on children」）。
- **跑通的单位经济**：Chai 声称 1M+ DAU、约 $120M 年化、单位经济转正（2026-10）。
- **盘子在长大**：全球 AI companion 移动端营收 2026 Q1 约 $150M，是 2023 同期的 12 倍（Sensor Tower）；Talkie ~31M MAU、MiniMax 星野 ~3.38M MAU（iOS 下载 1→5 月下滑约 81%）；全市场 225-07 累计 220M 下载、H1 2025 60M 下载（+88% YoY）、**头部 10% 产品拿走 89% 营收**、Replika 42.16M、72% 美国青少年试过 AI companion（https://afterlife.ai）。
- **自托管侧**：SillyTavern 34,430~36,378 stars、300+ 贡献者、健康分 99；唯一的同类开源对手 Lobe Vidol（991 stars）**已归档** → 它是自托管 roleplay 前端的唯一活口（https://selfhostindex.ai、https://aipotluck.org）。

**对我们的含义**：中心化 companion 死于「算力成本 + 免费用户 + 合规风险」。SillyTavern 死于不了是因为它把算力外包给用户自己。我们的成本结构介于两者之间，所以 **单用户算力预算是产品设计的硬约束**，不是运营细节；而合规（内容安全、未成年人、模型来源）必须当成留存基础，c.ai 的 $8-9M/月亏损不是它死的唯一原因，诉讼才是压垮的杠杆之一。

---

## 5. 生态全盘点：官方 71 个仓 + org 外的第三方生态

数据口径：GitHub REST API 于 **2026-12-04** 一手拉取（org 全仓 `SillyTavern/*` 71 个、Content 索引、search 查询、逐仓 star/pushed/license），社区侧为 search + 站点核对；凡 web 来源的规模数字都标注「未核」。

### 5.1 官方 org 的真实结构：一个 36k 主仓 + 一圈 15★ 的配件

| 统计 | 数字 |
|---|---|
| org 仓库数 | **71**（含 2 个 fork 依赖 `showdown` / `transformers.js`、4 个模板、2 个 archived） |
| star 总量 / 主仓占比 | 39,514★ / 主仓 36,380★ = **92.1%**；其余 70 个仓合计只有 **3,134★** |
| 非主仓 star 中位数 | **15★**；**43 / 70 个仓不足 20★**（最高的是 Extras 708★、Launcher 606★、Docs 192★、Timelines 129★） |
| 许可分布 | **AGPL-3.0 × 60**、GPL-3.0 × 5、MIT × 5、Apache-2.0 × 1 → 整圈 copyleft，我们只能在**格式/规范**层互通 |
| 活跃度 | 近 12 个月有 push 的 **40 个**；休眠 >12 个月 **31 个**；archived：`Extension-ChromaDB`、`Extension-Variables` |
| 主仓发布节奏 | 1.19.1（2026-11-19）→ 1.19.0（09-14）→ 1.18.0（05-03）→ 1.17.0（03-28）→ 1.16.0（02-14）：**2026 全年 5 个 release，间隔从 6 周拉到 19 周**（2025 年同期是 1.12.x 十个补丁） |

**它自己维护的「产品能力」扩展大量已停更**（这解释了为什么社区要另起炉灶）：

| 官方扩展 | star | 最后 push | 状态 |
|---|---|---|---|
| `SillyTavern-Extras` | 708★ | 2024-12-10 | README 顶标 **[OBSOLETE]**，官方 2024-04 宣布停止 |
| `SillyTavern-Timelines` | 129★ | 2024-06-24 | 休眠 |
| `Extension-Live2d` | 90★ | **2024-06-28** | 休眠（我们视觉轴的直接对标物已死） |
| `Extension-Objective` | 41★ | 2025-06-07 | 被社区 `ForgottenGlory/ST-SuperObjective` 38★ 取代 |
| `Extension-Idle` | 37★ | **2025-03-08** | 主动性这条线官方已弃 |
| `SillyTavern-PushNotifications` | 26★ | 2024-05-24 | 休眠（主动触达能力在官方侧死掉） |
| `Extension-Audio` / `Extension-Blip` | 24★ / 13★ | 2025-06-14 / 2025-08-26 | 休眠（声音场景层无人维护） |
| `Extension-Speech-Recognition` | 12★ / **fork 29** | 2025-12-20 | 唯一的 STT 面，star 极低但 fork 高（人人自己改） |

**Extras 没有继任项目 —— 它的功能被吸进单体主仓**：图像 caption 改为「Multimodal API / **transformers.js 跑在 ST 自己的 Node 进程里**（默认 `Xenova/vit-gpt2`）/ Horde」三选一；Vector Storage / Data Bank（RAG）自 ≥1.12.0 内置，用 Vectra 库 + 默认 `jina-embeddings-v2-base-en` ONNX 自动下载，**默认关闭**，embedding 存成 JSON。这是一次「独立服务 → 吸收进主仓」的架构转向，对我们读它的能力盘点很关键：**老笔记里「它需要 Extras 才有 RAG/caption」已经作废**。

**官方目录层（`SillyTavern-Content` 53★）的实际面积**：`extensions.json` 66 条（org 自家 43 + 第三方 23）、`index.json` 100 条资产 = **环境音 11 + BGM 14 + 打字音效 3 + 角色卡 6**；`highlight.json` 只置顶 1 项。提交门槛写在 README 里：自由许可、跟最新 release 兼容、有文档、**「需要 server plugin 的一律不收」**。也就是说：官方既不做内容供给（**出厂目录只有 6 张卡**），也不给服务端能力开分发通道。它的 function-calling 面积只有 6 个 `tool: true` 扩展（Dice / WebSearch / Weather / RSS / Spotify / World Info Function Call）。

**扩展 API 契约面**在三个模板仓里：`Extension-WebpackTemplate`、`Extension-ReactTemplate`、`Plugin-WebpackTemplate`，加 2026-11-15 新建的 `Extension-ProviderExample`（0★）—— 主仓在补「自定义模型通路怎么写」的示例，说明这是它当前正在动的方向。服务端 plugin 契约是 `init(router)` + `info{id}`，路由挂 `/api/plugins/{id}/{route}`，**必须 `enableServerPlugins: true` 且完全无沙箱（全文件系统权限）**。

> 判断：**不要把「扩展生态」当成它不可逾越的护城河**。71 个仓里 92% 的星在主仓，配件层中位 15★、三分之一休眠、关键能力（Live2D、Timelines、Idle、Push、Audio）无人维护。它真正不可逾越的是三件事：**互通格式、prompt 构造层、社区分发渠道**。

### 5.2 org 外的第三方生态：能量在哪几层（按 star 与产品意义）

**A. 脚本即平台 —— 比官方那套大一倍**
`N0VI028/JS-Slash-Runner` **1,500★（2026-12-04 仍在推）** 是整个生态最大的单个扩展：中文「酒馆助手」，把卡变成**自带前后端的小应用**（配套模板 `StageDog/tavern_helper_template` 189★、挂在卡上的项目 `TonyDG233/ST_Ark_StatusBar`）。org 自家的 STScript 工具链被压过（社区 `LenAnderson/SillyTavern-LALib` 101★ 但 2025-05-31 已死）。

**B. 记忆 —— 竞争最激烈的一层，也是需求最真实的一层**
`muyoou/st-memory-enhancement` **1,559★**（表格式结构化记忆→prompt，自建文档站 + QQ 群）、`aikohanasaki/SillyTavern-MemoryBooks` 336★（聊天→世界书）、`haide-D/EchoCore` 271★、`SenriYuki/SillyTavern-Horae` 212★、`Lodactio/Extension-Summaryception` 194★、`qvink/MessageSummarize` 171★、`pixelnull/DeepLore` 97★（**从 Obsidian vault 检索的世界书引擎**）、`senjinthedragon/Smart-Memory` 81★（2026-12-03 活跃，多层记忆 + 关系叙事）、`bal-spec/sillytavern-character-memory` 79★（**自动抽取每角色的结构化记忆**）。生态外还有 `LucieEveille/kiwi-mem` 361★（把记忆做成 **OpenAI 兼容代理网关** = 记忆当网络服务卖）与 `Laumss/loominary` 460★（「对话不该活在滚动条里」，跨 Claude + ST）。已死的：`ReMemory` 61★（2025-11-01）。**没有一个做成了「默认就好用」**，全是插件 + 手工配置。

**C. 原生壳与重写 —— 对我们威胁最直接的一层**

| 项目 | star | 最后 push | 性质 |
|---|---|---|---|
| `Darkatse/TauriTavern` | **2,531★** | 2026-12-04 | Tauri/Rust 重写，官方称支持 Win/mac/Linux/**Android/iOS**，自带文档站 + 发布节奏 + 5 语言 README |
| `funnycups/Luker` | 597★ | 2026-12-03 | 「Better SillyTavern」，**自己发布前端/服务端/卡开发者三套插件 API 文档** —— fork 在扩展 API 面上竞争 |
| `jialmaster/SillyDroid` | 413★ | 2026-12-01 | **安卓直装 APK**（内置离线 runtime，从上游 tag CI 构建），许可改成 **PolyForm Noncommercial** |
| `MiaoWuNYA/rikkahub-sillytavern-android` | 269★ | 2026-11-26 | 原生安卓：无损导入卡 + **RAG 记忆 + 主动信息 + AI 群聊 + 插件系统** |
| `heshengtao/super-agent-party` | 2,864★ | 2026-10-27 | 「self-hosted neuro-sama + openclaw」一体化陪伴 |
| `SillyBunnyTeam/SillyBunny` | 165★ | 2026-12-04 | Bun 运行时 + 首页教程 |
| `Sanitised/ST-android` / `print-yuhuan/SillyTavern-Termux` | 141★ / 134★ | 2026-10 / 2026-12 | 移动端壳 |
| `miaoxworld/NativeTavern` | 127★ | 2026-11-28 | **专门重写成原生 iOS/Android** |
| `zhaiiker/SillyTavernchat` | 216★ | 2026-11-29 | ST 1.15 + **游客注册登录 + 一键云分享卡 + 社区页**（把单机工具改多租户社交） |
| `brabro1/SillyTavern-PocketTavern` | 23★ | 2026-12-04 | 只改 UX 不动数据：底部五 tab、**可用安卓返回手势**、全屏面板；Reddit ~+146 |
| `fatsnk/forksilly.doc` 181★ / `MoRead` 145★ / `Aegis-plus/…-Android` 57★ | | | 同一方向的其它壳 |

**D. 独立前端把「格式」当数据层直接吃掉（约 2,600★ 的 DSH 家族）**
`flizzywine/dsh-tavern` **1,855★（2026-12-04）** 明确宣称兼容 人物卡 / 世界书 / 预设 / 正则美化 / MVU / **酒馆助手脚本**，「导入就能玩」，并宣称 ~10s/轮 + >95% 缓存命中；加 `dsh-nexttavern` 261★（长篇记忆 + 关键词/语义混合检索 + 交互式编卡）、`dsh-liketavern` 243★、`dsh-agent-rp` 218★（「ST 迁移 + 下一代 Agent RP」）。**没有一个字来自 ST 代码，全部把 ST 的文件当 interchange 层。** 同族还有 `enclavum/otaku` 170★、`LettuceAI/app` 169★、`bilimited/sillyChat` 158★（Flutter）、`syfr512/SweetrollLM` 153★、`CicaTavern` 127★、`5235aa-web/Pebble_companionchat` 105★、`ackness/covel` 84★。

**E. 编卡工具链已经饱和**
`andclear/piney` 349★（卡 + 世界书 + 正则 + 美化 + 图库工作站）、`HiUnikitty/Nika-Character-Studio` 312★（编卡器 + 复刻聊天）、`Anastasia2372/sillytavern-cardforge` 247★、`easychen/airole` 130★（**从一张图生成卡**）、`jiuci18/st_cardplus` 96★、`lenML/CCEditor` 46★、`bigsombar/character-card-studio` 35★（V3 卡 + 世界书一体，2026-12-03）。参考实现库 `kwaroran/ccardlib` 9★ **已死 2024**。

**F. 形象/渲染：org 侧在烂，活人在 ST 外面**
org `Extension-Live2d` 90★ 死在 2024-06-28、`Extension-VRM` 66★（2026-01-20）。社区用**表情层**补：`deepratna-awale/Emotica` 93★（2026-12-03，28 情绪换脸 + 保持状态）、`BelowSubway/SillytavernExpressionCreator` 49★、`JGRFW/ComfyUI-CharacterCardStudio` 200★（ComfyUI 生成卡参考图）。真正的 Live2D 陪伴产品在 ST 外：`jofizcd/Soul-of-Waifu` **1,499★**（桌面 Live2D RP）、`MuBai-He/ChatWaifu-NEXT`（2026-12-04，**local-first 实时角色 runtime：语音 + Live2D + 记忆 + Runtime Skills**）、`waifu-companion` 43★。

**G. 语音 / 实时通话：整个生态没人建成**
搜 `sillytavern voice` **总共只有 65 个仓**。最强的是 `adventists-ai/sophon-sillytavern` **11★**（Sophon-Realtime 全双工）、`phonecall-mint` 3★、`ST-Hands-Free-Voice` 2★。健康的部分全在 ST 外面的 TTS 服务：`remsky/Kokoro-FastAPI` **5,761★**、`erew123/alltalk_tts` 2,477★、`xtts-api-server` 596★（2024-07 死）。**「实时语音陪伴」在它的生态里是真空白，这条我们最干净。**

**H. 主动性 / idle：同样空白**
org `Extension-Idle`（37★）休眠；社区只有 `mattjaybe/EchoText` 49★（给角色发私信）和 CN 原生客户端的「主动信息」内建功能。**没有独立的主动陪伴产品。**

**I. 内容分发渠道正在重组（2026 年的定义性事件）**
- **Chub.ai**：仍在线，自称 ~5M 活跃 / 50k+ 卡（来源是推广镜像页，**未核**）。**2026-05-15 TOS 重写且追溯适用** → 创作者公开告别出走；年龄核验造成 **分区 geo-block**（EU/UK/AU/DE/FR 隐藏 NSFW+NSFL，加拿大/韩国/瑞典隐藏 NSFL，美国怀俄明/佛罗里达等按州切），受影响用户看到卡显示「已删除或私有」；社区另传「crypto-only」为出走推手。
- 承接方 **Botbooru**（botbooru.com，标 "BETA 6.61"）：吃 V2 PNG / APNG / lorebook，有标签+审核+黑名单过滤；Marinara 侧引述「chub 政策变动后变得相当流行」（**无流量、无变现、无版本化 API 契约，规模不可核**）。
- **RisuRealm**（RisuAI 的商店，REST `/api/v1/download/:format/:id` 支持 `png-v3`/`json-v3`/`charx-v3`）；**RisuAI 自身流量 1.2M（2026-02）→ ~435K（2026-08）≈ −65% YoY，约 84% 用户在韩国**，且 2026-09-10 前端域名迁移 **没有迁移浏览器存储数据 = 真实用户数据丢失事件**。
- **CharacterArchive 已关**。社区工具：`city-unit/SillyTavern-Chub-Search` 56★（2025-12-14 停）、`ungabunga55/chararchive`（本地浏览一个 **~50 万卡 dump**）。

**J. 订阅桥：2026 Q4 出现的新经济信号**
`LukaTheHero/SillyTavern-Subscriptions` 11★ + `SillyTavern-ClaudeSubscription` 11★（走 Claude Agent SDK 路由）+ `Xerxes-2/sillytavern-claude-oauth` + `lumenastrum/kotatsu-public` 24★（**内建 Claude 订阅桥的 fork**）—— 一批十月到十二月新建的小项目在做同一件事：**用现成的 Claude / ChatGPT / Gemini 席位跑酒馆，拆掉 API key 成本墙**。（另：网传「SillyTavern-Subscriptions 180★」不实，真实是 11★。）

**K. 社区基础设施与体量**
官方 docs（`SillyTavern-Docs` 192★，2026-11-15）+ 中文民间译站 `intellecat/SillyTavern-Docs-ZH` 129★；社区目录 **tavernary.org**；GitHub 上 topic `sillytavern-extension` **313 仓**、名字含 sillytavern 的仓 **2,983**、关键词命中 **5,926**；`r/SillyTavernAI` **136k–138k 订阅，一年 +72k（≈翻倍）**（GummySearch 2026-11-10）；Discord **~78.7k**（SimilarLabs 单源，未核）；**官方无托管版**，第三方代跑：**SillyTavernOnline $4 首月、之后 ≥$8/月**（私有实例、闲置休眠、OpenRouter 内置且 key 留在客户端）、SillyHost / DINAO ~$9/月起；`sillytavern-ai/sillytavernai` 33★（中文「免搭云端酒馆」）。元索引 `DasterProkio/awesome-ai-companion` **1,331★**（开源 companion / 桌宠 / 长期记忆 / **主动聊天** 全品类地图，值得一读）。

**L. 上游模型链（它踩的地板）全部健康**
`ollama` 189,092★、`llama.cpp` 137,241★、`vllm` 98,192★、`oobabooga/textgen` 47,758★（**text-generation-webui 已改名并从 webui 转成「本地 LLM 桌面应用」**）、`koboldcpp` 12,446★、`tabbyAPI` 1,545★（2026-12-03 活跃）。

### 5.3 格式互通链：谁在读写同一份卡

| 层 | 事实 |
|---|---|
| **规范无人守护** | V2 spec `malfoyslastname/character-card-spec-v2` **204★，最后提交 2023-06-22，无 LICENSE 文件**；V3 `kwaroran/character-card-spec-v3` **118★，最后提交 2024-07-20**，实质由 RisuAI 作者一人维护；**CharX 找不到权威独立仓**（它定义在 V3 里：ZIP 容器，根 `card.json` + `assets/`，靠 `embeded://` / `__asset:` / `data:` URI 引用，类型 `icon`/`emotion`/`x-risu-asset`；实现在 RisuAI `src/ts/process/processzip.ts`、npm `@character-foundry/charx`、npm `risupack`、crates.io `chara_card`，RisuAI 还发 **CharX-in-JPEG**）。已经有分叉：`Bronya-Rand/Prom-Spec-V3` 8★（重写版 V3）、`BasedInn/Unified-CharacterCard-Specification` 2★（试图合并 v1–v3） |
| **对等前端** | `kwaroran/Risuai` **1,888★**（2026-12-04，GPL-3.0，v2026.10.295 仍在发）、`Pasta-Devs/Marinara-Engine` **809★**（**内置跨 Chub + Botbooru + RisuRealm 的卡库浏览器**）、`agnaistic/agnai` **797★**（多用户多 bot，2026-12-01 活跃）、`TavernAI-v1` 2,704★（祖先线）、`KoboldAI-Client` 3,967★（名义活着，README 已把 GGUF 用户推给 KoboldCpp） |
| **卡的入料管道** | 小说 → 卡（`ghostboyfriends/sillytavern-Novalcard` 149★）；ComfyUI → 卡参考图（200★）；Character.AI → 卡；Mufy 导出 268★；Obsidian → lorebook（DeepLore）；**coding agent skills 写卡/世界书**（`echo-xianyu/worldbook-skill` 223★、`LiarMTTT/TavernWeave` 249★、`pearyj/sillytavern-cards-skill` 27★）；卡 → 可运行 runtime（`Xerxes-2/tavern2agent` 118★「把卡编译成事件驱动叙事 runtime」） |
| **桥接（实时互操作）** | `AyeeMinerva/…-ChatBridge` 49★（**WebSocket 双向实时桥**）、Telegram 连接器 57★（停）、MCP 官方向那对（`bmen25124` MCP-Client 100★ / MCP-Server 52★）**冻结在 2026-06-09**，活的是 `fannnnnnn5822/tavern-tanuki` 39★（2026-12-02，让 coding agent **既管理又玩**一个运行中的 ST） |

### 5.4 这张生态图对我们的判断

1. **「扩展生态」不是它的护城河，格式和分发渠道才是。** 配件层 92% 的星不在它身上（主仓占 92%）、中位 15★、31/71 休眠。追扩展数量没有意义；追 **它的内容在哪流通**（Chub→Botbooru、Reddit、Discord、CN 的 QQ/B 站）才有意义。
2. **卡格式已经脱离 SillyTavern 本身，变成这个品类的事实 interchange 层。** DSH 家族 ~2,600★ + 十几个原生前端 + 6 个编卡器 + agent skills 都在读写同一份文件，且**没有一条链路依赖 ST 代码**。含义有两面：(a) 支持卡格式是自托管 RP 市场的**入场券**，不做就同时缺席所有这些渠道；(b) 「能导入卡」本身已经没有差异化 —— 供给面有 15+ 个成熟工具。我们唯一可能的差异是**导入之后**：质量门禁、合规审查、服务端可运行性（把卡喂进我们自己的 cmp/引擎/衣柜契约），以及导入后 7 日留存。
3. **规范无守护者 = 机会，也是我们必须守的纪律。** 可以做：导入侧对 V2(`chara`)/V3(`ccv3`)/CharX(ZIP) 三形状做**宽容解析 + 版本探针**、导出 V2/V3。不可以做：发明第四种私有卡格式当默认。前车之鉴很具体 —— RisuAI 自定 `module-risu-v1`/`preset-risu-v1` 之后流量 −65%，已经有第三方（`Haven-AI-Companion/haven-card-studio`）在 Android 上同时支持 V2/V3 和自定「Haven」spec。**私有格式的尽头是孤岛。**
4. **诚实修正：移动端不是它「结构上进不去」的门。** TauriTavern 声明 iOS + Android 原生、`NativeTavern` 专门重写原生 iOS/Android、SillyDroid 已发直装 APK（413★）、`rikkahub` 已经把 **RAG 记忆 + 主动信息 + AI 群聊**做到安卓原生。我们的移动空窗**正在关闭，窗口期是季度级，不是年级**。原来的「iOS 是它进不去的门」应降级为「我们有先发，但不是无人区」。
5. **它生态里最热的层（记忆，1,559★ 插件 + 十几个同类）恰好是我们产品形态最强的地方**，而且全生态没有一个人把记忆做成「默认就好用」。这把 P0 的 pgvector 那一刀从「补功能」提升为「抢一个需求真实、竞争全手工的位置」。
6. **它生态里彻底空白的两层（实时通话：65 仓、最强 11★；主动性/idle：无独立产品）正是我们两条领先所在。** 这两条不需要追任何人，需要的是把体验做扎实并守住。
7. **不要依赖外部卡源做产品假设。** Chub 一次 TOS 地震就导致创作者迁移、分区 geo-block、CharacterArchive 关停、承接方 Botbooru 连 API 契约都没有。任何「社区内容供给」功能必须有源不可用的降级路径，且不把任何单一站点当稳定接口。
8. **成本敏感度比预想更高。** 一批订阅桥项目在拆 API key 成本墙，说明这个品类对按 token 付费极度敏感。对我们的含义：单用户单轮成本预算是硬约束（与 §4 一致），并且「是否允许用户自带模型凭证（BYOK）」值得单独裁决 —— 它同时是成本出口和渠道入口。
9. **注意 fork 的方向：重写格式、不 fork 代码。** TauriTavern 在重写壳、DSH 在换 runtime、CN 客户端在换产品形态。真正的竞争集不是「ST 的 fork」，而是「说同一种文件格式的独立产品」—— 我们如果只做导入器，就是在给这些产品提供数据兼容，而不是抢它们用户。

---

## 6. 它的软肋清单（= 我们的机会，按可利用程度排序）

| # | 软肋 | 证据 | 我们能不能吃 |
|---|---|---|---|
| 1 | **安装/接模门槛**：Node + Git + clone + 起服务 + 另配 LLM 后端 + 长期 `git pull` 维护；ease-of-use 6.0 vs c.ai 9.5 | [sillytavern.eu](https://sillytavern.eu)（卖托管替代的厂商，有偏）、[AllAboutAI](https://allaboutai.com)、[Arcanum](https://arcanumrpgs.com/character-ai-vs-sillytavern/) | **直接吃**：我们的 3 分钟开聊就是它的不可能 |
| 2 | **效果好坏取决于用户是 prompt 工程师**；preset 大小辩论、对抗 slop 的执念 | [r/SillyTavernAI preset 辩论](https://www.reddit.com/r/SillyTavernAI/comments/1ybrskj/hot_take_small_presets_large_presets_image/) | **直接吃**：把质量做成服务端默认 + 自动护栏 |
| 3 | **官方移动端仍不可用**（FAQ 明确 iOS 跑不了、Android 走 Termux），但**社区已在补**：TauriTavern 声称 iOS+Android 原生、SillyDroid 已发直装 APK、NativeTavern 专做原生重写（见 §5.2-C） | [Pocket Tavern 帖](https://www.reddit.com/r/SillyTavernAI/comments/1xze5er/st_on_phones_sucks_so_i_made_an_extension_for_it/) + [FAQ](https://docs.sillytavern.app/usage/faq/) + §5.2 | **仍是主场但要抢时间**：空窗是季度级，不是年级 |
| 4 | **没有语音输入、没有实时通话**（STT 只有服务端端点，无出厂 mic UI；官方 STT 扩展 12★） | 源码盘点（`src/endpoints/speech.js` 有 `/recognize`，前端无采集）+ §5.2-G（全生态 voice 只有 65 仓、最强 11★） | **已领先且生态无人追**：守住并做成可感知差异 |
| 5 | **记忆靠用户写笔记**；社区插件是最热一层（1,559★ 记忆插件 + 十几个同类），但**没有一个做成默认好用** | [对比文](https://aicompanionguides.com/character-ai-vs-sillytavern/) + §5.2-B | **直接吃**：我们已有画像/ProfileDoc，缺向量召回 |
| 6 | **内容质量极低**（社区自认 99% generic） | 本月热帖顶评 | **直接吃**：策展 + 卡质量门禁是它结构上做不了的（它没有官方目录） |
| 7 | 无消息全文搜索、无嵌套文件夹、无离线 PWA、无协作/社交/云同步 | 源码盘点 | 低成本快速补齐（搜索我们也没有） |
| 8 | 发布节奏慢、575 open issues、单页 8k 行 jQuery UI | GitHub | 结构性，不必对标 |

---

## 7. 我们 vs 它：能力对照

| 能力轴 | SillyTavern 1.19.1 | 我方现状 | 判定 |
|---|---|---|---|
| 模型接入广度 | 45 通路 + 62 secret + 自定义端点 + 采样/logprobs | 服务端固定选模，用户无旋钮 | 它强（但非用户价值，是极客价值） |
| 提示词构造 | 世界书 6,408 行 / 288 命令 / 76 宏 / 34 模板 / AN 深度注入 / prompt 逐块 token 视图 | **服务端 slots 同构已实现，用户零可编辑，世界书内容为零** | 它强，差在「可编辑」而非「有管道」 |
| 角色卡生态 | V2/V3/CharX 读写 + chub 导入 + 批量编辑 | 读 V2 形状；**无导入 / 无创作 / 无编辑** | **明显缺失** |
| 会话塑形 | swipes + 分支 + checkpoint + continue/impersonate + 群聊 4 策略 | companion 只有 regenerate；AgentChat 已有 alt_group 翻页 | **明显缺失**（但零件已有） |
| 记忆 | 词法世界书 + 向量扩展（9 provider）+ 摘要扩展 + Data Bank | **三层产品形态（记忆事实/画像/ProfileDoc）+ 时间线 + 主动消息**，但召回纯词法、pgvector 未接 | 形态我们领先，召回层落后 |
| 主动陪伴 | 无 | 收件箱 / 问候 / 来电偏好 / quiet hours / 频次上限 / 提醒 / 动作确认卡 | **我们领先** |
| 实时语音 | 无通话；TTS 28 provider、**STT 无出厂 UI** | LiveKit 自建 SFU + Volc ASR/TTS + **barge-in 打断**（半双工 + 取消契约 + 字幕截到实际播出字数） | **我们领先**（但不是全双工） |
| 协议与可观测 | 无同类 | `cmp.cue/ctl/in/tel` 类型目录 + 投递等级 + hello 能力协商 + **降级阶梯 L0-L4 已接线** | **我们领先** |
| 形象/渲染 | 资产管道 + 第三方 Live2D/VRM 扩展 | 引擎注册表 SIMPLE/LIVE2D/DUIX/TAO_AVATAR/VRM/SPINE/TALKING_HEAD/RIVE（Rive 只 `debugImplementation`，release 里无类），出厂默认分层立绘 + 口型；衣柜 6 轴（2 轴卡素材）；**24 条舞台特效（25 个资产）但默认 simple 舞台没有 fx 层**；相机贴纸 lab 门后 + P0 缺陷 | 能力它没有、我们有，**但生产送达有问题** |
| 触摸/交互 | 无 | 触摸区客户端实现 + `control.input` 上行；**服务端 touch_zones 载荷未消费** | 我们领先（半成品） |
| 平台 | Web（响应式）+ Electron/Colab/Replit；iOS 跑不了 | **Android 原生**（无 iOS） | 我们强在移动，缺 iOS |
| 多用户/账号 | opt-in 账号 + SSO + CSRF + 备份；**无自助注册、无云同步、无社交** | 账号制 Bearer、按 (user, role) 隔离记忆、consent、账号注销 | 我们更接近消费产品 |
| 消息搜索 | **没有** | companion 没有 | **两边都缺，平手，我们可先补** |
| 内容安全 | 无审核层，主动关 provider safety | 有 consent / 注销 / 动作确认，但盘点未见完整内容安全层 | **共同风险区**（c.ai 前车之鉴） |
| 成本结构 | 算力全在用户侧 | 全在我们侧（曾测 join 10-15s、召回中位 4.33s、TTS 首帧中位 7.2s、修复前首轮首音 25-32s；1 vCPU 机器） | **我们的硬约束** |

---

## 8. 我们缺失清单（按「值得做的先后」排，不是按严重程度）

**A 类：已经有但送不到用户手上（最贵的缺失，因为钱已经花了）**
1. 默认 simple 舞台**没有 Lottie fx 层**（fx 只存在于 `DigitalHumanLabHost` 里）→ 所有默认 her 绑定的用户看不到 24 条特效。
2. 相机贴纸/PIP：lab 门后 + 两个 P0（PIP 黑屏 GL 舞台 / 关闭 ~3s SIGSEGV）。
3. 引擎选择：所有默认 her 绑定是 `simple`，所以生产实际落地在分层立绘；**live2d 的生产管线已通**（`resolveCallStage` 按已发布 her 的 `renderer` 自动选，只有手动引擎菜单在 lab 门后），待实机验收。Duix/VRM/Spine/TalkingHead 是 lab 实验；Rive 只 `debugImplementation`。WebView 舞台已被明确禁为生产渲染器（Live2D+fx 时 CPU 146%）。
4. 服务端 `touch_zones` 载荷已在契约里，端上 mapper 未做。
5. 文本回复模式只静音本地，服务端仍合成（钱照花、用户没得到「别念」）。

**B 类：它有一等公民能力、我们完全没有**
6. **备选回复（swipes）+ 分支 + checkpoint**（companion 面）。
7. **角色卡导入 / 导出 / 用户创作**（V2/V3 + CharX 互通）。前置债：我们有**三套角色 id 宇宙且无映射表**（旧 Java `setting_character` 自建人设 / Chat tab 283 个 `roleId` / companion `characterId`），且自建人设 CRUD 其实已有、只是搁浅在旧 `/vvv` 链路上（`AgentBackedChatRepository.kt:37` 注释）。卡导入应接这条线并顺手统一 id，而不是造第四套。
8. **世界书可编辑 + 有内容**（现在是零内容）。
9. **群聊 / 多角色同场**。
10. prompt 透明化（逐块 token 成本、为什么她这么说）。
11. 采样/温度等旋钮（**故意不做**，见 §9）。

**C 类：两边都缺，谁先补谁白赚**
12. 聊天消息全文搜索。
13. 离线/弱网可用（它没 service worker；我们没本地缓存历史）。
14. 内容安全与可解释的策略层（见风险）。

**D 类：它没有、我们也不必防的能力**（避免误投资源）：45 条模型通路、自定义请求模板、宏语言、STscript、Electron/Colab 部署面、主题生成器、user.css。

---

## 9. 怎么超越：分层打法

### 明确「不做什么」（比做什么更重要）

- **不做 preset/宏/STscript 面板**。那是它 452 位贡献者和 3 年社区堆出来的资产，AGPL 让我们连抄都不能抄，抄了也守不住。我们的对位是「**自动的好**」：服务端自动选策略、自动护栏、自动摘要，把它的用户现在手动做的事变成默认。
- **不与它比「模型通路数量」**。它的通路是用户自带算力，我们的通路是成本。
- **不做它的社区形态（git 装扩展）**。若要做可组合性，做「数据/资产包 + 白名单 + 沙箱」，不做任意代码执行（我们的服务端插件路径等于给自己开 RCE 面）。

### P0（4-6 周）：把已有的东西送达 + 把语音体验的地板抬起来

理由：我们唯一的结构性领先是实时语音与视觉陪伴，但**当前实测时延让这个领先不可感知**（历史测量：room join 10-15s、pre-cue 召回中位 4.33s、TTS 首帧中位 7.2s、修复前首音 25-32s；测量环境与口径见 `f16-*` 测量系列笔记，均为 2026-11 单 vCPU 机器数据）。任何「超越」叙事在 25 秒首音面前都不成立。

1. **默认舞台接 fx 层**（A1）：把 LottieFxLayer 从 lab host 移到 `LayeredAvatar` 分支。已有 24 条特效 + 降级策略 + 测试钉子，改动面小、感知收益最大。
2. **时延三刀**：room join（prewarm 未解，F16-B1 仍 BLOCKED）、召回（见 P0.3）、TTS 首帧（流式化已部分改善，需复测确认当前值）。目标先给「首音 < 3s」的量级指标，再谈 1.5s 设计目标。
3. **接 pgvector 做向量召回**（pgvector 已装、mem0 已 vendor，欠的正是这一步）：保留画像/ProfileDoc 作为产品前台，把召回从词法换成向量 + 词法混合。**这是「它不记得、我们记得」的可宣传差异点**，也是用户迁移的第一理由。
4. **相机贴纸两个 P0 收干净**（黑屏 + SIGSEGV），然后才谈放量。

### P1（1-2 个季度）：把它的内容供给和导演权接到我们产品形态里

5. **ST V2/V3 角色卡导入导出**（格式互通，代码自写）。这一刀把它的整个社区内容池变成我们的供给，同时是我们 4 角色天花板的最小成本解法。注意做**导入侧质量门禁 + 合规审查**（社区卡大量是成人向/低质）。
6. **companion 面接 swipes/备选回复 + 分支**：复用 AgentChat 已实现的 `alt_group` 服务端机制。这是把它的 power user「毕业路径」变成我们的「深度路径」。
7. **世界书给用户可编辑的一层**（不是 6,408 行的全功能，而是「她记得的世界」条目 CRUD + 开关 + 生效位置），配合 P0.3 的向量激活。
8. **iOS + 原生体验抢时间**（原判断「iOS 是它进不去的门」**已被 §5.2-C 推翻并降级**：TauriTavern 2,531★ 声称 iOS+Android 原生、`NativeTavern` 专做原生重写、`rikkahub` 已在安卓原生做 RAG 记忆 + 主动信息 + AI 群聊）。我们的差异不在「有原生 app」，而在**实时语音 + 视觉绑定 + 服务端托管**这三件它们都没做的。窗口是季度级，排在 P1 但时间敏感度最高。

### P2（差异化增量，低风险高辨识）

9. **声音场景层（「互动广播剧」）**：社区已点名要（r/KoboldAI 提案），我们已有 `cmp.cue` 类型化 cue 通道 + 特效降级阶梯，加环境音/拟音 cue 是同一架构的延伸，**SillyTavern 做不到（没有实时呈现层），托管产品也没做**。
10. **群聊 / 多角色同场**：它有（4 种激活策略），我们没有；我们的 her 绑定让它在视觉上能做得比它的纯文本群聊强一个量级。
11. **策展 + 卡质量评测**：它的社区自认内容「99% generic、最差 prompt engineering」。我们做官方策展 + 自动评测门禁（人设一致性、复读率、slop 率），这是它结构上建不了的（没有官方目录层）。
12. **消息全文搜索**：两边都没有，一周量级，白赚。

### 度量口径（别只看 DAU）

- 时延三指标（join / 召回 / TTS 首帧）与首轮首音：语音陪伴的留存地板。
- 「记忆命中被用户确认为相关」的比率（我们记得的证据），以及**用户删除记忆的比率**（记忆错了的证据）。
- 卡导入数 / 导入后 7 日留存：验证「接社区内容供给」这条路是否成立。
- 每用户每轮算力成本：c.ai 的死因就是这条曲线。

---

## 10. 风险与纪律

1. **AGPL-3.0**：任何 SillyTavern 启发实现必须自己写；只互通**格式/规范**（卡 V2/V3、CharX），不移植代码，也不把它的扩展当依赖。
2. **Live2D Cubism 授权**：Expandable Application 条款报价 ¥50k 初始 + ¥240k/年 + 5%（见 her 包相关笔记）。走自定义/衣柜深度前必须把这笔算进模型；her 包保持 renderer-neutral 是对的。
3. **内容安全是生死线**：c.ai 破产案里诉讼与监管参与度是关键杠杆；SillyTavern 则完全无审核层（还主动关 provider safety）。我们的差异必须是「有陪伴、有边界」，并把边界做成可解释的产品能力（年龄门、内容分级、危机干预路径），不是藏在风控里。
4. **成本曲线**：45% opex 在算力这一条会同时杀死托管 companion。任何「超越」动作要附带单用户单轮成本预算，不接受「效果优先、成本后说」。
5. **时延数字要复测再用**：本报告引用的 4.33s / 7.2s / 25-32s 是 2026-11 特定机器与口径下的测量，不是当前状态断言。

---

## 11. 一页版

- 它的产品本质：**把模型上限、内容供给、prompt 质量三件事全部交给用户，换来零成本分发与极客忠诚**。它赢在互通格式 + prompt 层 + 扩展生态，输在装机门槛、手机、语音、记忆自动化、内容质量。
- 我们的位置：**把工程藏进服务端 + 实时语音 + 视觉绑定 + 主动陪伴**，天然对位它的五个软肋（门槛 / prompt 负担 / 手机 / 语音 / 记忆）。
- 超越的路径不是做更多面板：**先把自己已有的东西送到用户手上（fx 层、贴纸、live2d、触摸区），再把语音时延抬到可信区间，然后把记忆召回从词法换成向量，最后用卡格式互通 + 策展把它的内容供给接进来。**
- 不追它的 prompt 复杂度、不追模型通路数、不做任意代码扩展。
