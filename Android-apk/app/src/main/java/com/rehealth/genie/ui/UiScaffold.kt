package com.rehealth.genie.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.rehealth.genie.data.profileAvatarStorageKey
import com.rehealth.genie.ring.data.RingSleepSessionEntity
import com.rehealth.genie.ui.theme.Canvas
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.Muted
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun Page(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .statusBarsPadding()
            .let { if (onBack != null) it.navigationBarsPadding() else it },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            if (onBack != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回", tint = Ink)
                    }
                    Column {
                        Text(title, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        subtitle?.let {
                            Text(it, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                }
            } else {
                Text(title, color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                subtitle?.let { Text(it, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
        item { content() }
    }
}

internal fun formatSyncTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

/** Real sleep duration; falls back to the persisted session span when the device omits stage details. */
internal fun sleepDurationMinutes(entity: RingSleepSessionEntity?): Int? {
    if (entity == null) return null
    return com.rehealth.genie.ring.canonicalSleepMinutes(entity)
}

internal fun formatSleepMinutes(entity: RingSleepSessionEntity?): String {
    val total = sleepDurationMinutes(entity) ?: return "--"
    return "${total / 60}h${total % 60}m"
}

/** Real step total from today's STEPS measurement, formatted with thousands separator. */
internal fun formatSteps(value: Double?): String =
    if (value == null) "--" else String.format("%,d", value.roundToInt())

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
}

internal fun accountOwnerKey(userId: String?, username: String?): String =
    profileAvatarStorageKey(
        userId?.takeIf(String::isNotBlank)
            ?: username?.takeIf(String::isNotBlank)
            ?: "signed-out",
    )

internal fun scopedViewModelKey(scope: String, ownerKey: String): String = "$scope-$ownerKey"

@Composable
internal fun ReHealthCardBlock(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), content = content)
    }
}

/**
 * Coordinates Material3 PullToRefreshBox with external async state ([externalRefreshing])
 * while ensuring the spinner never hangs when an operation completes synchronously or is skipped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReHealthPullToRefreshBox(
    externalRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorColor: Color = Mint,
    indicatorContainerColor: Color = Color.White,
    fallbackResetMillis: Long = 650L,
    content: @Composable BoxScope.() -> Unit,
) {
    var pullRefreshing by remember { mutableStateOf(false) }
    var sawExternalRefresh by remember { mutableStateOf(false) }
    LaunchedEffect(pullRefreshing, externalRefreshing) {
        if (!pullRefreshing) {
            sawExternalRefresh = false
            return@LaunchedEffect
        }
        if (externalRefreshing) {
            sawExternalRefresh = true
        } else if (sawExternalRefresh) {
            pullRefreshing = false
            sawExternalRefresh = false
        } else {
            delay(fallbackResetMillis)
            pullRefreshing = false
        }
    }
    val isRefreshing = pullRefreshing || externalRefreshing
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            pullRefreshing = true
            onRefresh()
        },
        state = pullState,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                color = indicatorColor,
                containerColor = indicatorContainerColor,
            )
        },
        content = content,
    )
}
