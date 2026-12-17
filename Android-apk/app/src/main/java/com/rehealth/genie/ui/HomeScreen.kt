package com.rehealth.genie.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rehealth.genie.R
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.data.HealthChatMessageEntity
import com.rehealth.genie.data.HealthChatConversationEntity
import com.rehealth.genie.data.HealthChatRepository
import com.rehealth.genie.data.profileAvatarStorageKey
import com.rehealth.genie.network.PatientInterventionPayload
import com.rehealth.genie.network.dto.BehaviorRecordDto
import com.rehealth.genie.phm.Intervention
import com.rehealth.genie.ring.RingConnectionState
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ui.components.WatchStatusPill
import com.rehealth.genie.ui.theme.Canvas
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted
import kotlin.math.roundToInt

internal const val HOME_WEARABLE_ANALYSIS_ACTION_LABEL = "穿戴数据解读"
internal const val HOME_WEARABLE_ANALYSIS_PROMPT = "请分析我最近同步的穿戴设备健康数据"

internal enum class HomeVitalKind {
    HEART_RATE,
    BLOOD_OXYGEN,
    STEPS,
    SLEEP,
}

internal fun HomeVitalKind.toMetricType(): RingMetricType = when (this) {
    HomeVitalKind.HEART_RATE -> RingMetricType.HEART_RATE
    HomeVitalKind.BLOOD_OXYGEN -> RingMetricType.BLOOD_OXYGEN
    HomeVitalKind.STEPS -> RingMetricType.STEPS
    HomeVitalKind.SLEEP -> RingMetricType.SLEEP
}

internal data class HomeVitalTilePresentation(
    val kind: HomeVitalKind,
    val label: String,
    val value: String,
    val unit: String,
    val hasValue: Boolean,
)

internal data class HomeTodayVitalsPresentation(
    val tiles: List<HomeVitalTilePresentation>,
    val showSyncAction: Boolean,
    val syncEnabled: Boolean,
    val syncLabel: String,
    val lastSyncLabel: String?,
)

internal fun homeTodayVitalsPresentation(state: RingUiState): HomeTodayVitalsPresentation {
    val heartRate = state.measurements[RingMetricType.HEART_RATE]
        ?.primaryValue
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.roundToInt()
        ?.toString()
    val bloodOxygen = state.measurements[RingMetricType.BLOOD_OXYGEN]
        ?.primaryValue
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.roundToInt()
        ?.toString()
    val stepsValue = state.todayActivitySteps?.takeIf { it >= 0L }?.toDouble()
        ?: state.activity?.steps?.takeIf { it > 0 }?.toDouble()
        ?: state.measurements[RingMetricType.STEPS]?.primaryValue?.takeIf { it.isFinite() && it >= 0.0 }
    val stepsText = formatSteps(stepsValue)
    val sleepText = formatSleepMinutes(state.sleep)

    val tiles = listOf(
        HomeVitalTilePresentation(
            kind = HomeVitalKind.HEART_RATE,
            label = "心率",
            value = heartRate ?: "--",
            unit = "bpm",
            hasValue = heartRate != null,
        ),
        HomeVitalTilePresentation(
            kind = HomeVitalKind.BLOOD_OXYGEN,
            label = "血氧",
            value = bloodOxygen ?: "--",
            unit = "%",
            hasValue = bloodOxygen != null,
        ),
        HomeVitalTilePresentation(
            kind = HomeVitalKind.STEPS,
            label = "今日步数",
            value = stepsText,
            unit = "步",
            hasValue = stepsValue != null,
        ),
        HomeVitalTilePresentation(
            kind = HomeVitalKind.SLEEP,
            label = "最近睡眠",
            value = sleepText,
            unit = "",
            hasValue = sleepText != "--",
        ),
    )

    val isSyncing = state.isSyncing
    val showSyncAction = state.connectedDevice != null || isSyncing
    val syncLabel = if (isSyncing) {
        "同步中 ${state.syncProgress.coerceIn(0, 100)}%"
    } else {
        "同步"
    }
    return HomeTodayVitalsPresentation(
        tiles = tiles,
        showSyncAction = showSyncAction,
        syncEnabled = state.connectedDevice != null && !isSyncing,
        syncLabel = syncLabel,
        lastSyncLabel = state.lastSyncAt?.let(::formatSyncTime),
    )
}

