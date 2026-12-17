package com.rehealth.genie.ui.garden

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.R
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ui.HomeDailyBriefing
import com.rehealth.genie.ui.homeTodayVitalsPresentation
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.Muted
import com.rehealth.genie.ui.toMetricType

@Composable
internal fun GardenTray(
    panel: GardenPanel,
    pose: GardenPose,
    state: GardenState,
    briefing: HomeDailyBriefing,
    ring: RingUiState,
    modifier: Modifier,
    onClose: () -> Unit,
    onToggle: (String) -> Unit,
    onDevice: () -> Unit,
    onMetric: (RingMetricType) -> Unit,
    onSync: () -> Unit,
    onNight: (Boolean) -> Unit,
    onHat: (Headwear) -> Unit,
    onGlasses: (Eyewear) -> Unit,
    onAccessory: (Accessory) -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    Column(modifier.shadow(10.dp, shape).clip(shape).background(Color(0xFAFFFEF9)).padding(horizontal = 18.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
            .size(34.dp,4.dp).background(Color(0xFFCEDCD7), CircleShape))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(panel.title, color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (panel == GardenPanel.GOALS) Text("已收集 ${state.earned}/${state.goals.size}", color = jade, fontSize = 13.sp)
            if (panel == GardenPanel.HEALTH) Text(briefing.statusLabel, color = jade, fontSize = 13.sp)
            IconButton(onClose) { Icon(Icons.Outlined.Close, "收起", tint = Muted) }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (panel) {
                GardenPanel.OUTFIT -> {
                    Options("头饰", Headwear.entries, pose.hat, { it.label }, onHat)
                    Options("眼镜", Eyewear.entries, pose.glasses, { it.label }, onGlasses)
                    Options("配饰", Accessory.entries, pose.accessory, { it.label }, onAccessory)
                    Text("左右拖动小禾灵，看看背面吧", color = Muted, fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
                }
                GardenPanel.WORLD -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(false, true).forEach { dark ->
                            val current = dark == pose.night
                            val tileShape = RoundedCornerShape(20.dp)
                            Column(Modifier.weight(1f).clip(tileShape)
                                .background(if (current) Color(0xFFD8F6E4) else Color(0xFFF0F1EB))
                                .border(if (current) 2.dp else 0.dp, if (current) Mint else Color.Transparent, tileShape)
                                .clickable { onNight(dark) }) {
                                Image(painterResource(if (dark) R.drawable.garden_night else R.drawable.garden_day),
                                    null, Modifier.fillMaxWidth().height(117.dp), contentScale = ContentScale.Crop,
                                    alignment = androidx.compose.ui.BiasAlignment(0f, -.5f))
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (dark) "花灯月夜" else "晴光小院", fontSize = 14.sp, color = jade, fontWeight = FontWeight.Bold)
                                    if (current) Icon(Icons.Outlined.Check,"当前场景", tint = jade, modifier = Modifier.padding(start = 4.dp).size(16.dp))
                                }
                            }
                        }
                    }
                }
                GardenPanel.GOALS -> {
                    Text("每项每天领一次，轻点可撤销手动打卡。", fontSize = 12.sp, color = Muted)
                    state.goals.forEach { goal ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                            .background(if (goal.isCompleted) Color(0xFFE1F8EA) else Color(0xFFF2F4EC))
                            .clickable(enabled = !goal.isAutoCompleted) { onToggle(goal.id) }
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(goal.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                                Text(goal.subtitle, fontSize = 11.sp, color = Muted, lineHeight = 16.sp)
                            }
                            Text(if (goal.isAutoCompleted) "自动达成" else if (goal.isCompleted) "已领取 ✓" else "打卡 +1",
                                fontSize = 12.sp, color = jade, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                GardenPanel.HEALTH -> {
                    val stats = homeTodayVitalsPresentation(ring)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        stats.tiles.forEach { tile ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEAF6F1))
                                .clickable { onMetric(tile.kind.toMetricType()) }.padding(vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(tile.label, fontSize = 12.sp, color = jade)
                                Text(tile.value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                                if (tile.hasValue && tile.unit.isNotBlank()) Text(tile.unit, fontSize = 10.sp, color = Muted)
                            }
                        }
                    }
                    Text(if (briefing.hasData) briefing.headline else "还没收到手表数据，先陪我做件小事吧。", fontSize = 14.sp, color = Ink, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                    Text(if (briefing.hasData) briefing.detailSummary else "点水碗记录喝水，或到「领元气」打卡。连接手表后，这里会显示你的健康简报。", fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
                    Button(if (stats.showSyncAction) onSync else onDevice,
                        enabled = !stats.showSyncAction || stats.syncEnabled, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = jade)) {
                        Text(if (stats.showSyncAction) stats.syncLabel else "连接手表")
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> Options(title: String, choices: List<T>, current: T, label: (T) -> String, select: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 13.sp, color = Muted, modifier = Modifier.width(38.dp))
        choices.forEach { item ->
            val picked = item == current
            Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(15.dp))
                .background(if (picked) jade else Color(0xFFECF2EB)).clickable { select(item) },
                contentAlignment = Alignment.Center) {
                Text(label(item), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (picked) Color.White else jade)
            }
        }
    }
}
