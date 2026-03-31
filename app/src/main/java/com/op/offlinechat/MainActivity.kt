package com.op.offlinechat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.op.offlinechat.domain.MeshMessage
import com.op.offlinechat.domain.Peer
import com.op.offlinechat.ui.MeshViewModel
import com.op.offlinechat.ui.GroupViewModel
import com.op.offlinechat.ui.GroupsScreen
import com.op.offlinechat.ui.CreateGroupScreen
import com.op.offlinechat.ui.GroupChatScreen
import java.text.SimpleDateFormat
import java.util.Locale

// --- 🎨 GLOBAL DESIGN SYSTEM ---
val PrimaryBlue = Color(0xFF2196F3)
val ChatPurple = Color(0xFF7B61FF) 
val LightGrey = Color(0xFFF5F5F5)
val DividerGrey = Color(0xFFE0E0E0)
val TextPrimary = Color(0xFF000000)
val TextSecondary = Color(0xFF757575)
val OnlineGreen = Color(0xFF4CAF50)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(viewModel: MeshViewModel = viewModel()) {
    val context = LocalContext.current as MainActivity
    var currentScreen by remember { mutableStateOf("splash") }
    val userProfile by viewModel.userProfile.collectAsState()

    val requiredPermissions = remember {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT
            ))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
            list.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        list
    }

    fun hasAllPermissions() = requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (hasAllPermissions()) {
            viewModel.startMesh()
        } else {
            currentScreen = "permissions"
        }
    }

    LaunchedEffect(userProfile) {
        if (hasAllPermissions() && userProfile != null) {
            val profile = userProfile!!
            if (profile.name == Build.MODEL || profile.name == "") {
                currentScreen = "profile_setup"
            } else {
                currentScreen = "main"
            }
        }
    }

    Crossfade(targetState = currentScreen, label = "ScreenTransition") { screen ->
        when (screen) {
            "splash" -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PrimaryBlue) }
            "permissions" -> PermissionScreen(
                onGranted = {
                    viewModel.startMesh()
                },
                requiredPermissions = requiredPermissions
            )
            "profile_setup" -> ProfileSetupScreen(
                viewModel = viewModel,
                onComplete = { currentScreen = "main" }
            )
            "main" -> MainAppScaffold(viewModel, onEditProfile = { currentScreen = "profile_edit" })
            "profile_edit" -> ProfileSetupScreen(
                viewModel = viewModel,
                onComplete = { currentScreen = "main" },
                isEdit = true,
                onBack = { currentScreen = "main" }
            )
        }
    }
}

