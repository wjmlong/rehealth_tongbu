package com.rehealth.genie.ring.hband

import kotlin.test.Test
import kotlin.test.assertNotNull

class HBandSdkRuntimeDependencyTest {
    @Test
    fun `packages vendor classes required through HBand connection callbacks`() {
        val classLoader = javaClass.classLoader

        assertNotNull(Class.forName("com.inuker.bluetooth.library.jieli.ota.JLOTAManager", false, classLoader))
        assertNotNull(Class.forName("com.jieli.jl_rcsp.impl.WatchOpImpl", false, classLoader))
        assertNotNull(Class.forName("com.jieli.jl_rcsp.interfaces.watch.OnWatchCallback", false, classLoader))
        assertNotNull(Class.forName("com.veepoo.protocol.listener.data.IBPDetectDataListener", false, classLoader))
        assertNotNull(Class.forName("com.veepoo.protocol.listener.data.IECGDetectListener", false, classLoader))
        assertNotNull(Class.forName("com.veepoo.protocol.model.datas.EcgDetectResult", false, classLoader))
        val hrvListener = Class.forName("com.veepoo.protocol.listener.data.IHrvDetectListener", false, classLoader)
        val metListener = Class.forName("com.veepoo.protocol.listener.data.IMetDetectListener", false, classLoader)
        val batteryListener = Class.forName("com.veepoo.protocol.listener.data.IBatteryDataListener", false, classLoader)
        val connectStatusListener = Class.forName(
            "com.veepoo.protocol.listener.base.IABleConnectStatusListener",
            false,
            classLoader,
        )
        val bleWriteResponse = Class.forName(
            "com.veepoo.protocol.listener.base.IBleWriteResponse",
            false,
            classLoader,
        )
        val writeResponse = Class.forName(
            "com.inuker.bluetooth.library.connect.response.BleWriteResponse",
            false,
            classLoader,
        )
        val manager = Class.forName("com.veepoo.protocol.VPOperateManager", false, classLoader)
        val capabilityStore = Class.forName("com.veepoo.protocol.shareprence.VpSpGetUtil", false, classLoader)
        val customSettingListener = Class.forName(
            "com.veepoo.protocol.listener.data.ICustomSettingDataListener",
            false,
            classLoader,
        )
        val customSetting = Class.forName("com.veepoo.protocol.model.settings.CustomSetting", false, classLoader)
        val customSettingData = Class.forName("com.veepoo.protocol.model.settings.CustomSettingData", false, classLoader)
        val nightTurnListener = Class.forName(
            "com.veepoo.protocol.listener.data.INightTurnWristeDataListener",
            false,
            classLoader,
        )
        val nightTurnSetting = Class.forName(
            "com.veepoo.protocol.model.settings.NightTurnWristSetting",
            false,
            classLoader,
        )
        val longSeatListener = Class.forName(
            "com.veepoo.protocol.listener.data.ILongSeatDataListener",
            false,
            classLoader,
        )
        val longSeatSetting = Class.forName("com.veepoo.protocol.model.settings.LongSeatSetting", false, classLoader)
        val allSetListener = Class.forName("com.veepoo.protocol.listener.data.IAllSetDataListener", false, classLoader)
        val allSetSetting = Class.forName("com.veepoo.protocol.model.settings.AllSetSetting", false, classLoader)
        val findDeviceListener = Class.forName(
            "com.veepoo.protocol.listener.data.IFindDevicelistener",
            false,
            classLoader,
        )
        assertNotNull(manager.getMethod("registerConnectStatusListener", String::class.java, connectStatusListener))
        assertNotNull(manager.getMethod("unregisterConnectStatusListener", String::class.java, connectStatusListener))
        assertNotNull(manager.getMethod("readBattery", bleWriteResponse, batteryListener))
        assertNotNull(manager.getMethod("readCustomSetting", bleWriteResponse, customSettingListener))
        assertNotNull(manager.getMethod("changeCustomSetting", bleWriteResponse, customSettingListener, customSetting))
        assertNotNull(customSetting.getConstructor(customSettingData))
        assertNotNull(manager.getMethod("readNightTurnWriste", bleWriteResponse, nightTurnListener))
        assertNotNull(
            manager.getMethod("settingNightTurnWriste", bleWriteResponse, nightTurnListener, Boolean::class.javaPrimitiveType),
        )
        assertNotNull(
            manager.getMethod("settingNightTurnWriste", bleWriteResponse, nightTurnListener, nightTurnSetting),
        )
        assertNotNull(manager.getMethod("readLongSeat", bleWriteResponse, longSeatListener))
        assertNotNull(manager.getMethod("settingLongSeat", bleWriteResponse, longSeatSetting, longSeatListener))
        assertNotNull(manager.getMethod("readSpo2hAutoDetect", bleWriteResponse, allSetListener))
        assertNotNull(manager.getMethod("settingSpo2hAutoDetect", bleWriteResponse, allSetListener, allSetSetting))
        assertNotNull(manager.getMethod("startFindDeviceByPhone", bleWriteResponse, findDeviceListener))
        assertNotNull(manager.getMethod("stopFindDeviceByPhone", bleWriteResponse, findDeviceListener))
        assertNotNull(manager.getMethod("startDetectHrv", writeResponse, hrvListener))
        assertNotNull(manager.getMethod("stopDetectHrv", writeResponse, hrvListener))
        assertNotNull(manager.getMethod("startDetectMet", writeResponse, metListener))
        assertNotNull(manager.getMethod("stopDetectMet", writeResponse))
        assertNotNull(capabilityStore.getMethod("isSupportHrvAppDetect"))
        assertNotNull(capabilityStore.getMethod("isSupportMetAppDetect"))
        assertNotNull(capabilityStore.getMethod("isSupportLongseat"))
        assertNotNull(capabilityStore.getMethod("isSupportNightturnSetting"))
        assertNotNull(capabilityStore.getMethod("isSupportFindDeviceByPhone"))
        assertNotNull(Class.forName("io.runtime.mcumgr.McuMgrTransport", false, classLoader))
        assertNotNull(Class.forName("io.runtime.mcumgr.ble.McuMgrBleTransport", false, classLoader))
        assertNotNull(
            Class.forName(
                "no.nordicsemi.android.support.v18.scanner.BluetoothLeScannerCompat",
                false,
                classLoader,
            ),
        )
    }
}
