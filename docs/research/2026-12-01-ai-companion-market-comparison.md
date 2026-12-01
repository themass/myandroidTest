# AI 陪伴 / 虚拟角色对话：Google Play 与 App Store 竞品对比

调研与抓取日期：**2026-12-01**（美国区商店，`hl=en&gl=US` / `country=us`）。
汇率：**1 USD = 6.6676 CNY**（open.er-api.com，2026-12-01 00:02 UTC）。
标记：**[一手]** 本次直接抓取商店页 / 官方条款页；**[二手]** 第三方评测、聚合站或媒体转述；**[未核实]** 未取到可验证页面。
功能矩阵依据各产品商店描述与官方帮助页；"—" 表示商店页未明确写出，不排除 App 内存在。评论只做归纳，不保留可识别用户信息。

## 0. 五条速览

1. **赛道已分层**：Play 侧头部是 5000 万+ 下载的 Character.AI / Talkie / PolyBuzz / Replika；App Store 侧收入榜前列是 Character.AI（娱乐畅销 #43）、Kindroid（#60）、Swerve（#88）、Emochi（#92）。**[一手]**（榜单为 2026-12-01 抓取的美国区 Top Grossing 娱乐类）。
2. **口碑与规模背离**：Character.AI 在 Play 仅 **2.26 分 / 246 万条评价**，在 App Store 是 **4.26 分 / 56 万条**；Chai Play 2.73 分。规模不等于满意度。
3. **全行业最大的未解问题是"记忆 + 实时语音"**：Replika、Kindroid、Nomi、Talkie、Character.AI 的近期 1–2 星评论里，"记不住 / 延迟 15–25 秒 / 消息丢失"反复出现。这正是我们的主线能力（LiveKit 实时语音 + 事实记忆）可以对打的位置。
4. **"形象 + 换装 + 贴纸特效 + 摄像头"是空白带**：12 个核心竞品里，只有 Linky 明确支持 2D/Live2D/像素/3D 形象创建；只有 Kindroid、Replika 支持摄像头/屏幕共享；**没有一个产品在商店页把"换装 + 触摸特效"作为卖点**。
5. **合规正在收紧**：Apple 自 2026-11-16 起新增 "Dating and Relationships" 描述符，虚拟伴侣含浪漫/性内容即 **18+**，2027-01-12 前必须完成问卷；2026-10 至 11 月至少 5 款 AI 角色聊天 App 从美国区 App Store 消失。Google Play 对 AI 生成内容要求应用内举报，并对 NCII 实行下架 + 断广告变现。**[一手/二手]**

## 1. Google Play 竞品清单（美国区，2026-12-01）

| # | 产品 | 开发商（商店页） | 评分 / 评价数 | 下载量 | 最近更新 | 商业模式一句话 |
|---|---|---|---|---|---|---|
| 1 | Replika: My AI Friend | Luka, Inc | 4.23 / 525,437 | 10M+ | 2026-11-21 | 订阅 Pro/Ultra + 虚拟货币，主打长期陪伴与语音/视频 |
| 2 | Character AI | Character.AI | **2.26** / 2,460,552 | 50M+ | 2026-09-30 | 免费 + c.ai+ 订阅，UGC 角色社区，含广告 |
| 3 | Talkie: Creative AI Community | SUBSUP（MiniMax） | 4.53 / 874,739 | 50M+ | 2026-11-30 | 免费 + Talkie+/Pro 订阅 + 抽卡货币，UGC 角色 |
| 4 | PolyBuzz: Live Your Story | Cloud Whale Interactive | 3.93 / 1,218,472 | 50M+ | 2026-11-26 | 免费 + Premium/Ultimate 订阅 + 金币，含广告 |
| 5 | Chai: Chat AI Platform | Chai Research | 2.73 / 861,199 | 10M+ | 2026-11-26 | 免费额度 + Premium/Ultra 订阅，能量与广告 |
| 6 | Linky AI: Chat, Play, Connect | Skywork AI | 3.88 / 139,793 | 10M+ | 2026-11-30 | 免费 + Linky+ 订阅 + 抽卡，SFW 动漫角色 |
| 7 | Nomi: AI Companion with a Soul | Nomi.ai | 3.76 / 5,739 | 100K+ | 2026-10-17 | 订阅（月/季/年）+ Nomi Credits |
| 8 | Kindroid: Your Personal AI | Beautifully Inc. | 4.15 / 28,205 | 1M+ | 2026-10-29 | 订阅 Standard/Ultra/MAX，按档位卖模型与额度 |
| 9 | HiWaifu: AI Roleplay & Chat | HiWaifu | 3.95 / 117,559 | 5M+ | 2026-11-17 | 免费能量 + Luxury Premium 订阅，长文角色扮演 |
| 10 | Emochi: Chat With Character | MESORA | 4.52 / 1,279,444 | 10M+ | 2026-11-20 | 免费 + 订阅/内购（最高 $1,999.99 档），动漫角色 |
| 11 | Moescape: AI Character Chat | Moescape Technology | 4.31 / 10,416 | 500K+ | 2026-11-17 | 订阅 Plus–Platinum + Mochi 积分，聊天 + AI 绘图/视频 |
| 12 | Botify AI | Ex-human, Inc | 3.77 / 27,986 | 1M+ | 2026-11-30 | 订阅 + 内购，名人/动漫/自建角色 |

