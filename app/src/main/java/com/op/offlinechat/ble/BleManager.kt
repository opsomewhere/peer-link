package com.op.offlinechat.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.op.offlinechat.domain.MeshMessage
import java.io.*
import java.util.*

@SuppressLint("MissingPermission")
class BleManager(private val context: Context, private val onMessageReceived: (MeshMessage) -> Unit) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter = bluetoothManager.adapter
    private val scanner = adapter?.bluetoothLeScanner
    private val advertiser = adapter?.bluetoothLeAdvertiser

    private var gattServer: BluetoothGattServer? = null
    private var meshCharacteristic: BluetoothGattCharacteristic? = null
    
    private val connectedGattServers = mutableMapOf<String, BluetoothGatt>()
    private val connectedGattClients = mutableMapOf<String, BluetoothDevice>()
    private val subscribedClients = mutableSetOf<String>()

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0000180D-0000-1000-8000-00805f9b34fb")
        val CHARACTERISTIC_UUID: UUID = UUID.fromString("00002A37-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val TAG = "BleManager"
        private const val MAX_MTU = 512
    }

    fun start() {
        if (adapter == null || !adapter.isEnabled) {
            Log.e(TAG, "Bluetooth is not available or enabled")
            return
        }
        try {
            startGattServer()
            startAdvertising()
            startScanning()
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException: Missing permissions for BLE operations", e)
        } catch (e: Exception) {
            Log.e(TAG, "Exception starting BLE operations", e)
        }
    }

    fun stop() {
        try {
            scanner?.stopScan(scanCallback)
            advertiser?.stopAdvertising(advertiseCallback)
            gattServer?.close()
            connectedGattServers.values.forEach { it.close() }
            connectedGattServers.clear()
            connectedGattClients.clear()
            subscribedClients.clear()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping BLE", e)
        }
    }

    private fun startAdvertising() {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTimeout(0)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()

        advertiser?.startAdvertising(settings, data, advertiseCallback)
    }

    private fun startGattServer() {
        gattServer = bluetoothManager.openGattServer(context, gattServerCallback)
        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        
        meshCharacteristic = BluetoothGattCharacteristic(
            CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or 
            BluetoothGattCharacteristic.PROPERTY_READ or 
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_WRITE or 
            BluetoothGattCharacteristic.PERMISSION_READ
        )
        
        val configDescriptor = BluetoothGattDescriptor(CCCD_UUID, BluetoothGattDescriptor.PERMISSION_WRITE or BluetoothGattDescriptor.PERMISSION_READ)
        meshCharacteristic?.addDescriptor(configDescriptor)
        
        service.addCharacteristic(meshCharacteristic)
        gattServer?.addService(service)
    }

    private fun startScanning() {
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner?.startScan(listOf(filter), settings, scanCallback)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            if (!connectedGattServers.containsKey(device.address) && !connectedGattClients.containsKey(device.address)) {
                Log.d(TAG, "Found peer: ${device.address}. Connecting...")
                connectToDevice(device)
            }
        }
    }

    private fun connectToDevice(device: BluetoothDevice) {
        device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Log.d(TAG, "Connected to ${device.address}. Requesting MTU...")
                    gatt.requestMtu(MAX_MTU)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    Log.d(TAG, "Disconnected from ${device.address}")
                    connectedGattServers.remove(device.address)
                    gatt.close()
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                Log.d(TAG, "MTU for ${gatt.device.address} is $mtu. Discovering services...")
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    val service = gatt.getService(SERVICE_UUID)
                    val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
                    if (characteristic != null) {
                        Log.d(TAG, "Subscribing to notifications on ${device.address}")
                        gatt.setCharacteristicNotification(characteristic, true)
                        val descriptor = characteristic.getDescriptor(CCCD_UUID)
                        if (descriptor != null) {
                            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            gatt.writeDescriptor(descriptor)
                        }
                        connectedGattServers[device.address] = gatt
                    }
                }
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                handleIncomingData(characteristic.value, gatt.device.address)
            }
        })
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                Log.d(TAG, "Client connected: ${device.address}")
                connectedGattClients[device.address] = device
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                Log.d(TAG, "Client disconnected: ${device.address}")
                connectedGattClients.remove(device.address)
                subscribedClients.remove(device.address)
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?
        ) {
            if (characteristic.uuid == CHARACTERISTIC_UUID && value != null) {
                handleIncomingData(value, device.address)
                if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?
        ) {
            if (descriptor.uuid == CCCD_UUID && value != null) {
                if (value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) {
                    Log.d(TAG, "Client ${device.address} subscribed to notifications")
                    subscribedClients.add(device.address)
                } else if (value.contentEquals(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE)) {
                    Log.d(TAG, "Client ${device.address} unsubscribed")
                    subscribedClients.remove(device.address)
                }
                if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }
    }

    private fun handleIncomingData(value: ByteArray, address: String) {
        try {
            val ois = ObjectInputStream(ByteArrayInputStream(value))
            val message = ois.readObject() as MeshMessage
            onMessageReceived(message)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to deserialize message from $address", e)
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) { Log.d(TAG, "Advertising started") }
    }

    fun sendMessage(message: MeshMessage) {
        val bos = ByteArrayOutputStream()
        ObjectOutputStream(bos).use { it.writeObject(message) }
        val data = bos.toByteArray()

        Log.d(TAG, "Sending message to ${connectedGattServers.size} servers and ${subscribedClients.size} subscribers")

        // 1. Send to all servers (we are client)
        connectedGattServers.values.forEach { gatt ->
            val service = gatt.getService(SERVICE_UUID)
            val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
            if (characteristic != null) {
                characteristic.value = data
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                gatt.writeCharacteristic(characteristic)
            }
        }

        // 2. Notify all subscribed clients (we are server)
        subscribedClients.forEach { address ->
            val device = connectedGattClients[address]
            if (device != null) {
                meshCharacteristic?.let { char ->
                    char.value = data
                    gattServer?.notifyCharacteristicChanged(device, char, false)
                }
            }
        }
    }
}
