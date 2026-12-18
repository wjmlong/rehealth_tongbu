package com.rehealth.genie.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.rehealth.genie.BuildConfig
import com.rehealth.genie.R
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.data.HealthExportShareOutcome
import com.rehealth.genie.data.clearLocalOwnerHealthData
import com.rehealth.genie.data.exportAndShareLocalHealthData
import com.rehealth.genie.data.profileAvatarStorageKey
import com.rehealth.genie.network.PatientProfilePayload
import com.rehealth.genie.network.dto.HealthInterviewSubmitRequestDto
import com.rehealth.genie.rhi.parseLabReportQuickFill
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.inWearablePreview
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun healthArchiveRows(
    profile: PatientProfilePayload?,
    interview: HealthInterviewSubmitRequestDto?,
): List<Pair<String, String>> = buildList {
    val diagnoses = profile?.diagnoses.orEmpty()
        .takeIf { it.isNotEmpty() }
        ?.joinToString("、")
        .orEmpty()
        .ifBlank { "待补全" }
    add("诊断标签" to diagnoses)
    add("家族史" to profile?.familyHistory.toArchiveBoolean())
    add("高血压史" to profile?.hypertensionHistory.toArchiveBoolean())
    add("糖尿病史" to profile?.diabetesHistory.toArchiveBoolean())
    interview?.baselineItems.orEmpty()
        .filterNot { it.label == "基本资料" }
        .forEach { item -> add(item.label to item.value) }
    add(
        "关注方向" to interview?.focusAreas.orEmpty()
            .takeIf { it.isNotEmpty() }
            ?.joinToString("、")
            .orEmpty()
            .ifBlank { "暂无健康问答记录" },
    )
}

private fun Boolean?.toArchiveBoolean(): String = when (this) {
    true -> "有"
    false -> "无"
    null -> "待补全"
}

internal const val PROFILE_MODEL_PRIVACY_TITLE = "健康评估引擎与数据隐私"
internal const val PROFILE_MODEL_PRIVACY_SUBTITLE = "端云特征处理流程与数据存储状态"

internal data class QuickFillUiFeedback(
    val isSuccess: Boolean,
    val message: String,
)

internal fun buildQuickFillFeedback(filledFields: List<String>): QuickFillUiFeedback =
    if (filledFields.isEmpty()) {
        QuickFillUiFeedback(
            isSuccess = false,
            message = "未识别到匹配的血压或血检数值，请检查文本格式或直接手动填写",
        )
    } else {
        QuickFillUiFeedback(
            isSuccess = true,
            message = "已智能填入 ${filledFields.size} 项（${filledFields.joinToString("、")}），请核对数值并勾选下方确认框后保存",
        )
    }

internal fun readClipboardPlainText(context: Context): String? =
    runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return null
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        (0 until clip.itemCount)
            .asSequence()
            .mapNotNull { index -> clip.getItemAt(index)?.coerceToText(context)?.toString() }
            .firstOrNull { it.isNotBlank() }
    }.getOrNull()

internal fun shouldExpandInsuranceSectionByDefault(
    isLoggedIn: Boolean,
    hasServiceContact: Boolean,
    activePlanCount: Int,
    bindablePolicyCount: Int,
): Boolean = isLoggedIn && (hasServiceContact || activePlanCount > 0 || bindablePolicyCount > 0)

internal fun insuranceCollapsedSubtitle(isLoggedIn: Boolean): String =
    if (isLoggedIn) {
        "如有保险机构邀请码或保单权益，点击展开关联"
    } else {
        "登录后可扫码关联机构服务专员或保单计划"
    }

internal fun buildAppNotificationSettingsIntents(packageName: String): List<Intent> = listOf(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    },
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)

internal fun openAppNotificationSettings(context: Context): Boolean {
    for (intent in buildAppNotificationSettingsIntents(context.packageName)) {
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true
    }
    return false
}

