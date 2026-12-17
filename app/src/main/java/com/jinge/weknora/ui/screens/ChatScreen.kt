package com.jinge.weknora.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ArrowOutward
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jinge.weknora.data.Attachment
import com.jinge.weknora.data.ChatMessage
import com.jinge.weknora.data.ChatReference
import com.jinge.weknora.data.REASONING_LEVELS
import com.jinge.weknora.ui.AppViewModel
import com.jinge.weknora.ui.markdown.ImageLightbox
import com.jinge.weknora.ui.markdown.MarkdownBody
import com.jinge.weknora.ui.markdown.prepareAssistantContent
import com.jinge.weknora.ui.theme.Brand
import com.jinge.weknora.ui.theme.LocalFieldTheme
import com.jinge.weknora.ui.theme.brandAccentColor

/**
 * 对话页。
 *
 * 布局自上而下：消息列表 → 输入区。
 *
 * 运行参数条（智能体 / 模型 / 思考强度 / 联网搜索）放在顶部深色栏最上方
 * （见 MainActivity 的 topBar），不占用消息区和输入区之间的空间。
 * 改选只影响「下一条」提问，不会打断正在流式输出的回答。
 *
 * 附件入口只保留输入区那一个 —— 之前参数条上也有一个，两个入口做同一件事，
 * 位置还隔着半屏，属于纯冗余。参数条那个位置腾给「联网搜索」开关。
 */
@Composable
fun ChatScreen(
    vm: AppViewModel,
    onPickAttachments: () -> Unit = {}
) {
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    // 输入草稿留在 UI 层：纯界面状态，进 ViewModel 会让每次敲字触发整屏重组
    var draft by rememberSaveable { mutableStateOf("") }

    // 对话时不熄屏：一轮 RAG 问答经常 40s 起（联网搜索 70s+），
    // 读答案读到一半屏幕自动黑掉再解锁，体验很差。
    // 只在本页挂载期间生效，切到文档/设置页就恢复系统默认。
    val view = LocalView.current
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    // 流式输出时跟随滚动（用最后一条消息的正文长度做触发信号）
    val lastLen = vm.messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(vm.messages.size, lastLen) {
        if (vm.messages.isNotEmpty()) {
            listState.animateScrollToItem(vm.messages.lastIndex)
        }
    }

    // 全屏看图的覆盖层状态。放在本页而不是用系统 Dialog ——
    // Dialog 会另开 window，个别 ROM 上会出现白底/尺寸异常
    var lightbox by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            // 不显式刷底色：Scaffold 的 containerColor 本来就是 background，
            // 其他三个页面都没重刷，这里再涂一层只是多一道绘制指令
    ) {
        // 流式时贴着消息区顶部画一条细进度线，不打断阅读。
        // 参数条已挪到输入区上方，顶部不再有常驻的一行 chrome。
        Box(Modifier.fillMaxWidth()) {
            if (vm.streaming) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vm.messages.isEmpty()) {
                EmptyState(
                    kbName = vm.kbDisplayName,
                    docCount = vm.displayDocCount,
                    onSuggestion = { draft = it }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // animateItem：新消息淡入、位置变化有过渡，不再是硬插硬跳
                    items(vm.messages, key = { it.id }) { msg ->
                        MessageBubble(
                            msg = msg,
                            modifier = Modifier.animateItem(),
                            onCopy = { text ->
                                clipboard.setText(AnnotatedString(text))
                                vm.snackText = "已复制"
                            },
                            onImageClick = { src -> lightbox = src }
                        )
                    }
                }
            }
        }

        Composer(
            vm = vm,
            draft = draft,
            onDraftChange = { draft = it },
            onPickAttachments = onPickAttachments,
            onSend = {
                if (draft.isNotBlank()) {
                    vm.send(draft)
                    draft = ""
                }
            }
        )
    }

        // 覆盖在整页之上（含输入区）：看图时不该还能点到后面的按钮
        lightbox?.let { src ->
            ImageLightbox(src, "知识库图片") { lightbox = null }
        }
    }
}

/* ============================================================
 * 运行参数条
 * ============================================================ */

