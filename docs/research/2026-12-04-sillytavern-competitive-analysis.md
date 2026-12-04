# SillyTavern 产品调研：它凭什么赢、我们缺什么、怎么超越

日期 2026-12-04 · 证据窗口 2026-11-04 ~ 2026-12-04（社区数据）· 一手盘点 SillyTavern 1.19.1（本地 checkout `82b64a45`）· 我方盘点基线 `origin/weifu-refactor`

## 0. 结论先行

1. **SillyTavern 和我们不是同类产品，是同终点的两条相反路径。** 它的定位写死在 README 里：「LLM Frontend for Power Users」，还有一句「陡峭的学习曲线本身就是乐趣的一部分」。它是零托管、零遥测、免费的自装机壳；我们是账号制移动端 + 服务端黑盒。我们真正的竞争窗口不是「面板比它多」，而是它的两个结构性痛点：**装起来要 3 小时**、**效果好全靠用户自己当提示词工程师**。
2. **它真正的护城河不是功能多，而是三样东西**：角色卡格式互通（V2/V3/CharX + chub 导入 → 社区内容供给无限）、提示词构造层（世界书 6,408 行 + 288 条 STscript 命令 + 76 宏 + 34 上下文模板）、扩展生态（32 个预留挂载位 + 104 个事件 + git 安装）。这三样我们都追不动，**也不该追**（AGPL-3.0，代码不能搬）。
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
| 发布节奏 | 1.19.1（2026-11-20）、1.19.0（2026-09-14）。社区评论：「这些天 SillyTavern 的 release 少得离谱」(https://www.reddit.com/r/SillyTavernAI/comments/1y0xv7i/sillytavern_v1191_released/) |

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
5. 装入门槛被所有第三方对比文点名：**约 3 小时安装配置 vs 托管产品 1 分钟首条消息**；ease-of-use 评分 6.0 vs SpicyChat 9.2 / Character.ai 9.5（营销站点，有偏，见 §5）- per [Arcanum RPGs](https://arcanumrpgs.com/character-ai-vs-sillytavern/)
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

## 5. 它的软肋清单（= 我们的机会，按可利用程度排序）

| # | 软肋 | 证据 | 我们能不能吃 |
|---|---|---|---|
| 1 | **安装/接模门槛**：Node + Git + clone + 起服务 + 另配 LLM 后端 + 长期 `git pull` 维护；ease-of-use 6.0 vs c.ai 9.5 | [sillytavern.eu](https://sillytavern.eu)（卖托管替代的厂商，有偏）、[AllAboutAI](https://allaboutai.com)、[Arcanum](https://arcanumrpgs.com/character-ai-vs-sillytavern/) | **直接吃**：我们的 3 分钟开聊就是它的不可能 |
| 2 | **效果好坏取决于用户是 prompt 工程师**；preset 大小辩论、对抗 slop 的执念 | [r/SillyTavernAI preset 辩论](https://www.reddit.com/r/SillyTavernAI/comments/1ybrskj/hot_take_small_presets_large_presets_image/) | **直接吃**：把质量做成服务端默认 + 自动护栏 |
| 3 | **移动端几乎不可用**，iOS 无解 | [Pocket Tavern 帖](https://www.reddit.com/r/SillyTavernAI/comments/1xze5er/st_on_phones_sucks_so_i_made_an_extension_for_it/) + [FAQ](https://docs.sillytavern.app/usage/faq/) | **主场**：我们 Android 原生；iOS 是它进不去的门 |
| 4 | **没有语音输入、没有实时通话**（STT 只有服务端端点，无出厂 mic UI） | 源码盘点（`src/endpoints/speech.js` 有 `/recognize`，前端无采集） | **已领先**：要守住并把它做成可感知差异 |
| 5 | **记忆靠用户写笔记** | [对比文](https://aicompanionguides.com/character-ai-vs-sillytavern/) + MemoryBooks v9 | **直接吃**：我们已有画像/ProfileDoc，缺向量召回 |
| 6 | **内容质量极低**（社区自认 99% generic） | 本月热帖顶评 | **直接吃**：策展 + 卡质量门禁是它结构上做不了的（它没有官方目录） |
| 7 | 无消息全文搜索、无嵌套文件夹、无离线 PWA、无协作/社交/云同步 | 源码盘点 | 低成本快速补齐（搜索我们也没有） |
| 8 | 发布节奏慢、575 open issues、单页 8k 行 jQuery UI | GitHub | 结构性，不必对标 |

---

## 6. 我们 vs 它：能力对照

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

## 7. 我们缺失清单（按「值得做的先后」排，不是按严重程度）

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
11. 采样/温度等旋钮（**故意不做**，见 §8）。

**C 类：两边都缺，谁先补谁白赚**
12. 聊天消息全文搜索。
13. 离线/弱网可用（它没 service worker；我们没本地缓存历史）。
14. 内容安全与可解释的策略层（见风险）。

**D 类：它没有、我们也不必防的能力**（避免误投资源）：45 条模型通路、自定义请求模板、宏语言、STscript、Electron/Colab 部署面、主题生成器、user.css。

---

## 8. 怎么超越：分层打法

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
8. **iOS**：它的官方立场是 iOS 跑不了。这是唯一它结构上进不去的门，而 companion 品类的付费集中在移动端。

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

## 9. 风险与纪律

1. **AGPL-3.0**：任何 SillyTavern 启发实现必须自己写；只互通**格式/规范**（卡 V2/V3、CharX），不移植代码，也不把它的扩展当依赖。
2. **Live2D Cubism 授权**：Expandable Application 条款报价 ¥50k 初始 + ¥240k/年 + 5%（见 her 包相关笔记）。走自定义/衣柜深度前必须把这笔算进模型；her 包保持 renderer-neutral 是对的。
3. **内容安全是生死线**：c.ai 破产案里诉讼与监管参与度是关键杠杆；SillyTavern 则完全无审核层（还主动关 provider safety）。我们的差异必须是「有陪伴、有边界」，并把边界做成可解释的产品能力（年龄门、内容分级、危机干预路径），不是藏在风控里。
4. **成本曲线**：45% opex 在算力这一条会同时杀死托管 companion。任何「超越」动作要附带单用户单轮成本预算，不接受「效果优先、成本后说」。
5. **时延数字要复测再用**：本报告引用的 4.33s / 7.2s / 25-32s 是 2026-11 特定机器与口径下的测量，不是当前状态断言。

---

## 10. 一页版

- 它的产品本质：**把模型上限、内容供给、prompt 质量三件事全部交给用户，换来零成本分发与极客忠诚**。它赢在互通格式 + prompt 层 + 扩展生态，输在装机门槛、手机、语音、记忆自动化、内容质量。
- 我们的位置：**把工程藏进服务端 + 实时语音 + 视觉绑定 + 主动陪伴**，天然对位它的五个软肋（门槛 / prompt 负担 / 手机 / 语音 / 记忆）。
- 超越的路径不是做更多面板：**先把自己已有的东西送到用户手上（fx 层、贴纸、live2d、触摸区），再把语音时延抬到可信区间，然后把记忆召回从词法换成向量，最后用卡格式互通 + 策展把它的内容供给接进来。**
- 不追它的 prompt 复杂度、不追模型通路数、不做任意代码扩展。