@Composable
internal fun ProfileScreen(
    state: RingUiState,
    onDeviceBinding: () -> Unit,
    onOpenModelScreen: () -> Unit = {},
    onRestartOnboarding: () -> Unit,
    onGoToLogin: () -> Unit,
    onStartInterview: () -> Unit = {},
    onProfileUpdated: () -> Unit = {},
    onRefreshProfile: () -> Unit = {},
    onHealthMetricsUpdated: () -> Unit = {},
    onLocalHealthDataCleared: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as? ReHealthApplication
    val coroutineScope = rememberCoroutineScope()
    val profile = AttributionDataProvenance.trustedProfile(state.patientMvp)
    val latestInterview = state.patientMvp?.latestHealthInterview
    val session = app?.sessionStore
    val isLoggedIn = session?.isLoggedIn == true
    val avatarIdentity = session?.userId?.takeIf(String::isNotBlank)
        ?: session?.username?.takeIf(String::isNotBlank)
        ?: "signed-out"
    val avatarStorageKey = remember(session?.userId, session?.username) {
        accountOwnerKey(session?.userId, session?.username)
    }
    var showLogoutDialog by remember(avatarStorageKey) { mutableStateOf(false) }
    var showEditDialog by remember(avatarStorageKey) { mutableStateOf(false) }
    var showRhiInputDialog by remember(avatarStorageKey) { mutableStateOf(false) }
    var showScanLinkDialog by remember(avatarStorageKey) { mutableStateOf(false) }
    var showScanner by remember(avatarStorageKey) { mutableStateOf(false) }
    var pendingRevokeBinding by remember(avatarStorageKey) {
        mutableStateOf<com.rehealth.genie.network.dto.InsurancePlanBindingDto?>(null)
    }
    var showDeleteLocalDataDialog by remember(avatarStorageKey) { mutableStateOf(false) }
    var isDeletingLocalData by remember(avatarStorageKey) { mutableStateOf(false) }
    var isExportingLocalData by remember(avatarStorageKey) { mutableStateOf(false) }
    var showAboutDialog by remember(avatarStorageKey) { mutableStateOf(false) }
    var openLegalDocument by remember(avatarStorageKey) { mutableStateOf<AuthLegalDocument?>(null) }
    var insuranceSectionManualExpand by remember(avatarStorageKey) { mutableStateOf<Boolean?>(null) }
    val avatarViewModel: ProfileAvatarViewModel = viewModel(
        key = scopedViewModelKey("profile-avatar", avatarStorageKey),
        factory = remember(context, avatarIdentity) {
            ProfileAvatarViewModel.Factory(context.applicationContext, avatarIdentity)
        },
    )
    val avatarState by avatarViewModel.uiState.collectAsState()
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let(avatarViewModel::save)
    }
    val editViewModel: ProfileEditViewModel = viewModel(
        key = scopedViewModelKey("profile-edit", avatarStorageKey),
        factory = ProfileEditViewModel.Factory(context),
    )
    val editState by editViewModel.uiState.collectAsState()
    val rhiInputViewModel: RhiManualInputViewModel = viewModel(
        key = scopedViewModelKey("rhi-manual-input", avatarStorageKey),
        factory = RhiManualInputViewModel.Factory(context),
    )
    val rhiInputState by rhiInputViewModel.uiState.collectAsState()
    val serviceContactViewModel: ServiceContactViewModel = viewModel(
        key = scopedViewModelKey("service-contact", avatarStorageKey),
        factory = ServiceContactViewModel.Factory(context),
    )
    val serviceContactState by serviceContactViewModel.uiState.collectAsState()
    val scanLinkViewModel: ScanLinkViewModel = viewModel(
        key = scopedViewModelKey("scan-link", avatarStorageKey),
        factory = ScanLinkViewModel.Factory(context),
    )
    val scanLinkState by scanLinkViewModel.uiState.collectAsState()
    val planBindingViewModel: InsurancePlanBindingViewModel = viewModel(
        key = scopedViewModelKey("insurance-plan-binding", avatarStorageKey),
        factory = InsurancePlanBindingViewModel.Factory(context),
    )
    val planBindingState by planBindingViewModel.uiState.collectAsState()
    // 机构侧可能随时变更（取消保单关联/换专员等），页面每次回到前台强制刷新保险数据。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, avatarStorageKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceContactViewModel.loadForCurrentUser(force = true)
                planBindingViewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(avatarStorageKey) {
        onRefreshProfile()
        rhiInputViewModel.observeCurrentUser()
        serviceContactViewModel.loadForCurrentUser()
        planBindingViewModel.loadForCurrentUser()
    }
    LaunchedEffect(editState.saved) {
        if (editState.saved) {
            showEditDialog = false
            editViewModel.reset()
            onProfileUpdated()
        }
    }
    LaunchedEffect(rhiInputState.savedVersion) {
        if (rhiInputState.savedVersion > 0) {
            showRhiInputDialog = false
            onHealthMetricsUpdated()
        }
    }
    LaunchedEffect(scanLinkState.done) {
        if (scanLinkState.done) {
            serviceContactViewModel.loadForCurrentUser(force = true)
            planBindingViewModel.refresh()
        }
    }
    Page("我的") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReHealthCardBlock {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(58.dp).clip(CircleShape).background(MintSoft).clickable(
                            enabled = !avatarState.isSaving,
                        ) {
                            avatarPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        val avatar = avatarState.bitmap
                        if (avatar == null) {
                            Icon(Icons.Outlined.AccountCircle, "选择本机头像", tint = Mint, modifier = Modifier.size(38.dp))
                        } else {
                            Image(
                                bitmap = avatar.asImageBitmap(),
                                contentDescription = "本机头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(58.dp),
                            )
                        }
                        if (avatarState.isSaving) {
                            Box(
                                Modifier.size(58.dp).background(Color.Black.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                )
                            }
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        if (!isLoggedIn) {
                            Text("游客浏览", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "登录后可开启云端同步、健康档案与风险评估 · 已陪伴 ${session?.firstUseDays() ?: 0} 天",
                                color = Muted,
                                fontSize = 11.sp,
                            )
                        } else {
                            val displayName = profile?.name?.takeIf(String::isNotBlank)
                                ?: session?.realname?.takeIf(String::isNotBlank)
                                ?: session?.username?.takeIf(String::isNotBlank)
                                ?: "睿禾用户"
                            Text(displayName, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${profile?.age ?: "--"}岁 · BMI ${profile?.bmi ?: "--"} · 已陪伴 ${session?.firstUseDays() ?: 0} 天",
                                color = Muted,
                                fontSize = 11.sp,
                            )
                        }
                        Text(
                            "点击头像从系统相册选择 · 仅保存在本机",
                            color = Muted,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    if (!isLoggedIn) {
                        Text(
                            "去登录",
                            color = Mint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MintSoft)
                                .clickable(onClick = onGoToLogin)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    } else {
                        val hasActivePlan = planBindingState.bindings.any { it.status.equals("active", ignoreCase = true) }
                        Text(
                            if (hasActivePlan) "机构计划生效" else "已登录",
                            color = Mint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MintSoft)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                avatarState.errorMessage?.let { error ->
                    Text(
                        error,
                        color = Color(0xFFD94C4C),
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = avatarViewModel::clearError)
                            .padding(top = 8.dp),
                    )
                }
            }
            val boundPolicyNos = planBindingState.bindings.map { it.policyNo }.toSet()
            val unboundCandidates = planBindingState.candidates.filterNot { it.policyNo in boundPolicyNos }
            val expandInsuranceByDefault = shouldExpandInsuranceSectionByDefault(
                isLoggedIn = isLoggedIn,
                hasServiceContact = serviceContactState.contact != null,
                activePlanCount = planBindingState.bindings.size,
                bindablePolicyCount = unboundCandidates.size,
            )
            val showExpandedInsuranceSection = insuranceSectionManualExpand ?: expandInsuranceByDefault
            if (!showExpandedInsuranceSection) {
                ReHealthCardBlock {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { insuranceSectionManualExpand = true },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MintSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VerifiedUser,
                                contentDescription = null,
                                tint = Mint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp, end = 8.dp),
                        ) {
                            Text(
                                text = "机构健康计划与专属专员",
                                color = Ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = insuranceCollapsedSubtitle(isLoggedIn),
                                color = Muted,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ExpandMore,
                            contentDescription = "展开机构健康计划与专属专员",
                            tint = Muted,
                        )
                    }
                }
            } else {
                if (!expandInsuranceByDefault) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { insuranceSectionManualExpand = false }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "机构健康计划与专属专员",
                            color = Muted,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text("收起", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Icon(
                            imageVector = Icons.Outlined.ExpandLess,
                            contentDescription = "收起机构健康计划与专属专员",
                            tint = Mint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                ReHealthCardBlock {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("我的服务专员", color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (serviceContactState.loading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Mint, strokeWidth = 2.dp)
                        } else {
                            IconButton(
                                onClick = { serviceContactViewModel.loadForCurrentUser(force = true) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Outlined.Refresh, "刷新服务专员", tint = Muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    if (!isLoggedIn) {
                        Text(
                            "登录后可查看或扫码关联专属服务专员",
                            color = Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            "服务关系由保险机构管理，如需变更负责人请联系您的保险服务人员",
                            color = Muted,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            "去登录关联服务专员",
                            color = Mint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .padding(top = 10.dp)
                                .clickable(onClick = onGoToLogin),
                        )
                    } else {
                        val contact = serviceContactState.contact
                        if (contact == null) {
                            Text(
                                when {
                                    serviceContactState.loading -> "正在获取服务关系…"
                                    serviceContactState.errorMessage != null -> serviceContactState.errorMessage!!
                                    else -> "暂无专属服务专员"
                                },
                                color = if (serviceContactState.errorMessage != null && !serviceContactState.loading) {
                                    Color(0xFFD94C4C)
                                } else {
                                    Muted
                                },
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        } else {
                            StatusRow("服务专员", contact.employeeName ?: "未命名员工")
                            StatusRow("所属项目", contact.projectName ?: "默认服务项目")
                            StatusRow(
                                "服务角色",
                                when (contact.roleType) {
                                    "PRIMARY" -> "主负责人"
                                    "BACKUP" -> "协作者"
                                    "TEMPORARY" -> "临时代理"
                                    "SUPERVISOR" -> "主管"
                                    else -> contact.roleType ?: "—"
                                },
                            )
                            contact.startTime?.let { StatusRow("开始服务", it.take(10)) }
                        }
                        Text(
                            "服务关系由保险机构管理，如需变更负责人请联系您的保险服务人员",
                            color = Muted,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (contact == null) "扫码关联服务专员" else "扫码更换服务专员",
                                color = Mint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable {
                                    scanLinkViewModel.open(ScanLinkUiState.Mode.EMPLOYEE_CODE)
                                    showScanLinkDialog = true
                                },
                            )
                            Text(
                                "邀请码关联",
                                color = Mint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable {
                                    scanLinkViewModel.open(ScanLinkUiState.Mode.INVITE_CODE)
                                    showScanLinkDialog = true
                                },
                            )
                        }
                    }
                }
                ReHealthCardBlock {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("保险计划", color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (planBindingState.loading || planBindingState.isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Mint, strokeWidth = 2.dp)
                        } else {
                            IconButton(
                                onClick = { planBindingViewModel.refresh() },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Outlined.Refresh, "刷新保险计划", tint = Muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    if (planBindingState.bindings.isNotEmpty()) {
                        Text("已加入的机构计划", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                        planBindingState.bindings.forEach { binding ->
                            val isThisRevoking = planBindingState.revokingBindingId == binding.bindingId
                            Column(
                                Modifier.fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MintSoft.copy(alpha = 0.35f))
                                    .border(1.dp, Line, RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                            ) {
                                Text(
                                    binding.planName ?: binding.planId.takeUnless { it == "NONE" } ?: "健康管理授权",
                                    color = Ink,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "保单 ${binding.policyNo.takeIf { it.isNotBlank() } ?: "—"}",
                                    color = Muted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                                Text(
                                    if (binding.status.equals("active", ignoreCase = true)) "生效中" else binding.status,
                                    color = Mint,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { pendingRevokeBinding = binding },
                                    enabled = !planBindingState.isBusy && !planBindingState.loading,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFFD94C4C).copy(alpha = 0.55f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = Color(0xFFD94C4C),
                                        disabledContentColor = Muted,
                                    ),
                                ) {
                                    if (isThisRevoking) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            color = Color(0xFFD94C4C),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("正在撤回授权…", fontSize = 12.sp)
                                    } else {
                                        Text("撤回健康数据授权", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                    if (unboundCandidates.isEmpty() && planBindingState.bindings.isEmpty() && !planBindingState.loading) {
                        Text(
                            planBindingState.message ?: "未发现可绑定的保单",
                            color = if (planBindingState.isError) Color(0xFFD94C4C) else Muted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    } else if (unboundCandidates.isNotEmpty()) {
                        Text(
                            if (planBindingState.bindings.isNotEmpty()) "还可加入的机构保单" else "检测到可绑定的保单",
                            color = Muted,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        unboundCandidates.forEach { candidate ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MintSoft.copy(alpha = 0.35f))
                                    .border(1.dp, Line, RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        candidate.planName ?: candidate.productName ?: "健康保险",
                                        color = Ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "保单 ${candidate.policyNoMasked}" +
                                            (if (candidate.hasPlan) " · 含健康计划" else " · 仅授权，暂无健康计划"),
                                        color = Muted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 3.dp),
                                    )
                                }
                                Button(
                                    onClick = { planBindingViewModel.bindSelected(candidate) },
                                    enabled = planBindingState.agreed && !planBindingState.isBusy,
                                ) {
                                    Text("加入", fontSize = 12.sp)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            Checkbox(
                                checked = planBindingState.agreed,
                                onCheckedChange = planBindingViewModel::setAgreed,
                            )
                            Text("我已阅读并同意《健康数据授权协议》", color = Muted, fontSize = 11.sp)
                        }
                    }
                    if (unboundCandidates.isNotEmpty() || planBindingState.bindings.isNotEmpty()) {
                        planBindingState.message?.let { message ->
                            Text(
                                message,
                                color = if (planBindingState.isError) Color(0xFFD94C4C) else Mint,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
            ReHealthCardBlock {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("健康档案", color = Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (state.isPatientMvpLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Mint, strokeWidth = 2.dp)
                    }
                    TextButton(
                        onClick = {
                            rhiInputViewModel.clearError()
                            showRhiInputDialog = true
                        },
                    ) {
                        Text("编辑指标", color = Mint, fontSize = 12.sp)
                    }
                }
                healthArchiveRows(profile, latestInterview).forEach { row ->
                    StatusRow(row.first, row.second)
                }
                StatusRow(
                    "日均久坐",
                    rhiInputState.input?.sedentaryHoursPerDay?.let { "%.1f 小时".format(it) } ?: "待补全",
                )
                StatusRow(
                    "腰围",
                    rhiInputState.input?.waistCircumferenceCm?.let { "%.1f cm".format(it) } ?: "待补全",
                )
                StatusRow(
                    "最大摄氧量",
                    rhiInputState.input?.vo2MaxMlKgMin?.let { "%.1f mL/kg/min".format(it) } ?: "待补全",
                )
                StatusRow(
                    "糖化血红蛋白",
                    rhiInputState.input?.hba1cPercent?.let { "%.1f%%".format(it) } ?: "待补全",
                )
                StatusRow(
                    "估算肾小球滤过率",
                    rhiInputState.input?.egfrMlMin173m2?.let { "%.1f mL/min/1.73m²".format(it) } ?: "待补全",
                )
                StatusRow(
                    "上臂袖带血压",
                    rhiInputState.input?.takeIf { it.cuffConfirmed }
                        ?.let { "${it.cuffSbp7dMean ?: "--"}/${it.cuffDbp7dMean ?: "--"} mmHg · ${it.cuffValidDays ?: 0}天" }
                        ?: "待核对",
                )
                StatusRow(
                    "医院血检",
                    rhiInputState.input?.takeIf { it.labConfirmed }?.let { "已核对报告" } ?: "待核对",
                )
                val updatedAt = listOfNotNull(profile?.updatedAt, latestInterview?.generatedAt).maxOrNull()
                StatusRow("最近更新", updatedAt?.let { formatSyncTime(it) } ?: "待同步")
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        rhiInputViewModel.clearError()
                        showRhiInputDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Mint.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MintSoft.copy(alpha = 0.5f),
                        contentColor = Mint,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "快速录入血压 / 体检单",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("睡眠时长", formatSleepMinutes(state.sleep), "昨夜", Modifier.weight(1f))
                Metric(
                    "每日步数",
                    formatSteps(
                        state.todayActivitySteps?.toDouble()
                            ?: state.measurements[RingMetricType.STEPS]?.primaryValue,
                    ),
                    "步",
                    Modifier.weight(1f),
                )
                Metric("体重", profile?.weightKg?.let { "%.1f".format(it) } ?: "--", "kg", Modifier.weight(1f))
            }
            ReHealthCardBlock {
                MenuRow(Icons.Outlined.EditNote, "编辑个人资料") {
                    editViewModel.reset()
                    showEditDialog = true
                }
                MenuRow(Icons.Outlined.EditNote, "编辑健康与评估指标") {
                    rhiInputViewModel.clearError()
                    showRhiInputDialog = true
                }
                MenuRow(Icons.Outlined.QuestionAnswer, "更新健康问答", onClick = onStartInterview)
                MenuRow(Icons.Outlined.Devices, "设备绑定", onClick = onDeviceBinding)
                MenuRow(
                    icon = Icons.Outlined.SmartToy,
                    label = PROFILE_MODEL_PRIVACY_TITLE,
                    subtitle = PROFILE_MODEL_PRIVACY_SUBTITLE,
                    onClick = onOpenModelScreen,
                )
                MenuRow(
                    icon = Icons.Outlined.Download,
                    label = "数据导出",
                    subtitle = if (isExportingLocalData) {
                        "正在生成本机健康数据 JSON…"
                    } else {
                        "导出当前账号本机穿戴、睡眠与饮食记录"
                    },
                ) {
                    if (isExportingLocalData || app == null) return@MenuRow
                    isExportingLocalData = true
                    coroutineScope.launch {
                        val outcome = runCatching {
                            exportAndShareLocalHealthData(
                                context = context,
                                database = app.database,
                                isLoggedIn = isLoggedIn,
                                userId = session?.userId,
                                connectedDeviceAddress = state.connectedDevice?.address,
                                allowPreview = app.inWearablePreview(),
                            )
                        }
                        isExportingLocalData = false
                        outcome.onSuccess { result ->
                            when (result) {
                                is HealthExportShareOutcome.Empty -> {
                                    Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                                }
                                is HealthExportShareOutcome.Ready -> {
                                    runCatching { context.startActivity(result.chooserIntent) }
                                        .onFailure {
                                            Toast.makeText(
                                                context,
                                                "未找到可用的系统分享或文件保存应用",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                }
                            }
                        }.onFailure {
                            Toast.makeText(context, "本机健康数据导出失败，请稍后重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                MenuRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "数据删除",
                    subtitle = "清空当前账号或游客保存在本机的健康记录与会话",
                ) {
                    showDeleteLocalDataDialog = true
                }
                MenuRow(
                    icon = Icons.Outlined.NotificationsNone,
                    label = "通知设置",
                    subtitle = "前往系统设置管理睿禾精灵通知权限",
                ) {
                    if (!openAppNotificationSettings(context)) {
                        Toast.makeText(
                            context,
                            "无法打开系统通知设置，请在系统设置中手动管理",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                MenuRow(
                    icon = Icons.Outlined.Info,
                    label = "关于睿禾精灵",
                    subtitle = "版本 v${BuildConfig.VERSION_NAME} · 协议与医疗免责声明",
                ) {
                    showAboutDialog = true
                }
                MenuRow(Icons.Outlined.Timeline, "重新体验首次使用流程", onClick = onRestartOnboarding)
                if (isLoggedIn) {
                    MenuRow(Icons.Outlined.ExitToApp, "退出登录") { showLogoutDialog = true }
                } else {
                    MenuRow(Icons.Outlined.ExitToApp, "登录 / 注册账号", onClick = onGoToLogin)
                }
            }
        }
    }
    if (showEditDialog) {
        ProfileEditDialog(
            initialName = profile?.name ?: session?.username.orEmpty(),
            initialGender = profile?.gender,
            initialAge = profile?.age?.toString().orEmpty(),
            initialHeight = profile?.heightCm?.toString().orEmpty(),
            initialWeight = profile?.weightKg?.toString().orEmpty(),
            initialSmoking = profile?.smoking,
            initialDrinking = profile?.drinking,
            initialDiabetesHistory = profile?.diabetesHistory,
            initialHypertensionHistory = profile?.hypertensionHistory,
            initialFamilyHistory = profile?.familyHistory,
            isSaving = editState.isSaving,
            errorMessage = editState.errorMessage,
            onSave = { name, gender, age, height, weight, smoking, drinking, diabetes, hypertension, family ->
                editViewModel.save(
                    name,
                    gender,
                    age,
                    height,
                    weight,
                    smoking,
                    drinking,
                    diabetes,
                    hypertension,
                    family,
                )
            },
            onDismiss = {
                if (!editState.isSaving) {
                    showEditDialog = false
                    editViewModel.reset()
                }
            },
        )
    }
    if (showRhiInputDialog) {
        RhiManualInputDialog(
            current = rhiInputState.input,
            isSaving = rhiInputState.isSaving,
            errorMessage = rhiInputState.errorMessage,
            onClearError = rhiInputViewModel::clearError,
            onSave = rhiInputViewModel::save,
            onDismiss = {
                if (!rhiInputState.isSaving) {
                    showRhiInputDialog = false
                    rhiInputViewModel.clearError()
                }
            },
        )
    }
    if (showScanLinkDialog) {
        ScanLinkDialog(
            state = scanLinkState,
            onSelectMode = scanLinkViewModel::selectMode,
            onCodeChange = scanLinkViewModel::updateCode,
            onInviteCodeChange = scanLinkViewModel::updateInviteCode,
            onScan = scanLinkViewModel::scan,
            onConfirm = scanLinkViewModel::confirm,
            onRedeemInvite = { scanLinkViewModel.redeemInvite(replaceExisting = false) },
            onConfirmReplaceInvite = scanLinkViewModel::confirmReplaceInvite,
            onBack = scanLinkViewModel::backToInput,
            // 相机页渲染在主内容层，AlertDialog 窗口会盖住它：打开相机前先收起弹窗，
            // 扫码结束/关闭/拒绝权限后再恢复弹窗（状态保留）。
            onOpenCamera = {
                showScanLinkDialog = false
                showScanner = true
            },
            onDismiss = {
                showScanLinkDialog = false
                scanLinkViewModel.reset()
                serviceContactViewModel.loadForCurrentUser(force = true)
            },
        )
    }
    if (showScanner) {
        ScanCameraScreen(
            onCodeFound = { code ->
                showScanner = false
                showScanLinkDialog = true
                scanLinkViewModel.selectMode(ScanLinkUiState.Mode.EMPLOYEE_CODE)
                scanLinkViewModel.updateCode(code)
                scanLinkViewModel.scan()
            },
            onClose = {
                showScanner = false
                showScanLinkDialog = true
            },
            onDenied = {
                showScanner = false
                showScanLinkDialog = true
            },
        )
    }
    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("确认退出登录") },
            text = { Text("退出后需要重新登录才能同步反馈数据") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        onGoToLogin()
                    },
                ) { Text("确认退出") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            },
        )
    }
    pendingRevokeBinding?.let { target ->
        val planDisplayName = target.planName ?: target.planId.takeUnless { it == "NONE" } ?: "健康管理授权"
        AlertDialog(
            onDismissRequest = { if (!planBindingState.isBusy) pendingRevokeBinding = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = Color.White,
            titleContentColor = Ink,
            textContentColor = Ink,
            title = { Text("撤回健康数据授权", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "计划：$planDisplayName",
                        color = Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "撤回授权后，将立即停止向该保险机构共享健康评估与关怀计划反馈数据；您保存在本机的穿戴健康数据不受影响。",
                        color = Muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !planBindingState.isBusy,
                    onClick = {
                        pendingRevokeBinding = null
                        planBindingViewModel.revokeSelected(target)
                    },
                ) {
                    Text("确认撤回", color = Color(0xFFD94C4C), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !planBindingState.isBusy,
                    onClick = { pendingRevokeBinding = null },
                ) { Text("取消") }
            },
        )
    }
    if (showDeleteLocalDataDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingLocalData) showDeleteLocalDataDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = Color.White,
            titleContentColor = Ink,
            textContentColor = Ink,
            title = { Text("确认清空本机健康数据", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "将清空当前账号/游客保存在本机的穿戴测量、睡眠、步数及小禾灵本机会话记录，此操作不可撤销。",
                    color = Ink,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isDeletingLocalData,
                    onClick = {
                        if (app == null) {
                            showDeleteLocalDataDialog = false
                            return@TextButton
                        }
                        isDeletingLocalData = true
                        coroutineScope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    clearLocalOwnerHealthData(
                                        ringDataDao = app.database.ringDataDao(),
                                        healthChatDao = app.database.healthChatDao(),
                                        isLoggedIn = isLoggedIn,
                                        userId = session?.userId,
                                    )
                                }
                            }
                            isDeletingLocalData = false
                            showDeleteLocalDataDialog = false
                            result.onSuccess {
                                onLocalHealthDataCleared()
                                Toast.makeText(context, "已清空本机健康数据", Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                Toast.makeText(context, "本机数据清理失败，请稍后重试", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) {
                    if (isDeletingLocalData) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color(0xFFD94C4C), strokeWidth = 2.dp)
                    } else {
                        Text("确认清空", color = Color(0xFFD94C4C), fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeletingLocalData,
                    onClick = { showDeleteLocalDataDialog = false },
                ) { Text("取消") }
            },
        )
    }
    if (showAboutDialog) {
        AboutReHealthDialog(
            versionName = BuildConfig.VERSION_NAME,
            onOpenUserAgreement = { openLegalDocument = AuthLegalDocument.UserAgreement },
            onOpenPrivacyPolicy = { openLegalDocument = AuthLegalDocument.PrivacyPolicy },
            onDismiss = { showAboutDialog = false },
        )
    }
    AuthLegalDocumentDialog(
        document = openLegalDocument,
        brandGreen = Mint,
        onDismiss = { openLegalDocument = null },
    )
}

@Composable
private fun AboutReHealthDialog(
    versionName: String,
    onOpenUserAgreement: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        titleContentColor = Ink,
        textContentColor = Ink,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MintSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.xiaohelin),
                        contentDescription = "小禾灵",
                        modifier = Modifier.size(38.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text("睿禾精灵", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "ReHealth AI · v$versionName",
                        color = Mint,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "睿禾精灵是面向可穿戴设备的本地优先智能健康管理伙伴，为你记录日常心率、血氧、血压、睡眠与步数趋势，并提供生活方式与健康管理参考。",
                    color = Ink,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Text(
                    text = "小禾灵模型改编自 Meshy 的 Sproutling Mascot（CC BY 4.0）。睿禾修整了曲面，重新上色、制作五官并添加骨骼动画。",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MintSoft.copy(alpha = 0.55f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = Mint,
                        modifier = Modifier.size(16.dp).padding(top = 2.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "非医疗诊断声明：本应用展示的体征数据、健康指数、风险评估及 AI 建议仅供日常健康管理参考，不构成医疗诊断、处方或治疗依据，也不能替代执业医师的临床诊疗。如出现胸痛、呼吸困难或持续不适，请及时就医。",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenUserAgreement,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Line),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
                    ) {
                        Text("《用户协议》", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    OutlinedButton(
                        onClick = onOpenPrivacyPolicy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Line),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
                    ) {
                        Text("《隐私政策》", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = Mint, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
private fun RhiManualInputDialog(
    current: com.rehealth.genie.rhi.RhiManualHealthInputEntity?,
    isSaving: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit = {},
    onSave: (RhiManualInputDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var sedentary by remember(current) { mutableStateOf(current?.sedentaryHoursPerDay?.toString().orEmpty()) }
    var waist by remember(current) { mutableStateOf(current?.waistCircumferenceCm?.toString().orEmpty()) }
    var vo2Max by remember(current) { mutableStateOf(current?.vo2MaxMlKgMin?.toString().orEmpty()) }
    var hba1c by remember(current) { mutableStateOf(current?.hba1cPercent?.toString().orEmpty()) }
    var egfr by remember(current) { mutableStateOf(current?.egfrMlMin173m2?.toString().orEmpty()) }
    var cuffSbp by remember(current) { mutableStateOf(current?.cuffSbp7dMean?.toString().orEmpty()) }
    var cuffDbp by remember(current) { mutableStateOf(current?.cuffDbp7dMean?.toString().orEmpty()) }
    var cuffDays by remember(current) { mutableStateOf(current?.cuffValidDays?.toString().orEmpty()) }
    var cuffConfirmed by remember(current) { mutableStateOf(current?.cuffConfirmed == true) }
    var fastingGlucose by remember(current) { mutableStateOf(current?.fastingGlucoseMmolL?.toString().orEmpty()) }
    var totalCholesterol by remember(current) { mutableStateOf(current?.totalCholesterolMmolL?.toString().orEmpty()) }
    var ldl by remember(current) { mutableStateOf(current?.ldlMmolL?.toString().orEmpty()) }
    var hdl by remember(current) { mutableStateOf(current?.hdlMmolL?.toString().orEmpty()) }
    var triglycerides by remember(current) { mutableStateOf(current?.triglyceridesMmolL?.toString().orEmpty()) }
    var labConfirmed by remember(current) { mutableStateOf(current?.labConfirmed == true) }
    var labDate by remember(current) {
        mutableStateOf(
            current?.labRecordedAt?.let {
                java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            }.orEmpty(),
        )
    }
    var pasteExpanded by remember(current) { mutableStateOf(false) }
    var rawReportText by remember(current) { mutableStateOf("") }
    var quickFillFeedback by remember(current) { mutableStateOf<QuickFillUiFeedback?>(null) }

    fun currentDraft() = RhiManualInputDraft(
        sedentaryHoursPerDay = sedentary,
        waistCircumferenceCm = waist,
        vo2MaxMlKgMin = vo2Max,
        hba1cPercent = hba1c,
        egfrMlMin173m2 = egfr,
        cuffSbp7dMean = cuffSbp,
        cuffDbp7dMean = cuffDbp,
        cuffValidDays = cuffDays,
        cuffConfirmed = cuffConfirmed,
        fastingGlucoseMmolL = fastingGlucose,
        totalCholesterolMmolL = totalCholesterol,
        ldlMmolL = ldl,
        hdlMmolL = hdl,
        triglyceridesMmolL = triglycerides,
        labConfirmed = labConfirmed,
        labRecordedDate = labDate,
    )

    fun applyQuickFill(sourceText: String) {
        val result = parseLabReportQuickFill(sourceText, currentDraft())
        val updated = result.draft
        sedentary = updated.sedentaryHoursPerDay
        waist = updated.waistCircumferenceCm
        vo2Max = updated.vo2MaxMlKgMin
        hba1c = updated.hba1cPercent
        egfr = updated.egfrMlMin173m2
        cuffSbp = updated.cuffSbp7dMean
        cuffDbp = updated.cuffDbp7dMean
        cuffDays = updated.cuffValidDays
        cuffConfirmed = updated.cuffConfirmed
        fastingGlucose = updated.fastingGlucoseMmolL
        totalCholesterol = updated.totalCholesterolMmolL
        ldl = updated.ldlMmolL
        hdl = updated.hdlMmolL
        triglycerides = updated.triglyceridesMmolL
        labConfirmed = updated.labConfirmed
        labDate = updated.labRecordedDate
        quickFillFeedback = buildQuickFillFeedback(result.filledFields)
        if (result.hasUpdates) {
            onClearError()
        }
    }

    val numericOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        titleContentColor = Ink,
        textContentColor = Ink,
        tonalElevation = 0.dp,
        title = { Text("健康与评估指标", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                LabReportQuickFillPanel(
                    pasteExpanded = pasteExpanded,
                    rawReportText = rawReportText,
                    feedback = quickFillFeedback,
                    enabled = !isSaving,
                    onTogglePasteExpanded = { pasteExpanded = !pasteExpanded },
                    onRawReportTextChange = { rawReportText = it },
                    onClearRawText = { rawReportText = "" },
                    onPasteClipboardAndParse = {
                        val clipText = readClipboardPlainText(context)
                        if (clipText.isNullOrBlank()) {
                            pasteExpanded = true
                            quickFillFeedback = QuickFillUiFeedback(
                                isSuccess = false,
                                message = "剪贴板暂无文字内容，请先复制体检报告或展开下方输入框粘贴",
                            )
                        } else {
                            rawReportText = clipText
                            applyQuickFill(clipText)
                        }
                    },
                    onParseText = { applyQuickFill(rawReportText) },
                )
                Text(
                    "请填写真实测量值。留空表示缺失并降低数据可信度，不会自动填入正常值。",
                    color = Muted,
                    fontSize = 11.sp,
                )
                RhiManualField(sedentary, { sedentary = it }, "日均久坐（小时）", "范围 0–24", numericOptions)
                RhiManualField(waist, { waist = it }, "腰围（cm）", "范围 40–200", numericOptions)
                RhiManualField(vo2Max, { vo2Max = it }, "最大摄氧量（mL/kg/min）", "范围 5–100", numericOptions)
                RhiManualField(hba1c, { hba1c = it }, "糖化血红蛋白（%）", "范围 3–20", numericOptions)
                RhiManualField(egfr, { egfr = it }, "估算肾小球滤过率（mL/min/1.73m²）", "范围 0–250", numericOptions)
                Text("风险评估 · 上臂袖带血压", color = Ink, fontWeight = FontWeight.SemiBold)
                RhiManualField(cuffSbp, { cuffSbp = it }, "7日平均收缩压（mmHg）", "范围 70–250", numericOptions)
                RhiManualField(cuffDbp, { cuffDbp = it }, "7日平均舒张压（mmHg）", "范围 40–150", numericOptions)
                RhiManualField(cuffDays, { cuffDays = it }, "有效测量天数", "至少 3 天，建议 7 天", numericOptions)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = cuffConfirmed, onCheckedChange = { cuffConfirmed = it })
                    Text("确认数据来自经验证的上臂袖带血压计", color = Muted, fontSize = 11.sp)
                }
                Text("风险评估 · 医院血检", color = Ink, fontWeight = FontWeight.SemiBold)
                RhiManualField(fastingGlucose, { fastingGlucose = it }, "空腹血糖（mmol/L）", "填写医院报告实测值", numericOptions)
                RhiManualField(totalCholesterol, { totalCholesterol = it }, "总胆固醇（mmol/L）", "填写医院报告实测值", numericOptions)
                RhiManualField(ldl, { ldl = it }, "LDL-C（mmol/L）", "填写医院报告实测值", numericOptions)
                RhiManualField(hdl, { hdl = it }, "HDL-C（mmol/L）", "填写医院报告实测值", numericOptions)
                RhiManualField(triglycerides, { triglycerides = it }, "甘油三酯（mmol/L）", "填写医院报告实测值", numericOptions)
                OutlinedTextField(
                    value = labDate,
                    onValueChange = { labDate = it.filter { ch -> ch.isDigit() || ch == '-' }.take(10) },
                    label = { Text("血检报告日期") },
                    supportingText = { Text("格式 YYYY-MM-DD，用于 90/180/365 天新鲜度") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = reHealthTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = labConfirmed, onCheckedChange = { labConfirmed = it })
                    Text("确认已逐项核对医院报告原件", color = Muted, fontSize = 11.sp)
                }
                errorMessage?.let { Text(it, color = Color(0xFFD94C4C), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    onSave(
                        RhiManualInputDraft(
                            sedentaryHoursPerDay = sedentary,
                            waistCircumferenceCm = waist,
                            vo2MaxMlKgMin = vo2Max,
                            hba1cPercent = hba1c,
                            egfrMlMin173m2 = egfr,
                            cuffSbp7dMean = cuffSbp,
                            cuffDbp7dMean = cuffDbp,
                            cuffValidDays = cuffDays,
                            cuffConfirmed = cuffConfirmed,
                            fastingGlucoseMmolL = fastingGlucose,
                            totalCholesterolMmolL = totalCholesterol,
                            ldlMmolL = ldl,
                            hdlMmolL = hdl,
                            triglyceridesMmolL = triglycerides,
                            labConfirmed = labConfirmed,
                            labRecordedDate = labDate,
                        ),
                    )
                },
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                } else {
                    Text("保存")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSaving) { Text("取消") } },
    )
}

@Composable
private fun LabReportQuickFillPanel(
    pasteExpanded: Boolean,
    rawReportText: String,
    feedback: QuickFillUiFeedback?,
    enabled: Boolean,
    onTogglePasteExpanded: () -> Unit,
    onRawReportTextChange: (String) -> Unit,
    onClearRawText: () -> Unit,
    onPasteClipboardAndParse: () -> Unit,
    onParseText: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MintSoft.copy(alpha = 0.55f))
            .border(1.dp, Mint.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = Mint,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "智能识别快填（免手敲）",
                color = Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = "可从医院电子体检单、微信报告或手机相册提取文字后一键识别填入",
            color = Muted,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
        Button(
            onClick = onPasteClipboardAndParse,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color.White),
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentPaste,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "一键粘贴剪贴板并识别",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = enabled, onClick = onTogglePasteExpanded)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (pasteExpanded) "收起手动粘贴文本框" else "手动粘贴 / 编辑报告文本",
                color = Mint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (pasteExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = Mint,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = pasteExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rawReportText,
                    onValueChange = onRawReportTextChange,
                    enabled = enabled,
                    label = { Text("粘贴体检单或血压读数文本") },
                    placeholder = {
                        Text(
                            "例如：总胆固醇(TC) 5.68 ↑ 3.10-5.20 mmol/L\n血压 128/82 mmHg  空腹血糖 6.12",
                            fontSize = 11.sp,
                        )
                    },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    colors = reHealthTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (rawReportText.isNotEmpty()) {
                        TextButton(onClick = onClearRawText, enabled = enabled) {
                            Text("清空", color = Muted, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = onParseText,
                        enabled = enabled && rawReportText.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (enabled && rawReportText.isNotBlank()) Mint else Line,
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint),
                    ) {
                        Text("解析填入", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        feedback?.let { item ->
            val bgColor = if (item.isSuccess) Color(0xFFE5F7EE) else Color(0xFFFFF6E8)
            val borderColor = if (item.isSuccess) Mint.copy(alpha = 0.45f) else Color(0xFFE6A23C).copy(alpha = 0.45f)
            val textColor = if (item.isSuccess) Color(0xFF0C6B43) else Color(0xFF8C5310)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = item.message,
                    color = textColor,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun RhiManualField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    supportingText: String,
    keyboardOptions: KeyboardOptions,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { updated ->
            onValueChange(updated.filter { it.isDigit() || it == '.' }.take(8))
        },
        label = { Text(label) },
        supportingText = { Text(supportingText) },
        keyboardOptions = keyboardOptions,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = reHealthTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun reHealthTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Mint,
    unfocusedBorderColor = Line,
    focusedLabelColor = Mint,
    unfocusedLabelColor = Muted,
    cursorColor = Mint,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)

@Composable
private fun ProfileEditDialog(
    initialName: String,
    initialGender: String?,
    initialAge: String,
    initialHeight: String,
    initialWeight: String,
    initialSmoking: Boolean?,
    initialDrinking: Boolean?,
    initialDiabetesHistory: Boolean?,
    initialHypertensionHistory: Boolean?,
    initialFamilyHistory: Boolean?,
    isSaving: Boolean,
    errorMessage: String?,
    onSave: (
        name: String,
        gender: String,
        age: String,
        height: String,
        weight: String,
        smoking: Boolean?,
        drinking: Boolean?,
        diabetesHistory: Boolean?,
        hypertensionHistory: Boolean?,
        familyHistory: Boolean?,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var gender by remember { mutableStateOf(normalizeProfileGender(initialGender)) }
    var age by remember { mutableStateOf(initialAge) }
    var height by remember { mutableStateOf(initialHeight) }
    var weight by remember { mutableStateOf(initialWeight) }
    var smoking by remember { mutableStateOf(initialSmoking) }
    var drinking by remember { mutableStateOf(initialDrinking) }
    var diabetesHistory by remember { mutableStateOf(initialDiabetesHistory) }
    var hypertensionHistory by remember { mutableStateOf(initialHypertensionHistory) }
    var familyHistory by remember { mutableStateOf(initialFamilyHistory) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        titleContentColor = Ink,
        textContentColor = Ink,
        tonalElevation = 0.dp,
        title = { Text("编辑个人资料", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    label = { Text("姓名 / 昵称") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = reHealthTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("风险评估基础档案", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                BooleanFactorSelector("当前吸烟", smoking) { smoking = it }
                BooleanFactorSelector("当前饮酒", drinking) { drinking = it }
                BooleanFactorSelector("糖尿病史", diabetesHistory) { diabetesHistory = it }
                BooleanFactorSelector("高血压史", hypertensionHistory) { hypertensionHistory = it }
                BooleanFactorSelector("早发心血管家族史", familyHistory) { familyHistory = it }
                Text("性别", color = Ink, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = gender == "male",
                        onClick = { gender = "male" },
                        label = { Text("男") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = gender == "female",
                        onClick = { gender = "female" },
                        label = { Text("女") },
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = age,
                    onValueChange = { age = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("年龄") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = reHealthTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = height,
                    onValueChange = { height = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("身高 (cm)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = reHealthTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("体重 (kg)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = reHealthTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let {
                    Text(it, color = Color(0xFFD94C4C), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    gender?.let {
                        onSave(
                            name,
                            it,
                            age,
                            height,
                            weight,
                            smoking,
                            drinking,
                            diabetesHistory,
                            hypertensionHistory,
                            familyHistory,
                        )
                    }
                },
                enabled = !isSaving && name.isNotBlank() && gender != null,
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White)
                } else {
                    Text("保存")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("取消") }
        },
    )
}

@Composable
private fun BooleanFactorSelector(
    label: String,
    value: Boolean?,
    onValueChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, fontSize = 12.sp, modifier = Modifier.weight(1f))
        FilterChip(
            selected = value == false,
            onClick = { onValueChange(false) },
            label = { Text("否") },
        )
        FilterChip(
            selected = value == true,
            onClick = { onValueChange(true) },
            label = { Text("是") },
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    onClick: () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Ink, modifier = Modifier.size(19.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, color = Ink, fontSize = 13.sp)
            subtitle?.let {
                Text(it, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Muted, modifier = Modifier.size(18.dp))
    }
    HorizontalDivider(color = Line)
}

/** 专员关联弹窗：支持员工码扫码/输码，以及机构一次性邀请码核销与更换确认。 */
@Composable
private fun ScanLinkDialog(
    state: ScanLinkUiState,
    onSelectMode: (ScanLinkUiState.Mode) -> Unit,
    onCodeChange: (String) -> Unit,
    onInviteCodeChange: (String) -> Unit,
    onScan: () -> Unit,
    onConfirm: () -> Unit,
    onRedeemInvite: () -> Unit,
    onConfirmReplaceInvite: () -> Unit,
    onBack: () -> Unit,
    onOpenCamera: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!state.busy) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.White,
        titleContentColor = Ink,
        textContentColor = Ink,
        title = {
            Text(
                when (state.mode) {
                    ScanLinkUiState.Mode.EMPLOYEE_CODE -> "扫码关联服务专员"
                    ScanLinkUiState.Mode.INVITE_CODE -> "邀请码关联服务专员"
                },
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state.phase) {
                    ScanLinkUiState.Phase.INPUT -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = state.mode == ScanLinkUiState.Mode.EMPLOYEE_CODE,
                                enabled = !state.busy,
                                onClick = { onSelectMode(ScanLinkUiState.Mode.EMPLOYEE_CODE) },
                                label = { Text("员工码 / 扫码", fontSize = 12.sp) },
                                modifier = Modifier.weight(1f),
                            )
                            FilterChip(
                                selected = state.mode == ScanLinkUiState.Mode.INVITE_CODE,
                                enabled = !state.busy,
                                onClick = { onSelectMode(ScanLinkUiState.Mode.INVITE_CODE) },
                                label = { Text("一次性邀请码", fontSize = 12.sp) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (state.mode == ScanLinkUiState.Mode.EMPLOYEE_CODE) {
                            Text(
                                "扫描服务人员展示的二维码，或输入 8 位员工码",
                                color = Muted,
                                fontSize = 12.sp,
                            )
                            OutlinedTextField(
                                value = state.codeInput,
                                onValueChange = onCodeChange,
                                label = { Text("员工码") },
                                singleLine = true,
                                enabled = !state.busy,
                                shape = RoundedCornerShape(14.dp),
                                colors = reHealthTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "打开相机扫码",
                                color = Mint,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MintSoft, RoundedCornerShape(12.dp))
                                    .clickable(enabled = !state.busy) { onOpenCamera() }
                                    .padding(vertical = 12.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        } else {
                            Text(
                                "请输入保险机构发放的一次性邀请码，系统将自动核销并关联您的专属服务专员",
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                            OutlinedTextField(
                                value = state.inviteCodeInput,
                                onValueChange = onInviteCodeChange,
                                label = { Text("一次性邀请码") },
                                placeholder = { Text("请输入邀请码") },
                                singleLine = true,
                                enabled = !state.busy,
                                shape = RoundedCornerShape(14.dp),
                                colors = reHealthTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    ScanLinkUiState.Phase.PREVIEW -> {
                        val preview = state.preview
                        val employee = preview?.employee
                        Text(
                            "确认添加该服务专员？",
                            color = Ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            listOfNotNull(
                                employee?.name,
                                employee?.orgName,
                                employee?.departmentName,
                            ).joinToString(" · ").ifBlank { "服务专员" },
                            color = Ink,
                            fontSize = 12.sp,
                        )
                        preview?.existingContact?.let { existing ->
                            Text(
                                "您已有服务专员「${existing.employeeName ?: "—"}」，确认更换？",
                                color = com.rehealth.genie.ui.theme.Muted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    ScanLinkUiState.Phase.CONFIRM_REPLACE -> {
                        val confirmation = state.invitePendingConfirmation
                        Text(
                            text = inviteReplaceConfirmationText(
                                existingEmployeeName = confirmation?.existingEmployeeName,
                                newEmployeeName = confirmation?.employeeName,
                            ),
                            color = Ink,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        confirmation?.projectName?.takeIf(String::isNotBlank)?.let { project ->
                            Text(
                                text = "所属项目：$project",
                                color = Muted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    ScanLinkUiState.Phase.DONE -> {
                        Text(
                            state.message ?: "服务关系已建立",
                            color = Ink,
                            fontSize = 13.sp,
                        )
                    }
                }
                state.message?.takeIf { state.phase != ScanLinkUiState.Phase.DONE }?.let { error ->
                    Text(error, color = Color(0xFFE5484D), fontSize = 12.sp)
                }
                if (state.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Mint, strokeWidth = 2.dp)
                }
            }
        },
        confirmButton = {
            when (state.phase) {
                ScanLinkUiState.Phase.INPUT -> {
                    if (state.mode == ScanLinkUiState.Mode.EMPLOYEE_CODE) {
                        TextButton(enabled = !state.busy, onClick = onScan) { Text("识别") }
                    } else {
                        TextButton(enabled = !state.busy, onClick = onRedeemInvite) { Text("提交核销") }
                    }
                }
                ScanLinkUiState.Phase.PREVIEW -> TextButton(enabled = !state.busy, onClick = onConfirm) { Text("确认") }
                ScanLinkUiState.Phase.CONFIRM_REPLACE -> TextButton(enabled = !state.busy, onClick = onConfirmReplaceInvite) { Text("确认更换") }
                ScanLinkUiState.Phase.DONE -> TextButton(onClick = onDismiss) { Text("完成") }
            }
        },
        dismissButton = {
            when (state.phase) {
                ScanLinkUiState.Phase.PREVIEW,
                ScanLinkUiState.Phase.CONFIRM_REPLACE,
                -> TextButton(enabled = !state.busy, onClick = onBack) { Text("返回") }
                else -> TextButton(enabled = !state.busy, onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
