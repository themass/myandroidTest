package com.openapi.ks.myapp.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openapi.feature.companion.R
import com.openapi.ks.myapp.dh.StageChoice

/**
 * her 形象列表页（OpenDesign 稿 02「她长什么样」）。
 *
 * 稿子的核心语义在这里落成两条硬规则：
 * - **换 her 不换人格**：页顶明说「人格保持不变」，卡片上只有呈现相关的东西
 *   （renderer / 发布状态 / 版本 / 特效与贴纸数量），没有任何人格字段；
 * - **选中即换**：点一张卡打开 [HerDetailSheet]（叠加层，列表本身不动），抽屉里的
 *   「使用这个形象」仍写一条 [StageChoice]——下一次进通话页
 *   [com.openapi.ks.myapp.dh.resolveCallStage] 就用新引擎。页面不持有选择状态。
 *
 * 深色稿里的缩略图是渲染出来的形象；这一版**不放占位图**——没有 her 包真素材时，
 * 一张假剪影比没有图更误导（与通话页「素材没装时不假装有图」同一口径）。
 */
@Composable
fun HerListScreen(
    state: HerListState,
    onPick: (HerSummary) -> Unit,
    onFollowDefault: () -> Unit,
    /** 点本机形象卡：写 Engine(LIVE2D) + live2dModel（单一事实源，见 HerLocalFallback）。 */
    onPickLocal: (LocalHerCard) -> Unit,
    /** 点试验形象卡：没就位先装（debug 资产 → 引擎缓存），再写那一份偏好（不新造状态）。 */
    onPickTrial: (TrialHerCard) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        HerListHeader(roleName = state.roleName, onBack = onBack)

        if (state.choice != StageChoice.Unset) {
            // 用户自己定过舞台：给一条明确的反悔入口，否则「跟随服务端」再也回不去。
            OutlinedButton(onClick = onFollowDefault, modifier = Modifier.padding(bottom = 10.dp)) {
                Text("改回跟随她的默认形象")
            }
        }

        when {
            state.loading && state.items.isEmpty() && state.localCards.isEmpty() -> {
                CircularProgressIndicator(modifier = Modifier.padding(24.dp))
            }
            state.registryEmpty -> {
                Text(
                    text = "她还没有可选的形象。服务端上架 her 包之后，这里会列出来。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.items, key = { it.id }) { her ->
                    val selection = state.selection
                    val selected = selection.selectedHerId == her.id
                    HerCard(
                        her = her,
                        selected = selected,
                        followingDefault = selected && selection.followingDefault,
                        onClick = { onPick(her) },   // 点卡 = 打开详情抽屉（选用在抽屉里）
                    )
                }
                // 本机形象区（稿 02 的本地回落，用户 2026-11-29「列表只有 1 条 pack 显得空」）：
                // 服务端没上架时列表也不空——设备已装的第三方 Live2D 模型列在这里，
                // 标「本机」与服务端「已发布」区分。选择仍走那一份偏好（不新造状态）。
                if (state.localCards.isNotEmpty()) {
                    item { SectionTitle(HerSectionKeys.LOCAL) }
                    items(state.localCards, key = { "local-" + it.modelDir }) { card ->
                        val selected = localCardSelected(
                            choice = state.choice,
                            cardModelDir = card.modelDir,
                            currentModel = state.currentLocalModel,
                            serverCardCoversChoice = state.selection.selectedHerId != null &&
                                !state.selection.followingDefault,
                        )
                        LocalHerCardRow(
                            card = card,
                            selected = selected,
                            onClick = { onPickLocal(card) },
                        )
                    }
                }
                // 试验形象区（用户 2026-11-30「把我找给你的以及我们原来有的都要集成」，看各
                // renderer 的效果天花板）：**按 renderer 分节**（协调会话要求），每卡带来源名
                // （模型名 + 项目缩写）。名单是端上那份 TrialModels，与服务端注册表无关；
                // 点卡 = 先装（debug 资产 → 引擎缓存）再写那一份偏好（不新造状态）。
                if (state.trialCards.isNotEmpty()) {
                    item { SectionNotice(stringResource(R.string.her_trial_notice)) }
                    for (sectionKey in listOf(HerSectionKeys.TRIAL_LIVE2D, HerSectionKeys.TRIAL_VRM)) {
                        val cards = state.trialCards.filter { it.sectionKey == sectionKey }
                        if (cards.isEmpty()) continue
                        item { SectionTitle(sectionKey) }
                        items(cards, key = { "trial-" + it.modelDir }) { card ->
                            val selected = trialCardSelected(
                                choice = state.choice,
                                card = card,
                                currentModel = state.currentLocalModel,
                                vrmSlotModel = state.vrmSlotModel,
                                serverCardCoversChoice = state.selection.selectedHerId != null &&
                                    !state.selection.followingDefault,
                            )
                            TrialHerCardRow(
                                card = card,
                                selected = selected,
                                installing = state.trialInstalling == card.modelDir,
                                onClick = { onPickTrial(card) },
                            )
                        }
                    }
                    state.trialFailure.takeIf { it.isNotBlank() }?.let { reason ->
                        item {
                            Text(
                                text = stringResource(R.string.her_trial_failed, reason),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 卡片：缩略位（无素材就不画）+ 名称 + renderer/状态/版本 + 特效贴纸数量。 */
@Composable
private fun HerCard(
    her: HerSummary,
    selected: Boolean,
    followingDefault: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .then(
                if (selected) Modifier.border(2.dp, HerViolet, shape) else Modifier,
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 状态锚点：选中打勾，不可选画一把锁的语义（文字说明在行内）。
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (selected) HerViolet.copy(alpha = 0.22f) else HerViolet.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = HerViolet,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = herDisplayName(her).take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = HerViolet,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    herDisplayName(her),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        herSelectionBadge(followingDefault),
                        style = MaterialTheme.typography.labelSmall,
                        color = HerViolet,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (her.tagline.isNotBlank()) {
                Text(her.tagline, style = MaterialTheme.typography.bodyMedium)
            }
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HerPill(herRendererLabel(her.renderer))
                HerPill(herStatusLabel(her.status), accent = her.status == "published")
                herVersionLabel(her)?.let { HerPill(it) }
            }
            herMetaLine(her)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            // 不可选的卡把原因写在脸上，而不是点下去没反应让用户猜。
            herLockedReason(her)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
internal fun HerPill(text: String, accent: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (accent) HerViolet else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (accent) HerViolet.copy(alpha = 0.12f)
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            )
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/**
 * 本机形象卡（稿 02 的本地回落）：名字就是模型目录名（不编名字），状态角标「本机」
 * 与服务端「已发布」区分。点卡 = 写 [StageChoice.Engine]`(LIVE2D)` +
 * `live2dModel`（[com.openapi.ks.myapp.dh.DhLabPreferences] 那一份偏好，不新造状态）。
 */
@Composable
private fun LocalHerCardRow(
    card: LocalHerCard,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
            .then(
                if (selected) Modifier.border(2.dp, HerViolet, shape) else Modifier,
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (selected) HerViolet.copy(alpha = 0.22f) else HerViolet.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = HerViolet,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = card.label.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = HerViolet,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        herSelectionBadge(followingDefault = false),
                        style = MaterialTheme.typography.labelSmall,
                        color = HerViolet,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HerPill(herRendererLabel("live2d"))
                // 「本机」= 这台设备上装的，不是服务端上架的：不画成 accent（accent 留给
                // 发布态），与服务端卡一眼可分。
                HerPill(herStatusLabelFor(card.statusKey))
            }
            Text(
                stringResource(HerCardLabels.hintLocal),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * 试验形象卡（用户 2026-11-30：所有现成的与 GitHub 开源的模型都要能点着试，看各 renderer
 * 的效果天花板；模型是测试态、不进生产）。
 *
 * 卡片带**来源名**（协调会话 2026-11-30：「每卡带来源名（模型名+项目名缩写）」）：标题是
 * 模型名（就是 cacheRoot 下的目录名，不编名字），pill 上是 renderer 与上游项目缩写。
 * 角标只有「试验 / 试验 · 已就绪」——**没有**「已发布」这种服务端语义，也点不开 her
 * 详情抽屉（它没有 her id）。点卡 = 没就位先装，再写那一份偏好（不新造状态）。
 */
@Composable
private fun TrialHerCardRow(
    card: TrialHerCard,
    selected: Boolean,
    installing: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
            .then(
                if (selected) Modifier.border(2.dp, HerViolet, shape) else Modifier,
            )
            .clickable(enabled = !installing) { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (selected) HerViolet.copy(alpha = 0.22f) else HerViolet.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            if (installing) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = HerViolet,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = card.label.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = HerViolet,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        herSelectionBadge(followingDefault = false),
                        style = MaterialTheme.typography.labelSmall,
                        color = HerViolet,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HerPill(herRendererLabel(if (card.sectionKey == HerSectionKeys.TRIAL_VRM) "vrm" else "live2d"))
                HerPill(herStatusLabelFor(card.statusKey))
                // 出处标识不是文案：上游项目缩写原样显示，用户能对着它回查来源与许可。
                HerPill(card.source)
            }
            Text(
                text = if (installing) stringResource(HerCardLabels.trialInstalling)
                       else stringResource(HerCardLabels.hintTrial),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** 分节标题（文案走资源；新分节忘了登记由 HerListStringsTest 钉红）。 */
@Composable
private fun SectionTitle(sectionKey: String) {
    val label = HerCardLabels.section(sectionKey)?.let { stringResource(it) } ?: sectionKey
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}

/** 试验档顶上的说明（这些是测试模型、不上架）——一屏一次，不每张卡重复。 */
@Composable
private fun SectionNotice(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** 页顶：返回 + 「她长什么样」+「人格不变」的说明（稿 02 的核心承诺）。 */
@Composable
private fun HerListHeader(roleName: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Text("她长什么样", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = if (roleName.isNotBlank()) {
                "$roleName 的人格保持不变 · 选择她的呈现"
            } else {
                "人格保持不变 · 选择她的呈现"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// 点卡语义变了（开抽屉）：预览里抽屉没开，行为与之前一致（不选、不写偏好）。
// roleId 是配对判据（绑定字段，非 id 反推——旧桥已删）：预览卡要绑到 linche 才列得出来。
private val previewHers = listOf(
    HerSummary(
        id = "simple-linche-v1",
        name = "林澈 · 海边",
        tagline = "安静的默认形象",
        renderer = "simple",
        status = "published",
        packVersion = 3,
        effectCount = 4,
        stickerCount = 2,
        roleId = "linche",
    ),
    HerSummary(
        id = "live2d-linche-v2",
        name = "林澈 · Live2D",
        tagline = "会动的形象",
        renderer = "live2d",
        status = "published",
        packVersion = 2,
        effectCount = 5,
        stickerCount = 8,
        roleId = "linche",
    ),
    HerSummary(
        id = "live2d-linche-v3",
        name = "林澈 · Live2D 新装",
        tagline = "还在验收",
        renderer = "live2d",
        status = "draft",
        packVersion = 1,
        roleId = "linche",
    ),
)

@Preview(name = "her list", showBackground = true, widthDp = 390)
@Composable
private fun HerListPreview() {
    MaterialTheme {
        HerListScreen(
            state = HerListState(
                roleId = "linche",
                roleName = "林澈",
                items = hersForRole(previewHers, "linche"),
                localCards = localHerCards(listOf("ATRI", "Amadeus")),
                trialCards = trialHerCards(setOf("Hiyori")),
                currentLocalModel = "ATRI",
                vrmSlotModel = "TwistSample",
                choice = StageChoice.Engine(com.openapi.ks.myapp.dh.DhEngineId.LIVE2D),
            ),
            onPick = {},
            onFollowDefault = {},
            onPickLocal = {},
            onPickTrial = {},
            onBack = {},
        )
    }
}

@Preview(name = "her list empty", showBackground = true, widthDp = 390)
@Composable
private fun HerListEmptyPreview() {
    MaterialTheme {
        HerListScreen(
            state = HerListState(roleId = "linche", roleName = "林澈"),
            onPick = {},
            onFollowDefault = {},
            onPickLocal = {},
            onPickTrial = {},
            onBack = {},
        )
    }
}