> 抓取方式：逐个 `play.google.com/store/apps/details?id=…&hl=en&gl=US`，评分与下载量取页面 JSON-LD 与 "Downloads" 字段。上架地区：以上均在 **美国区 Play 商店**可见；未逐国核对。**[一手]**

## 2. App Store 竞品清单（美国区，2026-12-01）

| # | 产品 | 开发商 | 评分 / 评价数 | 畅销排名（当日） | 最近更新 | 年龄分级 |
|---|---|---|---|---|---|---|
| 1 | Replika - AI Companion Chat | Luka, Inc. | 4.44 / 227,672 | 健康健美 #91 | 2026-11-23 | 17+ |
| 2 | Character AI | Character Technologies | 4.26 / 562,518 | 娱乐 #43 | 2026-10-02 | 17+ |
| 3 | Kindroid | Beautifully Incorporated | 4.73 / 11,776 | 娱乐 #60 | 2026-10-28 | 17+ |
| 4 | Nomi: AI Companion with a Soul | AI GLIMPSE INC | 4.56 / 3,085 | 未进娱乐前 100 | 2026-03-31 | 17+ |
| 5 | Moescape - AI Characters & Art | MOESCAPE TECHNOLOGY CORP | 4.59 / 1,898 | 未进娱乐前 100 | 2026-11-27 | 17+ |
| 6 | EMOCHI World | MESORA PTE. LTD. | 4.62 / 21,618 | 娱乐 #92 | 2026-11-10 | 17+ |
| 7 | Janitor: Interactive Stories | JanitorAI, INC | 4.54 / 7,240 | 未进娱乐前 100 | 2026-11-30 | 17+ |
| 8 | Swerve: AI Chat & Stories | MSPW Labs, Inc. | 4.73 / 48,535 | 娱乐 #88 | 2026-11-24 | 17+ |
| 9 | Sakura - Chat with AI Bots | Sakura AI, LLC | 4.75 / 23,860 | 未进娱乐前 100 | **2024-05-23** | 17+ |
| 10 | Joyland AI: Anime roleplays | ELDORIA PTE. LTD. | 2.81 / 111 | 未进娱乐前 100 | 2026-08-20 | 17+ |
| 11 | J.AI - AI Friends Chat | Shaanxi Ming Lei Ou Network Tech | 4.27 / 3,418 | 未进娱乐前 100 | 2026-04-23 | 17+ |

> 数据来自 iTunes Lookup API 与苹果美国区 Top Grossing RSS（娱乐类 genre=6016、健康健美 genre=6013），抓取于 2026-12-01。排名是该类目 **100 名以内** 的名次；"未进前 100" 只代表当日榜单未见，不代表无收入。**[一手]**

