package com.op.offlinechat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.op.offlinechat.domain.MeshGroup
import com.op.offlinechat.domain.Peer
import com.op.offlinechat.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsScreen(
    groupViewModel: GroupViewModel = viewModel(),
    meshViewModel: MeshViewModel = viewModel(),
    onGroupClick: (String) -> Unit,
    onCreateGroup: () -> Unit
) {
    val groups by groupViewModel.groups.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Groups", fontWeight = FontWeight.Bold, color = TextPrimary) },
                actions = {
                    IconButton(onClick = onCreateGroup) {
                        Icon(Icons.Default.Add, contentDescription = "Create Group", tint = PrimaryBlue)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        },
        containerColor = Color.White
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize()
        ) {
            items(groups) { group ->
                ListItem(
                    modifier = Modifier.clickable { onGroupClick(group.id) },
                    headlineContent = { Text(group.name, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
                    supportingContent = { Text("${group.members.size} members", color = TextSecondary, fontSize = 12.sp) },
                    leadingContent = {
                        Box(
                            modifier = Modifier.size(48.dp).clip(CircleShape).background(LightGrey),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Groups, null, tint = PrimaryBlue, modifier = Modifier.size(24.dp))
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.White)
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = DividerGrey, thickness = 0.5.dp)
            }
            if (groups.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No groups yet. Tap + to create one.", color = TextSecondary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupScreen(
    groupViewModel: GroupViewModel = viewModel(),
    meshViewModel: MeshViewModel = viewModel(),
    onBack: () -> Unit,
    onCreated: () -> Unit
) {
    val peers by meshViewModel.peers.collectAsState()
    var groupName by remember { mutableStateOf("") }
    val selectedMembers = remember { mutableStateListOf<String>() }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Create Group", fontWeight = FontWeight.Bold, color = TextPrimary) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary) }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                if (groupName.isNotBlank() && selectedMembers.isNotEmpty()) {
                                    groupViewModel.createGroup(groupName, "", selectedMembers.toList())
                                    onCreated()
                                }
                            },
                            enabled = groupName.isNotBlank() && selectedMembers.isNotEmpty()
                        ) {
                            Text("CREATE", color = if (groupName.isNotBlank() && selectedMembers.isNotEmpty()) PrimaryBlue else Color.Gray)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )
                HorizontalDivider(color = DividerGrey, thickness = 0.5.dp)
            }
        },
        containerColor = Color.White
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp)) {
            TextField(
                value = groupName,
                onValueChange = { groupName = it },
                placeholder = { Text("Group Name") },
                modifier = Modifier.fillMaxWidth(),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, 
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = PrimaryBlue
                )
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text("Select Members (${selectedMembers.size})", fontWeight = FontWeight.Bold, color = TextSecondary, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(peers) { peer ->
                    val isSelected = selectedMembers.contains(peer.id)
                    ListItem(
                        modifier = Modifier.clickable {
                            if (isSelected) selectedMembers.remove(peer.id) else selectedMembers.add(peer.id)
                        },
                        headlineContent = { Text(peer.name, color = TextPrimary, fontWeight = FontWeight.Medium) },
                        leadingContent = {
                            Box(modifier = Modifier.size(40.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) {
                                Text(peer.name.take(1).uppercase(), color = PrimaryBlue, fontWeight = FontWeight.Bold)
                            }
                        },
                        trailingContent = {
                            Checkbox(
                                checked = isSelected, 
                                onCheckedChange = {
                                    if (it) selectedMembers.add(peer.id) else selectedMembers.remove(peer.id)
                                },
                                colors = CheckboxDefaults.colors(checkedColor = PrimaryBlue)
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.White)
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = DividerGrey.copy(alpha = 0.5f), thickness = 0.5.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupChatScreen(
    groupViewModel: GroupViewModel = viewModel(),
    meshViewModel: MeshViewModel = viewModel(),
    onBack: () -> Unit
) {
    val group by groupViewModel.selectedGroup.collectAsState()
    val messages by groupViewModel.groupMessages.collectAsState()
    val userProfile by meshViewModel.userProfile.collectAsState()
    var text by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(40.dp).clip(CircleShape).background(LightGrey), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Groups, null, tint = PrimaryBlue, modifier = Modifier.size(24.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(group?.name ?: "Group", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text("${group?.members?.size ?: 0} members", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextPrimary) }
                },
                actions = {
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null, tint = TextPrimary) }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text("Group Info") }, onClick = { showMenu = false })
                        DropdownMenuItem(text = { Text("Add Members") }, onClick = { showMenu = false })
                        if (group?.adminId == userProfile?.id) {
                            DropdownMenuItem(text = { Text("Delete Group", color = Color.Red) }, onClick = { 
                                showMenu = false
                                group?.id?.let { groupViewModel.deleteGroup(it) }
                                onBack()
                            })
                        } else {
                            DropdownMenuItem(text = { Text("Leave Group", color = Color.Red) }, onClick = { showMenu = false; onBack() })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                modifier = Modifier.shadow(1.dp)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().background(Color(0xFFF9F9F9))) {
            val listState = rememberLazyListState()
            LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1) }
            
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(messages) { msg ->
                    val isOutgoing = msg.senderId == userProfile?.id
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start) {
                        if (!isOutgoing) { 
                            Text(msg.senderName, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) 
                        }
                        Surface(
                            color = if (isOutgoing) ChatPurple else Color.White,
                            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = if (isOutgoing) 16.dp else 0.dp, bottomEnd = if (isOutgoing) 0.dp else 16.dp),
                            modifier = Modifier.widthIn(max = 280.dp).shadow(1.dp, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(msg.content, color = if (isOutgoing) Color.White else TextPrimary, fontSize = 15.sp)
                            }
                        }
                    }
                }
            }
            
            ChatInputBar(
                text = text,
                onTextChange = { text = it },
                onSend = {
                    if (text.isNotBlank()) {
                        groupViewModel.sendGroupMessage(text)
                        text = ""
                    }
                }
            )
        }
    }
}
