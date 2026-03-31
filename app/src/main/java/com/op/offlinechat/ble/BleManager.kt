package com.op.offlinechat.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.op.offlinechat.domain.MeshMessage
import kotlinx.coroutines.*
import java.io.*
import java.util.*
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("MissingPermission")
class BleManager(private val context: Context, private val onMessageReceived: (MeshMessage) -> Unit) {

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter = bluetoothManager.adapter
    private val scanner = adapter?.bluetoothLeScanner
    private val advertiser = adapter?.bluetoothLeAdvertiser

    private var gattServer: BluetoothGattServer? = null
    private var meshCharacteristic: BluetoothGattCharacteristic? = null
    
    private val connectedGattServers = ConcurrentHashMap<String, BluetoothGatt>()
    private val connectedGattClients = ConcurrentHashMap<String, BluetoothDevice>()
    private val subscribedClients = Collections.synchronizedSet(mutableSetOf<String>())
    private val pendingConnections = Collections.synchronizedSet(mutableSetOf<String>())
    
    private var ioJob = SupervisorJob()
    private var ioScope = CoroutineScope(Dispatchers.IO + ioJob)

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("0000180D-0000-1000-8000-00805f9b34fb")
        val CHARACTERISTIC_UUID: UUID = UUID.fromString("00002A37-0000-1000-8000-00805f9b34fb")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val TAG = "BleManager"
        private const val MAX_MTU = 512
    }

    fun start() {
        if (adapter == null || !adapter.isEnabled) {
            Log.e(TAG, "Bluetooth not available/enabled")
            return
        }
        
        if (ioJob.isCancelled) {
            ioJob = SupervisorJob()
            ioScope = CoroutineScope(Dispatchers.IO + ioJob)
        }

        try {
            startGattServer()
            startAdvertising()
            startScanning()
            Log.d(TAG, "BleManager started successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Start error", e)
        }
    }

    fun stop() {
        try {
            scanner?.stopScan(scanCallback)
            advertiser?.stopAdvertising(advertiseCallback)
            
            connectedGattServers.values.forEach { it.disconnect(); it.close() }
            connectedGattServers.clear()
            
            gattServer?.close()
            gattServer = null
            
            connectedGattClients.clear()
            subscribedClients.clear()
            pendingConnections.clear()
            
            ioJob.cancelChildren()
            Log.d(TAG, "BleManager stopped")
        } catch (e: Exception) {
            Log.e(TAG, "Stop error", e)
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
            .setIncludeDeviceName(true)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()
            
        val scanResponse = AdvertiseData.Builder()
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()

        advertiser?.startAdvertising(settings, data, scanResponse, advertiseCallback)
    }

    private fun startGattServer() {
        gattServer = bluetoothManager.openGattServer(context, gattServerCallback)
        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        
        meshCharacteristic = BluetoothGattCharacteristic(
            CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or 
            BluetoothGattCharacteristic.PROPERTY_READ or 
            BluetoothGattCharacteristic.PROPERTY_NOTIFY or
            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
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
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        scanner?.startScan(listOf(filter), settings, scanCallback)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val address = device.address
            
            if (!connectedGattServers.containsKey(address) && 
                !connectedGattClients.containsKey(address) && 
                !pendingConnections.contains(address)) {
                
                Log.d(TAG, "New peer discovered: $address. Attempting connection...")
                pendingConnections.add(address)
                connectToDevice(device)
            }
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) { Log.d(TAG, "Mesh advertising active") }
        override fun onStartFailure(errorCode: Int) { Log.e(TAG, "Advertising failed: $errorCode") }
    }

    private fun connectToDevice(device: BluetoothDevice) {
        val gattCallback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                val address = device.address
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.e(TAG, "GATT error for $address: $status")
                    pendingConnections.remove(address)
                    connectedGattServers.remove(address)
                    gatt.close()
                    return
                }

                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Log.d(TAG, "Connected to $address. Requesting MTU...")
                    gatt.requestMtu(MAX_MTU)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    Log.d(TAG, "Disconnected from $address")
                    pendingConnections.remove(address)
                    connectedGattServers.remove(address)
                    gatt.close()
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                Log.d(TAG, "MTU for ${device.address} changed to $mtu (status: $status)")
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    val service = gatt.getService(SERVICE_UUID)
                    val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
                    if (characteristic != null) {
                        gatt.setCharacteristicNotification(characteristic, true)
                        characteristic.getDescriptor(CCCD_UUID)?.let {
                            it.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            gatt.writeDescriptor(it)
                        }
                        connectedGattServers[device.address] = gatt
                        pendingConnections.remove(device.address)
                        Log.d(TAG, "Full mesh link established with ${device.address}")
                    }
                } else {
                    Log.e(TAG, "Service discovery failed for ${device.address}")
                    gatt.disconnect()
                }
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                handleIncomingData(characteristic.value)
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                if (descriptor.uuid == CCCD_UUID && status == BluetoothGatt.GATT_SUCCESS) {
                    Log.d(TAG, "Notifications enabled for ${device.address}")
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(context, false, gattCallback)
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                Log.d(TAG, "Remote client connected: ${device.address}")
                connectedGattClients[device.address] = device
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                Log.d(TAG, "Remote client disconnected: ${device.address}")
                connectedGattClients.remove(device.address)
                subscribedClients.remove(device.address)
            }
        }
        
        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
             Log.d(TAG, "Remote client MTU updated: $mtu")
        }

        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?) {
            if (value != null) {
                handleIncomingData(value)
            }
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }

        override fun onDescriptorWriteRequest(device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?) {
            if (descriptor.uuid == CCCD_UUID && value != null) {
                if (value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) {
                    subscribedClients.add(device.address)
                    Log.d(TAG, "Client ${device.address} subscribed to notifications")
                } else if (value.contentEquals(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE)) {
                    subscribedClients.remove(device.address)
                    Log.d(TAG, "Client ${device.address} unsubscribed")
                }
                if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
        }
    }

    private fun handleIncomingData(value: ByteArray) {
        ioScope.launch {
            try {
                ObjectInputStream(ByteArrayInputStream(value)).use { ois ->
                    val message = ois.readObject() as MeshMessage
                    onMessageReceived(message)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error deserializing incoming data: ${e.message}")
            }
        }
    }

    fun sendMessage(message: MeshMessage) {
        ioScope.launch {
            try {
                val bos = ByteArrayOutputStream()
                ObjectOutputStream(bos).use { it.writeObject(message) }
                val data = bos.toByteArray()
                
                if (data.size > MAX_MTU) {
                    Log.w(TAG, "Message size (${data.size}) exceeds MTU ($MAX_MTU). Propagation might fail.")
                }

                // Send to all servers we are connected to as client
                connectedGattServers.values.forEach { gatt ->
                    val service = gatt.getService(SERVICE_UUID)
                    val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
                    if (characteristic != null) {
                        // Use the most reliable write type available
                        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                        
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeCharacteristic(characteristic, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                        } else {
                            @Suppress("DEPRECATION")
                            characteristic.value = data
                            gatt.writeCharacteristic(characteristic)
                        }
                    }
                }

                // Notify all clients connected to our server
                val clientsToNotify = subscribedClients.toList()
                clientsToNotify.forEach { address ->
                    connectedGattClients[address]?.let { device ->
                        meshCharacteristic?.let { char ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                gattServer?.notifyCharacteristicChanged(device, char, false, data)
                            } else {
                                @Suppress("DEPRECATION")
                                char.value = data
                                gattServer?.notifyCharacteristicChanged(device, char, false)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to broadcast message: ${e.message}")
            }
        }
    }
}