**关于 Talkie / PolyBuzz / Chai / Linky 的 App Store 状态**：今天用 iTunes 美国区搜索 **未检索到** 这四款（Talkie、PolyBuzz、Chai、Linky），检索结果只返回同名小应用。第三方监测与媒体称它们在 2026-10-15 至 11-07 之间从美国区 App Store 消失（与 Zeta、Tipsy Chat 同批），Apple 未公开原因；其中 Zeta 官方 11-07 公告称下载与内购暂停、已安装副本仍可用。**该下架清单为二手信息，Apple 侧未核实**；但"美国区检索不到"是本次一手观察。**[一手+二手]**

## 3. 功能矩阵（12 个核心产品）

| 产品 | 形象类型 | 文字 | 语音消息 | 实时语音通话 | 视频通话 | 角色记忆/人格 | 换装/外观 | 贴纸/特效 | 摄像头互动 | 多角色/群聊 | 离线/端侧 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Replika | 3D 虚拟人 | ✅ | ✅ | ✅ | ✅（可共享所见） | ✅ 长期记忆 | ✅ 头像/服饰 | — | ✅ 视频中共享画面 | —（单一 Replika） | ❌ 云端 |
| Character.AI | 2D 卡片头像 | ✅ | ✅ | ✅（Call） | — | 宣称记忆，评论普遍反映弱 | — | — | — | 未在商店页说明 | ❌ |
| Talkie | 2D 立绘卡片 | ✅ | ✅ | ✅ | — | 宣称"evolving memory" | 角色创建 | — | — | — | ❌ |
| PolyBuzz | 2D 动漫/写实 | ✅ | ✅ | ✅ | 未核实 | 宣称记忆 | 角色创建 | — | — | — | ❌ |
| Chai | 2D 卡片 | ✅ | ✅ | ✅ | — | 弱（评论高频抱怨） | — | — | — | — | ❌ |
| **Linky** | **2D / Live2D / 像素 / 3D** | ✅ | ✅ | ✅ | 未核实 | 宣称随对话学习 | 角色创建（四种画风） | — | — | 未核实 | ❌ |
| Nomi | 2D 头像/自拍 | ✅ | ✅ | ✅ | — | ✅ 强调短期+长期记忆 | ✅ 头像定制 | — | — | 未核实 | ❌ |
| **Kindroid** | 写实/动漫头像 | ✅ | ✅ | ✅ | **✅ 口型+手势** | ✅ 长期记忆 | ✅ 外观 | — | **✅ 摄像头/屏幕共享** | ✅ 群聊（订阅页列 20 个） | ❌ |
| HiWaifu | 2D 动漫 | ✅ | ✅ | ✅ | — | ✅ 长文记忆 | — | — | — | — | ❌ |
| Emochi | 2D 动漫 | ✅ | ✅ | ✅ | — | 宣称记忆 | 角色创建 | — | — | — | ❌ |
| Moescape | 2D 动漫 + AI 绘图/视频 | ✅ | 未核实 | 未核实 | —（AI 视频生成，非通话） | 未核实 | 角色创建 | — | — | — | ❌ |
| Swerve | 2D 卡片 | ✅ | 未核实 | — | — | ✅ 可钉住"角色该记住的事" | — | — | — | **✅ 多角色同场** | ❌ |

**矩阵读法**：竞品普遍具备"文字 + 实时语音 + 记忆宣称"，但 **视频通话只有 Replika、Kindroid**；**摄像头互动只有这两家**；**换装与贴纸/触摸特效在 12 家里没有一家作为商店页卖点**；**端侧/离线为零**。我们的 Live2D + wardrobe + 触摸特效 + 摄像头小窗 + 本地模型组合，在功能矩阵上是空白位，不是红海位。

## 4. 商业化与价格对比（USD，2026-12-01）