// --- 🧩 SCREEN 1: PERMISSION SCREEN ---
@Composable
fun PermissionScreen(onGranted: () -> Unit, requiredPermissions: List<String>) {
    val context = LocalContext.current
    var permissionsStatus by remember { mutableStateOf(requiredPermissions.associateWith { 
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED 
    }) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionsStatus = result
        if (result.values.all { it }) onGranted()
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(64.dp))
        Icon(Icons.Default.Security, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(80.dp))
        Spacer(modifier = Modifier.height(32.dp))
        Text("Permissions Required", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        Text("PeerLink needs location and bluetooth permissions to find nearby devices and chat without internet.", color = TextSecondary, fontSize = 16.sp, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.weight(1f))
        Button(
            onClick = { launcher.launch(requiredPermissions.toTypedArray()) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Grant Permissions", fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

// --- 🧩 SCREEN 2: PROFILE SETUP / EDIT ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSetupScreen(viewModel: MeshViewModel, onComplete: () -> Unit, isEdit: Boolean = false, onBack: (() -> Unit)? = null) {
    val userProfile by viewModel.userProfile.collectAsState()
    var name by remember(userProfile) { mutableStateOf(userProfile?.name ?: "") }
    var username by remember(userProfile) { mutableStateOf(userProfile?.username ?: "") }
    var bio by remember(userProfile) { mutableStateOf(userProfile?.bio ?: "") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEdit) "Edit Profile" else "Profile Setup", color = TextPrimary, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (isEdit) {
                        IconButton(onClick = { onBack?.invoke() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        },
        containerColor = Color.White
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(modifier = Modifier.height(24.dp))
            Box(modifier = Modifier.size(100.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.CameraAlt, null, tint = Color.Gray, modifier = Modifier.size(32.dp))
            }
            Spacer(modifier = Modifier.height(32.dp))
            ProfileTextField("Display Name", name) { name = it }
            Spacer(modifier = Modifier.height(16.dp))
            ProfileTextField("Username", username) { username = it }
            Spacer(modifier = Modifier.height(16.dp))
            ProfileTextField("Bio (Optional)", bio) { bio = it }
            Spacer(modifier = Modifier.height(16.dp))
            ProfileTextField("UUID (Non-editable)", userProfile?.id ?: "...", enabled = false) {}
            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = { 
                    if (name.isNotBlank()) { 
                        viewModel.updateProfile(name, username, bio, null)
                        onComplete() 
                    } 
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (isEdit) "Save Changes" else "Continue", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun ProfileTextField(label: String, value: String, enabled: Boolean = true, onValueChange: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(4.dp))
        TextField(
            value = value, onValueChange = onValueChange, modifier = Modifier.fillMaxWidth(), enabled = enabled,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = LightGrey.copy(alpha = 0.5f), focusedIndicatorColor = PrimaryBlue, unfocusedIndicatorColor = DividerGrey
            ),
            singleLine = true
        )
    }
}

// --- 🧩 SCREEN 3: MAIN APP SCAFFOLD ---
@Composable
fun MainAppScaffold(
    viewModel: MeshViewModel, 
    groupViewModel: GroupViewModel = viewModel(),
    onEditProfile: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } 
    val selectedPeerId by viewModel.selectedPeerId.collectAsState()
    val selectedGroupId by groupViewModel.selectedGroupId.collectAsState()
    
    var showGlobalChat by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }

    val isChatOpen = selectedPeerId != null || selectedGroupId != null || showGlobalChat || showCreateGroup
    val isKeyboardVisible = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp

    Scaffold(
        bottomBar = {
            if (!isChatOpen && !isKeyboardVisible) {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(64.dp).shadow(elevation = 8.dp),
                    color = Color.White,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        BottomTabItem(Icons.AutoMirrored.Filled.Chat, "Chats", selectedTab == 0, Modifier.weight(1f)) { selectedTab = 0 }
                        BottomTabItem(Icons.Default.People, "Peers", selectedTab == 1, Modifier.weight(1f)) { selectedTab = 1 }
                        BottomTabItem(Icons.Default.Person, "Profile", selectedTab == 2, Modifier.weight(1f)) { selectedTab = 2 }
                    }
                }
            }
        },
        containerColor = Color.White
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(if (isChatOpen || isKeyboardVisible) PaddingValues(0.dp) else padding)) {
            when {
                selectedPeerId != null -> PrivateChatScreen(viewModel)
                selectedGroupId != null -> GroupChatScreen(groupViewModel, viewModel, onBack = { groupViewModel.selectGroup(null) })
                showGlobalChat -> GlobalChatScreen(viewModel, onBack = { showGlobalChat = false })
                showCreateGroup -> CreateGroupScreen(groupViewModel, viewModel, onBack = { showCreateGroup = false }, onCreated = { showCreateGroup = false })
                selectedTab == 0 -> ChatsScreen(
                    viewModel, 
                    groupViewModel, 
                    onChatClick = { viewModel.selectPeer(it) },
                    onGroupClick = { groupViewModel.selectGroup(it) },
                    onGlobalClick = { showGlobalChat = true },
                    onCreateGroup = { showCreateGroup = true }
                )
                selectedTab == 1 -> PeersScreen(viewModel)
                selectedTab == 2 -> ModernProfileScreen(viewModel, onEdit = onEditProfile)
            }
        }
    }
}

@Composable
fun BottomTabItem(icon: ImageVector, label: String, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (isSelected) PrimaryBlue else Color.Gray
    Column(
        modifier = modifier.fillMaxHeight().clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(modifier = Modifier.fillMaxWidth(0.3f).height(3.dp).clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp)).background(if (isSelected) PrimaryBlue else Color.Transparent))
        Spacer(modifier = Modifier.weight(1f))
        Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        Text(label, color = color, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
        Spacer(modifier = Modifier.weight(1f))
    }
}

