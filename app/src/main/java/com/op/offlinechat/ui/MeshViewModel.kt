package com.op.offlinechat.ui

import android.app.Application
import android.content.*
import android.os.Build
import android.os.IBinder
import androidx.lifecycle.*
import com.op.offlinechat.domain.MeshMessage
import com.op.offlinechat.domain.Peer
import com.op.offlinechat.domain.UserProfile
import com.op.offlinechat.service.MeshService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

class MeshViewModel(application: Application) : AndroidViewModel(application) {

    private var meshService: MeshService? = null
    private val _isServiceBound = MutableStateFlow(false)
    val isServiceBound = _isServiceBound.asStateFlow()

    private val _allMessages = MutableStateFlow<List<MeshMessage>>(emptyList())
    val allMessages = _allMessages.asStateFlow()
    
    private val _selectedPeerId = MutableStateFlow<String?>(null)
    val selectedPeerId = _selectedPeerId.asStateFlow()

    val messages = combine(_allMessages, _selectedPeerId) { messages, peerId ->
        if (peerId == null) {
            messages.filter { it.receiverId == null }
        } else {
            val myId = _userProfile.value?.id
            messages.filter { 
                (it.senderId == myId && it.receiverId == peerId) || 
                (it.senderId == peerId && it.receiverId == myId)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _peers = MutableStateFlow<List<Peer>>(emptyList())
    val peers = _peers.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile = _userProfile.asStateFlow()

    val selectedPeer = combine(_peers, _selectedPeerId) { peers, id ->
        peers.find { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    private val _isMeshEnabled = MutableStateFlow(true)
    val isMeshEnabled = _isMeshEnabled.asStateFlow()

    val chatPartners = combine(_allMessages, _peers, _userProfile) { messages, peers, profile ->
        val myId = profile?.id ?: ""
        messages.filter { it.receiverId != null }
            .map { if (it.senderId == myId) it.receiverId!! else it.senderId }
            .distinct()
            .mapNotNull { partnerId ->
                val peer = peers.find { it.id == partnerId } ?: Peer(partnerId, "Unknown User")
                val lastMsg = messages.filter { (it.senderId == myId && it.receiverId == partnerId) || (it.senderId == partnerId && it.receiverId == myId) }
                    .maxByOrNull { it.timestamp }
                if (lastMsg != null) peer to lastMsg else null
            }
            .sortedByDescending { it.second.timestamp }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MeshService.MeshBinder
            val srv = binder.getService()
            meshService = srv
            _isServiceBound.value = true
            
            srv.setMeshEnabled(_isMeshEnabled.value)

            viewModelScope.launch {
                srv.repository.allMessages.collect { _allMessages.value = it }
            }

            viewModelScope.launch {
                srv.peers.collect { peerMap ->
                    _peers.value = peerMap.values.toList().sortedByDescending { it.lastSeen }
                }
            }

            viewModelScope.launch {
                srv.repository.userProfile.collect { profile ->
                    if (profile == null) {
                        val newProfile = UserProfile(
                            id = UUID.randomUUID().toString().take(8),
                            name = Build.MODEL,
                            username = "",
                            bio = ""
                        )
                        srv.repository.saveProfile(newProfile)
                        _userProfile.value = newProfile
                    } else {
                        _userProfile.value = profile
                    }
                }
            }
            
            viewModelScope.launch {
                while(true) {
                    if (_isMeshEnabled.value) {
                        val currentProfile = _userProfile.value
                        srv.broadcastHeartbeat(currentProfile?.name ?: Build.MODEL)
                    }
                    delay(5000) // Reduced to 5 seconds for more responsive discovery
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            meshService = null
            _isServiceBound.value = false
        }
    }

    private var isStarted = false

    fun startMesh() {
        if (isStarted) return
        isStarted = true
        val intent = Intent(getApplication(), MeshService::class.java)
        getApplication<Application>().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun toggleMesh(enabled: Boolean) {
        _isMeshEnabled.value = enabled
        meshService?.setMeshEnabled(enabled)
    }

    fun selectPeer(peerId: String?) {
        _selectedPeerId.value = peerId
    }

    fun updateProfile(name: String, username: String, bio: String, profilePicUri: String?) {
        val currentProfile = _userProfile.value ?: return
        val updatedProfile = currentProfile.copy(name = name, username = username, bio = bio, profilePicUri = profilePicUri)
        viewModelScope.launch {
            meshService?.repository?.saveProfile(updatedProfile)
        }
    }

    fun sendMessage(content: String, senderName: String) {
        val receiverId = _selectedPeerId.value
        viewModelScope.launch {
            meshService?.repository?.sendMessage(content, receiverId, senderName)
        }
    }

    fun updateMessage(messageId: String, newContent: String) {
        viewModelScope.launch {
            meshService?.repository?.updateMessage(messageId, newContent)
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            meshService?.repository?.deleteMessage(messageId)
        }
    }

    fun clearAllMessages() {
        viewModelScope.launch {
            meshService?.repository?.clearAllMessages()
        }
    }

    fun refreshPeers() {
        viewModelScope.launch {
            _isRefreshing.value = true
            if (_isMeshEnabled.value) {
                meshService?.broadcastHeartbeat(_userProfile.value?.name ?: Build.MODEL)
                delay(1500)
            }
            _isRefreshing.value = false
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (isStarted) {
            getApplication<Application>().unbindService(serviceConnection)
        }
    }
}