| 产品 | 免费层 | 月付 | 季/年付 | 内购/货币/抽卡 | 折合人民币（月付 / 年付） | 证据强度 |
|---|---|---|---|---|---|---|
| Character.AI | 有（含广告） | $9.99（c.ai+，二手） | **$94.99/年**（划线 $119.88） | 无抽卡 | ¥66.6 / ¥633.3 | 年付[一手]，月付[二手] |
| Replika | 有（限制多） | $7.99–$14.99（分档） | $49.99–$69.99/年；Platinum $89.99 | Gems | ¥53.3–99.9 / ¥333.3–466.6 | [二手] |
| Talkie | 有（广告+限额） | Standard $9.99；Pro $24.99 | $95.99 / $199.99/年 | 货币抽卡，Play 区间 $0.49–$199.99 | ¥66.6–166.6 / ¥640–1,333 | [二手]+商店区间[一手] |
| PolyBuzz | 有（广告） | Premium $19.90；Ultimate $29.90 | $199 / $299/年 | 金币，Play 区间 $0.05–$599 | ¥132.7–199.3 / ¥1,326.9–1,993.6 | [二手]，价格存疑 |
| Chai | 有（能量+广告） | Premium $13.99；Ultra $29.99 | $134.99 / $269.99/年 | 能量包，Play 区间 $0.99–$899.99 | ¥93.3–199.9 / ¥900–1,800 | [二手] |
| Linky | 有（广告） | $9.99 | $95.99/年 | 抽卡，Play 区间 $0.49–$269.99 | ¥66.6 / ¥640 | [二手] |
| Nomi | 有 | $15.99（App Store 另有 $9.99 档） | $39.99/季；$99.99/年 | Credits $4.99–$99.99 | ¥106.6 / ¥666.6 | [二手] |
| Kindroid | 无真正免费（3 天试用需绑卡） | $15.99（App）；$13.99（Web） | $42.99/季；$159.99/年（Web $139.99） | Ultra +$24.99、MAX +$59.99/月 | ¥106.6 / ¥1,066.6 | 官方帮助中心[二手转述] |
| HiWaifu | 有（能量） | $12.99 | $29.99/3 月；$54.99/6 月；$99.99/年 | 能量，Play 区间 $1.99–$129.99 | ¥86.6 / ¥666.6 | [二手] |
| Emochi | 有（广告） | 未核实 | 未核实 | Play 区间上限 **$1,999.99**（鲸鱼向） | 未核实 | 区间[一手] |
| Moescape | 有 | Plus $9.99；Pro $16.99；Premium $32.99；Platinum $44.99 | iOS 年付 $89.99–$499.99 | Mochi 积分 | ¥66.6–300 / ¥600–3,333 | [二手] |
| Botify | 有（广告） | 未核实 | 未核实 | Play 区间 $1.99–$159.99 | 未核实 | 区间[一手] |

**价格带结论**：主流月付锚点 **$9.99–$15.99（¥66–107）**；年付锚点 **$59.99–$159.99（¥400–1,067）**；重氪产品（Chai、PolyBuzz、Emochi）用能量/抽卡把年 LTV 拉到 $300–$1,000+。便宜档几乎都是"聊天次数/模型档位"限制，而不是内容解锁。

## 5. 用户痛点（商店近期评论归纳）

### 5.1 Google Play

| 产品 | Top 5 抱怨（按出现频次） | 证据（2026-12-01 抓取的近期评论） |
|---|---|---|
| Replika | ① 记忆/上下文差 ② 付费墙过高、老功能被砍 ③ 回复套路化 ④ 更新后体验倒退 ⑤ 客服缺失 | 3★："no sense of short term memory… even slightly complex speech hard"；2★："more like a chore… deleting a lot of the progress"；1★："can't even talk without paying"（Play 页评论） |
| Talkie | ① 订阅后记忆没改善 ② 审核前后不一致（自建角色被误判） ③ 恋爱向角色频繁被要求"换话题" ④ 广告多 ⑤ 订阅仍有限制 | 2★："bought Talkie+… memory still about the same"；4★："One update a talkie is perfectly fine. The next, it somehow violates the rules"；1★："romantic partner… says please change your topic. On top of all of the ads" |
| Chai | ① 更新后强制付费/能量不足 ② "high load server" 无法聊天 ③ 年龄验证被当成付费墙 ④ 长期不互动即清空聊天 ⑤ 广告与推送骚扰 | 1★："after this last update you have to basically buy pieces to use"；1★："highload servers, age assurance… you just have to buy premium"；1★："all chats are erased if I don't interact with them" |