/**
 * 运行参数条：三个下拉（智能体 / 模型 / 思考强度）+ 一个联网搜索开关。
 *
 * 上一版只画图标不画字，四个淡紫圆圈排在一行，用户得靠空态里那段说明
 * 才知道谁是谁 —— 图标猜谜是 UI 里最亏的一笔。这一版改成**带文字的 chip**：
 * 每个 chip 自己说明自己，空态里那段「上方图标可切换…」因此可以直接删掉。
 *
 * 参数条可横向滚动：知识库直答、模型名前缀、思考强度三件事加一起，
 * 窄屏一行放不下，宁可让它滑，也不要截断成「知识库直…」。
 *
 * 位置在**输入区上方**（排版方案 B）。因此下拉菜单不能假设下面有空间：
 * [ParamChip] 里给菜单限了最大高度，让 Material3 的位置计算把它翻到 chip 上方展开，
 * 否则一串模型名会被屏幕底边裁掉。
 */
@Composable
fun OptionBar(vm: AppViewModel, onDark: Boolean = false) {
    val agentName = vm.agents.firstOrNull { it.id == vm.selectedAgentId }?.name ?: "直答"
    val modelName = vm.chatModels.firstOrNull { it.id == vm.selectedModelId }?.label ?: "模型默认"
    val effortName = REASONING_LEVELS.firstOrNull { it.value == vm.reasoningEffort }?.label ?: "思考默认"
    val anyCustom = vm.selectedAgentId.isNotBlank() ||
        vm.selectedModelId.isNotBlank() ||
        vm.reasoningEffort.isNotBlank() ||
        vm.webSearchEnabled

    Surface(color = if (onDark) Color.Transparent else MaterialTheme.colorScheme.surface) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(
                    start = 10.dp,
                    end = 10.dp,
                    top = if (onDark) 0.dp else 8.dp,
                    bottom = 8.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "配置",
                style = MaterialTheme.typography.labelSmall,
                color = if (onDark) Brand.OnTopBar.copy(alpha = Brand.ON_TOP_BAR_SECONDARY_ALPHA)
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            ParamChip(
                icon = Icons.Outlined.SmartToy,
                label = agentName,
                active = vm.selectedAgentId.isNotBlank(),
                onDark = onDark,
                // 列表为空时点开就补拉一次：启动时网络未就绪 / 上次失败后不必重启 App
                onOpen = { if (vm.agents.isEmpty() && !vm.agentsLoading) vm.loadAgents() }
            ) { close ->
                DropdownMenuItem(
                    text = { Text("知识库直答（不用智能体）") },
                    onClick = { vm.selectAgent(""); close() }
                )
                if (vm.agentsLoading && vm.agents.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("正在加载智能体…") },
                        onClick = {},
                        enabled = false
                    )
                }
                vm.agentsError?.let { err ->
                    DropdownMenuItem(
                        text = { Text("智能体加载失败：$err（点此重试）", maxLines = 2) },
                        onClick = { vm.loadAgents() }
                    )
                }
                if (!vm.agentsLoading && vm.agentsError == null && vm.agents.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("暂无可用智能体") },
                        onClick = {},
                        enabled = false
                    )
                }
                vm.agents.forEach { a ->
                    DropdownMenuItem(
                        // material3 1.3 的 DropdownMenuItem 没有 supportingText，
                        // 描述拼进标题里，超出用省略号
                        text = {
                            Text(
                                if (a.description.isBlank()) a.name
                                else "${a.name} · ${a.description}",
                                maxLines = 1
                            )
                        },
                        onClick = { vm.selectAgent(a.id); close() }
                    )
                }
            }

            ParamChip(
                icon = Icons.Outlined.Memory,
                label = modelName,
                active = vm.selectedModelId.isNotBlank(),
                onDark = onDark,
                onOpen = { if (vm.models.isEmpty() && !vm.modelsLoading) vm.loadModels() }
            ) { close ->
                DropdownMenuItem(
                    text = { Text("默认模型（跟随知识库配置）") },
                    onClick = { vm.selectedModelId = ""; close() }
                )
                if (vm.modelsLoading && vm.models.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("正在加载模型…") },
                        onClick = {},
                        enabled = false
                    )
                }
                vm.modelsError?.let { err ->
                    DropdownMenuItem(
                        text = { Text("模型加载失败：$err（点此重试）", maxLines = 2) },
                        onClick = { vm.loadModels() }
                    )
                }
                if (!vm.modelsLoading && vm.modelsError == null && vm.models.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("暂无可用对话模型") },
                        onClick = {},
                        enabled = false
                    )
                }
                vm.chatModels.forEach { m ->
                    DropdownMenuItem(
                        text = { Text(m.label, maxLines = 1) },
                        onClick = { vm.selectedModelId = m.id; close() }
                    )
                }
            }

            ParamChip(
                icon = Icons.Outlined.Bolt,
                label = effortName,
                active = vm.reasoningEffort.isNotBlank(),
                onDark = onDark
            ) { close ->
                REASONING_LEVELS.forEach { lv ->
                    DropdownMenuItem(
                        text = { Text(lv.label) },
                        onClick = { vm.reasoningEffort = lv.value; close() }
                    )
                }
            }

            ToggleChip(
                icon = Icons.Outlined.Public,
                label = "联网",
                on = vm.webSearchEnabled,
                onDark = onDark
            ) { vm.webSearchEnabled = !vm.webSearchEnabled }

            // 有非默认项时才出现，一键回到「全部默认」，紧跟在参数组后面
            if (anyCustom) {
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .size(width = 1.dp, height = 18.dp)
                        .background(
                            if (onDark) Color.White.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                )
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable {
                            vm.selectAgent("")
                            vm.selectedModelId = ""
                            vm.reasoningEffort = ""
                            vm.webSearchEnabled = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.RestartAlt,
                        contentDescription = "恢复默认参数",
                        Modifier.size(17.dp),
                        tint = if (onDark) Brand.OnTopBar.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * 参数 chip：图标 + 当前值 + 下拉箭头。
 *
 * active = 改过默认值 → 主色容器 + 主色描边，一眼能看出「这条不是默认」。
 * 当前值直接写在 chip 上，不再靠小圆点和无障碍描述暗示。
 */
@Composable
private fun ParamChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onDark: Boolean = false,
    onOpen: () -> Unit = {},
    menu: @Composable (close: () -> Unit) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    val container = when {
        active && onDark -> brandAccentColor()
        active -> MaterialTheme.colorScheme.primaryContainer
        onDark -> Color.White.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val content = when {
        active && onDark -> Color.White
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        onDark -> Brand.OnTopBar
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = when {
        onDark && active -> Color.White.copy(alpha = 0.35f)
        onDark -> Color.White.copy(alpha = 0.18f)
        active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Box {
        Row(
            Modifier
                .clip(shape)
                .background(container)
                .border(0.8.dp, borderColor, shape)
                .clickable { open = true; onOpen() }
                .padding(start = 8.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, Modifier.size(13.dp), tint = content)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp)
            )
            Icon(
                Icons.Filled.ArrowDropDown, null,
                Modifier.size(14.dp),
                tint = content.copy(alpha = 0.7f)
            )
        }
        // 限高，长模型列表在顶部展开时也能在菜单内滚动
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 300.dp)
        ) {
            menu { open = false }
        }
    }
}