internal data class HomeNoticePresentation(
    val message: String,
    val isError: Boolean,
    val showLoginAction: Boolean,
)

internal fun resolveHomeAssistantNotice(
    isLoggedIn: Boolean,
    guestGuideVisible: Boolean,
    chatState: HealthChatUiState,
    behaviorState: BehaviorRecordUiState,
    voiceMessage: String?,
): HomeNoticePresentation? = when {
    !isLoggedIn && (guestGuideVisible || chatState.requiresLogin || behaviorState.requiresLogin) ->
        HomeNoticePresentation(
            message = GUEST_HOME_ASSISTANT_GUIDE,
            isError = false,
            showLoginAction = true,
        )
    chatState.errorMessage != null ->
        HomeNoticePresentation(
            message = chatState.errorMessage,
            isError = true,
            showLoginAction = chatState.requiresLogin && !isLoggedIn,
        )
    behaviorState.error != null ->
        HomeNoticePresentation(
            message = behaviorState.error,
            isError = true,
            showLoginAction = behaviorState.requiresLogin && !isLoggedIn,
        )
    chatState.noticeMessage != null ->
        HomeNoticePresentation(
            message = chatState.noticeMessage,
            isError = false,
            showLoginAction = chatState.requiresLogin && !isLoggedIn,
        )
    behaviorState.message != null ->
        HomeNoticePresentation(
            message = behaviorState.message,
            isError = false,
            showLoginAction = behaviorState.requiresLogin && !isLoggedIn,
        )
    voiceMessage != null ->
        HomeNoticePresentation(
            message = voiceMessage,
            isError = false,
            showLoginAction = false,
        )
    else -> null
}