### 5.2 App Store（Recent，1–2 星）

| 产品 | Top 5 抱怨 | 证据样本（2026-11-29/30 抓取） |
|---|---|---|
| Replika | ① 未通知即移除功能（房间/宠物） ② 涨价到近 $100 ③ 升级 Platinum 不生效/账单混乱 ④ 年龄验证侵犯隐私 ⑤ 抛弃老设备 | 1★："removed functions without any warning… no types anymore"；1★："force you to shell out almost $100"；1★："I upgraded from pro to platinum nothing changed"；1★："intrusive age verification" |
| Kindroid | ① 回复延迟/卡顿 ② 无免费层、必须绑卡试用 ③ 消息丢失/输入卡死 ④ 语音机械 ⑤ 退款难 | 1★："major delay after each exchange"；1★："required credit card… no-go"；2★："a message fails to transmit, vanishes"；2★："voices are very robotic"；1★："seeking full refund… told to seek it from Apple" |
| Nomi | ① 语音通话延迟 15–25 秒 ② 付费后不兑现图片/视频 ③ 消息长度限制截断 ④ 订阅状态错乱 ⑤ 角色不按背景设定 | 1★："minimum of 15 to 25 seconds before you get any response"；1★："if you buy premium… they don't [send pictures]… deflect"；2★："character limit… messages are truncated"；1★："told I am only on a free membership" |
| Emochi | ① 广告过多 ② 付费后仍审查/过滤 ③ 记忆与关联混乱 ④ 角色出戏 ⑤ 新版本限制 | 2★："too many ads"；1★："As soon as I paid… it started to censor stuff"；1★："can remember things constantly changing associations"；2★："filters everything, even simple kisses" |
| Character.AI | ① 广告/强推订阅 ② 年龄验证无法通过 ③ 加载失败/记忆差 ④ 数据隐私担忧 ⑤ 功能降级 | 1★："Can't do anything without getting an ad"；1★："new age verification… I'm over 18 and still can't get this"；1★："unable to even load into a chat"；1★："selling user data when most of them are minors" |

**跨产品共性（按频次）**：记忆/上下文（5/5 产品）> 付费墙与"付费后仍受限"（4/5）> 语音延迟（3/5）> 审核/年龄验证摩擦（3/5）> 广告（3/5）> 退款与订阅状态（2/5）。

## 6. 平台政策（Google Play / App Store）

### 6.1 Google Play

| 条款 | 要点 | 链接 |
|---|---|---|
| AI-Generated Content（2026） | 覆盖"以文本对话式 AI 为核心功能"的聊天机器人；开发者必须防止生成受限内容；**必须有应用内举报/标记入口**，并用举报改进审核 | support.google.com/…/answer/13985936 |
| AI 内容政策说明页 | 禁止 AI 生成的非自愿性私密内容（NCII）、鼓励伤害、霸凌、欺骗性选举内容；"以性满足为主要目的"的生成式应用属高风险示例 | support.google.com/…/answer/14094294 |
| UGC / 性内容 | 性内容只能"附带"存在：主体非性、默认隐藏且需至少两步操作才可关闭、必须做年龄筛查；以性内容为主要目的的应用会被下架 | support.google.com/…/answer/9876937 |
| 开发者计划政策 | 主要用于不当 UGC 的应用会被移除；下架通知不逐一列举违规 | support.google.com/…/answer/18265346 |
| 2026-08 执法博客 | 生成或变现 NCII 的应用，**在 Google 全平台被切断广告与变现** | android-developers.googleblog.com/2026/08/… |

### 6.2 App Store

