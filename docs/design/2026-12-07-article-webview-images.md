# 文章详情页 WebView 图片：取证与修正

日期：2026-12-07
触发：用户「文章详情页的 webview 为什么没有正确展示图片？」

## 结论

正文 HTML 里老论坛帖的图不是 `<img src="真地址">`，而是 Discuz 附件写法：

```html
<img src="images/common/none.gif" file="https://…/attachments//xxx.jpg" width="700" alt="lun1.jpg" />
```

**真地址在 `file` 属性里，`src` 只是占位图。** 旧文章页靠论坛自带脚本把 `file` 换进
`src` 才显形；放映场正文页没有那段脚本，端上归一化（`normalizeBodyImages`）以前只认
`data-src`，不认 `file`，所以占位 404、真图不出现——整篇图全部是破图/空白。

## 取证

### 生产库（只读，2026-12-07，`vpn.textitems_item` 5253 行）

| 特征 | 篇数 |
|---|---|
| 含 `<img` | 3390 |
| 含 Discuz `file=` 附件（`file="https://…"` 全部绝对 https） | **906** |
| `src="images/common/none.gif"`（附件占位） | 906 |
| `src="images/default/attachimg.gif"`（附件图标占位） | 510 |
| 相对 `src="images/smilies/…"`（表情） | 171 |
| `data-src` / 协议相对 `src="//"` / `srcset` / 背景图 | 0 / 0 / 0 / 0 |

即：**906/5253（约 17%）篇正文的真图只存在于 `file` 属性**，其余正文的图是绝对
`https://` 的 `src`（如 `int.alimamacloud1.com`），本来就能显示。

样例（`vpn.textitems_item`，`fileUrl=viewthread.php?tid=411942…`）：

```html
<img src="images/common/none.gif" file="https://1202078774.rsc.cdn77.org/attachments//22021308488ad744250a76b3b8.jpg" width="700" … />
```

### 服务端（`testserverV` `DataTextServiceImpl.getTextItem`）

`/text/item.json` 返回 `textitems_item.file` 原文，仅做 `replace("book18.org","")`
（现库中已无该域，空操作）。图片地址不加工——问题全在端上渲染链。

### 渲染对照（headless Chrome = WebView 同引擎，取真实正文）

同一篇正文经现有 `articleBodyHtml` 包装：

- 修正前：每张图只剩 16px 破图图标 + `alt` 文字（`lun1.jpg`…），大段空白；
- 修正后（`file` 顶替 `src`）：9 张附件图全部按纸面宽度显示。

（对照页由 `/tmp/article-check/render.py` 用 Kotlin 正则的同款规则生成，
`before.png` / `after.png` 两张整页截图核对。）

### 另一条会画出破图的原因

占位图/表情是相对路径（`images/…`），正文 baseUrl 是 `http://www.ok123find.top/`，
该站对这些路径 301 → `https://` 后仍 404。留着它们只会显示破图图标。

## 修法

`ScreeningText.normalizeBodyImages`（纯函数）：

1. 真址顶替占位 `src` 的优先级：`data-src`（懒加载）→ `file`（Discuz 附件）。
   `file` 的 lookbehind 排除 `-`/字母，`zoomfile`、`data-file` 不会被误当成附件地址。
2. 顶替后照旧把明文 `http://` 升级 `https`（白名单域除外）。
3. 处理完仍是**相对路径**的 `<img>`（占位图、表情）整条删掉，不画破图；正文文字与
   普通链接原样保留（仍只动 `<img>` 标签）。

## 验收

- 单测：`:feature-video:testDebugUnitTest` **351 项全绿**（0 failed / 0 error）。
  新增钉子：`file` 顶替、`file` 明文升级、`data-src` 优先于 `file`、`zoomfile`/
  `data-file` 不误伤、相对占位/表情删除、生产库形态正文端到端出图。
- 既有 `连图懒加载` 测试的样例地址改为绝对 URL（相对地址按新规则会被删掉）。
- 真机验收（协调会话装机后）：挑一篇 17% 组的老帖（91porn 论坛来源），图应全部显示；
  正文无破图图标。
