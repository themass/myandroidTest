# 图集详情页图片 URL 键：取证与修正

日期：2026-12-07
触发：用户「图片详情页你加载图片的 url 使用错了 key，请你分析一下原来用的哪个 key 作为图片的 url 的」

## 结论

详情页加载图片用的键是 `img`（`RecommendVo.img` ← `vpn.imgitems_item.picUrl`），
不是列表行（`vpn.imgitems`）的 `actionUrl`——后者是**文章页路径**（`/htm/**.html`），
只能当 `img/item/page.json` 的 `itemUrl` 用。

上一版 Compose 详情页直接拿 `img/items/img.json` 行的 `actionUrl` 当图片地址，
等于让 Glide 去解一个 HTML 页，所以详情页空白。

## 取证

### 客户端（旧 View 链，仓库 `feature-content`）

| 层 | 页面 | 接口 | 图片键 | `actionUrl` 键 |
|---|---|---|---|---|
| 频道 | `ImgChannleBodyFragment` | `/img/channel.json?channel=` | `img`（= `imgchannel.pic`，封面） | 频道页 `/xxx/index.html` |
| 册内条目 | `ImgChannelImgListFragment` | `/img/items/img.json?channel=<param>` | `img`（= `imgitems.pic`） | `imgitems.url`，即文章页 |
| 原图 | `ImgItemFragment` | `/img/item/page.json?itemUrl=<条目.actionUrl>` | `img` | **同为图片** `picUrl` |

旧详情页 `ImgItemFragment`：网格缩略图走通用 adapter 的 `vo.img`；全屏 pager、
保存（`SaveImageTask` 用 Glide 当 Bitmap 解）、收藏 `initFavoriteBackGroud(vo.url)`
都走 page.json 行的 `actionUrl`。

### 服务端（`testserverV`，104 上 `vvv-link` 的 `DataImgServiceImpl`）

- `getAllImgChannel`：`actionUrl = channel.url`、`img = channel.pic`、`param = channel.name`；
- `getImgItemImgs`（`/img/items/img.json`）：`actionUrl = imgitems.url`、`img = imgitems.pic`；
- `getImgItem(url, param)`（`/img/item/page.json`）：
  `actionUrl = img.set(picUrl)` 且 `t.setImg(picUrl)`——**两个字段都是图片地址**，
  `baseurl = imgitems.baseurl`。

### 生产库（只读核对，2026-12-07）

- `vpn.imgitems`：1889 行，`pic` 全空；`url` 形如 `/htm/2026/11/6/toukuizipai/699614.html`，
  `baseurl` 全是 NULL；
- `vpn.imgitems_item`：29485 行，`picUrl` 全部是绝对地址
  （`https://st01.pic111222333.com/...`），`itemUrl` 与 `imgitems.url` 对齐（1598 条有原图）；
- `vpn.imgchannel`：12 行（`channel='porn_sex'`），`pic` 仅 1 行有值。

即：**图集库里真正的图片只有 `imgitems_item.picUrl`**。列表层没有封面可放，
详情层必须取 page.json 才有图。

## 修法

1. `ScreeningGallery` 第四层改成「被点开的那一条 → 它的原图页」：
   `openedPost` 记条目，`postImages = FeedPager { store.imageItemPage(openedPost.actionUrl, start) }`，
   与原图页同款分页（`limit=30`，最多 150 张的原图走 loadMore）。
2. `lightboxImageUrl`：`imageUrl` 优先、`actionUrl` 兜底。对 page.json 行两者相同；
   对列表行只取 `img`，不再把文章页当图片。
3. 详情页加载中/无图/失败各有明确文案与重试；标题取条目的 `title`（原图行的 title 是空串）。
4. 删除旧的「列表尾部拿当前行 actionUrl 去续 page.json」旁路（`tailItemUrl` /
   `albumImagesUseTail` / `galleryTailItemUrl`）：原图分页归详情层，列表只走
   `img/items/img.json`（带 keyword）。
5. 网格下的 URL 说明行只展示 `img`（真图片键），空则写「无图片地址」——不再展示文章页。

## 验收

- 单测：`:feature-video:testDebugUnitTest` 345 项全绿（键序、详情层取数、空/错状态、
  删掉 tail 路由后的搜索带词结构钉子）。
- 真机：图集 → 任一册 → 点某一条 → 原图出现并能左右滑/缩放；返回仍在原行；
  无原图的条目显示「这一册没有可看的原图」。
- 接口侧限制：当前 Devid 从公网打 `/img/channel.json` 等仍回空列表（服务端按设备/签名
  过滤），真机验收以应用内请求为准。