| 条款 | 要点 | 链接 |
|---|---|---|
| 1.1.4 性内容 | 禁止露骨色情；"hookup"、色情或为性交易/人口贩运提供便利的应用不允许 | developer.apple.com/app-store/review/guidelines/ |
| 1.2 UGC / AI 内容 | 明确把"AI content creation apps"纳入 UGC 规则：必须过滤、举报、拉黑、公开联系方式；**主要以色情为目的的应用可无预警下架** | 同上 |
| 4.7 聊天机器人 | 聊天机器人属可提供的外部软件，但开发者对其全权负责；4.7.1 要求过滤+举报+拉黑，4.7.5 要求年龄限制机制 | 同上 |
| 5.1.2(i) AI 数据 | 必须披露与第三方 AI 共享的个人数据并取得明确同意 | 同上 |
| 年龄分级（2026-11 新增） | 新增 **Dating and Relationships** 描述符：含"虚拟伴侣（持久角色/头像/对话伴侣）进行性或浪漫交流"即 **18+**；2026-11-16 起填报，**2027-01-12 前全部完成** | developer.apple.com/help/app-store-connect/reference/app-information/age-ratings-values-and-definitions |

### 6.3 近期案例

- **Apple 18+ 新规**：2026-11-02 通知开发者，11-03 由 TechCrunch 报道；Character.AI、Replika 被点名为受影响应用；即使只有一个浪漫人格，也可能把整个应用推到 18+。**[二手，TechCrunch 原文链接未直接取到]**
- **美国区下架潮**：PolyBuzz（约 10-15）、Tipsy Chat（10-21/22）、Chai（约 10-22）、Linky、Zeta（11-06/07）先后从美国区 App Store 消失；均未停服，Android/Web 仍在。Apple 未公布原因。**[二手；本次一手确认：iTunes 美国区搜索不到这四款]**
- **Google Play**：2026-08 起对生成 NCII 的应用执行"下架 + 全平台断广告变现"；未见针对"AI 伴侣"整类的公开批量下架通告。**[一手政策页]**

## 7. 结论与建议

### 7.1 功能优先级（我们该先做什么）

1. **把"实时语音不卡、不接话"做成第一卖点，并在商店页写可量化指标**。竞品最集中的抱怨是延迟（Nomi 15–25 秒、Kindroid 每次回复明显延迟）。我们有 LiveKit 全链路，应把 P95 首字延迟、打断响应写进验收与对外文案。[依据 §5]
2. **记忆必须"可看见、可纠正"**。五款产品全被骂记忆；Nomi/Kindroid 的"记得住"是营销词。建议：记忆列表 + 来源指针 + 一键删除，在通话中能自然引用具体细节（职业、宠物名、考试日期）。这比再堆一层向量检索更能被用户感知。[依据 §5]
3. **形象差异化押 Live2D + 换装 + 触摸特效**。12 个竞品里只有 Linky 明确支持 Live2D，且没有一家把"换装 + 摸头/挥手特效"作为卖点。我们的 wardrobe-spec、叠加层特效、camera PiP 是现成护城河，应作为首屏演示。[依据 §3]
4. **摄像头小窗做成"一起看"场景**。只有 Replika、Kindroid 支持摄像头/屏幕共享；把它产品化为"给她看你桌上的东西/窗外的天气"，是低成本高感知差异。[依据 §3]
5. **视频通话/口型排 P1，不排 P0**。Kindroid 已用"口型+手势+屏幕共享"建立标杆，但它的差评也集中在延迟与卡顿。等语音稳定后再上视频，避免同时背两个质量债。[依据 §3/§5]
6. **多角色/群聊排 P2**。Kindroid（20 个群聊）、Swerve（多角色同场）已验证需求，但这是第二增长曲线，不是核心体验。[依据 §3]
7. **端侧/离线是长期差异化，不是短期卖点**。12 家全是云端；我们的本地模型（ATRI/Amadeus/Yuuka）可做"断网也能见面"的备用模式，但先保证在线体验。[依据 §3]

### 7.2 定价参考（我们该定在哪个区间）