// --- 🧩 SCREEN 4: CHATS SCREEN ---
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    viewModel: MeshViewModel,
    groupViewModel: GroupViewModel,
    onChatClick: (String) -> Unit,
    onGroupClick: (String) -> Unit,
    onGlobalClick: () -> Unit,
    onCreateGroup: () -> Unit
) {
    val chatPartners by viewModel.chatPartners.collectAsState()
    val groups by groupViewModel.groups.collectAsState()
    var showMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chats", fontWeight = FontWeight.Bold, color = TextPrimary) },
                actions = {
                    IconButton(onClick = { }) { Icon(Icons.Default.Search, null, tint = TextPrimary) }
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null, tint = TextPrimary) }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text("Community") }, onClick = { showMenu = false; onGlobalClick() })
                        DropdownMenuItem(text = { Text("Clear All Chats") }, onClick = { showMenu = false; viewModel.clearAllMessages() })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        },
        containerColor = Color.White,
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateGroup, containerColor = PrimaryBlue, contentColor = Color.White) {
                Icon(Icons.Default.Add, null)
            }
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            item {
                ChatItem(
                    name = "Community",
                    lastMessage = "Broadcast messages to everyone",
                    timestamp = "",
                    icon = Icons.Default.Groups,
                    isGroup = true,
                    onClick = onGlobalClick,
                    onLongClick = {}
                )
            }

            items(groups) { group ->
                ChatItem(
                    name = group.name,
                    lastMessage = "Group Chat",
                    timestamp = "",
                    icon = Icons.Default.Groups,
                    isGroup = true,
                    onClick = { onGroupClick(group.id) },
                    onLongClick = { /* UI Placeholder for Group Long Press */ }
                )
            }

            items(chatPartners) { (peer, lastMsg) ->
                ChatItem(
                    name = peer.name,
                    lastMessage = lastMsg.content,
                    timestamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(lastMsg.timestamp),
                    icon = Icons.Default.Person,
                    isGroup = false,
                    onClick = { onChatClick(peer.id) },
                    onLongClick = { /* UI Placeholder for Chat Long Press */ }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatItem(name: String, lastMessage: String, timestamp: String, icon: ImageVector, isGroup: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    
    Column(modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = { showMenu = true })) {
        Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(56.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) {
                if (isGroup) {
                    Icon(icon, null, tint = PrimaryBlue, modifier = Modifier.size(28.dp))
                } else {
                    Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = PrimaryBlue)
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    Text(timestamp, fontSize = 12.sp, color = TextSecondary)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lastMessage, fontSize = 14.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    // Optional Unread Badge Placeholder
                    // Box(Modifier.size(8.dp).clip(CircleShape).background(PrimaryBlue))
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(start = 88.dp), color = DividerGrey, thickness = 0.5.dp)

        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(text = { Text("Delete Chat") }, onClick = { showMenu = false; onLongClick() })
            DropdownMenuItem(text = { Text("Clear Chat") }, onClick = { showMenu = false; onLongClick() })
        }
    }
}

// --- 🧩 SCREEN 5: GLOBAL CHAT ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalChatScreen(viewModel: MeshViewModel, onBack: () -> Unit) {
    val messages by viewModel.messages.collectAsState()
    val userProfile by viewModel.userProfile.collectAsState()
    var text by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<MeshMessage?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Community", fontWeight = FontWeight.Bold, color = TextPrimary) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary) } },
                actions = {
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null, tint = TextPrimary) }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text("Clear Chat") }, onClick = { showMenu = false; viewModel.clearAllMessages() })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        },
        containerColor = Color(0xFFF9F9F9)
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            MessageList(messages, userProfile?.id ?: "", viewModel, modifier = Modifier.weight(1f), onEdit = { 
                editingMessage = it
                text = it.content
            })
            ChatInputBar(
                text = text,
                onTextChange = { text = it },
                onSend = { 
                    if (editingMessage != null) {
                        viewModel.updateMessage(editingMessage!!.id, text)
                        editingMessage = null
                    } else {
                        viewModel.sendMessage(text, userProfile?.name ?: "User")
                    }
                    text = ""
                }
            )
        }
    }
}

@Composable
fun MessageList(messages: List<MeshMessage>, myId: String, viewModel: MeshViewModel, modifier: Modifier = Modifier, onEdit: (MeshMessage) -> Unit = {}) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1) }
    LazyColumn(state = listState, modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items(messages) { msg -> MessageBubble(msg, msg.senderId == myId, viewModel, onEdit = onEdit) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(message: MeshMessage, isOutgoing: Boolean, viewModel: MeshViewModel, onEdit: (MeshMessage) -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val clipboardManager = LocalClipboardManager.current
    
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start) {
        if (!isOutgoing) { 
            Text(message.senderName, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) 
        }
        Surface(
            color = if (isOutgoing) ChatPurple else Color.White,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (isOutgoing) 16.dp else 0.dp, bottomEnd = if (isOutgoing) 0.dp else 16.dp),
            modifier = Modifier.widthIn(max = 280.dp).combinedClickable(
                onClick = {},
                onLongClick = { showMenu = true }
            ).shadow(1.dp, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(message.content, color = if (isOutgoing) Color.White else TextPrimary, fontSize = 15.sp)
            }
        }
        Text(timeFormat.format(message.timestamp), fontSize = 10.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp))

        if (isOutgoing) {
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text("Edit") }, onClick = { showMenu = false; onEdit(message) })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { showMenu = false; viewModel.deleteMessage(message.id) })
                DropdownMenuItem(text = { Text("Copy") }, onClick = { showMenu = false; clipboardManager.setText(AnnotatedString(message.content)) })
            }
        } else {
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text("Copy") }, onClick = { showMenu = false; clipboardManager.setText(AnnotatedString(message.content)) })
            }
        }
    }
}