@Composable
internal fun HomeScreen(
    ringState: RingUiState = RingUiState(),
    onOpenDeviceBinding: () -> Unit = {},
    onSyncDevice: () -> Unit = {},
    onRefreshProfile: () -> Unit = {},
    onNavigateToData: () -> Unit = {},
    onOpenMetricDetail: (RingMetricType) -> Unit = { onNavigateToData() },
    onGoToLogin: () -> Unit = {},
) {
    val context = LocalContext.current
    val application = context.applicationContext as ReHealthApplication
    val chatOwnerKey = remember(application.sessionStore.userId, application.sessionStore.username) {
        accountOwnerKey(application.sessionStore.userId, application.sessionStore.username)
    }
    var input by remember(chatOwnerKey) { mutableStateOf("") }
    var showActions by remember(chatOwnerKey) { mutableStateOf(false) }
    var guestGuideVisible by remember(chatOwnerKey) { mutableStateOf(false) }
    var voiceMessage by remember(chatOwnerKey) { mutableStateOf<String?>(null) }
    var showMicrophonePermissionDialog by remember(chatOwnerKey) { mutableStateOf(false) }
    var showMicrophoneSettingsDialog by remember(chatOwnerKey) { mutableStateOf(false) }
    var showConversationManager by remember(chatOwnerKey) { mutableStateOf(false) }
    var conversationToDelete by remember(chatOwnerKey) { mutableStateOf<HealthChatConversationEntity?>(null) }
    var showClearConversationsConfirmation by remember(chatOwnerKey) { mutableStateOf(false) }
    var pendingPhotoPath by rememberSaveable(chatOwnerKey) { mutableStateOf<String?>(null) }
    val chatViewModel: HealthChatViewModel = viewModel(
        key = scopedViewModelKey("health-chat", chatOwnerKey),
        factory = remember(application) { HealthChatViewModel.Factory(application) },
    )
    val messages by chatViewModel.messages.collectAsState()
    val conversations by chatViewModel.conversations.collectAsState()
    val activeConversationId by chatViewModel.activeConversationId.collectAsState()
    val chatState by chatViewModel.uiState.collectAsState()
    val behaviorViewModel: BehaviorRecordViewModel = viewModel(
        key = scopedViewModelKey("behavior-records", chatOwnerKey),
        factory = remember(application) { BehaviorRecordViewModel.Factory(application) },
    )
    val behaviorState by behaviorViewModel.state.collectAsState()

    val today = currentLocalDay()
    val briefingStore = remember(context) { HomeDailyBriefingStore(context) }
    var checkedGoalIds by remember(chatOwnerKey, today) {
        mutableStateOf(briefingStore.loadCheckedGoalIds(chatOwnerKey, today))
    }
    val dailyBriefing = remember(
        ringState.measurements,
        ringState.sleep,
        ringState.activity,
        ringState.todayActivitySteps,
        today,
        checkedGoalIds,
    ) {
        buildHomeDailyBriefing(
            state = ringState,
            today = today,
            checkedGoalIds = checkedGoalIds,
        )
    }
    LaunchedEffect(chatOwnerKey, today) {
        behaviorViewModel.refreshToday()
    }

    val session = application.sessionStore
    val isLoggedIn = session.isLoggedIn
    val displayName = session.realname?.takeIf(String::isNotBlank)
        ?: session.username?.takeIf(String::isNotBlank)
    val messageListState = rememberLazyListState()
    val latestMessageId = messages.lastOrNull()?.messageId
    LaunchedEffect(activeConversationId, latestMessageId, chatState.isLoading) {
        if (messages.isEmpty() && !chatState.isLoading) return@LaunchedEffect
        withFrameNanos { }
        val lastItemIndex = messageListState.layoutInfo.totalItemsCount - 1
        if (lastItemIndex >= 0) {
            messageListState.animateScrollToItem(lastItemIndex)
        }
    }
    val greetingPrefix = remember {
        val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        when {
            h < 6 -> "凌晨好"
            h < 12 -> "早上好"
            h < 14 -> "中午好"
            h < 18 -> "下午好"
            else -> "晚上好"
        }
    }

    fun askAi(text: String) {
        val question = text.trim()
        if (question.isBlank() || chatState.isLoading) return
        if (!isLoggedIn) {
            showActions = false
            guestGuideVisible = true
            return
        }
        chatViewModel.send(question)
        input = ""
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val recognized = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!recognized.isNullOrBlank()) {
                input = recognized
                voiceMessage = "语音已转换为文字，请确认后发送"
            } else {
                voiceMessage = "没有听清，请再试一次或使用键盘输入"
            }
        }
    }
    fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出你的健康问题")
        }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { voiceMessage = "当前设备没有可用的系统语音输入，请使用键盘输入" }
    }
    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceInput()
        } else {
            voiceMessage = "麦克风权限未授权，你仍可以使用键盘输入"
            showMicrophoneSettingsDialog = true
        }
    }
    fun requestVoiceInput() {
        if (!isLoggedIn) {
            showActions = false
            guestGuideVisible = true
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startVoiceInput()
        } else {
            showMicrophonePermissionDialog = true
        }
    }

    fun createPhotoTarget(): Pair<File, Uri> {
        val directory = File(context.cacheDir, "behavior-photos").apply { mkdirs() }
        val file = File.createTempFile("behavior-", ".jpg", directory)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val photoFile = pendingPhotoPath?.let(::File)
        pendingPhotoPath = null
        if (captured && photoFile != null) {
            behaviorViewModel.analyzePhoto(photoFile)
        } else if (photoFile != null) {
            runCatching { photoFile.delete() }
            voiceMessage = "已取消拍照"
        }
    }
    fun startCamera() {
        runCatching {
            createPhotoTarget().also { (photoFile, uri) ->
                pendingPhotoPath = photoFile.absolutePath
                cameraLauncher.launch(uri)
            }
        }.onFailure {
            voiceMessage = "当前设备无法打开系统相机"
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else voiceMessage = "未授权相机权限，无法拍照记录"
    }
    fun requestCamera() {
        showActions = false
        if (!isLoggedIn) {
            guestGuideVisible = true
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Canvas).statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("小禾灵", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("你的健康伙伴一直在这里", color = Muted, fontSize = 11.sp)
            }
            IconButton(onClick = chatViewModel::newConversation) {
                Icon(Icons.Outlined.AddComment, "新建对话", tint = Ink)
            }
            IconButton(onClick = { showConversationManager = true }) {
                Icon(Icons.Outlined.History, "本机会话", tint = Ink)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 8.dp),
        ) {
            WatchStatusPill(
                state = ringState,
                onOpenDeviceBinding = onOpenDeviceBinding,
            )
        }

        val isHomeRefreshing = ringState.isSyncing ||
            ringState.connectionState == RingConnectionState.CONNECTING ||
            behaviorState.isLoading
        ReHealthPullToRefreshBox(
            externalRefreshing = isHomeRefreshing,
            onRefresh = {
                onSyncDevice()
                if (isLoggedIn) {
                    behaviorViewModel.refreshToday()
                    onRefreshProfile()
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                state = messageListState,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                userScrollEnabled = true,
            ) {
                item(key = "hero") {
                    HomeGreetingBanner(
                        greeting = displayName?.let { "$greetingPrefix，$it" } ?: greetingPrefix,
                    )
                }
                item(key = "today-vitals") {
                    HomeTodayVitalsCard(
                        state = ringState,
                        onSyncDevice = onSyncDevice,
                        onNavigateToData = onNavigateToData,
                        onOpenMetricDetail = onOpenMetricDetail,
                    )
                }
                item(key = "daily-briefing") {
                    HomeDailyBriefingCard(
                        briefing = dailyBriefing,
                        onToggleGoal = { goal ->
                            if (!goal.isAutoCompleted) {
                                checkedGoalIds = briefingStore.toggleGoal(chatOwnerKey, today, goal.id)
                            }
                        },
                        onDiscussWithAssistant = {
                            askAi(dailyBriefing.chatPrompt)
                        },
                    )
                }
                if (behaviorState.hasVisibleCard(today)) {
                    item(key = "today-behavior") {
                        HomeTodayBehaviorCard(behaviorState)
                    }
                }
                items(messages, key = { it.messageId }) { message ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        HomeChatPreview(message)
                    }
                }
                if (chatState.isLoading) {
                    item(key = "loading") {
                        Text(
                            "小禾灵正在结合你的健康画像思考…",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp),
                        )
                    }
                }
                item(key = "bottom-space") { Spacer(Modifier.height(8.dp)) }
            }
        }

        if (showActions) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeQuickAction(Icons.Outlined.AddAPhoto, "拍照记录", Modifier.weight(1f)) {
                    requestCamera()
                }
                HomeQuickAction(Icons.Outlined.Assessment, "健康记录", Modifier.weight(1f)) {
                    input = "请结合我的健康记录给出建议"
                    showActions = false
                }
                HomeQuickAction(Icons.Outlined.Devices, HOME_WEARABLE_ANALYSIS_ACTION_LABEL, Modifier.weight(1f)) {
                    input = HOME_WEARABLE_ANALYSIS_PROMPT
                    showActions = false
                }
            }
        }

        resolveHomeAssistantNotice(
            isLoggedIn = isLoggedIn,
            guestGuideVisible = guestGuideVisible,
            chatState = chatState,
            behaviorState = behaviorState,
            voiceMessage = voiceMessage,
        )?.let { notice ->
            HomeNoticeBanner(
                notice = notice,
                onGoToLogin = onGoToLogin,
                onDismiss = {
                    guestGuideVisible = false
                    voiceMessage = null
                    chatViewModel.clearError()
                    behaviorViewModel.clearNotice()
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { showActions = !showActions },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(MintSoft),
            ) {
                Icon(Icons.Outlined.Add, "更多", tint = Mint)
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("问问小禾灵…", color = Muted) },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                shape = RoundedCornerShape(22.dp),
                maxLines = 2,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSend = {
                        askAi(input.trim())
                    },
                ),
                trailingIcon = {
                    if (input.isNotBlank()) {
                        IconButton(
                            onClick = {
                                askAi(input.trim())
                            },
                        ) {
                            Icon(Icons.Outlined.ChatBubbleOutline, "发送", tint = Mint)
                        }
                    }
                },
            )
            IconButton(
                onClick = ::requestVoiceInput,
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Mint),
            ) {
                Icon(Icons.Outlined.MicNone, "系统语音输入", tint = Color.White)
            }
        }
    }

    if (showMicrophonePermissionDialog) {
        AlertDialog(
            onDismissRequest = { showMicrophonePermissionDialog = false },
            title = { Text("使用系统语音输入") },
            text = { Text("授权后，系统语音服务会把本次问题转换为文字供你确认。睿禾精灵不会保存录音。") },
            confirmButton = {
                Button(
                    onClick = {
                        showMicrophonePermissionDialog = false
                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) {
                    Text("授权并继续")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicrophonePermissionDialog = false }) {
                    Text("使用键盘")
                }
            },
        )
    }

    if (showMicrophoneSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showMicrophoneSettingsDialog = false },
            title = { Text("麦克风权限未开启") },
            text = { Text("如需系统语音输入，请在系统设置中允许睿禾精灵使用麦克风。") },
            confirmButton = {
                Button(
                    onClick = {
                        showMicrophoneSettingsDialog = false
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) {
                    Text("去设置")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicrophoneSettingsDialog = false }) {
                    Text("使用键盘")
                }
            },
        )
    }

    if (showConversationManager) {
        ConversationManagerDialog(
            conversations = conversations,
            activeConversationId = activeConversationId,
            onNewConversation = {
                chatViewModel.newConversation()
                showConversationManager = false
            },
            onSelectConversation = { conversationId ->
                chatViewModel.selectConversation(conversationId)
                showConversationManager = false
            },
            onDeleteConversation = { conversation ->
                showConversationManager = false
                conversationToDelete = conversation
            },
            onClearConversations = {
                showConversationManager = false
                showClearConversationsConfirmation = true
            },
            onDismiss = { showConversationManager = false },
        )
    }

    conversationToDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { conversationToDelete = null },
            title = { Text("删除本机会话？") },
            text = {
                Text("“${conversation.title}”及其消息将从本机删除。云端完整历史不会因此删除。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatViewModel.deleteLocalConversation(conversation.conversationId)
                        conversationToDelete = null
                    },
                ) {
                    Text("删除", color = Color(0xFFD94C4C))
                }
            },
            dismissButton = {
                TextButton(onClick = { conversationToDelete = null }) { Text("取消") }
            },
        )
    }

    if (showClearConversationsConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConversationsConfirmation = false },
            title = { Text("清空本机会话？") },
            text = { Text("当前账号的全部本机会话和消息将被清空。云端完整历史不会因此删除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatViewModel.clearLocalConversations()
                        showClearConversationsConfirmation = false
                        showConversationManager = false
                    },
                ) {
                    Text("清空", color = Color(0xFFD94C4C))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConversationsConfirmation = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun ConversationManagerDialog(
    conversations: List<HealthChatConversationEntity>,
    activeConversationId: String?,
    onNewConversation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (HealthChatConversationEntity) -> Unit,
    onClearConversations: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            tonalElevation = 2.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "历史对话",
                        color = Ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "关闭", tint = Muted)
                    }
                }
                Text(
                    "对话保存在当前账号下，切换账号不会混用。",
                    color = Muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                if (conversations.isEmpty()) {
                    Text(
                        "暂无历史对话",
                        color = Muted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(conversations.size, key = { conversations[it].conversationId }) { index ->
                            val conversation = conversations[index]
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (conversation.conversationId == activeConversationId) {
                                            MintSoft
                                        } else {
                                            Color(0xFFF7F9F8)
                                        },
                                    )
                                    .clickable {
                                        onSelectConversation(conversation.conversationId)
                                    }
                                    .padding(start = 12.dp, top = 9.dp, bottom = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        conversation.title,
                                        color = Ink,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        formatSyncTime(conversation.updatedAt),
                                        color = Muted,
                                        fontSize = 10.sp,
                                    )
                                }
                                if (conversation.conversationId == activeConversationId) {
                                    Text("当前", color = Mint, fontSize = 10.sp)
                                }
                                IconButton(onClick = { onDeleteConversation(conversation) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        "删除本地对话",
                                        tint = Color(0xFFD94C4C),
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onClearConversations, enabled = conversations.isNotEmpty()) {
                        Text("清空本地", color = Color(0xFFD94C4C))
                    }
                    Button(
                        onClick = onNewConversation,
                        colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    ) {
                        Text("新建对话")
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeChatPreview(message: HealthChatMessageEntity) {
    val isUser = message.role == HealthChatRepository.ROLE_USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier.widthIn(max = 320.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isUser) MintSoft else Color.White)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (isUser) {
                Text(message.content, color = Ink, fontSize = 12.sp, lineHeight = 17.sp)
            } else {
                SafeMarkdownText(message.content, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PatientPlanRow(item: PatientInterventionPayload, feedbackViewModel: InterventionFeedbackViewModel) {
    val feedbackState by feedbackViewModel.uiState.collectAsState()
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF8FCFA)).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(MintSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.TaskAlt, null, tint = Mint, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(item.title ?: "干预计划", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(item.action ?: item.reason ?: "按计划完成今日任务", color = Muted, fontSize = 9.sp, maxLines = 1)
        }
        Column(
            modifier = Modifier.widthIn(min = 172.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeedbackButton(
                    label = "完成",
                    icon = Icons.Outlined.Check,
                    containerColor = Mint,
                    contentColor = Color.White,
                    enabled = !feedbackState.isSubmitting && item.id != null,
                    onClick = {
                        item.id?.let { interventionId ->
                            feedbackViewModel.submitFeedback(interventionId, "completed", null)
                        }
                    },
                )
                FeedbackButton(
                    label = "不适用",
                    icon = Icons.Outlined.Close,
                    containerColor = Color.White,
                    contentColor = Mint,
                    enabled = !feedbackState.isSubmitting && item.id != null,
                    onClick = {
                        item.id?.let { interventionId ->
                            feedbackViewModel.submitFeedback(interventionId, "not_applicable", null)
                        }
                    },
                )
                FeedbackButton(
                    label = "稍后",
                    containerColor = Color.White,
                    contentColor = Muted,
                    enabled = !feedbackState.isSubmitting && item.id != null,
                    onClick = {
                        item.id?.let { interventionId ->
                            feedbackViewModel.submitFeedback(interventionId, "skipped", null)
                        }
                    },
                )
            }
            feedbackState.message?.let { message ->
                Text(
                    text = message,
                    color = Mint,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun FeedbackButton(
    label: String,
    icon: ImageVector? = null,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        modifier = Modifier.height(30.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(label, fontSize = 10.sp)
    }
}

@Composable
private fun HomeGreetingBanner(greeting: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color.White, MintSoft.copy(alpha = 0.65f))))
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(MintSoft),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = painterResource(R.drawable.xiaohelin),
                contentDescription = "小禾灵",
                modifier = Modifier.size(74.dp),
                contentScale = ContentScale.Fit,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        ) {
            Text(
                text = greeting,
                color = Ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "今天想从哪里开始？",
                color = Muted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun HomeNoticeBanner(
    notice: HomeNoticePresentation,
    onGoToLogin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val backgroundColor = if (notice.isError) Color(0xFFFDF2F2) else Color(0xFFF2FBF7)
    val borderColor = if (notice.isError) Color(0xFFF1C6C6) else Mint.copy(alpha = 0.25f)
    val iconTint = if (notice.isError) Color(0xFFD94C4C) else Mint
    val textColor = if (notice.isError) Color(0xFFC53F3F) else Ink
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (notice.showLoginAction) Icons.Outlined.AutoAwesome else Icons.Outlined.Shield,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = notice.message,
            color = textColor,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f),
        )
        if (notice.showLoginAction) {
            Text(
                text = "去登录",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Mint)
                    .clickable(onClick = onGoToLogin)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "收起提示",
            tint = Muted,
            modifier = Modifier
                .size(18.dp)
                .clickable(onClick = onDismiss)
                .padding(2.dp),
        )
    }
}

@Composable
private fun HomeTodayVitalsCard(
    state: RingUiState,
    onSyncDevice: () -> Unit,
    onNavigateToData: () -> Unit,
    onOpenMetricDetail: (RingMetricType) -> Unit,
) {
    val presentation = remember(
        state.measurements,
        state.todayActivitySteps,
        state.activity,
        state.sleep,
        state.connectedDevice,
        state.isSyncing,
        state.syncProgress,
        state.lastSyncAt,
    ) {
        homeTodayVitalsPresentation(state)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("今日健康概览", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = presentation.lastSyncLabel?.let { "最近同步 $it" } ?: "连接手表同步后自动更新",
                    color = Muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (presentation.showSyncAction) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MintSoft)
                            .clickable(enabled = presentation.syncEnabled, onClick = onSyncDevice)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (state.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(11.dp),
                                strokeWidth = 1.6.dp,
                                color = Mint,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Sync,
                                contentDescription = null,
                                tint = Mint,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = presentation.syncLabel,
                            color = Mint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onNavigateToData)
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("详情", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "查看健康数据详情",
                        tint = Muted,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presentation.tiles.chunked(2).forEach { rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowTiles.forEach { tile ->
                        HomeVitalTile(
                            tile = tile,
                            onClick = { onOpenMetricDetail(tile.kind.toMetricType()) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeVitalTile(
    tile: HomeVitalTilePresentation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (icon, accentColor) = when (tile.kind) {
        HomeVitalKind.HEART_RATE -> Icons.Outlined.FavoriteBorder to Color(0xFFFF6078)
        HomeVitalKind.BLOOD_OXYGEN -> Icons.Outlined.DataUsage to Color(0xFF148BFF)
        HomeVitalKind.STEPS -> Icons.AutoMirrored.Outlined.DirectionsWalk to Color(0xFF20B77A)
        HomeVitalKind.SLEEP -> Icons.Outlined.Bedtime to Color(0xFF9668EF)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF7FBF9))
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
            }
            Text(
                text = tile.label,
                color = Muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Row(
            modifier = Modifier.padding(top = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = tile.value,
                color = if (tile.hasValue) Ink else Muted,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (tile.hasValue && tile.unit.isNotEmpty()) {
                Text(
                    text = tile.unit,
                    color = Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 3.dp, bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeTodayBehaviorCard(state: BehaviorRecordUiState) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("今日行为记录", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("相机照片由 AI 识别，营养数据仅为估算", color = Muted, fontSize = 9.sp)
            }
            if (state.isUploading || state.isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Mint)
            } else {
                Text("${state.records.size} 条", color = Mint, fontSize = 10.sp)
            }
        }
        state.records.take(3).forEach { record ->
            HomeBehaviorRecordRow(record)
        }
        if (state.isUploading) {
            Text("正在压缩、上传并识别照片…", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun HomeBehaviorRecordRow(record: BehaviorRecordDto) {
    val glyph = when (record.category?.uppercase(Locale.ROOT)) {
        "FOOD" -> "餐"
        "OCR" -> "文"
        else -> "记"
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp))
            .background(MintSoft.copy(alpha = 0.55f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Text(glyph, color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(record.title ?: "照片记录", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(
                record.ocrText?.takeIf(String::isNotBlank) ?: record.summary ?: "已完成识别",
                color = Muted,
                fontSize = 9.sp,
                maxLines = 2,
                modifier = Modifier.padding(top = 2.dp),
            )
            record.caloriesKcal?.let { calories ->
                Text("约 ${calories.toInt()} kcal", color = Mint, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Text(
            record.occurredAt?.let { SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(it)) } ?: "今天",
            color = Muted,
            fontSize = 9.sp,
        )
    }
}

@Composable
private fun HomeQuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Mint, modifier = Modifier.size(19.dp))
        Text(label, color = Ink, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
private fun ActionTile(icon: ImageVector, text: String, modifier: Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp)).clickable { }.padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(MintSoft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Mint, modifier = Modifier.size(19.dp))
        }
        Text(text, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 7.dp))
    }
}

@Composable
private fun InterventionCard(item: Intervention) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(MintSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.TaskAlt, null, tint = Mint, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("${item.reason} · ${item.duration}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
        }
        Text("去完成", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun Metric(label: String, value: String, state: String, modifier: Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(10.dp),
    ) {
        Text(label, color = Muted, fontSize = 10.sp)
        Text(value, color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Text(state, color = Mint, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
    }
}
