package com.rehealth.genie.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rehealth.genie.R
import com.rehealth.genie.ui.theme.Ink
import com.rehealth.genie.ui.theme.Line
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.MintSoft
import com.rehealth.genie.ui.theme.Muted

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrivacyConsentGateScreen(
    onAgree: () -> Unit,
    onDecline: () -> Unit,
) {
    var openLegalDocument by remember { mutableStateOf<AuthLegalDocument?>(null) }
    val brandGreen = Color(0xFF08A97B)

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
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .shadow(12.dp, RoundedCornerShape(22.dp), ambientColor = brandGreen)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.xiaohelin),
                    contentDescription = "睿禾精灵",
                    modifier = Modifier.size(64.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Text(
                text = "欢迎使用睿禾精灵",
                color = Ink,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                text = "ReHealth AI · 用户协议与隐私保护指引",
                color = Color(0xFF0A6D5B),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x280C806B))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "我们非常重视您的个人健康与隐私安全。在您点击“同意并继续”前，应用不会初始化第三方穿戴 SDK、申请敏感权限或采集任何个人信息。",
                    color = Ink,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )

                PrivacySummaryItem(
                    icon = Icons.Outlined.Lock,
                    title = "本机优先与加密存储",
                    description = "健康体征与睡眠等记录优先保存在您的设备本地私有数据库中，登录凭证采用系统加密偏好设置（EncryptedSharedPreferences）保存。",
                )
                PrivacySummaryItem(
                    icon = Icons.Outlined.Bluetooth,
                    title = "蓝牙与设备连接（按需申请）",
                    description = "仅在您主动搜索、绑定或同步智能手表/指环时申请蓝牙权限，用于同步心率、血氧、血压、睡眠与步数体征数据。",
                )
                PrivacySummaryItem(
                    icon = Icons.Outlined.CameraAlt,
                    title = "相机权限（按需申请）",
                    description = "仅在您主动使用“扫码关联服务专员”或“拍照饮食/体检记录”功能时申请相机权限，拒绝授权不影响其余基础功能使用。",
                )
                PrivacySummaryItem(
                    icon = Icons.Outlined.Shield,
                    title = "健康管理与非医疗声明",
                    description = "应用内趋势评分、风险评估与 AI 建议仅供日常健康管理参考，不构成医疗诊断或治疗依据；您可在“我的”中随时导出或删除本机数据。",
                )

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MintSoft.copy(alpha = 0.55f))
                        .border(1.dp, Line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("点击“同意并继续”即表示您已阅读并同意", color = Muted, fontSize = 12.sp)
                    Text(
                        text = "《用户协议》",
                        color = brandGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { openLegalDocument = AuthLegalDocument.UserAgreement }
                            .padding(horizontal = 2.dp),
                    )
                    Text("与", color = Muted, fontSize = 12.sp)
                    Text(
                        text = "《隐私政策》",
                        color = brandGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { openLegalDocument = AuthLegalDocument.PrivacyPolicy }
                            .padding(horizontal = 2.dp),
                    )
                    Text("。", color = Muted, fontSize = 12.sp)
                }

                Button(
                    onClick = onAgree,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = brandGreen,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("同意并继续", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Muted),
                ) {
                    Text("不同意并退出应用", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun PrivacySummaryItem(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF7FBF9))
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .padding(11.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MintSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Mint,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
        ) {
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = description,
                color = Muted,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}