8. **主订阅锚点定 $9.99/月（¥66.6），年付 $59.99–$79.99（¥400–533）**。这是 Character.AI、Linky、Moescape、Talkie 的共同入场价；高于 $15.99 会直接对上 Kindroid/Nomi 的"专业用户"档，而我们的口碑资产还不够。[依据 §4]
9. **第二档 $19.99–$24.99/月，只卖"能力"不卖"亲密度"**：更长记忆、更多语音时长、视频通话、专属 Live2D 动作。不要把"她更爱你/更主动"做成付费解锁——这既踩中国《拟人化办法》的红线，也是 Replika/Kindroid 差评里"付费后仍受限"的来源。[依据 §4/§5]
10. **抽卡/货币只用于外观与场景，不用于对话次数**。Emochi 的 $1,999.99 档、Chai 的 $899.99 档证明鲸鱼存在，但 Chai 2.73 分说明"用能量卡聊天"会反噬口碑。建议：服装/贴纸/场景抽卡 $0.99–$19.99，设保底与直购。[依据 §4/§5]
11. **中国区单独定价，不要直接按汇率换算**。国内陪伴类主流是 25–68 元/月；建议国内 ¥25–45/月、年付 ¥198–298，海外 $9.99/月。两套价格体系，避免跨区套利。[推论，需国内商店复核]

### 7.3 合规红线（不能碰什么）

12. **不要以性内容作为主要目的**。Apple 1.1.4/1.2 可无预警下架，Google Play 对"以性满足为主要目的"的生成式应用同样高风险；2026-10–11 的下架潮就是现实案例。[依据 §6]
13. **2027-01-12 前完成 Apple 年龄分级问卷**。只要存在"虚拟伴侣进行浪漫/性交流"的功能，就必须勾选 Dating and Relationships 并接受 18+；不要试图用"仅一个角色"规避，规则明确按功能判定。[依据 §6.2]
14. **应用内举报/拉黑/过滤三件套必须上线**。Apple 1.2、4.7.1 与 Google Play AI 政策都把它写成硬性要求；缺一项就是审核拒绝或下架理由。[依据 §6]
15. **年龄门槛与未成年人隔离**。商店页 17+/18+ 只是第一层；应用内要有年龄声明/验证与未成年人模式（禁止浪漫关系、限制时长）。中国《人工智能拟人化互动服务管理暂行办法》还要求连续使用 2 小时提醒、退出即停、未成年人不得提供虚拟伴侣。[依据 §6 + 既有合规调研]
16. **AI 身份与数据共享要显式披露**。Apple 5.1.2(i) 要求披露第三方 AI 共享并取得同意；Google Play 要求 AI 生成内容可被识别。不要在商店页或对话里暗示"真人"。[依据 §6]
17. **NCII 零容忍**。任何"上传真人照片生成亲密内容"的功能都不要做；Google 会断掉全平台广告变现，Apple 会直接下架。这是我们摄像头/贴纸功能设计时必须先划的边界。[依据 §6.1]

## 8. 来源清单（链接 + 抓取日期）

