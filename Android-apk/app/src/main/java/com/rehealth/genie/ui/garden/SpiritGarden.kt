package com.rehealth.genie.ui.garden

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.R
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ui.HomeDailyBriefing
import com.rehealth.genie.ui.components.WatchPillTone
import com.rehealth.genie.ui.components.watchStatusPillPresentation
import kotlinx.coroutines.delay

internal enum class GardenPanel(val title: String) {
    HEALTH("今日状态"), GOALS("领元气"), OUTFIT("精灵装扮"), WORLD("切换世界")
}

internal val jade = Color(0xFF126655)
internal val milk = Color(0xF8FFFEF8)

@Composable
internal fun SpiritGarden(
    owner: String,
    simulated: Boolean,
    greeting: String,
    ring: RingUiState,
    briefing: HomeDailyBriefing,
    state: GardenState,
    modifier: Modifier,
    onToggle: (String) -> Unit,
    onDevice: () -> Unit,
    onSync: () -> Unit,
    onMetric: (RingMetricType) -> Unit,
    onNewChat: () -> Unit,
    onHistory: () -> Unit,
    onHealthOverview: () -> Unit,
    onBriefing: () -> Unit,
) {
    val prefs = LocalContext.current.getSharedPreferences("spirit_garden", Context.MODE_PRIVATE)
    // The previous day/night toggle had no default scene. Start on mint
    // until this owner makes a choice in the three-scene picker.
    val sceneKey = "$owner.scene"
    var scene by remember(owner) { mutableStateOf(GardenScene.fromSaved(prefs.getString(sceneKey, null))) }
    val night = scene == GardenScene.NIGHT
    var hat by remember(owner) { mutableStateOf(Headwear.entries.firstOrNull { it.name == prefs.getString("$owner.hat", "") } ?: Headwear.NONE) }
    var glasses by remember(owner) { mutableStateOf(Eyewear.entries.firstOrNull { it.name == prefs.getString("$owner.eyes", "") } ?: Eyewear.NONE) }
    var accessory by remember(owner) { mutableStateOf(Accessory.entries.firstOrNull { it.name == prefs.getString("$owner.bag", "") } ?: Accessory.NONE) }
    var panel by rememberSaveable(owner) { mutableStateOf<GardenPanel?>(null) }
    var menu by remember { mutableStateOf(false) }
    var action by remember { mutableIntStateOf(0) }
    var drinking by remember { mutableStateOf(false) }
    var response by remember { mutableStateOf("") }
    var turn by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val watered = state.goals.any { it.id == WATER && it.isCompleted }

    fun react(text: String = "", water: Boolean = false) {
        action++
        drinking = water
        response = text
    }
    fun checkIn(id: String) {
        val done = state.goals.first { it.id == id }.isCompleted
        onToggle(id)
        if (!done) {
            panel = null
            react(when (id) {
                WATER -> "咕嘟咕嘟，收到今天的水滴啦！"
                STRETCH -> "伸个懒腰，和我一起放松一下"
                else -> "又完成一件小事，元气 +1"
            }, water = id == WATER)
        } else {
            react("已撤销这次打卡")
        }
    }
    LaunchedEffect(action) {
        if (response.isNotEmpty()) {
            delay(2600)
            response = ""
        }
    }
    BackHandler(enabled = panel != null) { panel = null }
    val pose = GardenPose(scene, hat, glasses, accessory, state.mood, state.earned,
        panel != null, action, drinking, turn, dragging)
    BoxWithConstraints(modifier) {
        val height = maxHeight
        val width = maxWidth
        val ground = height * if (panel == null) .623f else .498f
        val small = width < 350.dp || height < 630.dp
        val bar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Crossfade(targetState = scene, modifier = Modifier.fillMaxSize(), label = "garden scene") {
            GardenBackground(it, Modifier.fillMaxSize())
        }
        GardenSurface(pose, Modifier.fillMaxSize()) {
            Image(painterResource(R.drawable.xiaohelin), null, Modifier.align(Alignment.TopCenter)
                .offset(y = ground - height * .36f).size(height * .36f))
        }
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = ground - height * .376f)
                .width(width * .55f).height(height * .375f)
                .semantics { contentDescription = "小禾灵" }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dx ->
                        change.consume()
                        turn += dx * 360f / size.width
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null, role = Role.Button, onClickLabel = "轻触小禾灵，查看今日状态",
                ) {
                    react()
                    if (panel == null) panel = GardenPanel.HEALTH
                },
        )
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.glass()
                    .clickable(role = Role.Button, onClickLabel = "滚动到今日健康概览") {
                        panel = null
                        onHealthOverview()
                    }
                    .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painterResource(R.drawable.xiaohelin), null,
                    Modifier.size(34.dp).background(Color(0xFFDDF6D7), CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("健康概览", fontSize = if (small) 14.sp else 15.sp, fontWeight = FontWeight.Bold, color = jade, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            val watch = watchStatusPillPresentation(ring)
            val deviceText = if (simulated) "模拟数据" else when (watch.tone) {
                WatchPillTone.CONNECTED -> watch.batteryLevel?.let { if (watch.isCharging) "充电 $it%" else "电量 $it%" } ?: "已连接"
                WatchPillTone.SYNCING -> "同步 ${ring.syncProgress.coerceIn(0,100)}%"
                WatchPillTone.PENDING -> "连接中"
                WatchPillTone.DISCONNECTED_BOUND -> "重新连接"
                WatchPillTone.UNBOUND -> "连接手表"
            }
            Row(Modifier.glass().clickable(onClick = onDevice).height(39.dp).padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Watch, if (simulated) null else watch.text, tint = jade, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text(deviceText, fontSize = 12.sp, color = jade, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Box {
                IconButton({ menu = true }, Modifier.size(39.dp).glass()) {
                    Icon(Icons.Outlined.MoreHoriz, "更多功能", tint = jade)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem({ Text("新建对话") }, { menu = false; onNewChat() })
                    DropdownMenuItem({ Text("本机会话") }, { menu = false; onHistory() })
                    DropdownMenuItem({ Text("今日简报") }, { menu = false; panel = null; onBriefing() })
                }
            }
        }

        if (panel == null) {
            Column(Modifier.align(Alignment.TopCenter).offset(y = maxOf(height * .139f, bar + 58.dp)).fillMaxWidth(.87f),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.glass().clickable { panel = GardenPanel.HEALTH }.padding(horizontal = 15.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(response.ifEmpty { state.message(greeting) },
                        fontSize = if (small) 12.sp else 13.sp, color = Color(0xFF25493C), fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Canvas(Modifier.size(16.dp, 8.dp)) {
                    drawPath(Path().apply {
                        lineTo(size.width, 0f)
                        lineTo(size.width / 2, size.height)
                        close()
                    }, milk)
                }
            }
            for (left in listOf(true, false)) {
                Column(
                    Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd)
                        .offset(y = height * .505f).width(width * .318f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null, role = Role.Button,
                        ) {
                            if (left || watered) panel = GardenPanel.GOALS else checkIn(WATER)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(height * .15f))
                    Text(if (left) "习惯小苗" else if (watered) "已补水 ✓" else "喝水打卡",
                        modifier = Modifier.glass().padding(horizontal = 10.dp, vertical = 5.dp),
                        fontSize = 11.sp, color = if (left) jade else Color(0xFF267997), fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.align(Alignment.TopCenter).offset(y = height * .686f).width(width * .372f)
                .clip(RoundedCornerShape(14.dp)).clickable { panel = GardenPanel.GOALS }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("今日元气  ${state.earned}/${state.goals.size}", fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    color = when (scene) {
                        GardenScene.MINT -> jade
                        GardenScene.DAY -> Color(0xFF534226)
                        GardenScene.NIGHT -> Color.White
                    })
                Row(Modifier.padding(top = 7.dp).fillMaxWidth(.83f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(state.goals.size) { index ->
                        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape)
                            .background(if (index < state.earned) Color(0xFF1BB98A) else if (night) Color(0x99FFFFFF) else Color(0x450B483D)))
                    }
                }
            }
            GardenDock(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((height * .21f).coerceAtMost(150.dp))) {
                panel = it
            }
        } else {
            GardenTray(
                panel = checkNotNull(panel), pose = pose, state = state, briefing = briefing, ring = ring,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height * .464f),
                onClose = { panel = null }, onToggle = ::checkIn,
                onDevice = onDevice, onMetric = onMetric, onSync = onSync,
                onScene = { selected ->
                    if (scene != selected) {
                        scene = selected
                        prefs.edit().putString(sceneKey, selected.name).apply()
                        react()
                    }
                },
                onHat = { hat = it; prefs.edit().putString("$owner.hat", it.name).apply(); react() },
                onGlasses = { glasses = it; prefs.edit().putString("$owner.eyes", it.name).apply(); react() },
                onAccessory = { accessory = it; prefs.edit().putString("$owner.bag", it.name).apply(); react() },
            )
        }
    }
}

internal fun Modifier.glass() = shadow(4.dp, CircleShape, ambientColor = Color(0x553E4739),
    spotColor = Color(0x554C4E36)).clip(CircleShape).background(milk).border(1.dp, Color.White, CircleShape)