/**
 * 联网搜索开关。
 *
 * 跟旁边三个下拉不是一个语义：那三个是「选项」（点开列表里挑一个），
 * 这个是「开关」（点一下就切换，没有中间态）。所以视觉上也分开表达 ——
 * 开着用**实心信号青**填充，关着用中性底，而不是下拉那种「容器色 + 描边」。
 *
 * 对应请求体字段 `web_search_enabled`。实测开关差异：
 *   关 → 只用 search_knowledge / wiki_search（本地知识库）
 *   开 → 额外调用 web_search / web_fetch，耗时从 43s 涨到 75s
 */
@Composable
private fun ToggleChip(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onDark: Boolean = false,
    onToggle: () -> Unit
) {
    val shape = MaterialTheme.shapes.small
    val container = when {
        on && onDark -> brandAccentColor()
        on -> MaterialTheme.colorScheme.primary
        onDark -> Color.White.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val content = when {
        on && onDark -> Color.White
        on -> MaterialTheme.colorScheme.onPrimary
        onDark -> Brand.OnTopBar
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier
            .clip(shape)
            .background(container)
            .border(
                0.8.dp,
                when {
                    on -> Color.Transparent
                    onDark -> Color.White.copy(alpha = 0.18f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
                shape
            )
            .clickable(onClick = onToggle)
            .padding(start = 9.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = content)
        Text(label, style = MaterialTheme.typography.labelMedium, color = content, maxLines = 1)
    }
}

/* ============================================================
 * 消息
 * ============================================================ */

/**
 * 一条消息。
 *
 * 正文可长按选中复制：Compose 的 [Text] **默认不支持文本选择**，必须显式包一层
 * [SelectionContainer]（长按 → 拖选 → 系统复制菜单）。此前整页一个都没有，
 * 所以长按毫无反应 —— 这就是「对话内容无法复制」的原因。
 *
 * 助手回答另外挂一个一键复制按钮：答案动辄上千字，在手机上拖着选到一半手滑
 * 就得重来；按钮用来兜住这种长文本场景。用户自己的提问短，长按选中就够，
 * 不给按钮是为了不让每个气泡都多出一行控件。
 */
@Composable
private fun MessageBubble(
    msg: ChatMessage,
    modifier: Modifier = Modifier,
    onCopy: (String) -> Unit = {},
    onImageClick: (String) -> Unit = {}
) {
    val isUser = msg.role == ChatMessage.Role.USER
    // Keep stream deltas raw. Separate reasoning and repair image handles at display time.
    val answer = remember(msg.content, msg.thinking, msg.references, msg.docImages) {
        prepareAssistantContent(msg.content, msg.thinking, msg.referenceImages + msg.docImages)
    }
    val body = answer.body
    val ember = LocalFieldTheme.current
    // 经典主题：16dp 气泡；墨焰 EMBER：更利落的纸面/墨块与切角
    val bubbleShape = if (ember) {
        if (isUser) RoundedCornerShape(10.dp, 2.dp, 10.dp, 10.dp)
        else RoundedCornerShape(2.dp, 12.dp, 12.dp, 12.dp)
    } else if (isUser)
        RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
    else
        RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)

    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = bubbleShape,
            // 助手气泡用「白底 + 细描边」而不是阴影：
            // 浅色模式下 shadowElevation=1dp 几乎看不见，等于白加一层成本
            color = if (isUser) {
                if (ember) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            } else MaterialTheme.colorScheme.surface,
            border = if (isUser) null
            else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            // 两边不等宽：用户提问是自己敲的短句，窄气泡更像「我说的话」；
            // 助手回答给到 560dp —— 原来一律 320dp，手机上频繁折行，
            // 表格和代码块更是被挤成一条竖线。这里是上限不是定宽，
            // 短回答（「好的」）仍会自然收窄。
            modifier = Modifier.widthIn(max = if (isUser) 300.dp else 560.dp)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (isUser) {
                    if (msg.attachments.isNotEmpty()) {
                        AttachmentRow(msg.attachments, onSurface = true)
                    }
                    SelectionContainer {
                        Text(
                            msg.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (ember) MaterialTheme.colorScheme.onSecondary
                            else MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    return@Surface
                }

                if (msg.tools.isNotEmpty()) {
                    ToolChips(msg.tools)
                }
                if (answer.thinking.isNotBlank()) {
                    ThinkingBlock(msg.id, answer.thinking)
                }
                if (body.isNotBlank()) {
                    // 模型回答是 Markdown（标题 / 列表 / 表格 / 代码块 / 图片）。
                    // 直接塞进 Text 会连 `#`、`**`、`|` 一起原样显示 ——
                    // 这就是「对话结果不适合手机端排版」的根因。
                    SelectionContainer {
                        MarkdownBody(body, onImageClick = onImageClick)
                    }
                }
                // 来源里的配图不再跟在气泡末尾：正文没画图就不给图。
                if (msg.references.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    ReferenceList(msg.references)
                }
                // 一键复制。只在回答真的落地（非流式、有正文）时出现 ——
                // 流式过程中正文还在变，给按钮反而会让人复制到半截
                if (!msg.streaming && body.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(
                            onClick = { onCopy(body) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = "复制这条回答",
                                Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                msg.error?.let { err ->
                    // 服务端有时把同一条错误既塞进正文、又在 error 字段里给一遍。
                    // 正文已经写清楚了就别再红字重复一次 —— 同一句话出现两遍，
                    // 看起来像报了两个错。
                    if (err.isNotBlank() && !body.contains(err.trim())) {
                        Text(
                            err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                // 还没出内容：给一个「思考中」的等待态，免得看起来像卡死
                AnimatedVisibility(
                    visible = msg.streaming && body.isBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            // 联网搜索要先搜再答，第一轮 70s 上下，得说清楚在干什么
                            if (msg.webSearch) "  正在联网搜索…" else "  思考中…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolChips(tools: List<String>) {
    Row(
        Modifier.padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tools.take(4).forEach { t ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.Build, null,
                        Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        "  $t",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * 思考过程：默认折叠成一行，点开看全文。
 * 放在气泡里会很长，直接全展开会把答案挤到屏幕外。
 */
@Composable
private fun ThinkingBlock(messageId: String, thinking: String) {
    var expanded by rememberSaveable(messageId) { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 2.dp)) {
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(value = expanded, role = Role.Button, onValueChange = { expanded = it })
                    .heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Psychology, null,
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (expanded) "  思考过程 · 点击收起" else "  思考过程 · 点击展开",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                SelectionContainer {
                    Text(
                        thinking.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachmentRow(names: List<String>, onSurface: Boolean) {
    Column(
        Modifier.padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        names.forEach { n ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (onSurface)
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.AttachFile, null, Modifier.size(14.dp),
                        tint = if (onSurface) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "  $n",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (onSurface) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/* ============================================================
 * 空态 / 输入区
 * ============================================================ */

@Composable
private fun EmptyState(
    kbName: String?,
    docCount: Int,
    onSuggestion: (String) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 空态是「欢迎 + 指路」：一个托盘 + 一句标题 + 一行当前知识库，
        // 剩下的空间交给三条可以直接点的示例问句 —— 比一大段说明文字有用
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.Forum, null,
                    Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Text(
            "向知识库提问",
            Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            buildString {
                append(kbName ?: "未选择知识库")
                if (docCount > 0) append(" · $docCount 篇文档")
            },
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Column(
            Modifier
                .padding(top = 26.dp)
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SuggestRow("这台设备的默认管理地址是多少？", onSuggestion)
            SuggestRow("报错代码一般怎么排查？", onSuggestion)
            SuggestRow("把配置步骤整理成一份清单", onSuggestion)
        }
    }
}

/** 空态里的一条示例问句：点一下填进输入框，不直接发送（用户还能改） */
@Composable
private fun SuggestRow(text: String, onPick: (String) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick(text) }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                Icons.Outlined.ArrowOutward, null,
                Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun Composer(
    vm: AppViewModel,
    draft: String,
    onDraftChange: (String) -> Unit,
    onPickAttachments: () -> Unit,
    onSend: () -> Unit
) {
    val ember = LocalFieldTheme.current
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            // 已挂上的附件：可单独移除，随下一条提问一起发出
            if (vm.attachments.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    vm.attachments.forEach { att -> AttachedChip(att, vm) }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                // 附件入口并进输入行：原来它在输入框下面单独一行 + 一句说明，
                // 一行里只放一个回形针，说明文字还占了半屏宽
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            0.8.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            MaterialTheme.shapes.medium
                        )
                        .clickable(onClick = onPickAttachments),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.AttachFile,
                        contentDescription = "添加附件",
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.size(6.dp))

                if (vm.currentSessionId != null) {
                    IconButton(
                        onClick = { vm.refreshCurrentSession() },
                        enabled = !vm.refreshingMessages,
                        modifier = Modifier.size(40.dp)
                    ) {
                        if (vm.refreshingMessages) {
                            CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = "刷新对话",
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.size(4.dp))
                }

                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp, max = 120.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { inner ->
                        Box {
                            if (draft.isEmpty()) Text("提问…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            inner()
                        }
                    }
                )

                Spacer(Modifier.size(6.dp))

                if (vm.streaming) {
                    FilledIconButton(
                        onClick = { vm.stopStreaming() },
                        modifier = Modifier.size(40.dp),
                        shape = if (ember) MaterialTheme.shapes.small else CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "停止生成", modifier = Modifier.size(20.dp))
                    }
                } else {
                    FilledIconButton(
                        onClick = onSend,
                        modifier = Modifier.size(40.dp),
                        shape = if (ember) MaterialTheme.shapes.small else CircleShape,
                        enabled = draft.isNotBlank()
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "发送",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachedChip(att: Attachment, vm: AppViewModel) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.AttachFile, null, Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                " ${att.fileName}",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                modifier = Modifier.widthIn(max = 140.dp)
            )
            IconButton(
                onClick = { vm.removeAttachment(att) },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "移除", Modifier.size(14.dp))
            }
        }
    }
}

/**
 * 参考来源。默认收成一行（「参考 3 篇」），点开才展开标题与摘要。
 *
 * 不默认展开的原因：答案本身才是主体，来源是佐证；
 * 但也不能不给 —— 用户需要知道这段回答是「从哪本手册里翻出来的」。
 */
@Composable
private fun ReferenceList(refs: List<ChatReference>) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Description, null,
                    Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "  参考 ${refs.size} 篇",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "收起来源" else "展开来源",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    refs.take(8).forEach { r ->
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                r.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (r.snippet.isNotBlank()) {
                                Text(
                                    r.snippet,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (r.url.isNotBlank()) {
                                Text(
                                    r.url.substringAfter("://").substringBefore('/'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