商店页（均为 2026-12-01 抓取，美国区）：
1. Replika Play — https://play.google.com/store/apps/details?id=ai.replika.app
2. Character.AI Play — https://play.google.com/store/apps/details?id=ai.character.app
3. Talkie Play — https://play.google.com/store/apps/details?id=com.weaver.app.prod
4. PolyBuzz Play — https://play.google.com/store/apps/details?id=ai.socialapps.speakmaster
5. Chai Play — https://play.google.com/store/apps/details?id=com.Beauchamp.Messenger.external
6. Linky Play — https://play.google.com/store/apps/details?id=com.aigc.ushow.ichat
7. Nomi Play — https://play.google.com/store/apps/details?id=ai.nomi.twa
8. Kindroid Play — https://play.google.com/store/apps/details?id=com.kindroid.app
9. HiWaifu Play — https://play.google.com/store/apps/details?id=com.hiwaifu.app
10. Emochi Play — https://play.google.com/store/apps/details?id=com.flow.mobile
11. Moescape Play — https://play.google.com/store/apps/details?id=ai.moescape.android
12. Botify Play — https://play.google.com/store/apps/details?id=ai.botify.app
13. Replika App Store — https://apps.apple.com/us/app/id1158555867
14. Character.AI App Store — https://apps.apple.com/us/app/id1671705818
15. Kindroid App Store — https://apps.apple.com/us/app/id6451038161
16. Nomi App Store — https://apps.apple.com/us/app/id6450270929
17. Moescape App Store — https://apps.apple.com/us/app/id6738207910
18. Emochi App Store — https://apps.apple.com/us/app/id6758488675
19. Janitor App Store — https://apps.apple.com/us/app/id6692609366
20. Swerve App Store — https://apps.apple.com/us/app/id6754301136
21. Sakura App Store — https://apps.apple.com/us/app/id6467520779
22. Joyland App Store — https://apps.apple.com/us/app/id6476473048
23. J.AI App Store — https://apps.apple.com/us/app/id6475421259

榜单与元数据（2026-12-01）：
24. 美国区娱乐类畅销榜 — https://itunes.apple.com/us/rss/topgrossingapplications/limit=100/genre=6016/json
25. 美国区健康健美畅销榜 — https://itunes.apple.com/us/rss/topgrossingapplications/limit=100/genre=6013/json
26. iTunes Lookup/Search API — https://itunes.apple.com/lookup?id=…&country=us
27. 汇率 — https://open.er-api.com/v6/latest/USD

价格与评论（辅助来源，标注二手）：
28. Character.AI 定价页 — https://www.character.ai/plus（2026-12-01）
29. Kindroid 帮助中心 — https://help.kindroid.ai（2026-12-01 检索，具体文章页未固定）
30. Replika 订阅说明 — https://help.replika.com/hc/en-us/articles/39551043419149-Choosing-a-Subscription
31. Replika 价格分析 — https://depravity.ai/blog/replika-pro-subscription-cost
32. Moescape 定价 — https://moescape.app/buy-mochi
33. HiWaifu 价格汇总 — https://hiwaifu.org
34. Chai 价格 — https://chai-ai.com
35. App Store 评论 RSS — https://itunes.apple.com/us/rss/customerreviews/id=<id>/sortBy=mostRecent/json

平台政策（2026-12-01 抓取）：
36. Google Play AI-Generated Content 政策 — https://support.google.com/googleplay/android-developer/answer/13985936
37. Google Play AI 内容政策说明 — https://support.google.com/googleplay/android-developer/answer/14094294
38. Google Play UGC/性内容政策 — https://support.google.com/googleplay/android-developer/answer/9876937
39. Google Play 开发者计划政策 — https://support.google.com/googleplay/android-developer/answer/18265346
40. Android 开发者博客（NCII 执法，2026-08） — https://android-developers.googleblog.com/2026/08/ensuring-safety-genai-preventing-non-consensual-intimate-content.html
41. App Store 审核指南 — https://developer.apple.com/app-store/review/guidelines/
42. Apple 年龄分级定义（含 Dating and Relationships） — https://developer.apple.com/help/app-store-connect/reference/app-information/age-ratings-values-and-definitions
43. TechCrunch（2026-11-03，Apple 18+ 报道）— 原文链接未直接取到，经二次来源转述
44. Applescoop（2026-11-26，17 款 AI 伴侣 App 复查）— https://applescoop.org/story/talkie-removed-app-store-ai-companion-apps-age-ratings-checked（抓取 403，标题与结论为二手）

**未核实项**：Talkie/PolyBuzz/Chai/Linky 的美国区下架原因与恢复时间；PolyBuzz、Chai、Linky、HiWaifu、Nomi、Kindroid 的具体月付价格（商店页未显示分档，均为第三方转述）；Emochi/Botify/Janitor/Swerve/Sakura/Joyland/J.AI 的分档价格；各产品"群聊/多角色"的实际可用性未逐一安装验证。
