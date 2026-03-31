package com.op.offlinechat.ui

import android.app.Application
import android.content.*
import android.os.IBinder
import androidx.lifecycle.*
import com.op.offlinechat.data.GroupDatabase
import com.op.offlinechat.data.GroupRepository
import com.op.offlinechat.domain.*
import com.op.offlinechat.service.MeshService
import com.op.offlinechat.service.GroupMessageHandler
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class GroupViewModel(application: Application) : AndroidViewModel(application) {
    private val groupDb = GroupDatabase.getDatabase(application)
    private val groupDao = groupDb.groupDao()
    
    private var meshService: MeshService? = null
    var groupRepository: GroupRepository? = null
    private var groupMessageHandler: GroupMessageHandler? = null

    private val _groups = MutableStateFlow<List<MeshGroup>>(emptyList())
    val groups = _groups.asStateFlow()

    private val _selectedGroupId = MutableStateFlow<String?>(null)
    val selectedGroupId = _selectedGroupId.asStateFlow()

    val groupMessages = _selectedGroupId.flatMapLatest { groupId ->
        if (groupId == null) flowOf(emptyList<GroupMessage>())
        else groupRepository?.getMessagesForGroup(groupId) ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedGroup = combine(_groups, _selectedGroupId) { groups, id ->
        groups.find { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as MeshService.MeshBinder
            val srv = binder.getService()
            meshService = srv
            
            // Fix: Pass srv.repository (MeshRepository) instead of any property that might be a MeshEngine
            val repo = GroupRepository(groupDao, srv.repository, srv.repository.userProfile)
            groupRepository = repo
            groupMessageHandler = GroupMessageHandler(repo, srv.repository.userProfile, viewModelScope)

            viewModelScope.launch {
                repo.allGroups.collect { _groups.value = it }
            }

            // Listen to all mesh messages to find group messages/signals
            viewModelScope.launch {
                srv.repository.allMessages.collect { messages ->
                    messages.lastOrNull()?.let { lastMsg ->
                        groupMessageHandler?.handleMessage(lastMsg)
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            meshService = null
        }
    }

    init {
        val intent = Intent(application, MeshService::class.java)
        application.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun selectGroup(groupId: String?) {
        _selectedGroupId.value = groupId
    }

    fun createGroup(name: String, description: String, members: List<String>) {
        viewModelScope.launch {
            groupRepository?.createGroup(name, description, members)
        }
    }

    fun sendGroupMessage(content: String) {
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            groupRepository?.sendGroupMessage(groupId, content)
        }
    }

    fun updateGroup(group: MeshGroup) {
        viewModelScope.launch {
            groupRepository?.updateGroup(group)
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch {
            groupRepository?.deleteGroup(groupId)
        }
    }
    
    fun updateMessage(messageId: String, newContent: String) {
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            groupRepository?.updateGroupMessage(messageId, groupId, newContent)
        }
    }

    fun deleteMessage(messageId: String) {
        val groupId = _selectedGroupId.value ?: return
        viewModelScope.launch {
            groupRepository?.deleteGroupMessage(messageId, groupId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            getApplication<Application>().unbindService(serviceConnection)
        } catch (e: Exception) {}
    }
}
