package com.rehealth.genie.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rehealth.genie.R
import com.rehealth.genie.network.PrivacyConsentStore
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.Muted

internal enum class AuthLegalDocument {
    UserAgreement,
    PrivacyPolicy,
}

internal fun resolveAuthAgreementDefault(privacyConsentAccepted: Boolean): Boolean =
    privacyConsentAccepted

internal fun shouldDefaultCheckAuthAgreement(context: android.content.Context): Boolean =
    resolveAuthAgreementDefault(PrivacyConsentStore.hasAccepted(context))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AgreementCheckboxRow(
    agreed: Boolean,
    brandGreen: Color,
    onToggleAgreed: () -> Unit,
    onOpenUserAgreement: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (agreed) brandGreen else Color.White)
                .border(
                    1.5.dp,
                    if (agreed) brandGreen else Color(0xFF6C7880),
                    RoundedCornerShape(4.dp),
                )
                .clickable { onToggleAgreed() },
            contentAlignment = Alignment.Center,
        ) {
            if (agreed) {
                Icon(
                    Icons.Outlined.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        FlowRow(
            modifier = Modifier.padding(start = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                "我已阅读并同意",
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.clickable { onToggleAgreed() },
            )
            Text(
                "《用户协议》",
                color = brandGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier
                    .clickable { onOpenUserAgreement() }
                    .padding(horizontal = 2.dp),
            )
            Text(
                "与",
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.clickable { onToggleAgreed() },
            )
            Text(
                "《隐私政策》",
                color = brandGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier
                    .clickable { onOpenPrivacyPolicy() }
                    .padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
internal fun AuthLegalDocumentDialog(
    document: AuthLegalDocument?,
    brandGreen: Color,
    onDismiss: () -> Unit,
) {
    val active = document ?: return
    val title = when (active) {
        AuthLegalDocument.UserAgreement -> "睿禾健康用户协议"
        AuthLegalDocument.PrivacyPolicy -> "睿禾健康隐私政策"
    }
    val paragraphs = when (active) {
        AuthLegalDocument.UserAgreement -> listOf(
            "1. 服务说明：睿禾精灵（ReHealth AI）为您提供穿戴设备健康指标记录、趋势展示、健康习惯记录及生活方式参考建议。",
            "2. 非医疗诊断声明：本应用展示的评分、趋势解读、AI 建议及干预方案仅作个人日常健康管理参考，不构成医疗诊断、处方或治疗依据，也不能替代执业医师或专业医疗机构的临床诊疗。如出现胸闷、胸痛、呼吸困难等急症或持续不适，请立即前往医院就诊。",
            "3. 账号与绑定：您使用手机号注册或微信登录后需保证所填信息真实有效；微信新账号需绑定本人常用手机号以确保账号安全与服务连贯。",
            "4. 合规使用：请勿利用本应用从事任何违法违规或干扰平台正常运行的行为，妥善保管账号登录凭证。",
        )
        AuthLegalDocument.PrivacyPolicy -> listOf(
            "1. 本地沙盒加密存储：您的登录凭证采用系统加密偏好设置（EncryptedSharedPreferences）保存于应用私有沙盒内；可穿戴设备采集的心率、血氧、血压、睡眠等健康数据优先保存在您设备本地私有数据库中。",
            "2. 传输加密保护：当您登录账号并使用云端同步、风险评估或健康助手服务时，数据通过 HTTPS 加密通道传输；正式发布版本严格禁止明文 HTTP 通信。",
            "3. 权限按需申请：蓝牙（扫描与连接穿戴设备）、相机（扫码关联与拍照饮食记录）、通知（设备前台采集状态与健康提醒）等敏感权限仅在您主动使用对应功能时向您按需申请，未授权不影响基础浏览，您可随时在系统设置中管理或撤回授权。",
            "4. 信息最小化与脱敏：您的手机号、验证码及身份令牌不会在客户端或服务端生产日志中明文打印；本应用不会向无关第三方出售您的个人健康信息。",
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                paragraphs.forEach { paragraph ->
                    Text(paragraph, color = Ink, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("我知道了", color = brandGreen, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
fun RegisterScreen(
    onBackToLogin: () -> Unit,
    onRegistered: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: RegisterViewModel = viewModel(factory = RegisterViewModel.Factory(context))
    val uiState by viewModel.uiState.collectAsState()
    val codeCountdown by viewModel.codeCountdown.collectAsState()

    LaunchedEffect(uiState.isRegistered) {
        if (uiState.isRegistered) {
            viewModel.resetState()
            onRegistered()
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.resetState() }
    }

    var phone by remember { mutableStateOf("") }
    var smscode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val defaultAgreed = remember(context) { shouldDefaultCheckAuthAgreement(context) }
    var agreed by remember(defaultAgreed) { mutableStateOf(defaultAgreed) }
    var showAgreementHint by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }
    var openLegalDocument by remember { mutableStateOf<AuthLegalDocument?>(null) }

    val phoneValid = viewModel.isPhoneValid(phone)
    val canRegister = phoneValid && smscode.length == 6 && password.length >= 6 &&
        password == confirm && agreed && !uiState.isLoading

    val brandGreen = Color(0xFF08A97B)
    val outlineGreen = Color(0xFFB9DDD5)

    AuthLegalDocumentDialog(
        document = openLegalDocument,
        brandGreen = brandGreen,
        onDismiss = { openLegalDocument = null },
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFE8FFF7), Color(0xFFF7FFFC), Color(0xFFEAF5FF)),
                ),
            )
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .shadow(12.dp, RoundedCornerShape(20.dp), ambientColor = brandGreen)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.xiaohelin),
                    contentDescription = "小禾灵",
                    modifier = Modifier.size(56.dp),
                )
            }
            Text("创建账号", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Text("ReHealth AI", color = Color(0xFF0A6D5B), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                "使用手机号注册，开启智能健康管理",
                color = Muted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 5.dp, bottom = 12.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(18.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x330C806B))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .padding(16.dp),
            ) {
                Text("手机号注册", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)

                // 手机号
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
                    placeholder = { Text("请输入手机号", fontSize = 14.sp, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.PhoneAndroid, null) },
                    prefix = { Text("+86  ", fontSize = 14.sp) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .height(54.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = brandGreen,
                        unfocusedBorderColor = outlineGreen,
                        focusedLeadingIconColor = brandGreen,
                        unfocusedLeadingIconColor = Color(0xFF15836E),
                        cursorColor = brandGreen,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                )

                // 验证码 + 获取验证码
                OutlinedTextField(
                    value = smscode,
                    onValueChange = { smscode = it.filter { c -> c.isDigit() }.take(6) },
                    placeholder = { Text("请输入验证码", fontSize = 14.sp, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                    trailingIcon = {
                        Text(
                            if (codeCountdown > 0) "${codeCountdown}s后重发" else "获取验证码",
                            color = if (phoneValid && codeCountdown == 0) brandGreen else Muted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable(enabled = phoneValid && codeCountdown == 0 && !uiState.isLoading) {
                                    viewModel.sendSmsCode(phone)
                                }
                                .padding(8.dp),
                        )
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .height(54.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = brandGreen,
                        unfocusedBorderColor = outlineGreen,
                        focusedLeadingIconColor = brandGreen,
                        unfocusedLeadingIconColor = Color(0xFF15836E),
                        cursorColor = brandGreen,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next),
                )

                // 密码
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(64) },
                    placeholder = { Text("请设置密码（至少6位）", fontSize = 14.sp, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .height(54.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = brandGreen,
                        unfocusedBorderColor = outlineGreen,
                        focusedLeadingIconColor = brandGreen,
                        unfocusedLeadingIconColor = Color(0xFF15836E),
                        cursorColor = brandGreen,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                )

                // 确认密码
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it.take(64) },
                    placeholder = { Text("请再次输入密码", fontSize = 14.sp, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .height(54.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = brandGreen,
                        unfocusedBorderColor = outlineGreen,
                        focusedLeadingIconColor = brandGreen,
                        unfocusedLeadingIconColor = Color(0xFF15836E),
                        cursorColor = brandGreen,
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                )

                Button(
                    onClick = {
                        if (canRegister) {
                            viewModel.register(phone, smscode, password)
                        } else {
                            showHint = true
                            if (!agreed) showAgreementHint = true
                        }
                    },
                    // Keep the action tappable while the form is incomplete so the
                    // click handler can explain which requirement is still missing.
                    // Only an in-flight network request should suppress another tap.
                    enabled = !uiState.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .height(50.dp),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = brandGreen),
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                    } else {
                        Text("注册并登录", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }

                uiState.errorMessage?.let { error ->
                    Text(
                        text = error,
                        color = Color(0xFFD94C4C),
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp),
                    )
                }
                uiState.infoMessage?.let { info ->
                    Text(
                        text = info,
                        color = brandGreen,
                        fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp),
                    )
                }
                if (showHint && (!phoneValid || smscode.length != 6 || password.length < 6 || password != confirm)) {
                    Text(
                        "请填写正确的手机号、6 位验证码和密码（两次密码需一致）",
                        color = Color(0xFFD94C4C),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 12.dp, top = 6.dp),
                    )
                }

                AgreementCheckboxRow(
                    agreed = agreed,
                    brandGreen = brandGreen,
                    onToggleAgreed = {
                        agreed = !agreed
                        if (agreed) showAgreementHint = false
                    },
                    onOpenUserAgreement = { openLegalDocument = AuthLegalDocument.UserAgreement },
                    onOpenPrivacyPolicy = { openLegalDocument = AuthLegalDocument.PrivacyPolicy },
                )
                if (showAgreementHint) {
                    Text(
                        "请先阅读并同意用户协议与隐私政策",
                        color = Color(0xFFD94C4C),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("已有账号？", color = Muted, fontSize = 13.sp)
                Text(
                    "去登录",
                    color = brandGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onBackToLogin() }
                        .padding(start = 4.dp),
                )
            }
            Row(
                modifier = Modifier.padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Shield, null, tint = Mint, modifier = Modifier.size(17.dp))
                Text(
                    "登录凭证加密存储，健康数据仅保存在您的设备内",
                    color = Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 7.dp),
                )
            }
        }
    }
}