@Composable
fun ChatInputBar(text: String, onTextChange: (String) -> Unit, onSend: () -> Unit) {
    Surface(color = Color.White, modifier = Modifier.fillMaxWidth().imePadding(), shadowElevation = 8.dp) {
        Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(LightGrey).padding(horizontal = 16.dp, vertical = 4.dp)) {
                TextField(
                    value = text, onValueChange = onTextChange, placeholder = { Text("Type your message", color = Color.Gray) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                    maxLines = 4
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(ChatPurple).clickable(enabled = text.isNotBlank(), onClick = onSend), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}

// --- 🧩 SCREEN 6: PEERS SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeersScreen(viewModel: MeshViewModel) {
    val peers by viewModel.peers.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isMeshEnabled by viewModel.isMeshEnabled.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Peers Nearby", fontWeight = FontWeight.Bold, color = TextPrimary) },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                        Switch(checked = isMeshEnabled, onCheckedChange = { viewModel.toggleMesh(it) }, colors = SwitchDefaults.colors(checkedThumbColor = PrimaryBlue))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refreshPeers() },
            modifier = Modifier.padding(padding).fillMaxSize().background(Color.White)
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(peers) { peer ->
                    ListItem(
                        modifier = Modifier.clickable { viewModel.selectPeer(peer.id) },
                        headlineContent = { Text(peer.name, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
                        supportingContent = { Text("Available to chat", color = PrimaryBlue, fontSize = 12.sp) },
                        leadingContent = { Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) { Text(peer.name.take(1).uppercase(), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = PrimaryBlue) } },
                        colors = ListItemDefaults.colors(containerColor = Color.White)
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = DividerGrey, thickness = 0.5.dp)
                }
                if (peers.isEmpty() && !isRefreshing) {
                    item {
                        Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Scanning for peers...", color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

// --- 🧩 SCREEN 7: PRIVATE CHAT ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateChatScreen(viewModel: MeshViewModel) {
    val selectedPeer by viewModel.selectedPeer.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val userProfile by viewModel.userProfile.collectAsState()
    var text by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<MeshMessage?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(40.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) { Text(selectedPeer?.name?.take(1)?.uppercase() ?: "?", color = PrimaryBlue, fontWeight = FontWeight.Bold) }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(selectedPeer?.name ?: "User", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("Active now", fontSize = 12.sp, color = OnlineGreen)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = { viewModel.selectPeer(null) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary) } },
                actions = {
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null, tint = TextPrimary) }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text("Clear Chat") }, onClick = { showMenu = false; viewModel.clearAllMessages() })
                        DropdownMenuItem(text = { Text("Delete Chat") }, onClick = { showMenu = false; viewModel.selectPeer(null); viewModel.clearAllMessages() })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().background(Color(0xFFF9F9F9))) {
            MessageList(messages, userProfile?.id ?: "", viewModel, modifier = Modifier.weight(1f), onEdit = {
                editingMessage = it
                text = it.content
            })
            ChatInputBar(
                text = text,
                onTextChange = { text = it },
                onSend = { 
                    if (editingMessage != null) {
                        viewModel.updateMessage(editingMessage!!.id, text)
                        editingMessage = null
                    } else {
                        viewModel.sendMessage(text, userProfile?.name ?: "User")
                    }
                    text = ""
                }
            )
        }
    }
}

// --- 🧩 SCREEN 8: MODERN PROFILE ---
@Composable
fun ModernProfileScreen(viewModel: MeshViewModel, onEdit: () -> Unit) {
    val userProfile by viewModel.userProfile.collectAsState()
    
    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Column(modifier = Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(100.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Person, null, modifier = Modifier.size(50.dp), tint = PrimaryBlue)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(userProfile?.name ?: "User", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = TextPrimary)
            Text("@${userProfile?.username?.ifBlank { "username" } ?: "username"}", color = TextSecondary, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onEdit,
                colors = ButtonDefaults.buttonColors(containerColor = LightGrey, contentColor = PrimaryBlue),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Edit Info")
            }
        }
        
        Surface(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(12.dp), color = LightGrey.copy(alpha = 0.5f)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                InfoRow("Bio", userProfile?.bio?.ifBlank { "No bio set" } ?: "No bio set")
                InfoRow("UUID", userProfile?.id ?: "Unknown")
            }
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Column {
        Text(label, color = TextSecondary, fontSize = 12.sp)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
    }
}
