package org.jeecg.modules.system.controller;

import com.alibaba.fastjson.JSONObject;
import jakarta.servlet.http.HttpServletRequest;
import org.jeecg.common.api.vo.Result;
import org.jeecg.common.constant.CommonConstant;
import org.jeecg.common.sms.SmsVerificationService;
import org.jeecg.common.system.util.JwtUtil;
import org.jeecg.common.util.PasswordUtil;
import org.jeecg.common.util.RedisUtil;
import org.jeecg.config.JeecgBaseConfig;
import org.jeecg.config.vo.Firewall;
import org.jeecg.modules.base.service.BaseCommonService;
import org.jeecg.modules.system.entity.SysUser;
import org.jeecg.modules.system.model.SysLoginModel;
import org.jeecg.modules.system.service.ISysDepartService;
import org.jeecg.modules.system.service.ISysDictService;
import org.jeecg.modules.system.service.ISysUserService;
import org.jeecg.modules.system.service.RegistrationSmsState;
import org.jeecg.modules.system.service.impl.SysBaseApiImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginControllerAuthTest {

    private ISysUserService sysUserService;
    private SysBaseApiImpl sysBaseApi;
    private RedisUtil redisUtil;
    private ISysDepartService sysDepartService;
    private BaseCommonService baseCommonService;
    private JeecgBaseConfig jeecgBaseConfig;
    private SmsVerificationService smsVerificationService;
    private RegistrationSmsState registrationSmsState;
    private LoginController controller;

    @BeforeEach
    void setUp() {
        sysUserService = mock(ISysUserService.class);
        sysBaseApi = mock(SysBaseApiImpl.class);
        redisUtil = mock(RedisUtil.class);
        sysDepartService = mock(ISysDepartService.class);
        baseCommonService = mock(BaseCommonService.class);
        jeecgBaseConfig = new JeecgBaseConfig();
        Firewall firewall = new Firewall();
        firewall.setIsConcurrent(false);
        jeecgBaseConfig.setFirewall(firewall);
        smsVerificationService = mock(SmsVerificationService.class);
        registrationSmsState = mock(RegistrationSmsState.class);

        controller = new LoginController();
        ReflectionTestUtils.setField(controller, "sysUserService", sysUserService);
        ReflectionTestUtils.setField(controller, "sysBaseApi", sysBaseApi);
        ReflectionTestUtils.setField(controller, "redisUtil", redisUtil);
        ReflectionTestUtils.setField(controller, "sysDepartService", sysDepartService);
        ReflectionTestUtils.setField(controller, "baseCommonService", baseCommonService);
        ReflectionTestUtils.setField(controller, "jeecgBaseConfig", jeecgBaseConfig);
        ReflectionTestUtils.setField(controller, "smsVerificationService", smsVerificationService);
        ReflectionTestUtils.setField(controller, "registrationSmsState", registrationSmsState);
        ReflectionTestUtils.setField(controller, "smsDevMode", false);
    }

    @Test
    void registerSmsRejectsNonChinaMainlandMobilePrefixAndNullBody() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");

        Result<String> nullRes = controller.registerSms(null, request);
        assertFalse(nullRes.isSuccess());
        assertEquals("请输入正确的手机号！", nullRes.getMessage());

        JSONObject body = new JSONObject();
        body.put("mobile", "12800138000");
        Result<String> badPrefix = controller.registerSms(body, request);
        assertFalse(badPrefix.isSuccess());
        assertEquals("请输入正确的手机号！", badPrefix.getMessage());
        verify(registrationSmsState, never()).allowSend(anyString(), anyString());
    }

    @Test
    void registerSmsRejectsAlreadyRegisteredPhone() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(registrationSmsState.allowSend("13800138000", "127.0.0.1")).thenReturn(true);
        SysUser existing = new SysUser();
        existing.setId("u-1");
        when(sysUserService.getUserByPhone("13800138000")).thenReturn(existing);

        JSONObject body = new JSONObject();
        body.put("mobile", "13800138000");
        Result<String> result = controller.registerSms(body, request);

        assertFalse(result.isSuccess());
        assertEquals("手机号已经注册，请直接登录！", result.getMessage());
        verify(smsVerificationService, never()).sendRegistrationCode(anyString(), anyString());
    }

    @Test
    void mLoginAndWebLoginMaskPhoneUsernameAndUseClientSpecificAppSsoTtl() throws Exception {
        SysUser user = new SysUser();
        user.setId("u-1");
        user.setUsername("13800138000");
        user.setSalt("12345678");
        user.setPassword(PasswordUtil.encrypt("13800138000", "pass1234", "12345678"));
        user.setStatus(CommonConstant.USER_UNFREEZE);
        user.setDelFlag(CommonConstant.DEL_FLAG_0);

        when(sysUserService.getUserByName("13800138000")).thenReturn(user);
        when(sysUserService.checkUserIsEffective(user)).thenReturn(Result.ok());
        when(sysDepartService.queryUserDeparts("u-1")).thenReturn(Collections.emptyList());
        when(sysUserService.setLoginTenant(eq(user), any(JSONObject.class), eq("13800138000"), any()))
                .thenReturn(null);
        when(sysBaseApi.getUserRoleSetById("u-1")).thenReturn(Set.of("user"));
        when(sysBaseApi.getUserPermissionSet("u-1")).thenReturn(Collections.emptySet());

        SysLoginModel model = new SysLoginModel();
        model.setUsername("13800138000");
        model.setPassword("pass1234");

        Result<JSONObject> appRes = controller.mLogin(model, mock(HttpServletRequest.class));
        assertTrue(appRes.isSuccess());
        assertNotNull(appRes.getResult().getString("token"));
        verify(redisUtil).expire(
                eq(CommonConstant.PREFIX_USER_TOKEN_APP + "13800138000"),
                eq(JwtUtil.APP_EXPIRE_TIME * 2 / 1000)
        );

        Result<JSONObject> webRes = controller.webLogin(model);
        assertTrue(webRes.isSuccess());
        assertTrue(webRes.getResult().containsKey("roles"));
        verify(redisUtil).expire(
                eq(CommonConstant.PREFIX_USER_TOKEN_WEB + "13800138000"),
                eq(JwtUtil.EXPIRE_TIME * 2 / 1000)
        );

        ArgumentCaptor<String> logCaptor = ArgumentCaptor.forClass(String.class);
        verify(baseCommonService, org.mockito.Mockito.times(2))
                .addLog(logCaptor.capture(), eq(CommonConstant.LOG_TYPE_1), isNull());
        for (String logged : logCaptor.getAllValues()) {
            assertFalse(logged.contains("13800138000"));
            assertTrue(logged.contains("138****8000"));
        }
    }
}
